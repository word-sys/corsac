// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.util.CorsacExecutors
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import kotlin.math.abs
import org.mozilla.geckoview.GeckoView

class TabThumbnailManager private constructor(
    private val thumbsDirProvider: () -> File,
    private val clock: () -> Long = { System.currentTimeMillis() },
    maxCacheBytes: Int = MAX_CACHE_BYTES,
) {
    constructor(thumbsDir: File) : this({ thumbsDir })

    internal constructor(thumbsDir: File, clock: () -> Long) : this({ thumbsDir }, clock)

    constructor(context: Context) : this(
        thumbsDirProvider = context.applicationContext.let { appCtx ->
            { File(appCtx.cacheDir, THUMBS_DIR_NAME) }
        },
        maxCacheBytes = defaultMemoryCacheBytes(context.applicationContext),
    )

    private val thumbsDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        thumbsDirProvider()
    }

    private val memoryCache = object : LruCache<String, Bitmap>(maxCacheBytes.coerceAtLeast(1)) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    internal fun cacheMaxSizeBytes(): Int = memoryCache.maxSize()

    private val lastCapturedAtByTabId = ConcurrentHashMap<String, Pair<String, Long>>()

    private val pendingLoadsLock = Any()
    private val pendingLoads = HashMap<String, MutableList<(Bitmap?) -> Unit>>()

    @Volatile
    internal var decodeFileCountForTesting: Int = 0

    @Volatile
    internal var loadExecutorForTesting: Executor? = null

    private val loadExecutor: Executor
        get() = loadExecutorForTesting ?: executor

    private val executor = CorsacExecutors.createTimeoutSingleThreadExecutor("corsac-thumbs")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scalePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    internal fun shouldSkipDuplicateCapture(
        tabId: String,
        url: String,
        nowMs: Long = clock(),
    ): Boolean {
        if (getCached(tabId) == null) return false
        val previous = lastCapturedAtByTabId[tabId] ?: return false
        return previous.first == url && (nowMs - previous.second) in 0L until CAPTURE_MIN_INTERVAL_MS
    }

    internal fun recordCaptureForTesting(tabId: String, url: String, bitmap: Bitmap) {
        memoryCache.put(tabId, bitmap)
        lastCapturedAtByTabId[tabId] = url to clock()
    }

    fun capture(
        tabId: String,
        isPrivate: Boolean,
        geckoView: GeckoView,
        title: String = "",
        url: String = "",
        onCaptured: ((String?) -> Unit)? = null,
    ) {
        val trimmedUrl = url.trim()
        if (trimmedUrl.isEmpty() ||
            trimmedUrl.equals("about:blank", ignoreCase = true) ||
            trimmedUrl.equals("about:home", ignoreCase = true) ||
            trimmedUrl.equals("about:newtab", ignoreCase = true)
        ) {
            onCaptured?.invoke(null)
            return
        }
        val nowMs = clock()
        if (shouldSkipDuplicateCapture(tabId, trimmedUrl, nowMs)) {
            onCaptured?.invoke(null)
            return
        }

        // esr153 RecvRequestScreenPixels uses AHardwareBuffer (API 26+); guard API 23-25 from GPU SIGSEGV.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            if (isPrivate) {
                onCaptured?.invoke(null)
                return
            }
            lastCapturedAtByTabId[tabId] = trimmedUrl to nowMs
            val ctx = geckoView.context.applicationContext
            val host = Uri.parse(trimmedUrl).host ?: title.ifBlank { trimmedUrl }
            val paletteRes = TILE_COLOR_RES_IDS[abs(host.lowercase(Locale.ROOT).hashCode()) % TILE_COLOR_RES_IDS.size]
            val headerColor = ContextCompat.getColor(ctx, paletteRes)
            val surfaceColor = ContextCompat.getColor(ctx, R.color.chrome_surface)
            val dividerColor = ContextCompat.getColor(ctx, R.color.chrome_divider)
            val monogramColor = ContextCompat.getColor(ctx, R.color.chrome_tile_text)
            val monogram = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?"
            executor.execute {
                val preview = renderApi23FallbackPreview(
                    monogram = monogram,
                    headerColor = headerColor,
                    surfaceColor = surfaceColor,
                    dividerColor = dividerColor,
                    monogramColor = monogramColor,
                )
                memoryCache.put(tabId, preview)
                val savedPath = writeJpegAtomically(thumbFile(tabId), preview)
                if (onCaptured != null) {
                    mainHandler.post { onCaptured(savedPath) }
                }
            }
            return
        }

        if (!geckoView.isAttachedToWindow ||
            geckoView.width <= 0 ||
            geckoView.height <= 0 ||
            geckoView.session == null
        ) {
            onCaptured?.invoke(null)
            return
        }

        lastCapturedAtByTabId[tabId] = trimmedUrl to nowMs
        try {
            geckoView.capturePixels().accept(
                { source ->
                    if (source == null || source.isRecycled) {
                        onCaptured?.invoke(null)
                        return@accept
                    }
                    executor.execute {
                        val savedPath = processAndStore(tabId, isPrivate, source)
                        if (onCaptured != null) {
                            mainHandler.post { onCaptured(savedPath) }
                        }
                    }
                },
                {
                    if (onCaptured != null) {
                        mainHandler.post { onCaptured(null) }
                    }
                },
            )
        } catch (_: Throwable) {
            onCaptured?.invoke(null)
        }
    }

    fun getCached(tabId: String): Bitmap? =
        memoryCache.get(tabId)?.takeUnless { it.isRecycled }

    fun loadThumbnail(
        tabId: String,
        isPrivate: Boolean,
        onLoaded: (Bitmap?) -> Unit,
    ) {
        getCached(tabId)?.let { cached ->
            onLoaded(cached)
            return
        }
        if (isPrivate) {
            onLoaded(null)
            return
        }
        val shouldDispatch: Boolean
        var hitBeforeDispatch: Bitmap? = null
        synchronized(pendingLoadsLock) {
            val cached = getCached(tabId)
            if (cached != null) {
                hitBeforeDispatch = cached
                shouldDispatch = false
            } else {
                val existing = pendingLoads[tabId]
                if (existing != null) {
                    existing.add(onLoaded)
                    shouldDispatch = false
                } else {
                    pendingLoads[tabId] = mutableListOf(onLoaded)
                    shouldDispatch = true
                }
            }
        }
        hitBeforeDispatch?.let { cached ->
            onLoaded(cached)
            return
        }
        if (!shouldDispatch) {
            return
        }
        try {
            loadExecutor.execute {
                val bitmap = try {
                    getCached(tabId) ?: run {
                        val file = thumbFile(tabId)
                        if (file.exists()) {
                            val options = BitmapFactory.Options().apply {
                                inPreferredConfig = Bitmap.Config.RGB_565
                            }
                            decodeFileCountForTesting++
                            BitmapFactory.decodeFile(file.absolutePath, options)?.also { decoded ->
                                memoryCache.put(tabId, decoded)
                            }
                        } else {
                            null
                        }
                    }
                } catch (_: Throwable) {
                    null
                }
                val callbacks = synchronized(pendingLoadsLock) {
                    pendingLoads.remove(tabId)
                } ?: return@execute
                mainHandler.post {
                    for (callback in callbacks) {
                        callback(bitmap)
                    }
                }
            }
        } catch (_: Throwable) {
            val callbacks = synchronized(pendingLoadsLock) {
                pendingLoads.remove(tabId)
            }
            if (callbacks != null) {
                mainHandler.post {
                    for (callback in callbacks) {
                        callback(null)
                    }
                }
            }
        }
    }

    fun remove(tabId: String) {
        memoryCache.remove(tabId)
        lastCapturedAtByTabId.remove(tabId)
        executor.execute {
            val target = thumbFile(tabId)
            val tmp = File(thumbsDir, "${target.name}$TMP_SUFFIX")
            if (target.exists()) target.delete()
            if (tmp.exists()) tmp.delete()
        }
    }

    fun trimToHalf() {
        memoryCache.trimToSize(memoryCache.maxSize() / 2)
    }

    fun clearMemoryCache() {
        memoryCache.evictAll()
        lastCapturedAtByTabId.clear()
    }

    fun pruneOrphans(validNormalTabIds: Set<String>) {
        executor.execute {
            if (!thumbsDir.exists()) return@execute
            val validNames = validNormalTabIds.mapTo(HashSet(validNormalTabIds.size)) { thumbFile(it).name }
            thumbsDir.listFiles()?.forEach { file ->
                val name = file.name
                if (name.endsWith(TMP_SUFFIX)) {
                    file.delete()
                } else if (name.startsWith(THUMB_PREFIX) &&
                    name.endsWith(THUMB_SUFFIX) &&
                    name !in validNames
                ) {
                    file.delete()
                }
            }
        }
    }

    fun shutdown() {
        synchronized(pendingLoadsLock) {
            pendingLoads.clear()
        }
        memoryCache.evictAll()
        executor.shutdownNow()
    }

    private fun renderApi23FallbackPreview(
        monogram: String,
        headerColor: Int,
        surfaceColor: Int,
        dividerColor: Int,
        monogramColor: Int,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(MAX_WIDTH_PX, MAX_HEIGHT_PX, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(surfaceColor)

        val headerHeight = 96f
        paint.color = headerColor
        canvas.drawRect(0f, 0f, MAX_WIDTH_PX.toFloat(), headerHeight, paint)

        paint.color = monogramColor
        paint.textSize = 44f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        val baseline = headerHeight / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(monogram, MAX_WIDTH_PX / 2f, baseline, paint)

        paint.color = dividerColor
        canvas.drawRect(20f, 124f, 180f, 138f, paint)
        canvas.drawRect(20f, 158f, 220f, 168f, paint)
        canvas.drawRect(20f, 180f, 210f, 190f, paint)
        canvas.drawRect(20f, 202f, 164f, 212f, paint)
        canvas.drawRect(20f, 234f, 220f, 272f, paint)
        return bitmap
    }

    private fun processAndStore(tabId: String, isPrivate: Boolean, source: Bitmap): String? {
        val (targetW, targetH) = computeTargetSize(source.width, source.height)
        val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
        val canvas = Canvas(scaled)
        val srcRect = Rect(0, 0, source.width, source.height)
        val dstRect = Rect(0, 0, targetW, targetH)
        canvas.drawBitmap(source, srcRect, dstRect, scalePaint)
        if (source !== scaled && !source.isRecycled) {
            source.recycle()
        }

        memoryCache.put(tabId, scaled)
        if (isPrivate) {
            return null
        }
        return writeJpegAtomically(thumbFile(tabId), scaled)
    }

    private fun computeTargetSize(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) {
            return MAX_WIDTH_PX to MAX_HEIGHT_PX
        }
        val scale = minOf(
            MAX_WIDTH_PX.toFloat() / srcWidth.toFloat(),
            MAX_HEIGHT_PX.toFloat() / srcHeight.toFloat(),
            1f,
        )
        val width = (srcWidth * scale).toInt().coerceAtLeast(1)
        val height = (srcHeight * scale).toInt().coerceAtLeast(1)
        return width to height
    }

    private fun writeJpegAtomically(target: File, bitmap: Bitmap): String? {
        if (!thumbsDir.exists() && !thumbsDir.mkdirs()) {
            return null
        }
        val tmp = File(thumbsDir, "${target.name}$TMP_SUFFIX")
        return try {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            if (tmp.renameTo(target)) {
                target.absolutePath
            } else {
                if (target.exists()) target.delete()
                if (tmp.renameTo(target)) {
                    target.absolutePath
                } else {
                    tmp.delete()
                    null
                }
            }
        } catch (_: IOException) {
            if (tmp.exists()) tmp.delete()
            null
        }
    }

    private fun thumbFile(tabId: String): File =
        File(thumbsDir, "$THUMB_PREFIX${sanitizeId(tabId)}$THUMB_SUFFIX")

    private fun sanitizeId(raw: String): String =
        raw.replace(SAFE_ID_REGEX, "_")

    companion object {
        const val THUMBS_DIR_NAME = "thumbs"
        private val SAFE_ID_REGEX = Regex("[^a-zA-Z0-9_-]")
        private const val THUMB_PREFIX = "thumb_"
        private const val THUMB_SUFFIX = ".jpg"
        private const val TMP_SUFFIX = ".tmp"
        private const val MAX_WIDTH_PX = 240
        private const val MAX_HEIGHT_PX = 300
        private const val JPEG_QUALITY = 72
        const val MAX_CACHE_BYTES = 4 * 1024 * 1024
        const val LOW_RAM_MAX_CACHE_BYTES = 1536 * 1024
        const val CAPTURE_MIN_INTERVAL_MS = 4_000L

        fun computeMemoryCacheBytes(totalMemBytes: Long, isLowRamDevice: Boolean): Int =
            if (isLowRamDevice || totalMemBytes in 1L..SessionPool.LOW_RAM_THRESHOLD_BYTES) {
                LOW_RAM_MAX_CACHE_BYTES
            } else {
                MAX_CACHE_BYTES
            }

        private fun defaultMemoryCacheBytes(context: Context): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return LOW_RAM_MAX_CACHE_BYTES
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            return computeMemoryCacheBytes(memInfo.totalMem, am.isLowRamDevice)
        }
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
    }
}
