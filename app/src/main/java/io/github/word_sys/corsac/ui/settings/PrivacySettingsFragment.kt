// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.AutoplayPolicy
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.PrivacyProfile
import io.github.word_sys.corsac.storage.ProxyConfig
import io.github.word_sys.corsac.util.DeviceLockHelper

class PrivacySettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    private var runtimeManagerRef: GeckoRuntimeManager? = null

    private val profileDriftListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && key in PrivacyProfile.MANAGED_PREF_KEYS && isAdded) {
            refreshProfileSummary()
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_privacy, rootKey)
        val runtimeManager = (requireContext().applicationContext as? CorsacApplication)?.runtimeManager
        runtimeManagerRef = runtimeManager

        findPreference<Preference>(CorsacPreferences.KEY_PRIVACY_PROFILE)
            ?.setOnPreferenceClickListener {
                showPrivacyProfileDialog()
                true
            }
        refreshProfileSummary()

        findPreference<Preference>(KEY_PROTECTION_SUMMARY)
            ?.setOnPreferenceClickListener {
                ProtectionSummaryDialog.show(requireActivity())
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_TRACKING_PROTECTION)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val level = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val tp = GeckoRuntimeManager.mapTrackingProtectionConfig(level)
                    runtimeManager.updateSettings(
                        contentBlockingAntiTracking = tp.antiTracking,
                        etpLevel = tp.etpLevel,
                        etpCategory = tp.etpCategory,
                        strictSocialTrackingProtection = tp.strictSocialTrackingProtection,
                        cookiePurging = tp.cookiePurging,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_POLICY)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val behavior = GeckoRuntimeManager.mapCookieBehavior(policy)
                    runtimeManager.updateSettings(
                        cookieBehavior = behavior,
                        cookieBehaviorPrivateMode = behavior,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_BANNER_MODE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistRuntimeConfigPrefs(
                    CorsacPreferences(requireContext()),
                    cookieBannerMode = mode,
                )
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val cbMode = GeckoRuntimeManager.mapCookieBannerMode(mode)
                    val cbGlobal = cbMode !=
                        org.mozilla.geckoview.ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
                    runtimeManager.updateSettings(
                        cookieBannerMode = cbMode,
                        cookieBannerModePrivateBrowsing = cbMode,
                        cookieBannerGlobalRulesEnabled = cbGlobal,
                        cookieBannerGlobalRulesSubFramesEnabled = cbGlobal,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_QUERY_PARAM_STRIPPING)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val (qpsNormal, qpsPrivate) = GeckoRuntimeManager.mapQueryParameterStripping(mode)
                    runtimeManager.updateSettings(
                        queryParameterStrippingEnabled = qpsNormal,
                        queryParameterStrippingPrivateBrowsingEnabled = qpsPrivate,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_BOUNCE_TRACKING_PROTECTION)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(
                        bounceTrackingProtectionMode =
                            GeckoRuntimeManager.mapBounceTrackingProtectionMode(mode),
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_FINGERPRINTING_PROTECTION)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val (fppNormal, fppPrivate) =
                        GeckoRuntimeManager.mapFingerprintingProtection(mode)
                    runtimeManager.updateSettings(
                        fingerprintingProtection = fppNormal,
                        fingerprintingProtectionPrivateBrowsing = fppPrivate,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(
                        allowInsecureConnections = GeckoRuntimeManager.mapHttpsOnlyMode(mode),
                    )
                }
                true
            }

        val safeBrowsingPref = findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SAFE_BROWSING)
        val safeBrowsingRealTimePref =
            findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SAFE_BROWSING_REALTIME)

        safeBrowsingPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
            if (runtimeManager != null && runtimeManager.isInitialized) {
                val sb = GeckoRuntimeManager.mapSafeBrowsing(
                    enabled = enabled,
                    realTimeEnabled = safeBrowsingRealTimePref?.isChecked ?: false,
                )
                runtimeManager.updateSettings(
                    safeBrowsingCategories = sb.categories,
                    safeBrowsingV5Enabled = sb.v5Enabled,
                    safeBrowsingGlobalCacheEnabled = sb.globalCacheEnabled,
                    safeBrowsingRealTimeEnabled = sb.realTimeEnabled,
                )
            }
            true
        }

        safeBrowsingRealTimePref?.setOnPreferenceChangeListener { _, newValue ->
            val realTime = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
            if (runtimeManager != null && runtimeManager.isInitialized) {
                val sb = GeckoRuntimeManager.mapSafeBrowsing(
                    enabled = safeBrowsingPref?.isChecked ?: false,
                    realTimeEnabled = realTime,
                )
                runtimeManager.updateSettings(
                    safeBrowsingCategories = sb.categories,
                    safeBrowsingV5Enabled = sb.v5Enabled,
                    safeBrowsingGlobalCacheEnabled = sb.globalCacheEnabled,
                    safeBrowsingRealTimeEnabled = sb.realTimeEnabled,
                )
            }
            true
        }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(globalPrivacyControl = enabled)
                }
                true
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEND_DNT)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistDoNotTrackPref(enabled)
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_PRIVATE_AUTO_CLOSE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                (requireContext().applicationContext as? CorsacApplication)
                    ?.privateTimeoutController
                    ?.onModeChanged(mode)
                true
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_LOCK_PRIVATE_AND_BACKUP)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                if (enabled && !DeviceLockHelper.isDeviceSecure(requireContext())) {
                    Toast.makeText(
                        requireContext(),
                        R.string.pref_lock_private_no_screen_lock,
                        Toast.LENGTH_LONG,
                    ).show()
                    return@setOnPreferenceChangeListener false
                }
                if (!enabled) {
                    (requireContext().applicationContext as? CorsacApplication)
                        ?.privateLockGate
                        ?.lock()
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_WEBRTC_POLICY)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistWebRtcPolicyPref(policy)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_REFERER_TRIMMING)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistRefererTrimmingPref(policy)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_AUTOPLAY_POLICY)?.apply {
            val prefs = CorsacPreferences(requireContext())
            value = prefs.autoplayPolicy.prefValue
            setOnPreferenceChangeListener { _, newValue ->
                val raw = newValue as? String ?: return@setOnPreferenceChangeListener false
                CorsacPreferences(requireContext()).autoplayPolicy =
                    AutoplayPolicy.fromPrefValue(raw)
                true
            }
        }

        bindDohPreferences(runtimeManager)
        bindProxyPreferences(runtimeManager)

        findPreference<Preference>(KEY_CLEAR_BROWSING_DATA)
            ?.setOnPreferenceClickListener {
                if (!parentFragmentManager.isStateSaved &&
                    parentFragmentManager.findFragmentByTag(ClearDataDialogFragment.TAG) == null
                ) {
                    ClearDataDialogFragment().show(
                        parentFragmentManager,
                        ClearDataDialogFragment.TAG,
                    )
                }
                true
            }

        findPreference<MultiSelectListPreference>(CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES)?.apply {
            val emptyLabel = getString(R.string.pref_clear_on_quit_none)
            summary = formatSelectedCategoriesSummary(
                selectedValues = values.orEmpty(),
                entries = entries.orEmpty(),
                entryValues = entryValues.orEmpty(),
                emptyLabel = emptyLabel,
            )
            setOnPreferenceChangeListener { pref, newValue ->
                @Suppress("UNCHECKED_CAST")
                val selected = (newValue as? Set<String>).orEmpty()
                val multi = pref as MultiSelectListPreference
                multi.summary = formatSelectedCategoriesSummary(
                    selectedValues = selected,
                    entries = multi.entries.orEmpty(),
                    entryValues = multi.entryValues.orEmpty(),
                    emptyLabel = emptyLabel,
                )
                true
            }
        }
    }

    private fun bindDohPreferences(runtimeManager: GeckoRuntimeManager?) {
        val prefs = CorsacPreferences(requireContext())
        val modePref = findPreference<ListPreference>(CorsacPreferences.KEY_DOH_MODE)
        val providerPref = findPreference<ListPreference>(CorsacPreferences.KEY_DOH_PROVIDER)
        val customUriPref = findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_CUSTOM_URI)
        val excludedPref = findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_EXCLUDED_DOMAINS)

        customUriPref?.apply {
            text = prefs.dohCustomUri
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                editText.hint = getString(R.string.pref_doh_custom_uri_hint)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }

        excludedPref?.apply {
            text = prefs.dohExcludedDomainsRaw
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                editText.hint = getString(R.string.pref_doh_excluded_domains_hint)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }

        fun applyDohToRuntime(
            mode: String,
            provider: String,
            customUri: String,
            excludedDomains: List<String>? = null,
        ) {
            if (runtimeManager != null && runtimeManager.isInitialized) {
                val (trrMode, trrUri) = GeckoRuntimeManager.resolveEffectiveDohConfig(
                    mode = mode,
                    provider = provider,
                    customUri = customUri,
                )
                runtimeManager.updateSettings(
                    trrMode = trrMode,
                    trrUri = trrUri,
                    trrExcludedDomains = excludedDomains,
                )
            }
        }

        fun refreshState(
            mode: String,
            provider: String,
            customUri: String,
            excludedRaw: String,
        ) {
            val dohActive = mode == CorsacPreferences.DOH_MODE_FIRST ||
                mode == CorsacPreferences.DOH_MODE_ONLY
            providerPref?.isEnabled = dohActive
            excludedPref?.isEnabled = dohActive
            customUriPref?.isVisible = (provider == CorsacPreferences.DOH_PROVIDER_CUSTOM)
            customUriPref?.isEnabled = dohActive

            val modeLabel = lookupEntryLabel(modePref, mode)
            modePref?.summary = when {
                mode == CorsacPreferences.DOH_MODE_ONLY ->
                    getString(R.string.pref_doh_mode_strict_warning, modeLabel)
                dohActive && provider == CorsacPreferences.DOH_PROVIDER_CUSTOM && customUri.isEmpty() ->
                    getString(R.string.pref_doh_mode_custom_missing_hint, modeLabel)
                else -> modeLabel
            }

            val providerLabel = lookupEntryLabel(providerPref, provider)
            val resolvedUri = CorsacPreferences.resolveDohUri(provider, customUri)
            providerPref?.summary = if (resolvedUri.isNotEmpty()) {
                "$providerLabel ($resolvedUri)"
            } else {
                "$providerLabel (${getString(R.string.pref_doh_provider_custom_unset)})"
            }

            customUriPref?.summary = customUri.ifEmpty {
                getString(R.string.pref_doh_provider_custom_unset)
            }

            val formattedExcluded = CorsacPreferences.formatDohExcludedDomains(
                CorsacPreferences.parseDohExcludedDomains(excludedRaw),
            )
            excludedPref?.summary = formattedExcluded.ifEmpty {
                getString(R.string.pref_doh_excluded_domains_none)
            }
        }

        refreshState(
            mode = prefs.dohMode,
            provider = prefs.dohProvider,
            customUri = prefs.dohCustomUri,
            excludedRaw = prefs.dohExcludedDomainsRaw,
        )

        modePref?.setOnPreferenceChangeListener { _, newValue ->
            val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
            val provider = providerPref?.value ?: prefs.dohProvider
            val customUri = customUriPref?.text.orEmpty()
            refreshState(mode, provider, customUri, excludedPref?.text.orEmpty())
            applyDohToRuntime(mode, provider, customUri)
            true
        }

        providerPref?.setOnPreferenceChangeListener { _, newValue ->
            val provider = newValue as? String ?: return@setOnPreferenceChangeListener false
            val mode = modePref?.value ?: prefs.dohMode
            val customUri = customUriPref?.text.orEmpty()
            refreshState(mode, provider, customUri, excludedPref?.text.orEmpty())
            applyDohToRuntime(mode, provider, customUri)
            true
        }

        customUriPref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = (newValue as? String).orEmpty()
            val normalized = if (raw.isBlank()) {
                ""
            } else {
                CorsacPreferences.normalizeCustomDohUri(raw) ?: run {
                    Toast.makeText(
                        requireContext(),
                        R.string.pref_doh_custom_uri_invalid,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@setOnPreferenceChangeListener false
                }
            }
            val mode = modePref?.value ?: prefs.dohMode
            val provider = providerPref?.value ?: prefs.dohProvider
            refreshState(mode, provider, normalized, excludedPref?.text.orEmpty())
            applyDohToRuntime(mode, provider, normalized)
            if (normalized != raw) {
                (pref as EditTextPreference).text = normalized
                false
            } else {
                true
            }
        }

        excludedPref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = (newValue as? String).orEmpty()
            val parsed = CorsacPreferences.parseDohExcludedDomains(raw)
            val formatted = CorsacPreferences.formatDohExcludedDomains(parsed)
            val mode = modePref?.value ?: prefs.dohMode
            val provider = providerPref?.value ?: prefs.dohProvider
            refreshState(mode, provider, customUriPref?.text.orEmpty(), formatted)
            applyDohToRuntime(mode, provider, customUriPref?.text.orEmpty(), parsed)
            if (formatted != raw) {
                (pref as EditTextPreference).text = formatted
                false
            } else {
                true
            }
        }
    }

    private fun bindProxyPreferences(runtimeManager: GeckoRuntimeManager?) {
        val prefs = CorsacPreferences(requireContext())
        val modePref = findPreference<ListPreference>(CorsacPreferences.KEY_PROXY_MODE)
        val hostPref = findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_HOST)
        val portPref = findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_PORT)
        val bypassPref = findPreference<EditTextPreference>(CorsacPreferences.KEY_PROXY_NO_PROXY)

        hostPref?.apply {
            text = prefs.proxyHost
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                editText.hint = getString(R.string.pref_proxy_host_hint)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }
        portPref?.apply {
            text = if (prefs.proxyPort > 0) prefs.proxyPort.toString() else ""
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_NUMBER
                editText.hint = getString(R.string.pref_proxy_port_hint)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }
        bypassPref?.apply {
            text = prefs.proxyNoProxyFor
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                editText.hint = getString(R.string.pref_proxy_no_proxy_hint)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }

        fun persistAndNotify(mode: String, host: String, portRaw: String, bypassRaw: String) {
            val config = ProxyConfig(
                mode = mode,
                host = ProxyConfig.normalizeHost(host).orEmpty(),
                port = ProxyConfig.parsePort(portRaw) ?: 0,
                noProxyFor = ProxyConfig.formatBypassList(bypassRaw),
            )
            runtimeManager?.persistProxyConfigPref(config)
            Toast.makeText(
                requireContext(),
                R.string.pref_restart_required_notice,
                Toast.LENGTH_SHORT,
            ).show()
        }

        fun refreshProxyState(mode: String, host: String, portRaw: String, bypassRaw: String) {
            val isCustom = mode == ProxyConfig.MODE_SOCKS5 || mode == ProxyConfig.MODE_HTTP
            val isActiveMode = mode != ProxyConfig.MODE_SYSTEM
            hostPref?.isVisible = isCustom
            portPref?.isVisible = isCustom
            bypassPref?.isVisible = isActiveMode
            val validHost = ProxyConfig.normalizeHost(host)
            val validPort = ProxyConfig.parsePort(portRaw)

            val modeLabel = lookupEntryLabel(modePref, mode)
            modePref?.summary = if (isCustom && (validHost == null || validPort == null)) {
                getString(R.string.pref_proxy_mode_incomplete_hint, modeLabel)
            } else {
                modeLabel
            }
            hostPref?.summary = validHost ?: getString(R.string.pref_proxy_unset)
            portPref?.summary = validPort?.toString() ?: getString(R.string.pref_proxy_unset)
            val formattedBypass = ProxyConfig.formatBypassList(bypassRaw)
            bypassPref?.summary = formattedBypass.ifEmpty {
                if (mode == ProxyConfig.MODE_ORBOT) ProxyConfig.DEFAULT_ORBOT_BYPASS else getString(R.string.pref_doh_excluded_domains_none)
            }
        }

        val initialPortRaw = if (prefs.proxyPort > 0) prefs.proxyPort.toString() else ""
        refreshProxyState(prefs.proxyMode, prefs.proxyHost, initialPortRaw, prefs.proxyNoProxyFor)

        modePref?.setOnPreferenceChangeListener { _, newValue ->
            val mode = ProxyConfig.normalizeMode(newValue as? String)
            val host = hostPref?.text.orEmpty()
            val portRaw = portPref?.text.orEmpty()
            val bypassRaw = bypassPref?.text.orEmpty()
            refreshProxyState(mode, host, portRaw, bypassRaw)
            persistAndNotify(mode, host, portRaw, bypassRaw)
            true
        }

        hostPref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = (newValue as? String).orEmpty()
            val normalized = if (raw.isBlank()) {
                ""
            } else {
                ProxyConfig.normalizeHost(raw) ?: run {
                    Toast.makeText(
                        requireContext(),
                        R.string.pref_proxy_host_invalid,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@setOnPreferenceChangeListener false
                }
            }
            val mode = modePref?.value ?: prefs.proxyMode
            val portRaw = portPref?.text.orEmpty()
            val bypassRaw = bypassPref?.text.orEmpty()
            refreshProxyState(mode, normalized, portRaw, bypassRaw)
            persistAndNotify(mode, normalized, portRaw, bypassRaw)
            if (normalized != raw) {
                (pref as EditTextPreference).text = normalized
                false
            } else {
                true
            }
        }

        portPref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = (newValue as? String).orEmpty().trim()
            val normalized = if (raw.isEmpty()) {
                ""
            } else {
                val parsed = ProxyConfig.parsePort(raw) ?: run {
                    Toast.makeText(
                        requireContext(),
                        R.string.pref_proxy_port_invalid,
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@setOnPreferenceChangeListener false
                }
                parsed.toString()
            }
            val mode = modePref?.value ?: prefs.proxyMode
            val host = hostPref?.text.orEmpty()
            val bypassRaw = bypassPref?.text.orEmpty()
            refreshProxyState(mode, host, normalized, bypassRaw)
            persistAndNotify(mode, host, normalized, bypassRaw)
            if (normalized != raw) {
                (pref as EditTextPreference).text = normalized
                false
            } else {
                true
            }
        }

        bypassPref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = (newValue as? String).orEmpty()
            val formatted = ProxyConfig.formatBypassList(raw)
            val mode = modePref?.value ?: prefs.proxyMode
            val host = hostPref?.text.orEmpty()
            val portRaw = portPref?.text.orEmpty()
            refreshProxyState(mode, host, portRaw, formatted)
            persistAndNotify(mode, host, portRaw, formatted)
            if (formatted != raw) {
                (pref as EditTextPreference).text = formatted
                false
            } else {
                true
            }
        }
    }

    private fun lookupEntryLabel(pref: ListPreference?, value: String): String {
        if (pref == null) return value
        val index = pref.findIndexOfValue(value)
        return if (index >= 0 && index < pref.entries.size) {
            pref.entries[index].toString()
        } else {
            value
        }
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(profileDriftListener)
        findPreference<ListPreference>(CorsacPreferences.KEY_AUTOPLAY_POLICY)?.value =
            CorsacPreferences(requireContext()).autoplayPolicy.prefValue
        refreshProfileSummary()
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(profileDriftListener)
        super.onPause()
    }

    private fun showPrivacyProfileDialog() {
        val ctx = requireContext()
        val prefs = CorsacPreferences(ctx)
        val current = PrivacyProfile.detect(prefs)
        val options = PrivacyProfile.SELECTABLE_PROFILES
        val labels = options.map { profileLabel(it) }.toTypedArray()
        val checkedIndex = options.indexOf(current)

        AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.pref_privacy_profile_dialog_title)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val chosen = options.getOrNull(which) ?: return@setSingleChoiceItems
                applyProfile(chosen)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    internal fun applyProfile(profile: PrivacyProfile): PrivacyProfile.ApplyResult {
        val ctx = requireContext()
        val prefs = CorsacPreferences(ctx)
        val result = PrivacyProfile.apply(profile, prefs)
        if (result.profile == PrivacyProfile.CUSTOM) return result

        findPreference<ListPreference>(CorsacPreferences.KEY_TRACKING_PROTECTION)?.value =
            prefs.trackingProtectionLevel
        findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_POLICY)?.value =
            prefs.cookiePolicy
        findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_BANNER_MODE)?.value =
            prefs.cookieBannerMode
        findPreference<ListPreference>(CorsacPreferences.KEY_QUERY_PARAM_STRIPPING)?.value =
            prefs.queryParameterStrippingMode
        findPreference<ListPreference>(CorsacPreferences.KEY_BOUNCE_TRACKING_PROTECTION)?.value =
            prefs.bounceTrackingProtectionMode
        findPreference<ListPreference>(CorsacPreferences.KEY_FINGERPRINTING_PROTECTION)?.value =
            prefs.fingerprintingProtectionMode
        findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)?.value =
            prefs.httpsOnlyMode
        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL)?.isChecked =
            prefs.globalPrivacyControlEnabled
        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_PRIVATE_FLAG_SECURE)?.isChecked =
            prefs.privateFlagSecureEnabled
        findPreference<ListPreference>(CorsacPreferences.KEY_WEBRTC_POLICY)?.value =
            prefs.webrtcPolicy
        findPreference<ListPreference>(CorsacPreferences.KEY_REFERER_TRIMMING)?.value =
            prefs.refererTrimmingPolicy
        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_CLEAR_ON_QUIT)?.isChecked =
            prefs.clearDataOnQuitEnabled
        findPreference<MultiSelectListPreference>(CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES)?.apply {
            val updated = prefs.clearOnQuitCategories
            values = updated
            summary = formatSelectedCategoriesSummary(
                selectedValues = updated,
                entries = entries.orEmpty(),
                entryValues = entryValues.orEmpty(),
                emptyLabel = getString(R.string.pref_clear_on_quit_none),
            )
        }

        runtimeManagerRef?.applyPrivacyPreferences(prefs)
        refreshProfileSummary()

        val label = profileLabel(result.profile)
        val messageRes = if (result.requiresRestart) {
            R.string.privacy_profile_applied_restart
        } else {
            R.string.privacy_profile_applied
        }
        Toast.makeText(ctx, getString(messageRes, label), Toast.LENGTH_SHORT).show()
        return result
    }

    internal fun refreshProfileSummary() {
        val ctx = context ?: return
        val detected = PrivacyProfile.detect(CorsacPreferences(ctx))
        val summaryRes = when (detected) {
            PrivacyProfile.STANDARD -> R.string.privacy_profile_standard_summary
            PrivacyProfile.HARDENED -> R.string.privacy_profile_hardened_summary
            PrivacyProfile.DISPOSABLE -> R.string.privacy_profile_disposable_summary
            PrivacyProfile.CUSTOM -> R.string.privacy_profile_custom_summary
        }
        findPreference<Preference>(CorsacPreferences.KEY_PRIVACY_PROFILE)?.summary =
            getString(summaryRes)
    }

    private fun profileLabel(profile: PrivacyProfile): String = when (profile) {
        PrivacyProfile.STANDARD -> getString(R.string.privacy_profile_standard)
        PrivacyProfile.HARDENED -> getString(R.string.privacy_profile_hardened)
        PrivacyProfile.DISPOSABLE -> getString(R.string.privacy_profile_disposable)
        PrivacyProfile.CUSTOM -> getString(R.string.privacy_profile_custom)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_privacy_title)

    companion object {
        const val KEY_CLEAR_BROWSING_DATA = "pref_clear_browsing_data"
        const val KEY_PROTECTION_SUMMARY = "pref_protection_summary"

        fun formatSelectedCategoriesSummary(
            selectedValues: Set<String>,
            entries: Array<out CharSequence>,
            entryValues: Array<out CharSequence>,
            emptyLabel: String,
        ): String {
            if (selectedValues.isEmpty()) return emptyLabel
            val labels = buildList {
                for (i in entryValues.indices) {
                    val value = entryValues[i].toString()
                    if (value in selectedValues && i < entries.size) {
                        add(entries[i].toString())
                    }
                }
            }
            return if (labels.isEmpty()) emptyLabel else labels.joinToString(", ")
        }
    }
}
