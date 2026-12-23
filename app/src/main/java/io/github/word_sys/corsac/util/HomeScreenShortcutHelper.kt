// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogAddShortcutBinding
import io.github.word_sys.corsac.storage.FaviconCache
import io.github.word_sys.corsac.ui.BrowserActivity
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object HomeScreenShortcutHelper {
    private const val MAX_LABEL_LENGTH = 64
    private const val SHORTCUT_ID_PREFIX = "corsac-shortcut-"
    private val PINABLE_SCHEMES = setOf("http", "https")

    fun isPinableUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = parsed.host?.trim().orEmpty()
        return scheme in PINABLE_SCHEMES && host.isNotEmpty()
    }

    fun defaultLabel(title: String?, url: String): String {
        val cleanedTitle = title?.trim().orEmpty()
        val raw = if (cleanedTitle.isNotEmpty()) {
            cleanedTitle
        } else {
            UrlClassifier.formatDisplayUrl(url).ifBlank { url.trim() }
        }
        return raw.take(MAX_LABEL_LENGTH)
    }

    fun buildShortcutId(url: String): String =
        "$SHORTCUT_ID_PREFIX${FaviconCache.sha256Hex(url.trim()).take(16)}"

    fun buildLaunchIntent(context: Context, url: String): Intent =
        Intent(context.applicationContext, BrowserActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url.trim())
        }

    fun buildShortcutInfo(
        context: Context,
        label: String,
        url: String,
        iconBitmap: Bitmap,
    ): ShortcutInfoCompat {
        val safeLabel = defaultLabel(label, url)
        return ShortcutInfoCompat.Builder(context, buildShortcutId(url))
            .setShortLabel(safeLabel)
            .setLongLabel(safeLabel)
            .setIcon(IconCompat.createWithBitmap(iconBitmap))
            .setIntent(buildLaunchIntent(context, url))
            .build()
    }

    fun pinShortcut(
        context: Context,
        label: String,
        url: String,
        iconBitmap: Bitmap,
    ): Boolean {
        val trimmedUrl = url.trim()
        if (!isPinableUrl(trimmedUrl)) return false
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val info = buildShortcutInfo(context, label, trimmedUrl, iconBitmap)
        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    fun showAddDialog(
        activity: Activity,
        title: String?,
        url: String?,
        isPrivate: Boolean,
        faviconCache: FaviconCache,
        scope: CoroutineScope,
        onFeedback: (String) -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val trimmedUrl = url?.trim().orEmpty()
        if (!isPinableUrl(trimmedUrl)) {
            onFeedback(activity.getString(R.string.shortcut_internal_url_blocked))
            return
        }
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(activity)) {
            onFeedback(activity.getString(R.string.shortcut_unsupported))
            return
        }

        val binding = DialogAddShortcutBinding.inflate(LayoutInflater.from(activity))
        val initialLabel = defaultLabel(title, trimmedUrl)
        var iconBitmap: Bitmap = faviconCache.getCached(trimmedUrl)
            ?: faviconCache.createMonogram(trimmedUrl)

        binding.shortcutIconPreview.setImageBitmap(iconBitmap)
        binding.shortcutTitleInput.setText(initialLabel)
        binding.shortcutTitleInput.setSelection(0, initialLabel.length)
        binding.shortcutUrlPreview.text = trimmedUrl

        var faviconJob = scope.launch {
            val loaded = runCatching {
                faviconCache.getFavicon(trimmedUrl, isPrivate = isPrivate)
            }.getOrNull() ?: return@launch
            if (!activity.isFinishing && !activity.isDestroyed) {
                iconBitmap = loaded
                binding.shortcutIconPreview.setImageBitmap(loaded)
            }
        }

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.shortcut_dialog_title)
            .setView(binding.root)
            .setPositiveButton(R.string.shortcut_action_add) { _, _ ->
                val entered = binding.shortcutTitleInput.text?.toString().orEmpty().trim()
                val finalLabel = if (entered.isNotEmpty()) entered else initialLabel
                val pinned = pinShortcut(activity, finalLabel, trimmedUrl, iconBitmap)
                val msgRes = if (pinned) R.string.shortcut_added else R.string.shortcut_unsupported
                onFeedback(activity.getString(msgRes))
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        dialog.setOnDismissListener {
            faviconJob.cancel()
        }
        dialog.show()
    }
}
