// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.word_sys.corsac.CorsacApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val rowId = intent.getLongExtra(EXTRA_DOWNLOAD_ROW_ID, -1L)
        if (rowId <= 0L) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleAction(CorsacApplication.from(appContext).downloadManager, action, rowId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "io.github.word_sys.corsac.DOWNLOAD_PAUSE"
        const val ACTION_RESUME = "io.github.word_sys.corsac.DOWNLOAD_RESUME"
        const val ACTION_CANCEL = "io.github.word_sys.corsac.DOWNLOAD_CANCEL"
        const val EXTRA_DOWNLOAD_ROW_ID = "extra_download_row_id"

        fun createActionIntent(context: Context, action: String, rowId: Long): Intent =
            Intent(context, DownloadActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_DOWNLOAD_ROW_ID, rowId)
            }

        internal suspend fun handleAction(
            manager: CorsacDownloadManager,
            action: String?,
            rowId: Long,
        ): Boolean {
            if (rowId <= 0L || action.isNullOrBlank()) return false
            return when (action) {
                ACTION_PAUSE -> manager.pauseDownload(rowId)
                ACTION_RESUME -> {
                    manager.resumeDownload(rowId)
                    true
                }
                ACTION_CANCEL -> manager.cancelDownload(rowId)
                else -> false
            }
        }
    }
}
