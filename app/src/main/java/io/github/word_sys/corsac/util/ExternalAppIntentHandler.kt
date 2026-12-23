// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.net.URISyntaxException
import java.util.Locale

object ExternalAppIntentHandler {
    const val EXTRA_BROWSER_FALLBACK_URL = "browser_fallback_url"

    private val ALLOWED_DIRECT_SCHEMES = setOf("mailto", "tel", "sms", "smsto", "geo", "market")
    private val NON_EXTERNAL_SCHEMES = setOf(
        "file",
        "content",
        "javascript",
        "data",
        "blob",
        "about",
        "resource",
        "view-source",
        "moz-extension",
        "http",
        "https",
        "ftp",
    )
    private val BLOCKED_PAYLOAD_SCHEMES = setOf("file", "content")
    private val FALLBACK_SCHEMES = setOf("http", "https")
    private val CUSTOM_SCHEME_REGEX = Regex("^[a-z][a-z0-9+.-]*$")

    private const val URI_GRANT_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

    data class ParsedExternalIntent(
        val intent: Intent,
        val fallbackUrl: String?,
        val displayUri: String,
    )

    fun parseExternalIntent(url: String): ParsedExternalIntent? {
        if (url.isBlank() || url.indexOf('\u0000') >= 0 || url.indexOf('\r') >= 0 || url.indexOf('\n') >= 0) {
            return null
        }
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme in BLOCKED_PAYLOAD_SCHEMES) {
            return null
        }

        val intent = when {
            scheme == "intent" -> try {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } catch (_: URISyntaxException) {
                return null
            }
            scheme in ALLOWED_DIRECT_SCHEMES -> Intent(Intent.ACTION_VIEW, uri)
            scheme !in NON_EXTERNAL_SCHEMES &&
                CUSTOM_SCHEME_REGEX.matches(scheme) &&
                !uri.schemeSpecificPart.isNullOrBlank() -> Intent(Intent.ACTION_VIEW, uri)
            else -> return null
        }

        val fallbackUrl = sanitizeFallbackUrl(intent.getStringExtra(EXTRA_BROWSER_FALLBACK_URL))
        intent.removeExtra(EXTRA_BROWSER_FALLBACK_URL)

        intent.selector = null
        intent.component = null
        intent.clipData = null
        intent.flags = intent.flags and URI_GRANT_FLAGS.inv()

        intent.categories?.toList()?.forEach { intent.removeCategory(it) }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)

        if (intent.action.isNullOrEmpty()) {
            intent.action = Intent.ACTION_VIEW
        }

        if (intent.data?.scheme?.lowercase(Locale.ROOT) in BLOCKED_PAYLOAD_SCHEMES) {
            return null
        }

        return ParsedExternalIntent(
            intent = intent,
            fallbackUrl = fallbackUrl,
            displayUri = intent.dataString ?: url,
        )
    }

    fun handleUri(
        activity: Activity,
        url: String,
        trustedAutoOpenPackage: String? = null,
        onFallbackUrl: (String) -> Unit,
    ): Boolean {
        val parsed = parseExternalIntent(url) ?: return false
        val pm = activity.packageManager
        val resolved = pm.resolveActivity(parsed.intent, PackageManager.MATCH_DEFAULT_ONLY)
        val targetPackage = resolved?.activityInfo?.packageName
        val canOpenExternally =
            resolved?.activityInfo != null && targetPackage != activity.packageName

        if (canOpenExternally) {
            if (!trustedAutoOpenPackage.isNullOrBlank() && targetPackage == trustedAutoOpenPackage) {
                return try {
                    activity.startActivity(parsed.intent)
                    true
                } catch (_: ActivityNotFoundException) {
                    if (parsed.fallbackUrl != null) {
                        onFallbackUrl(parsed.fallbackUrl)
                        true
                    } else {
                        false
                    }
                }
            }
            if (!CorsacPreferences(activity).allowOpenLinksInApps) {
                if (parsed.fallbackUrl != null) {
                    onFallbackUrl(parsed.fallbackUrl)
                }
                return true
            }
            val appLabel = resolved.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: targetPackage
            AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.external_app_dialog_title)
                .setMessage(activity.getString(R.string.external_app_dialog_message, parsed.displayUri, appLabel))
                .setPositiveButton(R.string.external_app_open) { _, _ ->
                    try {
                        activity.startActivity(parsed.intent)
                    } catch (_: ActivityNotFoundException) {
                        parsed.fallbackUrl?.let(onFallbackUrl)
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
            return true
        }

        if (parsed.fallbackUrl != null) {
            onFallbackUrl(parsed.fallbackUrl)
            return true
        }

        return false
    }

    private fun sanitizeFallbackUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val scheme = Uri.parse(rawUrl).scheme?.lowercase(Locale.ROOT) ?: return null
        return if (scheme in FALLBACK_SCHEMES) rawUrl else null
    }
}
