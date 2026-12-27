// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.Manifest
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.util.IdnUrlGuard
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.WebResponse

class CorsacDownloadManager(
    context: Context,
    private val database: CorsacDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext

    var onXpiResponse: ((WebResponse) -> Boolean)? = null

    sealed class DownloadOutcome {
        data class Enqueued(
            val rowId: Long,
            val systemDownloadId: Long,
            val filename: String,
        ) : DownloadOutcome()

        data class Completed(
            val rowId: Long,
            val filename: String,
            val contentUri: String,
            val mimeType: String?,
        ) : DownloadOutcome()

        data class Failed(
            val filename: String,
        ) : DownloadOutcome()
    }

    suspend fun handleExternalResponse(
        response: WebResponse,
        referer: String? = null,
        userAgent: String? = null,
    ): DownloadOutcome? {
        val headers = response.headers
        val contentType = findHeader(headers, "content-type")
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val contentDisposition = findHeader(headers, "content-disposition")
        val contentLength = findHeader(headers, "content-length")?.trim()?.toLongOrNull() ?: -1L
        val cookieHeader = findHeader(headers, "cookie")
        val effectiveUserAgent = userAgent ?: findHeader(headers, "user-agent")
        val effectiveReferer = referer ?: findHeader(headers, "referer")

        if (isXpiResponse(response.uri, contentType, contentDisposition)) {
            val handled = onXpiResponse?.invoke(response) == true
            if (!handled) {
                runCatching { response.body?.close() }
            }
            return null
        }

        val filename = FilenameSanitizer.resolveFilename(
            url = response.uri,
            contentDisposition = contentDisposition,
            mimeType = contentType,
        )

        val lowerUri = response.uri.lowercase(Locale.ROOT)
        return when {
            lowerUri.startsWith("data:") -> {
                runCatching { response.body?.close() }
                saveDataUri(response.uri, filename, contentType)
            }
            response.body != null -> {
                saveInputStream(
                    input = response.body!!,
                    url = response.uri,
                    filename = filename,
                    mimeType = contentType,
                    totalBytes = contentLength,
                )
            }
            lowerUri.startsWith("http://") || lowerUri.startsWith("https://") -> {
                enqueueSystemDownload(
                    url = response.uri,
                    filename = filename,
                    mimeType = contentType,
                    totalBytes = contentLength,
                    userAgent = effectiveUserAgent,
                    referer = effectiveReferer,
                    cookie = cookieHeader,
                )
            }
            else -> {
                DownloadOutcome.Failed(filename)
            }
        }
    }

    suspend fun enqueueImageDownload(
        url: String,
        referer: String? = null,
        userAgent: String? = null,
    ): DownloadOutcome = enqueueUrlDownload(
        url = url,
        referer = referer,
        userAgent = userAgent,
    )

    suspend fun enqueueUrlDownload(
        url: String,
        referer: String? = null,
        userAgent: String? = null,
    ): DownloadOutcome {
        val lower = url.lowercase(Locale.ROOT)
        if (lower.startsWith("data:")) {
            val mime = parseDataUriMimeType(url)
            val filename = FilenameSanitizer.resolveFilename(url, null, mime)
            return saveDataUri(url, filename, mime)
        }
        val filename = FilenameSanitizer.resolveFilename(url, null, null)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return DownloadOutcome.Failed(filename)
        }
        val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
        return enqueueSystemDownload(
            url = url,
            filename = filename,
            mimeType = null,
            totalBytes = -1L,
            userAgent = userAgent,
            referer = referer,
            cookie = cookie,
        )
    }

    fun createOpenIntent(contentUri: String, mimeType: String?): Intent {
        val uri = Uri.parse(contentUri)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private suspend fun enqueueSystemDownload(
        url: String,
        filename: String,
        mimeType: String?,
        totalBytes: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
    ): DownloadOutcome = withContext(ioDispatcher) {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return@withContext DownloadOutcome.Failed(filename)
        return@withContext runCatching {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(filename)
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }
                if (!referer.isNullOrBlank()) {
                    addRequestHeader("Referer", referer)
                }
                if (!cookie.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookie)
                }
            }
            val systemId = dm.enqueue(request)
            val rowId = insertDownloadRow(
                systemDownloadId = systemId,
                url = url,
                filename = filename,
                mimeType = mimeType,
                contentUri = null,
                totalBytes = totalBytes,
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_RUNNING,
            )
            DownloadOutcome.Enqueued(
                rowId = rowId,
                systemDownloadId = systemId,
                filename = filename,
            )
        }.getOrElse {
            insertDownloadRow(
                systemDownloadId = -1L,
                url = url,
                filename = filename,
                mimeType = mimeType,
                contentUri = null,
                totalBytes = totalBytes,
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_FAILED,
            )
            DownloadOutcome.Failed(filename)
        }
    }

    private suspend fun saveDataUri(
        dataUri: String,
        filename: String,
        mimeType: String?,
    ): DownloadOutcome = withContext(ioDispatcher) {
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex <= 0) return@withContext DownloadOutcome.Failed(filename)
        val header = dataUri.substring(5, commaIndex)
        val payload = dataUri.substring(commaIndex + 1)
        val bytes = runCatching {
            if (header.contains(";base64", ignoreCase = true)) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
            }
        }.getOrNull() ?: return@withContext DownloadOutcome.Failed(filename)

        val resolvedMime = mimeType ?: parseDataUriMimeType(dataUri)
        saveInputStream(
            input = ByteArrayInputStream(bytes),
            url = dataUri.take(256),
            filename = filename,
            mimeType = resolvedMime,
            totalBytes = bytes.size.toLong(),
        )
    }

    private suspend fun saveInputStream(
        input: InputStream,
        url: String,
        filename: String,
        mimeType: String?,
        totalBytes: Long,
    ): DownloadOutcome = withContext(ioDispatcher) {
        var bytesWritten = 0L
        var resultUri: String? = null
        var finalName = filename
        try {
            input.use { stream ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, filename)
                        put(MediaStore.Downloads.MIME_TYPE, mimeType ?: "application/octet-stream")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = appContext.contentResolver
                    val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext DownloadOutcome.Failed(filename)
                    try {
                        resolver.openOutputStream(inserted)?.use { out ->
                            bytesWritten = stream.copyTo(out)
                        } ?: error("Output stream unavailable")
                        val doneValues = ContentValues().apply {
                            put(MediaStore.Downloads.IS_PENDING, 0)
                        }
                        resolver.update(inserted, doneValues, null, null)
                        resultUri = inserted.toString()
                    } catch (e: Exception) {
                        resolver.delete(inserted, null, null)
                        throw e
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS,
                    )
                    if (!downloadsDir.exists()) {
                        downloadsDir.mkdirs()
                    }
                    val target = FilenameSanitizer.uniqueFile(downloadsDir, filename)
                    finalName = target.name
                    target.outputStream().use { out ->
                        bytesWritten = stream.copyTo(out)
                    }
                    resultUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        target,
                    ).toString()
                }
            }
            val rowId = insertDownloadRow(
                systemDownloadId = -1L,
                url = url,
                filename = finalName,
                mimeType = mimeType,
                contentUri = resultUri,
                totalBytes = if (totalBytes > 0L) totalBytes else bytesWritten,
                downloadedBytes = bytesWritten,
                status = DownloadEntity.STATUS_COMPLETED,
            )
            DownloadOutcome.Completed(
                rowId = rowId,
                filename = finalName,
                contentUri = resultUri!!,
                mimeType = mimeType,
            )
        } catch (_: Exception) {
            insertDownloadRow(
                systemDownloadId = -1L,
                url = url,
                filename = finalName,
                mimeType = mimeType,
                contentUri = null,
                totalBytes = totalBytes,
                downloadedBytes = bytesWritten,
                status = DownloadEntity.STATUS_FAILED,
            )
            DownloadOutcome.Failed(finalName)
        }
    }

    private suspend fun insertDownloadRow(
        systemDownloadId: Long,
        url: String,
        filename: String,
        mimeType: String?,
        contentUri: String?,
        totalBytes: Long,
        downloadedBytes: Long,
        status: String,
    ): Long = database.downloadDao().insert(
        DownloadEntity(
            systemDownloadId = systemDownloadId,
            url = url,
            filename = filename,
            mimeType = mimeType,
            contentUri = contentUri,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            status = status,
            createdAt = System.currentTimeMillis(),
        ),
    )

    private fun findHeader(headers: Map<String, String>, key: String): String? {
        headers[key]?.let { return it }
        return headers.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
    }

    private fun parseDataUriMimeType(dataUri: String): String? {
        val commaIndex = dataUri.indexOf(',')
        if (commaIndex <= 5) return null
        val meta = dataUri.substring(5, commaIndex)
        return meta.substringBefore(';').trim().takeIf { it.contains('/') }
    }

    companion object {
        private const val XPI_MIME_TYPE = "application/x-xpinstall"

        fun needsStoragePermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return false
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        }

        fun isXpiResponse(
            url: String?,
            mimeType: String?,
            contentDisposition: String?,
        ): Boolean = ExtensionInstaller.isExtensionInstallResponse(url, mimeType)

        fun isDangerousDownload(filename: String?, mimeType: String?): Boolean =
            IdnUrlGuard.isDangerousDownload(filename, mimeType)

        fun resolveExternalResponseMetadata(response: WebResponse): Pair<String, String?> {
            val contentType = response.headers.entries
                .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                ?.value
                ?.substringBefore(';')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val contentDisposition = response.headers.entries
                .firstOrNull { it.key.equals("content-disposition", ignoreCase = true) }
                ?.value
            val filename = FilenameSanitizer.resolveFilename(
                url = response.uri,
                contentDisposition = contentDisposition,
                mimeType = contentType,
            )
            return filename to contentType
        }
    }
}
