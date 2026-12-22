// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import io.github.word_sys.corsac.R
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement

object WebContextMenuDialog {
    interface Callbacks {
        fun onOpenInNewTab(url: String, isPrivate: Boolean)
        fun onViewImage(url: String)
        fun onDownloadImage(url: String)
    }

    fun show(
        activity: Activity,
        element: ContextElement,
        callbacks: Callbacks,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val linkUri = element.linkUri?.takeIf { it.isNotBlank() }
        val imageUri = if (element.type == ContextElement.TYPE_IMAGE) {
            element.srcUri?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (linkUri != null) {
            actions.add(activity.getString(R.string.context_open_new_tab) to {
                callbacks.onOpenInNewTab(linkUri, false)
            })
            actions.add(activity.getString(R.string.context_open_private_tab) to {
                callbacks.onOpenInNewTab(linkUri, true)
            })
            actions.add(activity.getString(R.string.context_copy_link) to {
                copyToClipboard(activity, linkUri)
            })
            actions.add(activity.getString(R.string.context_share_link) to {
                shareLink(activity, linkUri)
            })
        }
        if (imageUri != null) {
            actions.add(activity.getString(R.string.context_view_image) to {
                callbacks.onViewImage(imageUri)
            })
            actions.add(activity.getString(R.string.context_download_image) to {
                callbacks.onDownloadImage(imageUri)
            })
            actions.add(activity.getString(R.string.context_copy_image_url) to {
                copyToClipboard(activity, imageUri)
            })
        }
        if (actions.isEmpty()) return

        val title = element.title?.takeIf { it.isNotBlank() } ?: linkUri ?: imageUri
        val labels = actions.map { it.first }.toTypedArray()

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(title)
            .setItems(labels) { _, index -> actions[index].second() }
            .show()
    }

    private fun copyToClipboard(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("url", text))
        Toast.makeText(context, R.string.toast_copied, Toast.LENGTH_SHORT).show()
    }

    private fun shareLink(activity: Activity, url: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        try {
            activity.startActivity(Intent.createChooser(sendIntent, null))
        } catch (_: ActivityNotFoundException) {
        }
    }
}
