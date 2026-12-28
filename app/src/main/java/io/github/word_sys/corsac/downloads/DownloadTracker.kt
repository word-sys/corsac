// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DownloadTracker : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (downloadId <= 0L) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleDownloadComplete(appContext, downloadId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleDownloadComplete(context: Context, systemDownloadId: Long) {
        val dao = CorsacDatabase.getInstance(context).downloadDao()
        val entry = dao.findBySystemDownloadId(systemDownloadId) ?: return

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return
        val query = DownloadManager.Query().setFilterById(systemDownloadId)
        val cursor = dm.query(query) ?: return

        var status = entry.status
        var contentUri = entry.contentUri
        var totalBytes = entry.totalBytes
        var downloadedBytes = entry.downloadedBytes
        var mediaType = entry.mimeType

        cursor.use { c ->
            if (!c.moveToFirst()) return
            val statusIndex = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            if (statusIndex >= 0) {
                status = when (c.getInt(statusIndex)) {
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadEntity.STATUS_COMPLETED
                    DownloadManager.STATUS_FAILED -> DownloadEntity.STATUS_FAILED
                    DownloadManager.STATUS_PENDING -> DownloadEntity.STATUS_PENDING
                    DownloadManager.STATUS_RUNNING,
                    DownloadManager.STATUS_PAUSED,
                    -> DownloadEntity.STATUS_RUNNING
                    else -> entry.status
                }
            }

            val localUriIndex = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            if (localUriIndex >= 0 && !c.isNull(localUriIndex)) {
                val rawLocalUri = c.getString(localUriIndex)
                contentUri = resolveContentUri(context, rawLocalUri) ?: entry.contentUri
            }

            val totalIndex = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            if (totalIndex >= 0 && !c.isNull(totalIndex)) {
                val queriedTotal = c.getLong(totalIndex)
                if (queriedTotal >= 0L) {
                    totalBytes = queriedTotal
                }
            }

            val bytesIndex = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            if (bytesIndex >= 0 && !c.isNull(bytesIndex)) {
                val queriedBytes = c.getLong(bytesIndex)
                if (queriedBytes >= 0L) {
                    downloadedBytes = queriedBytes
                }
            }

            val mimeIndex = c.getColumnIndex(DownloadManager.COLUMN_MEDIA_TYPE)
            if (mimeIndex >= 0 && !c.isNull(mimeIndex)) {
                mediaType = c.getString(mimeIndex)?.takeIf { it.isNotBlank() } ?: mediaType
            }
        }

        dao.updateBySystemDownloadId(
            systemDownloadId = systemDownloadId,
            status = status,
            contentUri = contentUri,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
        )

        if (status == DownloadEntity.STATUS_COMPLETED) {
            DownloadNotificationController.showCompleted(
                context = context,
                rowId = entry.id,
                filename = entry.filename,
                contentUri = contentUri,
                mimeType = mediaType,
            )
        } else if (status == DownloadEntity.STATUS_FAILED) {
            DownloadNotificationController.showFailed(
                context = context,
                rowId = entry.id,
                filename = entry.filename,
            )
        }
    }

    private fun resolveContentUri(context: Context, rawUri: String?): String? {
        if (rawUri.isNullOrBlank()) return null
        val parsed = Uri.parse(rawUri)
        return when (parsed.scheme?.lowercase()) {
            "file" -> {
                val path = parsed.path ?: return null
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        File(path),
                    ).toString()
                }.getOrNull()
            }
            "content" -> rawUri
            else -> null
        }
    }

    companion object {
        const val CHANNEL_ID = "corsac_downloads"
    }
}
