// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.util.NotificationPermissionHelper

object DownloadNotificationController {
    const val CHANNEL_ID_PROGRESS = "corsac_downloads_progress"
    const val CHANNEL_ID_COMPLETE = DownloadTracker.CHANNEL_ID

    private const val NOTIFICATION_ID_BASE = 2000
    private const val NOTIFICATION_ID_SPAN = 10_000L
    private const val REQUEST_OFFSET_OPEN = 0
    private const val REQUEST_OFFSET_PAUSE = 100_000
    private const val REQUEST_OFFSET_RESUME = 200_000
    private const val REQUEST_OFFSET_CANCEL = 300_000

    fun notificationId(rowId: Long): Int =
        NOTIFICATION_ID_BASE + (rowId.coerceAtLeast(0L) % NOTIFICATION_ID_SPAN).toInt()

    fun showProgress(
        context: Context,
        rowId: Long,
        filename: String,
        downloadedBytes: Long,
        totalBytes: Long,
        bytesPerSecond: Long = 0L,
        isPaused: Boolean = false,
        allowPauseResume: Boolean = true,
    ) {
        if (!NotificationPermissionHelper.isGranted(context)) return
        ensureProgressChannel(context)

        val notifId = notificationId(rowId)
        val openDownloadsIntent = Intent(context, BrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(BrowserActivity.EXTRA_OPEN_DOWNLOADS, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notifId + REQUEST_OFFSET_OPEN,
            openDownloadsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = buildProgressText(context, downloadedBytes, totalBytes, bytesPerSecond, isPaused)
        val title = if (isPaused) {
            context.getString(R.string.download_notification_paused_title)
        } else {
            filename
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID_PROGRESS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(ContextCompat.getColor(context, R.color.chrome_accent))
            .setContentTitle(title)
            .setContentText(if (isPaused) filename else contentText)
            .setContentIntent(contentIntent)
            .setOngoing(!isPaused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)

        if (isPaused) {
            builder.setSubText(contentText)
            if (totalBytes > 0L) {
                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                builder.setProgress(100, pct, false)
            } else {
                builder.setProgress(0, 0, false)
            }
        } else if (totalBytes > 0L) {
            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            builder.setProgress(100, pct, false)
        } else {
            builder.setProgress(0, 0, true)
        }

        if (allowPauseResume) {
            if (isPaused) {
                val resumePi = actionPendingIntent(
                    context,
                    notifId + REQUEST_OFFSET_RESUME,
                    DownloadActionReceiver.ACTION_RESUME,
                    rowId,
                )
                builder.addAction(0, context.getString(R.string.downloads_action_resume), resumePi)
            } else {
                val pausePi = actionPendingIntent(
                    context,
                    notifId + REQUEST_OFFSET_PAUSE,
                    DownloadActionReceiver.ACTION_PAUSE,
                    rowId,
                )
                builder.addAction(0, context.getString(R.string.downloads_action_pause), pausePi)
            }
        }

        val cancelPi = actionPendingIntent(
            context,
            notifId + REQUEST_OFFSET_CANCEL,
            DownloadActionReceiver.ACTION_CANCEL,
            rowId,
        )
        builder.addAction(0, context.getString(R.string.downloads_action_cancel), cancelPi)

        safeNotify(context, notifId, builder)
    }

    fun showCompleted(
        context: Context,
        rowId: Long,
        filename: String,
        contentUri: String?,
        mimeType: String?,
    ) {
        if (!NotificationPermissionHelper.isGranted(context)) return
        ensureCompleteChannel(context)

        val notifId = notificationId(rowId)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_COMPLETE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(ContextCompat.getColor(context, R.color.chrome_accent))
            .setContentTitle(context.getString(R.string.download_notification_completed_title))
            .setContentText(filename)
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)

        if (!contentUri.isNullOrBlank()) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(contentUri), mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(pendingIntent)
        }

        safeNotify(context, notifId, builder)
    }

    fun showFailed(
        context: Context,
        rowId: Long,
        filename: String,
    ) {
        if (!NotificationPermissionHelper.isGranted(context)) return
        ensureCompleteChannel(context)

        val notifId = notificationId(rowId)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID_COMPLETE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(ContextCompat.getColor(context, R.color.chrome_accent))
            .setContentTitle(context.getString(R.string.download_notification_failed_title))
            .setContentText(filename)
            .setOngoing(false)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)

        safeNotify(context, notifId, builder)
    }

    fun cancel(context: Context, rowId: Long) {
        try {
            NotificationManagerCompat.from(context).cancel(notificationId(rowId))
        } catch (_: SecurityException) {
        }
    }

    private fun buildProgressText(
        context: Context,
        downloadedBytes: Long,
        totalBytes: Long,
        bytesPerSecond: Long,
        isPaused: Boolean,
    ): String {
        val dl = Formatter.formatShortFileSize(context, downloadedBytes.coerceAtLeast(0L))
        val parts = mutableListOf<String>()
        if (totalBytes > 0L) {
            val total = Formatter.formatShortFileSize(context, totalBytes)
            val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            parts.add("$pct% · $dl / $total")
        } else {
            parts.add(dl)
        }
        if (!isPaused && bytesPerSecond > 0L) {
            val speed = Formatter.formatShortFileSize(context, bytesPerSecond)
            parts.add(context.getString(R.string.download_notification_speed, speed))
        }
        return parts.joinToString(" · ")
    }

    private fun actionPendingIntent(
        context: Context,
        requestCode: Int,
        action: String,
        rowId: Long,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        DownloadActionReceiver.createActionIntent(context, action, rowId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun safeNotify(
        context: Context,
        notificationId: Int,
        builder: NotificationCompat.Builder,
    ) {
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private fun ensureProgressChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID_PROGRESS,
            context.getString(R.string.download_notification_progress_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun ensureCompleteChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID_COMPLETE,
            context.getString(R.string.download_notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }
}
