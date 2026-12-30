// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.net.Uri
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import java.io.InputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

/**
 * Saves the active web page as a self-contained single-file offline snapshot into Downloads.
 *
 * GeckoView ESR 153 exposes [GeckoSession.saveAsPdf] and does not ship an `.mhtml` serializer,
 * so snapshots are stored as single-file `.pdf` documents recorded in `DownloadsFragment` and
 * reopenable directly inside Corsac via `IncomingFileHandler` (built-in PDF.js viewer).
 */
object SavePageHelper {
    const val SNAPSHOT_MIME_TYPE = "application/pdf"
    const val SNAPSHOT_EXTENSION = ".pdf"
    private const val DEFAULT_BASE_NAME = "corsac-snapshot"
    private const val MAX_BASE_NAME_LENGTH = 64
    private const val OFFLINE_SUFFIX = "-offline"
    private val INVALID_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val WHITESPACE_RUN = Regex("\\s+")
    private val DOT_TRAVERSAL_RUN = Regex("\\.{2,}")

    sealed class SaveResult {
        data class Saved(val outcome: CorsacDownloadManager.DownloadOutcome.Completed) : SaveResult()
        data class InsufficientStorage(
            val outcome: CorsacDownloadManager.DownloadOutcome.InsufficientStorage,
        ) : SaveResult()
        data class Failed(val filename: String) : SaveResult()
        object UnsupportedUrl : SaveResult()
    }

    fun isSaveableUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        return !parsed.host.isNullOrBlank()
    }

    fun suggestSnapshotFilename(title: String?, url: String?): String {
        val preferred = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: url?.let { UrlClassifier.formatDisplayUrl(it) }?.takeIf { it.isNotBlank() }
            ?: DEFAULT_BASE_NAME
        val cleaned = preferred
            .replace(INVALID_FILENAME_CHARS, " ")
            .replace(DOT_TRAVERSAL_RUN, " ")
            .replace(WHITESPACE_RUN, "_")
            .trim('.', '_', ' ', '-')
            .take(MAX_BASE_NAME_LENGTH)
            .trim('.', '_', ' ', '-')
            .ifEmpty { DEFAULT_BASE_NAME }
        return if (cleaned.lowercase(Locale.ROOT).endsWith(SNAPSHOT_EXTENSION)) {
            cleaned.dropLast(SNAPSHOT_EXTENSION.length).ifEmpty { DEFAULT_BASE_NAME } + SNAPSHOT_EXTENSION
        } else {
            "$cleaned$OFFLINE_SUFFIX$SNAPSHOT_EXTENSION"
        }
    }

    suspend fun saveStreamToDownloads(
        downloadManager: CorsacDownloadManager,
        input: InputStream,
        url: String?,
        title: String?,
    ): SaveResult {
        if (!isSaveableUrl(url)) {
            runCatching { input.close() }
            return SaveResult.UnsupportedUrl
        }
        val safeUrl = url!!.trim()
        val filename = suggestSnapshotFilename(title, safeUrl)
        return when (
            val outcome = downloadManager.saveInputStream(
                input = input,
                url = safeUrl,
                filename = filename,
                mimeType = SNAPSHOT_MIME_TYPE,
                totalBytes = -1L,
            )
        ) {
            is CorsacDownloadManager.DownloadOutcome.Completed -> SaveResult.Saved(outcome)
            is CorsacDownloadManager.DownloadOutcome.InsufficientStorage -> SaveResult.InsufficientStorage(outcome)
            else -> SaveResult.Failed(filename)
        }
    }

    suspend fun saveSessionOffline(
        session: GeckoSession,
        url: String?,
        title: String?,
        downloadManager: CorsacDownloadManager,
    ): SaveResult {
        if (!isSaveableUrl(url)) {
            return SaveResult.UnsupportedUrl
        }
        val filename = suggestSnapshotFilename(title, url)
        val stream = try {
            awaitPdfStream(session.saveAsPdf())
        } catch (_: Throwable) {
            return SaveResult.Failed(filename)
        }
        return saveStreamToDownloads(
            downloadManager = downloadManager,
            input = stream,
            url = url,
            title = title,
        )
    }

    private suspend fun awaitPdfStream(result: GeckoResult<InputStream>): InputStream =
        suspendCancellableCoroutine { cont ->
            result.accept(
                { stream ->
                    if (!cont.isActive) {
                        runCatching { stream?.close() }
                        return@accept
                    }
                    if (stream != null) {
                        cont.resume(stream)
                    } else {
                        cont.resumeWithException(IllegalStateException("saveAsPdf returned null stream"))
                    }
                },
                { error ->
                    if (cont.isActive) {
                        cont.resumeWithException(error ?: IllegalStateException("saveAsPdf failed"))
                    }
                },
            )
        }
}
