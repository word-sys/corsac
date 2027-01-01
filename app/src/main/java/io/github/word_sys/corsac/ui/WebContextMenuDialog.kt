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
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.util.UrlTrackingSanitizer
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement

object WebContextMenuDialog {
    interface Callbacks {
        fun onOpenInNewTab(url: String, isPrivate: Boolean)
        fun onOpenInBackgroundTab(url: String) {}
        fun onOpenInContainer(url: String, containerId: String) {}
        fun onViewImage(url: String)
        fun onDownloadImage(url: String)
    }

    fun show(
        activity: Activity,
        element: ContextElement,
        callbacks: Callbacks,
        isPrivateTab: Boolean = false,
        containers: List<TabContainer> = emptyList(),
        allowBackgroundTab: Boolean = false,
    ): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null

        val linkUri = element.linkUri?.takeIf { it.isNotBlank() }
        val imageUri = if (element.type == ContextElement.TYPE_IMAGE) {
            element.srcUri?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        val autoClean = CorsacPreferences(activity).stripTrackingOnShareEnabled

        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (linkUri != null) {
            actions.add(activity.getString(R.string.context_open_new_tab) to {
                callbacks.onOpenInNewTab(linkUri, false)
            })
            if (allowBackgroundTab) {
                actions.add(activity.getString(R.string.context_open_background_tab) to {
                    callbacks.onOpenInBackgroundTab(linkUri)
                })
            }
            actions.add(activity.getString(R.string.context_open_private_tab) to {
                callbacks.onOpenInNewTab(linkUri, true)
            })
            if (!isPrivateTab && containers.isNotEmpty()) {
                actions.add(activity.getString(R.string.context_open_in_container) to {
                    showContainerPickerDialog(activity, linkUri, containers, callbacks)
                })
            }
            actions.add(activity.getString(R.string.context_copy_link) to {
                copyToClipboard(activity, linkUri, stripTracking = autoClean)
            })
            if (!autoClean && UrlTrackingSanitizer.hasTrackingParams(linkUri)) {
                actions.add(activity.getString(R.string.context_copy_clean_link) to {
                    copyToClipboard(activity, linkUri, stripTracking = true)
                })
            }
            actions.add(activity.getString(R.string.context_share_link) to {
                val target = if (autoClean) UrlTrackingSanitizer.sanitize(linkUri) else linkUri
                shareLink(activity, target)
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
                copyToClipboard(activity, imageUri, stripTracking = false)
            })
        }
        if (actions.isEmpty()) return null

        val title = element.title?.takeIf { it.isNotBlank() } ?: linkUri ?: imageUri
        val labels = actions.map { it.first }.toTypedArray()

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(title)
            .setItems(labels) { _, index -> actions[index].second() }
            .create()
        ThemeApplier.applyDialogChrome(dialog, activity, ThemeController.activeTokens(activity))
        dialog.show()
        return dialog
    }

    internal fun showContainerPickerDialog(
        activity: Activity,
        url: String,
        containers: List<TabContainer>,
        callbacks: Callbacks,
    ): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed || containers.isEmpty()) return null
        val labels = containers.map { container ->
            if (container.isDisposable) {
                "${container.name} [${activity.getString(R.string.container_disposable_suffix)}]"
            } else {
                container.name
            }
        }.toTypedArray()

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.context_open_in_container_title)
            .setItems(labels) { _, which ->
                val chosen = containers.getOrNull(which) ?: return@setItems
                callbacks.onOpenInContainer(url, chosen.id)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, activity, ThemeController.activeTokens(activity))
        dialog.show()
        return dialog
    }

    private fun copyToClipboard(context: Context, text: String, stripTracking: Boolean) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return
        val result = if (stripTracking) {
            UrlTrackingSanitizer.sanitizeWithResult(text)
        } else {
            UrlTrackingSanitizer.SanitizeResult(text, 0)
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("url", result.url))
        val toastRes = if (result.removedCount > 0) R.string.toast_copied_clean else R.string.toast_copied
        Toast.makeText(context, toastRes, Toast.LENGTH_SHORT).show()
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
