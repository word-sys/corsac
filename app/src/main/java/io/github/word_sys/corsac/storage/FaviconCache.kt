// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.util.LruCache
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.tabs.SessionPool
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest

internal class RuntimeScopedCache<K : Any, V : Any>(
    private val factory: (K) -> V,
) {
    private val lock = Any()
    private var cachedKey: K? = null
    private var cachedValue: V? = null

    fun get(key: K): V = synchronized(lock) {
        val existing = cachedValue
        if (cachedKey === key && existing != null) {
            existing
        } else {
            factory(key).also { created ->
                cachedKey = key
                cachedValue = created
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            cachedKey = null
            cachedValue = null
        }
    }
}

class FaviconCache(
    context: Context,
    diskDir: File? = null,
    private val runtimeProvider: () -> GeckoRuntime? = { null },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxMemoryBytes: Int = defaultMemoryCacheBytes(context.applicationContext),
    private val maxDiskBytes: Long = MAX_DISK_BYTES,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val diskSweepIntervalWrites: Int = DEFAULT_DISK_SWEEP_INTERVAL_WRITES,
) {
    private val appContext = context.applicationContext
    private val diskDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        diskDir ?: File(appContext.cacheDir, FAVICONS_DIR_NAME)
    }
    private val webExecutorCache = RuntimeScopedCache<GeckoRuntime, GeckoWebExecutor> { runtime ->
        GeckoWebExecutor(runtime)
    }
    private val sweepLock = Any()
    private var writesSinceLastSweep: Int = 0
    @Volatile
    internal var diskSweepCount: Int = 0
        private set
    private val memoryCache = object : LruCache<String, Bitmap>(maxMemoryBytes.coerceAtLeast(1)) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    internal fun cacheMaxSizeBytes(): Int = memoryCache.maxSize()
    private val monogramCache = object : LruCache<String, Bitmap>(MAX_MONOGRAM_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val scalePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val monogramPaintLock = Any()
    private val monogramPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = ICON_SIZE_PX * 0.54f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    fun getCached(url: String): Bitmap? {
        val origin = originForUrl(url) ?: return null
        val key = sha256Hex(origin)
        return memoryCache.get(key)?.takeUnless { it.isRecycled }
    }

    suspend fun getFavicon(
        url: String,
        isPrivate: Boolean = false,
        iconUrl: String? = null,
    ): Bitmap {
        if (isPrivate) return createMonogram(url)
        val origin = originForUrl(url) ?: return createMonogram(url)
        val key = sha256Hex(origin)
        memoryCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }

        return withContext(ioDispatcher) {
            memoryCache.get(key)?.takeUnless { it.isRecycled }?.let { return@withContext it }

            val diskFile = File(diskDir, "$key$PNG_SUFFIX")
            if (diskFile.exists()) {
                val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                if (decoded != null) {
                    val normalized = scaleToIconSize(decoded)
                    val now = nowMs()
                    val lastMod = diskFile.lastModified()
                    if (lastMod <= 0L || now - lastMod >= MTIME_TOUCH_INTERVAL_MS) {
                        diskFile.setLastModified(now)
                    }
                    memoryCache.put(key, normalized)
                    return@withContext normalized
                }
            }

            val targetUrl = iconUrl
                ?.trim()
                ?.takeIf { isHttpUrl(it) }
                ?: "$origin/favicon.ico"
            val fetched = fetchIconBitmap(targetUrl)
            if (fetched != null) {
                val normalized = scaleToIconSize(fetched)
                memoryCache.put(key, normalized)
                writePngAtomically(diskFile, normalized)
                maybeEnforceDiskBudget()
                return@withContext normalized
            }

            createMonogram(url)
        }
    }

    suspend fun put(url: String, bitmap: Bitmap) {
        val origin = originForUrl(url) ?: return
        val key = sha256Hex(origin)
        val normalized = scaleToIconSize(bitmap)
        memoryCache.put(key, normalized)
        withContext(ioDispatcher) {
            writePngAtomically(File(diskDir, "$key$PNG_SUFFIX"), normalized)
            maybeEnforceDiskBudget()
        }
    }

    fun createMonogram(urlOrHost: String): Bitmap {
        val trimmed = urlOrHost.trim()
        val host = runCatching { Uri.parse(trimmed).host }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: trimmed
        val cleanHost = host.lowercase(Locale.ROOT).removePrefix("www.")
        val letter = cleanHost.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
        val paletteIndex = abs(cleanHost.hashCode()) % TILE_COLOR_RES_IDS.size
        val bgColor = ContextCompat.getColor(appContext, TILE_COLOR_RES_IDS[paletteIndex])
        val fgColor = ContextCompat.getColor(appContext, R.color.chrome_tile_text)
        val monogramKey = "$letter:$bgColor:$fgColor"
        monogramCache.get(monogramKey)?.takeUnless { it.isRecycled }?.let { return it }

        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(bgColor)

        synchronized(monogramPaintLock) {
            monogramPaint.color = fgColor
            val baseline = ICON_SIZE_PX / 2f - (monogramPaint.descent() + monogramPaint.ascent()) / 2f
            canvas.drawText(letter, ICON_SIZE_PX / 2f, baseline, monogramPaint)
        }
        monogramCache.put(monogramKey, bitmap)
        return bitmap
    }

    fun trim() {
        memoryCache.evictAll()
        monogramCache.evictAll()
    }

    fun trimToHalf() {
        memoryCache.trimToSize(memoryCache.maxSize() / 2)
        monogramCache.trimToSize(monogramCache.maxSize() / 2)
    }

    suspend fun clear() {
        memoryCache.evictAll()
        monogramCache.evictAll()
        synchronized(sweepLock) {
            writesSinceLastSweep = 0
        }
        withContext(ioDispatcher) {
            if (!diskDir.exists()) return@withContext
            diskDir.listFiles()?.forEach { file ->
                file.delete()
            }
        }
    }

    suspend fun evictHost(host: String) {
        val normalized = host.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return
        val hosts = buildSet {
            add(normalized)
            if (normalized.startsWith("www.")) {
                add(normalized.removePrefix("www."))
            } else {
                add("www.$normalized")
            }
        }
        val keys = hosts.flatMap { h ->
            listOf(sha256Hex("http://$h"), sha256Hex("https://$h"))
        }
        keys.forEach { memoryCache.remove(it) }
        withContext(ioDispatcher) {
            if (!diskDir.exists()) return@withContext
            keys.forEach { key ->
                val target = File(diskDir, "$key$PNG_SUFFIX")
                if (target.exists()) target.delete()
                val tmp = File(diskDir, "$key$PNG_SUFFIX$TMP_SUFFIX")
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun fetchIconBitmap(targetUrl: String): Bitmap? {
        val runtime = runtimeProvider() ?: return null
        return try {
            val request = WebRequest.Builder(targetUrl)
                .method("GET")
                .build()
            val response = webExecutorCache.get(runtime)
                .fetch(request, GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS)
                .poll(FETCH_TIMEOUT_MS)
                ?: return null
            if (response.statusCode !in 200..299) {
                runCatching { response.body?.close() }
                return null
            }
            val bytes = response.body?.use { readBoundedBytes(it) } ?: return null
            if (bytes.isEmpty()) return null
            decodeDownsampled(bytes)
        } catch (_: Throwable) {
            null
        }
    }

    private fun readBoundedBytes(stream: InputStream): ByteArray? {
        val buffer = ByteArray(4096)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total <= MAX_DOWNLOAD_BYTES) {
            val read = stream.read(buffer, 0, minOf(buffer.size, MAX_DOWNLOAD_BYTES - total + 1))
            if (read <= 0) break
            total += read
            if (total > MAX_DOWNLOAD_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeDownsampled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= ICON_SIZE_PX &&
            bounds.outHeight / (sampleSize * 2) >= ICON_SIZE_PX
        ) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun scaleToIconSize(source: Bitmap): Bitmap {
        if (source.width == ICON_SIZE_PX &&
            source.height == ICON_SIZE_PX &&
            source.config == Bitmap.Config.ARGB_8888
        ) {
            return source
        }
        val scaled = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        val srcRect = Rect(0, 0, source.width, source.height)
        val dstRect = Rect(0, 0, ICON_SIZE_PX, ICON_SIZE_PX)
        canvas.drawBitmap(source, srcRect, dstRect, scalePaint)
        return scaled
    }

    private fun writePngAtomically(target: File, bitmap: Bitmap) {
        if (!diskDir.exists() && !diskDir.mkdirs()) return
        val tmp = File(diskDir, "${target.name}$TMP_SUFFIX")
        try {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            if (!tmp.renameTo(target)) {
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                }
            }
        } catch (_: IOException) {
            if (tmp.exists()) tmp.delete()
        }
    }

    suspend fun sweepDiskCache() {
        withContext(ioDispatcher) {
            synchronized(sweepLock) {
                writesSinceLastSweep = 0
                enforceDiskBudgetLocked()
            }
        }
    }

    private fun maybeEnforceDiskBudget() {
        synchronized(sweepLock) {
            writesSinceLastSweep++
            if (writesSinceLastSweep >= diskSweepIntervalWrites.coerceAtLeast(1)) {
                writesSinceLastSweep = 0
                enforceDiskBudgetLocked()
            }
        }
    }

    private fun enforceDiskBudgetLocked() {
        if (!diskDir.exists()) return
        diskSweepCount++
        val files = diskDir.listFiles()?.toMutableList() ?: return
        var totalSize = 0L
        val pngFiles = ArrayList<File>(files.size)
        for (file in files) {
            if (file.name.endsWith(TMP_SUFFIX)) {
                file.delete()
            } else if (file.name.endsWith(PNG_SUFFIX)) {
                totalSize += file.length()
                pngFiles.add(file)
            }
        }
        if (totalSize <= maxDiskBytes) return
        pngFiles.sortBy { it.lastModified() }
        for (file in pngFiles) {
            if (totalSize <= maxDiskBytes) break
            val length = file.length()
            if (file.delete()) {
                totalSize -= length
            }
        }
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase(Locale.ROOT) }.getOrNull()
        return scheme == "http" || scheme == "https"
    }

    companion object {
        const val FAVICONS_DIR_NAME = "favicons"
        const val ICON_SIZE_PX = 48
        const val MAX_MEMORY_BYTES = 2 * 1024 * 1024
        const val LOW_RAM_MAX_MEMORY_BYTES = 768 * 1024
        private const val MAX_MONOGRAM_CACHE_BYTES = 256 * 1024

        fun computeMemoryCacheBytes(totalMemBytes: Long, isLowRamDevice: Boolean): Int =
            if (isLowRamDevice || totalMemBytes in 1L..SessionPool.LOW_RAM_THRESHOLD_BYTES) {
                LOW_RAM_MAX_MEMORY_BYTES
            } else {
                MAX_MEMORY_BYTES
            }

        private fun defaultMemoryCacheBytes(context: Context): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return LOW_RAM_MAX_MEMORY_BYTES
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            return computeMemoryCacheBytes(memInfo.totalMem, am.isLowRamDevice)
        }
        const val MAX_DISK_BYTES = 8L * 1024L * 1024L
        const val MTIME_TOUCH_INTERVAL_MS = 24L * 60L * 60L * 1000L
        const val DEFAULT_DISK_SWEEP_INTERVAL_WRITES = 16
        private const val MAX_DOWNLOAD_BYTES = 256 * 1024
        private const val FETCH_TIMEOUT_MS = 3_000L
        private const val PNG_SUFFIX = ".png"
        private const val TMP_SUFFIX = ".tmp"
        private val TILE_COLOR_RES_IDS = intArrayOf(
            R.color.top_site_tile_0,
            R.color.top_site_tile_1,
            R.color.top_site_tile_2,
            R.color.top_site_tile_3,
            R.color.top_site_tile_4,
            R.color.top_site_tile_5,
            R.color.top_site_tile_6,
            R.color.top_site_tile_7,
        )

        fun originForUrl(url: String): String? {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return null
            val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = parsed.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
            val port = parsed.port
            val includePort = port > 0 &&
                !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))
            return if (includePort) "$scheme://$host:$port" else "$scheme://$host"
        }

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val chars = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(chars)
        }
    }
}
