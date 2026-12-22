// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import org.mozilla.geckoview.GeckoView

class TabThumbnailManager(
    private val thumbsDir: File,
) {
    constructor(context: Context) : this(
        File(context.applicationContext.cacheDir, THUMBS_DIR_NAME),
    )

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "corsac-thumbs").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scalePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun capture(
        tabId: String,
        isPrivate: Boolean,
        geckoView: GeckoView,
        onCaptured: ((String?) -> Unit)? = null,
    ) {
        if (!geckoView.isAttachedToWindow ||
            geckoView.width <= 0 ||
            geckoView.height <= 0 ||
            geckoView.session == null
        ) {
            onCaptured?.invoke(null)
            return
        }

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
        executor.execute {
            val file = thumbFile(tabId)
            val bitmap = if (file.exists()) {
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, options)
            } else {
                null
            }
            if (bitmap != null) {
                memoryCache.put(tabId, bitmap)
            }
            mainHandler.post { onLoaded(bitmap) }
        }
    }

    fun remove(tabId: String) {
        memoryCache.remove(tabId)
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
    }

    fun pruneOrphans(validNormalTabIds: Set<String>) {
        val validNames = validNormalTabIds.mapTo(HashSet(validNormalTabIds.size)) { thumbFile(it).name }
        executor.execute {
            if (!thumbsDir.exists()) return@execute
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
        memoryCache.evictAll()
        executor.shutdownNow()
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
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    companion object {
        const val THUMBS_DIR_NAME = "thumbs"
        private const val THUMB_PREFIX = "thumb_"
        private const val THUMB_SUFFIX = ".jpg"
        private const val TMP_SUFFIX = ".tmp"
        private const val MAX_WIDTH_PX = 240
        private const val MAX_HEIGHT_PX = 300
        private const val JPEG_QUALITY = 72
        private const val MAX_CACHE_BYTES = 4 * 1024 * 1024
    }
}
