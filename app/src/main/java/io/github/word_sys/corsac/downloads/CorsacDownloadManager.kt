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
import android.os.StatFs
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.util.IdnUrlGuard
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse

class CorsacDownloadManager(
    context: Context,
    private val database: CorsacDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val runtimeProvider: () -> GeckoRuntime? = { null },
) {
    private val appContext = context.applicationContext
    private val managerScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val webExecutorLock = Any()
    private var cachedRuntime: GeckoRuntime? = null
    private var cachedExecutor: GeckoWebExecutor? = null

    var onXpiResponse: ((WebResponse) -> Boolean)? = null

    data class HttpStreamResponse(
        val responseCode: Int,
        val contentLength: Long,
        val inputStream: InputStream,
        val closeable: () -> Unit,
        val mimeType: String? = null,
        val contentDisposition: String? = null,
    )

    private class ActiveDownloadControl(
        val pauseRequested: AtomicBoolean = AtomicBoolean(false),
        val cancelRequested: AtomicBoolean = AtomicBoolean(false),
        @Volatile var bytesPerSecond: Long = 0L,
    )

    private val activeDownloads = ConcurrentHashMap<Long, ActiveDownloadControl>()
    private val pausedDownloads = ConcurrentHashMap<Long, ActiveDownloadControl>()

    internal var progressThrottleMs: Long = DEFAULT_PROGRESS_THROTTLE_MS
    internal var legacyOutputDirOverride: File? = null
    internal var customDownloadTreeUriProvider: () -> String? = {
        CorsacPreferences(appContext).customDownloadFolderUri
    }
    internal var customTreePublisher: ((
        treeUri: Uri,
        staging: File,
        filename: String,
        mimeType: String?,
    ) -> Pair<String, String>?)? = null
    internal var availableStorageBytesProvider: () -> Long = ::queryAvailableStorageBytes
    internal var geckoWebFetcher: ((request: WebRequest, flags: Int) -> WebResponse?)? = null
    internal var httpStreamOpener: ((
        url: String,
        rangeStart: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
    ) -> HttpStreamResponse)? = null

    fun getTransferSpeedBps(rowId: Long): Long = activeDownloads[rowId]?.bytesPerSecond ?: 0L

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

        data class Paused(
            val rowId: Long,
            val filename: String,
        ) : DownloadOutcome()

        data class Cancelled(
            val rowId: Long,
            val filename: String,
        ) : DownloadOutcome()

        data class Failed(
            val filename: String,
        ) : DownloadOutcome()

        data class InsufficientStorage(
            val filename: String,
            val requiredBytes: Long,
            val availableBytes: Long,
        ) : DownloadOutcome()
    }

    suspend fun handleExternalResponse(
        response: WebResponse,
        referer: String? = null,
        userAgent: String? = null,
        isPrivate: Boolean = false,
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
                streamNewHttpDownload(
                    url = response.uri,
                    filename = filename,
                    mimeType = contentType,
                    totalBytes = contentLength,
                    userAgent = effectiveUserAgent,
                    referer = effectiveReferer,
                    cookie = cookieHeader,
                    isPrivate = isPrivate,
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
        isPrivate: Boolean = false,
    ): DownloadOutcome = enqueueUrlDownload(
        url = url,
        referer = referer,
        userAgent = userAgent,
        isPrivate = isPrivate,
    )

    suspend fun enqueueUrlDownload(
        url: String,
        referer: String? = null,
        userAgent: String? = null,
        isPrivate: Boolean = false,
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
        return streamNewHttpDownload(
            url = url,
            filename = filename,
            mimeType = null,
            totalBytes = -1L,
            userAgent = userAgent,
            referer = referer,
            cookie = null,
            isPrivate = isPrivate,
        )
    }

    suspend fun pauseDownload(rowId: Long): Boolean {
        val active = activeDownloads[rowId] ?: return false
        active.pauseRequested.set(true)
        return true
    }

    fun launchResumeDownload(rowId: Long) {
        managerScope.launch {
            resumeDownload(rowId)
        }
    }

    fun launchRetryDownload(rowId: Long) {
        managerScope.launch {
            retryDownload(rowId)
        }
    }

    suspend fun retryDownload(rowId: Long): DownloadOutcome = withContext(ioDispatcher) {
        val dao = database.downloadDao()
        val entity = dao.getById(rowId) ?: return@withContext DownloadOutcome.Failed("")
        if (entity.status != DownloadEntity.STATUS_FAILED &&
            entity.status != DownloadEntity.STATUS_CANCELLED
        ) {
            return@withContext DownloadOutcome.Failed(entity.filename)
        }
        val lower = entity.url.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
            DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
            return@withContext DownloadOutcome.Failed(entity.filename)
        }
        if (activeDownloads.containsKey(rowId)) {
            return@withContext DownloadOutcome.Enqueued(rowId, entity.systemDownloadId, entity.filename)
        }

        val staging = stagingFileFor(rowId)
        staging.delete()
        pausedDownloads.remove(rowId)
        val control = ActiveDownloadControl()
        activeDownloads[rowId] = control

        dao.update(
            entity.copy(
                systemDownloadId = -1L,
                contentUri = null,
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_RUNNING,
            ),
        )
        DownloadNotificationController.showProgress(
            context = appContext,
            rowId = rowId,
            filename = entity.filename,
            downloadedBytes = 0L,
            totalBytes = entity.totalBytes,
            bytesPerSecond = 0L,
            isPaused = false,
            allowPauseResume = true,
        )

        var httpResponse: HttpStreamResponse? = null
        try {
            val response = openHttpStream(
                url = entity.url,
                rangeStart = 0L,
                userAgent = null,
                referer = null,
                cookie = null,
                isPrivate = false,
            )
            httpResponse = response
            if (response.responseCode != HttpURLConnection.HTTP_OK &&
                response.responseCode != HttpURLConnection.HTTP_PARTIAL
            ) {
                staging.delete()
                dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
                return@withContext DownloadOutcome.Failed(entity.filename)
            }
            val resolvedTotal = if (response.contentLength > 0L) response.contentLength else entity.totalBytes
            val storageCheck = evaluateAvailableStorage(resolvedTotal, availableStorageBytesProvider())
            if (!storageCheck.hasEnoughSpace) {
                dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
                return@withContext DownloadOutcome.InsufficientStorage(
                    filename = entity.filename,
                    requiredBytes = storageCheck.requiredBytes,
                    availableBytes = storageCheck.availableBytes,
                )
            }
            streamAndFinalize(
                rowId = rowId,
                input = response.inputStream,
                staging = staging,
                append = false,
                initialBytes = 0L,
                totalBytes = resolvedTotal,
                filename = entity.filename,
                mimeType = entity.mimeType,
                control = control,
            )
        } catch (_: Exception) {
            staging.delete()
            dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
            DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
            DownloadOutcome.Failed(entity.filename)
        } finally {
            runCatching { httpResponse?.inputStream?.close() }
            runCatching { httpResponse?.closeable?.invoke() }
            activeDownloads.remove(rowId, control)
        }
    }

    suspend fun resumeDownload(rowId: Long): DownloadOutcome = withContext(ioDispatcher) {
        val dao = database.downloadDao()
        val entity = dao.getById(rowId) ?: return@withContext DownloadOutcome.Failed("")
        val lower = entity.url.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
            DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
            return@withContext DownloadOutcome.Failed(entity.filename)
        }
        if (activeDownloads.containsKey(rowId)) {
            return@withContext DownloadOutcome.Enqueued(rowId, entity.systemDownloadId, entity.filename)
        }

        val staging = stagingFileFor(rowId)
        val existingBytes = if (staging.exists()) staging.length() else 0L
        val control = ActiveDownloadControl()
        pausedDownloads.remove(rowId)
        activeDownloads[rowId] = control

        dao.updateProgress(rowId, existingBytes, entity.totalBytes, DownloadEntity.STATUS_RUNNING)
        DownloadNotificationController.showProgress(
            context = appContext,
            rowId = rowId,
            filename = entity.filename,
            downloadedBytes = existingBytes,
            totalBytes = entity.totalBytes,
            bytesPerSecond = 0L,
            isPaused = false,
            allowPauseResume = true,
        )

        var httpResponse: HttpStreamResponse? = null
        try {
            val response = openHttpStream(
                url = entity.url,
                rangeStart = existingBytes,
                userAgent = null,
                referer = null,
                cookie = null,
                isPrivate = false,
            )
            httpResponse = response

            val append: Boolean
            val startBytes: Long
            val resolvedTotal: Long
            when (response.responseCode) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    append = existingBytes > 0L
                    startBytes = if (append) existingBytes else 0L
                    resolvedTotal = if (response.contentLength > 0L) {
                        startBytes + response.contentLength
                    } else {
                        entity.totalBytes
                    }
                }
                HttpURLConnection.HTTP_OK -> {
                    append = false
                    startBytes = 0L
                    resolvedTotal = if (response.contentLength > 0L) response.contentLength else entity.totalBytes
                }
                else -> {
                    staging.delete()
                    dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                    DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
                    return@withContext DownloadOutcome.Failed(entity.filename)
                }
            }

            val remainingBytes = if (resolvedTotal > startBytes) resolvedTotal - startBytes else -1L
            val storageCheck = evaluateAvailableStorage(remainingBytes, availableStorageBytesProvider())
            if (!storageCheck.hasEnoughSpace) {
                dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
                return@withContext DownloadOutcome.InsufficientStorage(
                    filename = entity.filename,
                    requiredBytes = storageCheck.requiredBytes,
                    availableBytes = storageCheck.availableBytes,
                )
            }

            streamAndFinalize(
                rowId = rowId,
                input = response.inputStream,
                staging = staging,
                append = append,
                initialBytes = startBytes,
                totalBytes = resolvedTotal,
                filename = entity.filename,
                mimeType = entity.mimeType,
                control = control,
            )
        } catch (_: Exception) {
            staging.delete()
            dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
            DownloadNotificationController.showFailed(appContext, rowId, entity.filename)
            DownloadOutcome.Failed(entity.filename)
        } finally {
            runCatching { httpResponse?.inputStream?.close() }
            runCatching { httpResponse?.closeable?.invoke() }
            activeDownloads.remove(rowId, control)
        }
    }

    suspend fun cancelDownload(rowId: Long): Boolean = withContext(ioDispatcher) {
        activeDownloads[rowId]?.let { active ->
            active.cancelRequested.set(true)
            return@withContext true
        }
        val dao = database.downloadDao()
        val removedPaused = pausedDownloads.remove(rowId)
        val entry = dao.getById(rowId)
        if (entry == null && removedPaused == null) return@withContext false

        if (entry != null && entry.systemDownloadId > 0L) {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            runCatching { dm?.remove(entry.systemDownloadId) }
        }
        stagingFileFor(rowId).delete()
        dao.updateStatus(rowId, DownloadEntity.STATUS_CANCELLED)
        DownloadNotificationController.cancel(appContext, rowId)
        true
    }

    fun createOpenIntent(contentUri: String, mimeType: String?): Intent {
        val uri = Uri.parse(contentUri)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun stagingFileFor(rowId: Long): File {
        val dir = File(appContext.cacheDir, STAGING_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, "part_$rowId.tmp")
    }

    private suspend fun streamNewHttpDownload(
        url: String,
        filename: String,
        mimeType: String?,
        totalBytes: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
        isPrivate: Boolean,
    ): DownloadOutcome = withContext(ioDispatcher) {
        val preflight = evaluateAvailableStorage(totalBytes, availableStorageBytesProvider())
        if (!preflight.hasEnoughSpace) {
            return@withContext DownloadOutcome.InsufficientStorage(
                filename = filename,
                requiredBytes = preflight.requiredBytes,
                availableBytes = preflight.availableBytes,
            )
        }
        val dao = database.downloadDao()
        val rowId = insertDownloadRow(
            systemDownloadId = -1L,
            url = url,
            filename = filename,
            mimeType = mimeType,
            contentUri = null,
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = DownloadEntity.STATUS_RUNNING,
        )
        val staging = stagingFileFor(rowId)
        val control = ActiveDownloadControl()
        activeDownloads[rowId] = control
        DownloadNotificationController.showProgress(
            context = appContext,
            rowId = rowId,
            filename = filename,
            downloadedBytes = 0L,
            totalBytes = totalBytes,
            bytesPerSecond = 0L,
            isPaused = false,
            allowPauseResume = true,
        )
        var httpResponse: HttpStreamResponse? = null
        try {
            val response = openHttpStream(
                url = url,
                rangeStart = 0L,
                userAgent = userAgent,
                referer = referer,
                cookie = cookie,
                isPrivate = isPrivate,
            )
            httpResponse = response
            if (response.responseCode != HttpURLConnection.HTTP_OK &&
                response.responseCode != HttpURLConnection.HTTP_PARTIAL
            ) {
                staging.delete()
                dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                DownloadNotificationController.showFailed(appContext, rowId, filename)
                return@withContext DownloadOutcome.Failed(filename)
            }
            val resolvedMime = mimeType ?: response.mimeType
            val resolvedFilename = if (response.contentDisposition != null || (mimeType == null && resolvedMime != null)) {
                FilenameSanitizer.resolveFilename(url, response.contentDisposition, resolvedMime)
            } else {
                filename
            }
            val resolvedTotal = if (response.contentLength > 0L) response.contentLength else totalBytes
            val storageCheck = evaluateAvailableStorage(resolvedTotal, availableStorageBytesProvider())
            if (!storageCheck.hasEnoughSpace) {
                dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
                DownloadNotificationController.showFailed(appContext, rowId, resolvedFilename)
                return@withContext DownloadOutcome.InsufficientStorage(
                    filename = resolvedFilename,
                    requiredBytes = storageCheck.requiredBytes,
                    availableBytes = storageCheck.availableBytes,
                )
            }
            streamAndFinalize(
                rowId = rowId,
                input = response.inputStream,
                staging = staging,
                append = false,
                initialBytes = 0L,
                totalBytes = resolvedTotal,
                filename = resolvedFilename,
                mimeType = resolvedMime,
                control = control,
            )
        } catch (_: Exception) {
            staging.delete()
            dao.updateStatus(rowId, DownloadEntity.STATUS_FAILED)
            DownloadNotificationController.showFailed(appContext, rowId, filename)
            DownloadOutcome.Failed(filename)
        } finally {
            runCatching { httpResponse?.inputStream?.close() }
            runCatching { httpResponse?.closeable?.invoke() }
            activeDownloads.remove(rowId, control)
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

    internal suspend fun saveInputStream(
        input: InputStream,
        url: String,
        filename: String,
        mimeType: String?,
        totalBytes: Long,
    ): DownloadOutcome = withContext(ioDispatcher) {
        val storageCheck = evaluateAvailableStorage(totalBytes, availableStorageBytesProvider())
        if (!storageCheck.hasEnoughSpace) {
            runCatching { input.close() }
            return@withContext DownloadOutcome.InsufficientStorage(
                filename = filename,
                requiredBytes = storageCheck.requiredBytes,
                availableBytes = storageCheck.availableBytes,
            )
        }
        val rowId = insertDownloadRow(
            systemDownloadId = -1L,
            url = url,
            filename = filename,
            mimeType = mimeType,
            contentUri = null,
            totalBytes = totalBytes,
            downloadedBytes = 0L,
            status = DownloadEntity.STATUS_RUNNING,
        )
        val staging = stagingFileFor(rowId)
        val control = ActiveDownloadControl()
        activeDownloads[rowId] = control
        val allowPause = url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)

        DownloadNotificationController.showProgress(
            context = appContext,
            rowId = rowId,
            filename = filename,
            downloadedBytes = 0L,
            totalBytes = totalBytes,
            bytesPerSecond = 0L,
            isPaused = false,
            allowPauseResume = allowPause,
        )

        try {
            input.use { stream ->
                streamAndFinalize(
                    rowId = rowId,
                    input = stream,
                    staging = staging,
                    append = false,
                    initialBytes = 0L,
                    totalBytes = totalBytes,
                    filename = filename,
                    mimeType = mimeType,
                    control = control,
                    allowPauseResume = allowPause,
                )
            }
        } catch (_: Exception) {
            staging.delete()
            database.downloadDao().updateFinalState(
                id = rowId,
                status = DownloadEntity.STATUS_FAILED,
                contentUri = null,
                downloadedBytes = 0L,
                totalBytes = totalBytes,
                filename = filename,
            )
            DownloadNotificationController.showFailed(appContext, rowId, filename)
            DownloadOutcome.Failed(filename)
        } finally {
            activeDownloads.remove(rowId, control)
        }
    }

    private suspend fun streamAndFinalize(
        rowId: Long,
        input: InputStream,
        staging: File,
        append: Boolean,
        initialBytes: Long,
        totalBytes: Long,
        filename: String,
        mimeType: String?,
        control: ActiveDownloadControl,
        allowPauseResume: Boolean = true,
    ): DownloadOutcome {
        val dao = database.downloadDao()
        var bytesWritten = initialBytes
        var lastReportTimeMs = SystemClock.elapsedRealtime()
        var lastReportBytes = initialBytes
        val buffer = ByteArray(STREAM_BUFFER_BYTES)

        FileOutputStream(staging, append).use { out ->
            while (true) {
                if (control.cancelRequested.get()) {
                    out.flush()
                    staging.delete()
                    dao.updateFinalState(
                        id = rowId,
                        status = DownloadEntity.STATUS_CANCELLED,
                        contentUri = null,
                        downloadedBytes = bytesWritten,
                        totalBytes = totalBytes,
                        filename = filename,
                    )
                    DownloadNotificationController.cancel(appContext, rowId)
                    return DownloadOutcome.Cancelled(rowId, filename)
                }
                if (control.pauseRequested.get()) {
                    out.flush()
                    pausedDownloads[rowId] = control
                    dao.updateProgress(rowId, bytesWritten, totalBytes, DownloadEntity.STATUS_PAUSED)
                    DownloadNotificationController.showProgress(
                        context = appContext,
                        rowId = rowId,
                        filename = filename,
                        downloadedBytes = bytesWritten,
                        totalBytes = totalBytes,
                        bytesPerSecond = 0L,
                        isPaused = true,
                        allowPauseResume = allowPauseResume,
                    )
                    return DownloadOutcome.Paused(rowId, filename)
                }

                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                out.write(buffer, 0, read)
                bytesWritten += read

                val now = SystemClock.elapsedRealtime()
                val elapsed = (now - lastReportTimeMs).coerceAtLeast(0L)
                val deltaBytes = bytesWritten - lastReportBytes
                if (elapsed >= progressThrottleMs || deltaBytes >= PROGRESS_BYTE_THRESHOLD) {
                    val speed = if (elapsed > 0L) (deltaBytes * 1000L) / elapsed else control.bytesPerSecond
                    control.bytesPerSecond = speed
                    lastReportTimeMs = now
                    lastReportBytes = bytesWritten
                    dao.updateProgress(rowId, bytesWritten, totalBytes, DownloadEntity.STATUS_RUNNING)
                    DownloadNotificationController.showProgress(
                        context = appContext,
                        rowId = rowId,
                        filename = filename,
                        downloadedBytes = bytesWritten,
                        totalBytes = totalBytes,
                        bytesPerSecond = speed,
                        isPaused = false,
                        allowPauseResume = allowPauseResume,
                    )
                }
            }
            out.flush()
        }

        if (control.cancelRequested.get()) {
            staging.delete()
            dao.updateFinalState(
                id = rowId,
                status = DownloadEntity.STATUS_CANCELLED,
                contentUri = null,
                downloadedBytes = bytesWritten,
                totalBytes = totalBytes,
                filename = filename,
            )
            DownloadNotificationController.cancel(appContext, rowId)
            return DownloadOutcome.Cancelled(rowId, filename)
        }
        if (control.pauseRequested.get()) {
            pausedDownloads[rowId] = control
            dao.updateProgress(rowId, bytesWritten, totalBytes, DownloadEntity.STATUS_PAUSED)
            DownloadNotificationController.showProgress(
                context = appContext,
                rowId = rowId,
                filename = filename,
                downloadedBytes = bytesWritten,
                totalBytes = totalBytes,
                bytesPerSecond = 0L,
                isPaused = true,
                allowPauseResume = allowPauseResume,
            )
            return DownloadOutcome.Paused(rowId, filename)
        }

        val (finalName, resultUri) = publishStagingFile(staging, filename, mimeType)
            ?: run {
                staging.delete()
                dao.updateFinalState(
                    id = rowId,
                    status = DownloadEntity.STATUS_FAILED,
                    contentUri = null,
                    downloadedBytes = bytesWritten,
                    totalBytes = totalBytes,
                    filename = filename,
                )
                DownloadNotificationController.showFailed(appContext, rowId, filename)
                return DownloadOutcome.Failed(filename)
            }
        staging.delete()
        val finalTotal = if (totalBytes > 0L) totalBytes else bytesWritten
        dao.updateFinalState(
            id = rowId,
            status = DownloadEntity.STATUS_COMPLETED,
            contentUri = resultUri,
            downloadedBytes = bytesWritten,
            totalBytes = finalTotal,
            filename = finalName,
        )
        DownloadNotificationController.showCompleted(
            context = appContext,
            rowId = rowId,
            filename = finalName,
            contentUri = resultUri,
            mimeType = mimeType,
        )
        return DownloadOutcome.Completed(
            rowId = rowId,
            filename = finalName,
            contentUri = resultUri,
            mimeType = mimeType,
        )
    }

    private fun publishStagingFile(
        staging: File,
        filename: String,
        mimeType: String?,
    ): Pair<String, String>? {
        val dirOverride = legacyOutputDirOverride
        if (dirOverride == null) {
            val rawTree = customDownloadTreeUriProvider()?.trim()?.takeIf { it.isNotEmpty() }
            if (rawTree != null) {
                val treeUri = runCatching { Uri.parse(rawTree) }.getOrNull()
                if (treeUri != null) {
                    val customResult = customTreePublisher?.invoke(treeUri, staging, filename, mimeType)
                        ?: runCatching { publishToSafTree(treeUri, staging, filename, mimeType) }.getOrNull()
                    if (customResult != null) {
                        return customResult
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && dirOverride == null) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mimeType ?: "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            return try {
                resolver.openOutputStream(inserted)?.use { out ->
                    staging.inputStream().use { src -> src.copyTo(out) }
                } ?: error("Output stream unavailable")
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(inserted, doneValues, null, null)
                filename to inserted.toString()
            } catch (e: Exception) {
                resolver.delete(inserted, null, null)
                throw e
            }
        }

        @Suppress("DEPRECATION")
        val downloadsDir = dirOverride
            ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsDir.exists()) {
            downloadsDir.mkdirs()
        }
        val target = FilenameSanitizer.uniqueFile(downloadsDir, filename)
        staging.inputStream().use { src ->
            target.outputStream().use { out ->
                src.copyTo(out)
            }
        }
        val uriString = runCatching {
            FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                target,
            ).toString()
        }.getOrElse { err ->
            if (dirOverride != null) {
                Uri.fromFile(target).toString()
            } else {
                throw err
            }
        }
        return target.name to uriString
    }

    private fun publishToSafTree(
        treeUri: Uri,
        staging: File,
        filename: String,
        mimeType: String?,
    ): Pair<String, String>? {
        val resolver = appContext.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val createdUri = DocumentsContract.createDocument(resolver, parentDocUri, resolvedMime, filename)
            ?: return null
        return try {
            resolver.openOutputStream(createdUri)?.use { out ->
                staging.inputStream().use { src -> src.copyTo(out) }
            } ?: error("Output stream unavailable")
            val finalName = runCatching {
                resolver.query(createdUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: filename
            finalName to createdUri.toString()
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            throw e
        }
    }

    private fun openHttpStream(
        url: String,
        rangeStart: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
        isPrivate: Boolean,
    ): HttpStreamResponse {
        val override = httpStreamOpener
        if (override != null) {
            return override(url, rangeStart, userAgent, referer, cookie)
        }
        return openGeckoWebStream(
            url = url,
            rangeStart = rangeStart,
            userAgent = userAgent,
            referer = referer,
            cookie = cookie,
            isPrivate = isPrivate,
        )
    }

    internal fun buildGeckoWebRequest(
        url: String,
        rangeStart: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
    ): WebRequest {
        val builder = WebRequest.Builder(url)
            .method("GET")
            .cacheMode(WebRequest.CACHE_MODE_NO_STORE)
        if (rangeStart > 0L) {
            builder.header("Range", "bytes=$rangeStart-")
        }
        if (!userAgent.isNullOrBlank()) {
            builder.header("User-Agent", userAgent)
        }
        if (!referer.isNullOrBlank()) {
            builder.referrer(referer)
        }
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
        }
        return builder.build()
    }

    private fun getOrCreateWebExecutor(runtime: GeckoRuntime): GeckoWebExecutor =
        synchronized(webExecutorLock) {
            val current = cachedExecutor
            if (current != null && cachedRuntime === runtime) {
                current
            } else {
                GeckoWebExecutor(runtime).also { created ->
                    cachedRuntime = runtime
                    cachedExecutor = created
                }
            }
        }

    private fun openGeckoWebStream(
        url: String,
        rangeStart: Long,
        userAgent: String?,
        referer: String?,
        cookie: String?,
        isPrivate: Boolean,
    ): HttpStreamResponse {
        val request = buildGeckoWebRequest(
            url = url,
            rangeStart = rangeStart,
            userAgent = userAgent,
            referer = referer,
            cookie = cookie,
        )
        val flags = if (isPrivate) {
            GeckoWebExecutor.FETCH_FLAGS_PRIVATE
        } else {
            GeckoWebExecutor.FETCH_FLAGS_NONE
        }
        val webResponse = geckoWebFetcher?.invoke(request, flags)
            ?: runtimeProvider()?.let { runtime ->
                getOrCreateWebExecutor(runtime)
                    .fetch(request, flags)
                    .poll(CONNECT_TIMEOUT_MS.toLong())
            }
            ?: throw IOException("GeckoWebExecutor unavailable")
        webResponse.setReadTimeoutMillis(READ_TIMEOUT_MS.toLong())
        val headers = webResponse.headers
        val contentLength = findHeader(headers, "content-length")?.trim()?.toLongOrNull() ?: -1L
        val mimeType = findHeader(headers, "content-type")
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val contentDisposition = findHeader(headers, "content-disposition")
        val bodyStream = webResponse.body ?: ByteArrayInputStream(ByteArray(0))
        return HttpStreamResponse(
            responseCode = webResponse.statusCode,
            contentLength = contentLength,
            inputStream = bodyStream,
            closeable = { runCatching { webResponse.body?.close() } },
            mimeType = mimeType,
            contentDisposition = contentDisposition,
        )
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

    private fun queryAvailableStorageBytes(): Long = runCatching {
        val targetDir = sequenceOf(
            legacyOutputDirOverride,
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            appContext.cacheDir,
            Environment.getDataDirectory(),
        ).firstOrNull { it != null && it.exists() } ?: return -1L
        val stat = StatFs(targetDir.path)
        if (stat.blockCountLong <= 0L) -1L else stat.availableBytes
    }.getOrDefault(-1L)

    companion object {
        const val MIN_STORAGE_MARGIN_BYTES = 16L * 1024L * 1024L

        data class StorageCheckResult(
            val hasEnoughSpace: Boolean,
            val requiredBytes: Long,
            val availableBytes: Long,
        )

        fun evaluateAvailableStorage(
            contentLengthBytes: Long,
            availableBytes: Long,
            marginBytes: Long = MIN_STORAGE_MARGIN_BYTES,
        ): StorageCheckResult {
            val safeMargin = marginBytes.coerceAtLeast(0L)
            val requiredBytes = if (contentLengthBytes > 0L) {
                if (contentLengthBytes > Long.MAX_VALUE - safeMargin) {
                    Long.MAX_VALUE
                } else {
                    contentLengthBytes + safeMargin
                }
            } else {
                safeMargin
            }
            if (availableBytes < 0L) {
                return StorageCheckResult(
                    hasEnoughSpace = true,
                    requiredBytes = requiredBytes,
                    availableBytes = availableBytes,
                )
            }
            return StorageCheckResult(
                hasEnoughSpace = availableBytes >= requiredBytes,
                requiredBytes = requiredBytes,
                availableBytes = availableBytes,
            )
        }

        private const val STAGING_DIR_NAME = "downloads_part"
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val DEFAULT_PROGRESS_THROTTLE_MS = 400L
        private const val PROGRESS_BYTE_THRESHOLD = 256L * 1024L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000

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

        fun formatTreeFolderLabel(context: Context, treeUri: Uri): String {
            val queried = runCatching {
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
                }
            }.getOrNull()?.trim()
            if (!queried.isNullOrEmpty()) return queried
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
            val afterColon = docId.substringAfter(':', docId).trim()
            return afterColon.ifEmpty { treeUri.lastPathSegment.orEmpty().ifEmpty { treeUri.toString() } }
        }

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
