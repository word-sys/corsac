// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TabExportHelper {

    enum class Format(val mimeType: String, val extension: String) {
        MARKDOWN("text/markdown", "md"),
        PLAIN_URLS("text/plain", "txt"),
    }

    data class ExportableTab(
        val title: String,
        val url: String,
    )

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun filterExportableTabs(
        tabs: List<TabModel>,
        containerId: String? = null,
    ): List<ExportableTab> {
        val result = ArrayList<ExportableTab>()
        for (tab in tabs) {
            if (tab.isPrivate) continue
            if (containerId != null && tab.containerId != containerId) continue
            val trimmedUrl = tab.url.trim()
            if (!isExportableUrl(trimmedUrl)) continue
            val resolvedTitle = tab.title.trim().ifEmpty { trimmedUrl }
            result.add(ExportableTab(title = resolvedTitle, url = trimmedUrl))
        }
        return result
    }

    fun formatMarkdown(
        tabs: List<ExportableTab>,
        headerTitle: String? = null,
    ): String {
        if (tabs.isEmpty()) return ""
        val sb = StringBuilder()
        val cleanHeader = headerTitle?.let(::sanitizeSingleLine)
        if (!cleanHeader.isNullOrEmpty()) {
            sb.append("# ").append(cleanHeader).append("\n\n")
        }
        tabs.forEachIndexed { index, tab ->
            if (index > 0) sb.append('\n')
            val escapedTitle = sanitizeSingleLine(tab.title.ifBlank { tab.url })
                .replace("[", "\\[")
                .replace("]", "\\]")
            val safeUrl = tab.url.trim()
                .replace(" ", "%20")
                .replace(")", "%29")
            sb.append("- [").append(escapedTitle).append("](").append(safeUrl).append(')')
        }
        return sb.toString()
    }

    fun formatPlainUrls(tabs: List<ExportableTab>): String =
        tabs.joinToString(separator = "\n") { it.url }

    fun defaultBookmarkFolderTitle(
        nowMs: Long = System.currentTimeMillis(),
        containerName: String? = null,
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val ts = formatter.format(Date(nowMs))
        val cleanContainer = containerName?.trim().orEmpty()
        return if (cleanContainer.isNotEmpty()) {
            "$cleanContainer Tabs ($ts)"
        } else {
            "Open Tabs ($ts)"
        }
    }

    fun defaultExportFileName(
        format: Format,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val formatter = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
        val ts = formatter.format(Date(nowMs))
        return "corsac-tabs-$ts.${format.extension}"
    }

    fun buildShareIntent(title: String, content: String): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, content)
        }

    private fun isExportableUrl(url: String): Boolean {
        if (url.isEmpty() || url.contains('\u0000') || url.contains('\r') || url.contains('\n')) {
            return false
        }
        val lower = url.lowercase(Locale.ROOT)
        val rest = when {
            lower.startsWith("https://") -> url.substring(8)
            lower.startsWith("http://") -> url.substring(7)
            lower.startsWith("ftp://") -> url.substring(6)
            else -> return false
        }
        val hostPart = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        return hostPart.isNotBlank()
    }

    private fun sanitizeSingleLine(raw: String): String =
        raw.replace('\r', ' ')
            .replace('\n', ' ')
            .replace(WHITESPACE_REGEX, " ")
            .trim()
}
