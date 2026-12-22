// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R

object PrivateBrowsingNotification {
    const val ACTION_CLOSE_PRIVATE_TABS = "io.github.word_sys.corsac.action.CLOSE_PRIVATE_TABS"
    const val CHANNEL_ID = "corsac_private_browsing"
    const val NOTIFICATION_ID = 1001
    private const val REQUEST_CODE_CLOSE_PRIVATE = 1001

    fun update(context: Context, privateTabCount: Int) {
        if (privateTabCount > 0) {
            show(context, privateTabCount)
        } else {
            cancel(context)
        }
    }

    fun show(context: Context, privateTabCount: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val closeIntent = Intent(context, ClosePrivateTabsReceiver::class.java).apply {
            action = ACTION_CLOSE_PRIVATE_TABS
        }
        val closePendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CLOSE_PRIVATE,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_private_mask)
            .setContentTitle(context.getString(R.string.private_notification_title))
            .setContentText(context.getString(R.string.private_notification_text))
            .setNumber(privateTabCount)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setColor(ContextCompat.getColor(context, R.color.private_chrome_bg))
            .setContentIntent(closePendingIntent)
            .addAction(
                0,
                context.getString(R.string.private_notification_action_close),
                closePendingIntent,
            )
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.private_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    class ClosePrivateTabsReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action != ACTION_CLOSE_PRIVATE_TABS) return
            CorsacApplication.from(context).tabManager.closePrivateTabsImmediately()
        }
    }
}
