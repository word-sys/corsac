// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogProtectionSummaryBinding
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.PrivacyProfile
import io.github.word_sys.corsac.storage.ProxyConfig

object ProtectionSummaryDialog {
    data class SummaryRow(
        val label: String,
        val value: String,
        val hardened: Boolean,
    )

    data class ProtectionSnapshot(
        val profileLabel: String,
        val buildStamp: String,
        val rows: List<SummaryRow>,
    )

    fun buildSnapshot(
        prefs: CorsacPreferences,
        versionName: String = BuildConfig.VERSION_NAME,
        targetAbi: String = BuildConfig.TARGET_ABI,
    ): ProtectionSnapshot {
        val profileLabel = when (PrivacyProfile.detect(prefs)) {
            PrivacyProfile.STANDARD -> "Standard"
            PrivacyProfile.HARDENED -> "Hardened"
            PrivacyProfile.DISPOSABLE -> "Disposable"
            PrivacyProfile.CUSTOM -> "Custom"
        }
        val buildStamp = "Profile: $profileLabel\n" +
            "Zero GMS · Zero Telemetry · Zero Firebase\n" +
            "v$versionName ($targetAbi)"

        val dohProviderLabel = when (prefs.dohProvider) {
            CorsacPreferences.DOH_PROVIDER_CLOUDFLARE -> "Cloudflare"
            CorsacPreferences.DOH_PROVIDER_CLOUDFLARE_SECURITY -> "Cloudflare Security"
            CorsacPreferences.DOH_PROVIDER_ADGUARD -> "AdGuard"
            CorsacPreferences.DOH_PROVIDER_CUSTOM -> "Custom"
            else -> "Quad9"
        }
        val dohValue = when (prefs.dohMode) {
            CorsacPreferences.DOH_MODE_FIRST -> "Increased ($dohProviderLabel)"
            CorsacPreferences.DOH_MODE_ONLY -> "Max — Strict ($dohProviderLabel)"
            CorsacPreferences.DOH_MODE_DISABLED -> "Disabled"
            else -> "Off (System DNS)"
        }

        val proxy = prefs.proxyConfig
        val proxyBadge = proxy.displayBadge()
        val proxyValue = when {
            proxyBadge != null -> proxyBadge
            proxy.mode != ProxyConfig.MODE_SYSTEM -> "Incomplete (set host & port)"
            else -> "Direct / System"
        }

        val etpValue = when (prefs.trackingProtectionLevel) {
            CorsacPreferences.TRACKING_STRICT -> "Strict"
            CorsacPreferences.TRACKING_OFF -> "Off"
            else -> "Standard"
        }

        val cookieValue = when (prefs.cookiePolicy) {
            CorsacPreferences.COOKIE_ACCEPT_ALL -> "Accept all"
            CorsacPreferences.COOKIE_BLOCK_THIRD_PARTY -> "Block third-party"
            CorsacPreferences.COOKIE_BLOCK_ALL -> "Block all"
            else -> "Isolate cross-site trackers"
        }

        val cookieBannerValue = when (prefs.cookieBannerMode) {
            CorsacPreferences.COOKIE_BANNER_REJECT -> "Reject only"
            CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT -> "Reject or accept"
            else -> "Off"
        }

        val qpsBase = when (prefs.queryParameterStrippingMode) {
            CorsacPreferences.QUERY_STRIPPING_ALWAYS -> "Always"
            CorsacPreferences.QUERY_STRIPPING_PRIVATE -> "Private only"
            else -> "Off"
        }
        val qpsValue = if (prefs.stripTrackingOnShareEnabled) "$qpsBase · Share clean" else qpsBase

        val btpValue = when (prefs.bounceTrackingProtectionMode) {
            CorsacPreferences.BOUNCE_TRACKING_ENABLED -> "Enabled"
            CorsacPreferences.BOUNCE_TRACKING_STANDBY -> "Standby"
            else -> "Off"
        }

        val fppBase = when (prefs.fingerprintingProtectionMode) {
            CorsacPreferences.FPP_ALWAYS -> "Always"
            CorsacPreferences.FPP_PRIVATE -> "Private only"
            else -> "Off"
        }
        val fppValue = if (prefs.resistFingerprintingEnabled) "$fppBase · RFP On" else fppBase

        val httpsOnlyValue = when (prefs.httpsOnlyMode) {
            CorsacPreferences.HTTPS_ONLY_ALWAYS -> "Always"
            CorsacPreferences.HTTPS_ONLY_PRIVATE -> "Private only"
            else -> "Off"
        }

        val defaultJsValue = if (prefs.defaultJavascriptEnabled) {
            "Allow by default"
        } else {
            "Block by default (allowlist)"
        }

        val hardenedJsValue = if (prefs.hardenedJsNoJitEnabled) {
            "Enabled (JIT & Wasm off)"
        } else {
            "Standard (JIT enabled)"
        }

        val webrtcValue = when (prefs.webrtcPolicy) {
            CorsacPreferences.WEBRTC_DISABLED -> "Disabled"
            CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP -> "No non-proxied UDP"
            else -> "Enabled"
        }

        val refererValue = when (prefs.refererTrimmingPolicy) {
            CorsacPreferences.REFERER_ORIGIN_ONLY -> "Origin only"
            CorsacPreferences.REFERER_STRIP_QUERY -> "Strip query"
            else -> "Full URL"
        }

        val safeBrowsingValue = when {
            !prefs.safeBrowsingEnabled -> "Off (no remote lookup)"
            prefs.safeBrowsingRealTimeEnabled -> "Real-time"
            else -> "Local list"
        }

        val autoCloseLabel = when (prefs.privateAutoCloseMode) {
            CorsacPreferences.PRIVATE_AUTO_CLOSE_SCREEN_OFF -> "Screen off"
            CorsacPreferences.PRIVATE_AUTO_CLOSE_5M -> "5m"
            CorsacPreferences.PRIVATE_AUTO_CLOSE_15M -> "15m"
            else -> "Off"
        }
        val privateGuardsValue = "FLAG_SECURE ${onOff(prefs.privateFlagSecureEnabled)} · " +
            "Auto-close $autoCloseLabel · " +
            "Lock ${onOff(prefs.lockPrivateAndBackupEnabled)}"

        val signalsValue = "GPC ${onOff(prefs.globalPrivacyControlEnabled)} · " +
            "DNT ${onOff(prefs.sendDoNotTrackEnabled)} · " +
            "Clear on quit ${onOff(prefs.clearDataOnQuitEnabled)}"

        val rows = listOf(
            SummaryRow(
                label = "DNS-over-HTTPS",
                value = dohValue,
                hardened = prefs.dohMode == CorsacPreferences.DOH_MODE_FIRST ||
                    prefs.dohMode == CorsacPreferences.DOH_MODE_ONLY,
            ),
            SummaryRow(
                label = "Proxy",
                value = proxyValue,
                hardened = proxy.isActive,
            ),
            SummaryRow(
                label = "Tracking Protection",
                value = etpValue,
                hardened = prefs.trackingProtectionLevel != CorsacPreferences.TRACKING_OFF,
            ),
            SummaryRow(
                label = "Cookie Policy",
                value = cookieValue,
                hardened = prefs.cookiePolicy != CorsacPreferences.COOKIE_ACCEPT_ALL,
            ),
            SummaryRow(
                label = "Cookie Banner Handling",
                value = cookieBannerValue,
                hardened = prefs.cookieBannerMode != CorsacPreferences.COOKIE_BANNER_OFF,
            ),
            SummaryRow(
                label = "Query Param Stripping",
                value = qpsValue,
                hardened = prefs.queryParameterStrippingMode != CorsacPreferences.QUERY_STRIPPING_OFF ||
                    prefs.stripTrackingOnShareEnabled,
            ),
            SummaryRow(
                label = "Bounce Tracking",
                value = btpValue,
                hardened = prefs.bounceTrackingProtectionMode == CorsacPreferences.BOUNCE_TRACKING_ENABLED,
            ),
            SummaryRow(
                label = "Fingerprinting",
                value = fppValue,
                hardened = prefs.fingerprintingProtectionMode != CorsacPreferences.FPP_OFF ||
                    prefs.resistFingerprintingEnabled,
            ),
            SummaryRow(
                label = "HTTPS-Only Mode",
                value = httpsOnlyValue,
                hardened = prefs.httpsOnlyMode != CorsacPreferences.HTTPS_ONLY_OFF,
            ),
            SummaryRow(
                label = "Default JavaScript",
                value = defaultJsValue,
                hardened = !prefs.defaultJavascriptEnabled,
            ),
            SummaryRow(
                label = "Hardened JS (No JIT/Wasm)",
                value = hardenedJsValue,
                hardened = prefs.hardenedJsNoJitEnabled,
            ),
            SummaryRow(
                label = "WebRTC Policy",
                value = webrtcValue,
                hardened = prefs.webrtcPolicy != CorsacPreferences.WEBRTC_ENABLED,
            ),
            SummaryRow(
                label = "Cross-Origin Referer",
                value = refererValue,
                hardened = prefs.refererTrimmingPolicy != CorsacPreferences.REFERER_FULL,
            ),
            SummaryRow(
                label = "Safe Browsing",
                value = safeBrowsingValue,
                hardened = prefs.safeBrowsingEnabled,
            ),
            SummaryRow(
                label = "Private Guards",
                value = privateGuardsValue,
                hardened = prefs.privateFlagSecureEnabled,
            ),
            SummaryRow(
                label = "Privacy Signals & Quit",
                value = signalsValue,
                hardened = prefs.globalPrivacyControlEnabled || prefs.clearDataOnQuitEnabled,
            ),
        )

        return ProtectionSnapshot(
            profileLabel = profileLabel,
            buildStamp = buildStamp,
            rows = rows,
        )
    }

    fun show(activity: Activity): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val binding = DialogProtectionSummaryBinding.inflate(LayoutInflater.from(activity))
        val prefs = CorsacPreferences(activity)
        val snapshot = buildSnapshot(prefs)
        val density = activity.resources.displayMetrics.density
        val hairlinePx = (1f * density).toInt().coerceAtLeast(1)

        val tokens = ThemeController.activeTokens(activity)
        val dividerColor = tokens.divider
        val primaryText = tokens.textPrimary
        val secondaryText = tokens.textSecondary
        val secureColor = ContextCompat.getColor(activity, R.color.chrome_security_secure)

        binding.root.setBackgroundColor(tokens.surfaceElevated)
        binding.protectionSummaryTitle.setTextColor(primaryText)
        binding.protectionSummaryStamp.setTextColor(primaryText)
        binding.protectionSummaryStamp.text = activity.getString(
            R.string.protection_summary_stamp,
            snapshot.profileLabel,
            BuildConfig.VERSION_NAME,
            BuildConfig.TARGET_ABI,
        )
        ThemeApplier.applyCardSurface(
            binding.protectionSummaryStamp,
            tokens,
            elevated = false,
            slot = ShapeSlot.SMALL,
        )

        val container = binding.protectionSummaryRows
        val rowPadV = (8 * density).toInt()
        snapshot.rows.forEachIndexed { index, row ->
            if (index > 0) {
                container.addView(
                    View(activity).apply {
                        setBackgroundColor(dividerColor)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            hairlinePx,
                        )
                    },
                )
            }
            val rowLayout = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, rowPadV, 0, rowPadV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            rowLayout.addView(
                TextView(activity).apply {
                    text = row.label
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(primaryText)
                },
            )
            rowLayout.addView(
                TextView(activity).apply {
                    text = row.value
                    textSize = 13f
                    setTextColor(if (row.hardened) secureColor else secondaryText)
                    setPadding(0, (2 * density).toInt(), 0, 0)
                },
            )
            container.addView(rowLayout)
        }

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setView(binding.root)
            .setPositiveButton(R.string.action_close, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, activity, tokens)
        dialog.show()
        return dialog
    }

    private fun onOff(enabled: Boolean): String = if (enabled) "On" else "Off"
}
