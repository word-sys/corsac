// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.util.Locale

object ShareHelper {
    private val SHAREABLE_SCHEMES = setOf("http", "https", "ftp")

    fun isShareableUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val scheme = runCatching { Uri.parse(trimmed).scheme?.lowercase(Locale.ROOT) }.getOrNull()
        return scheme in SHAREABLE_SCHEMES
    }

    fun buildShareIntent(
        title: String?,
        url: String,
        stripTracking: Boolean = false,
    ): Intent {
        val trimmedUrl = url.trim()
        val finalUrl = if (stripTracking) UrlTrackingSanitizer.sanitize(trimmedUrl) else trimmedUrl
        val trimmedTitle = title?.trim()
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, finalUrl)
            if (!trimmedTitle.isNullOrEmpty()) {
                putExtra(Intent.EXTRA_SUBJECT, trimmedTitle)
            }
        }
    }

    fun shareUrl(context: Context, title: String?, url: String?): Boolean {
        val trimmedUrl = url?.trim().orEmpty()
        if (!isShareableUrl(trimmedUrl)) {
            Toast.makeText(
                context,
                R.string.share_internal_url_blocked,
                Toast.LENGTH_SHORT,
            ).show()
            return false
        }
        val stripTracking = CorsacPreferences(context).stripTrackingOnShareEnabled
        val chooser = Intent.createChooser(
            buildShareIntent(title, trimmedUrl, stripTracking = stripTracking),
            context.getString(R.string.share_chooser_title),
        )
        if (context !is Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
