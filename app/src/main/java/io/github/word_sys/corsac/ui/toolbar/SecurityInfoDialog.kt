// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogSecurityInfoBinding
import io.github.word_sys.corsac.databinding.ItemSecurityPermissionBinding
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.HttpsOnlyBypassStore
import io.github.word_sys.corsac.storage.SiteJavaScriptStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.ui.settings.SitePermissionsSettingsFragment
import io.github.word_sys.corsac.util.IdnUrlGuard
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession.ProgressDelegate.SecurityInformation
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

object SecurityInfoDialog {
    enum class HttpsOnlyUiState {
        NONE,
        BLOCKED,
        BYPASSED,
    }

    private val LOCAL_SCHEMES = setOf(
        "about",
        "file",
        "resource",
        "moz-extension",
        "data",
        "blob",
    )

    fun resolveHttpsOnlyUiState(
        state: TabState,
        httpsOnlyMode: String,
    ): HttpsOnlyUiState {
        if (!HttpsOnlyBypassStore.isHttpsOnlyActive(httpsOnlyMode, state.isPrivate)) {
            return HttpsOnlyUiState.NONE
        }
        return when {
            state.isHttpsOnlyBlocked -> HttpsOnlyUiState.BLOCKED
            HttpsOnlyBypassStore.isHttpUrl(state.url) && !state.isSecure -> HttpsOnlyUiState.BYPASSED
            else -> HttpsOnlyUiState.NONE
        }
    }

    fun show(
        activity: Activity,
        state: TabState,
        trackingProtectionEnabled: Boolean,
        onToggleTrackingProtection: (Boolean) -> Unit,
        onClearSiteData: (String) -> Unit,
        permissionRepository: SitePermissionRepository? =
            (activity.applicationContext as? CorsacApplication)?.sitePermissionRepository,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        httpsOnlyMode: String = CorsacPreferences.HTTPS_ONLY_OFF,
        onRevokeHttpsOnlyBypass: ((String) -> Unit)? = null,
        javascriptEnabled: Boolean = true,
        onToggleJavascript: ((Boolean) -> Unit)? = null,
    ): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null

        val inflater = LayoutInflater.from(activity)
        val binding = DialogSecurityInfoBinding.inflate(inflater)
        val uri = Uri.parse(state.url)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val isFile = scheme == "file"
        val isLocal = scheme == null || scheme in LOCAL_SCHEMES
        val info = state.securityInfo
        val host = when {
            isFile -> IncomingFileHandler.friendlyDisplayName(activity.cacheDir, state.url)
                ?: uri.lastPathSegment
                ?: state.url
            else -> info?.host?.takeIf { it.isNotBlank() }
                ?: uri.host?.takeIf { it.isNotBlank() }
                ?: state.url
        }

        val idnInspection = if (!isLocal) {
            IdnUrlGuard.inspectHost(info?.host?.takeIf { it.isNotBlank() } ?: uri.host)
        } else {
            null
        }
        val displayHost = if (idnInspection?.isSuspicious == true) {
            idnInspection.asciiHost
        } else {
            host
        }
        binding.securityHost.text = displayHost

        val httpsOnlyState = resolveHttpsOnlyUiState(state, httpsOnlyMode)
        val (iconRes, colorRes, statusRes) = when {
            isFile -> Triple(
                R.drawable.ic_file_generic,
                R.color.chrome_text_secondary,
                R.string.security_status_local_file,
            )
            isLocal -> Triple(
                R.drawable.ic_lock,
                R.color.chrome_text_secondary,
                R.string.security_status_local,
            )
            idnInspection?.isSuspicious == true -> Triple(
                R.drawable.ic_warning,
                R.color.chrome_security_insecure,
                R.string.security_idn_warning_title,
            )
            httpsOnlyState == HttpsOnlyUiState.BLOCKED -> Triple(
                R.drawable.ic_warning,
                R.color.chrome_security_insecure,
                R.string.security_status_https_only_blocked,
            )
            state.isSecure || scheme == "https" -> Triple(
                R.drawable.ic_lock,
                R.color.chrome_security_secure,
                R.string.security_status_https,
            )
            else -> Triple(
                R.drawable.ic_warning,
                R.color.chrome_security_insecure,
                R.string.security_status_http,
            )
        }
        val statusColor = if (colorRes == R.color.chrome_text_secondary) {
            ThemeController.resolveThemeColor(
                activity,
                R.attr.corsacChromeTextSecondary,
                R.color.chrome_text_secondary,
            )
        } else {
            ContextCompat.getColor(activity, colorRes)
        }
        binding.securityStatusIcon.setImageResource(iconRes)
        ImageViewCompat.setImageTintList(
            binding.securityStatusIcon,
            ColorStateList.valueOf(statusColor),
        )
        binding.securityStatusText.setText(statusRes)
        binding.securityStatusText.setTextColor(statusColor)

        val tokens = ThemeController.activeTokens(activity)
        binding.root.setBackgroundColor(tokens.surfaceElevated)
        binding.securityHost.setTextColor(tokens.textPrimary)
        binding.securityClearSiteData.setTextColor(tokens.accent)
        binding.securityHttpsOnlyReenable.setTextColor(tokens.accent)

        val proxyBadge = if (!isLocal) {
            CorsacPreferences(activity).proxyConfig.displayBadge()
        } else {
            null
        }
        if (proxyBadge != null) {
            binding.securityProxyBadge.text = activity.getString(R.string.security_proxy_active, proxyBadge)
            binding.securityProxyBadge.setTextColor(tokens.textPrimary)
            ThemeApplier.applyCardSurface(binding.securityProxyBadge, tokens, elevated = false, slot = ShapeSlot.SMALL)
            binding.securityProxyBadge.visibility = View.VISIBLE
        } else {
            binding.securityProxyBadge.visibility = View.GONE
        }

        if (idnInspection?.isSuspicious == true) {
            val density = activity.resources.displayMetrics.density
            val warningColor = ContextCompat.getColor(activity, R.color.chrome_security_insecure)
            binding.securityIdnWarningBody.text = activity.getString(
                R.string.security_idn_warning_body,
                idnInspection.unicodeHost,
                idnInspection.asciiHost,
            )
            binding.securityIdnWarning.background = CorsacDrawableFactory.surface(
                context = activity,
                fillColor = tokens.surface,
                strokeColor = warningColor,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.MEDIUM,
                strokeWidthPx = tokens.strokeWidthPx(density).coerceAtLeast(1),
            )
            binding.securityIdnWarning.visibility = View.VISIBLE
        } else {
            binding.securityIdnWarning.visibility = View.GONE
        }

        val cert = info?.certificate
        if (cert != null) {
            binding.securityCertContainer.visibility = View.VISIBLE
            val subject = extractCommonName(cert.subjectX500Principal.name)
            val issuer = extractCommonName(cert.issuerX500Principal.name)
            val modeLabel = when (info.securityMode) {
                SecurityInformation.SECURITY_MODE_VERIFIED -> "Verified"
                SecurityInformation.SECURITY_MODE_IDENTIFIED -> "Identified"
                else -> "Standard"
            }
            binding.securityCertSubject.text = activity.getString(R.string.security_cert_subject, subject)
            binding.securityCertIssuer.text = activity.getString(R.string.security_cert_issuer, issuer)
            binding.securityCertProtocol.text = activity.getString(
                R.string.security_cert_protocol,
                "TLS ($modeLabel, ${cert.sigAlgName})",
            )
        }

        val hasWebHost = !isLocal && !uri.host.isNullOrBlank()
        if (hasWebHost) {
            binding.securityTrackingRow.visibility = View.VISIBLE
            binding.securityClearSiteData.visibility = View.VISIBLE
            binding.securityTrackingSwitch.isChecked = trackingProtectionEnabled
            binding.securityTrackingSwitch.setOnCheckedChangeListener { _, isChecked ->
                onToggleTrackingProtection(isChecked)
            }
            if (onToggleJavascript != null) {
                binding.securityJavascriptRow.visibility = View.VISIBLE
                binding.securityJavascriptSwitch.isChecked = javascriptEnabled
                binding.securityJavascriptSwitch.setOnCheckedChangeListener { _, isChecked ->
                    onToggleJavascript(isChecked)
                }
            } else {
                binding.securityJavascriptRow.visibility = View.GONE
            }
        } else {
            binding.securityTrackingRow.visibility = View.GONE
            binding.securityJavascriptRow.visibility = View.GONE
            binding.securityClearSiteData.visibility = View.GONE
        }

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setView(binding.root)
            .setPositiveButton(R.string.action_close, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, activity, tokens)

        binding.securityClearSiteData.setOnClickListener {
            dialog.dismiss()
            onClearSiteData(host)
        }

        when (httpsOnlyState) {
            HttpsOnlyUiState.BLOCKED -> {
                binding.securityHttpsOnlySection.visibility = View.VISIBLE
                binding.securityHttpsOnlyStatus.setText(R.string.security_https_only_blocked_hint)
                binding.securityHttpsOnlyReenable.visibility = View.GONE
            }
            HttpsOnlyUiState.BYPASSED -> {
                binding.securityHttpsOnlySection.visibility = View.VISIBLE
                binding.securityHttpsOnlyStatus.setText(
                    if (state.isPrivate) {
                        R.string.security_https_only_bypassed_private
                    } else {
                        R.string.security_https_only_bypassed_session
                    },
                )
                if (onRevokeHttpsOnlyBypass != null && hasWebHost) {
                    binding.securityHttpsOnlyReenable.visibility = View.VISIBLE
                    binding.securityHttpsOnlyReenable.setOnClickListener {
                        dialog.dismiss()
                        onRevokeHttpsOnlyBypass(host)
                    }
                } else {
                    binding.securityHttpsOnlyReenable.visibility = View.GONE
                }
            }
            HttpsOnlyUiState.NONE -> {
                binding.securityHttpsOnlySection.visibility = View.GONE
            }
        }

        val normalizedOrigin = if (hasWebHost && !state.isPrivate && permissionRepository != null) {
            SitePermissionRepository.normalizeOrigin(state.url)
        } else {
            null
        }
        if (normalizedOrigin != null && permissionRepository != null) {
            val job = SupervisorJob()
            val scope = CoroutineScope(mainDispatcher + job)
            dialog.setOnDismissListener { job.cancel() }

            suspend fun reloadPermissionsNow() {
                val overrides = runCatching {
                    permissionRepository.listForOrigin(normalizedOrigin)
                }.getOrDefault(emptyList())
                    .filter { it.permissionType != SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT }
                if (activity.isFinishing || activity.isDestroyed) return
                binding.securityPermissionsList.removeAllViews()
                if (overrides.isEmpty()) {
                    binding.securityPermissionsSection.visibility = View.GONE
                    return
                }
                binding.securityPermissionsSection.visibility = View.VISIBLE
                overrides.forEach { entity ->
                    val rowBinding = ItemSecurityPermissionBinding.inflate(
                        inflater,
                        binding.securityPermissionsList,
                        false,
                    )
                    val type = SitePermissionType.fromDbKey(entity.permissionType)
                    rowBinding.securityPermName.text = if (type != null) {
                        activity.getString(SitePermissionsSettingsFragment.permissionTitleRes(type))
                    } else {
                        entity.permissionType
                    }
                    val stateColor = ContextCompat.getColor(
                        activity,
                        if (entity.allowed) {
                            R.color.chrome_security_secure
                        } else {
                            R.color.chrome_security_insecure
                        },
                    )
                    rowBinding.securityPermState.setText(
                        if (entity.allowed) {
                            R.string.site_perm_state_allowed
                        } else {
                            R.string.site_perm_state_blocked
                        },
                    )
                    rowBinding.securityPermState.setTextColor(stateColor)
                    rowBinding.securityPermToggle.setText(
                        if (entity.allowed) {
                            R.string.site_perm_action_block
                        } else {
                            R.string.site_perm_action_allow
                        },
                    )
                    rowBinding.securityPermToggle.setOnClickListener {
                        scope.launch {
                            permissionRepository.setPermission(
                                normalizedOrigin,
                                entity.permissionType,
                                !entity.allowed,
                            )
                            reloadPermissionsNow()
                        }
                    }
                    rowBinding.securityPermReset.setOnClickListener {
                        scope.launch {
                            permissionRepository.deletePermission(
                                normalizedOrigin,
                                entity.permissionType,
                            )
                            reloadPermissionsNow()
                        }
                    }
                    binding.securityPermissionsList.addView(rowBinding.root)
                }
            }

            scope.launch { reloadPermissionsNow() }
        } else {
            binding.securityPermissionsSection.visibility = View.GONE
        }

        dialog.show()
        return dialog
    }

    private fun extractCommonName(dn: String): String {
        val parts = dn.split(",")
        val cn = parts.firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }
        if (cn != null) {
            return cn.trim().substring(3).trim()
        }
        val org = parts.firstOrNull { it.trim().startsWith("O=", ignoreCase = true) }
        if (org != null) {
            return org.trim().substring(2).trim()
        }
        return dn
    }
}
