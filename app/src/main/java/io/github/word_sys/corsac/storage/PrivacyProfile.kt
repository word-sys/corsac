// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

enum class PrivacyProfile(val id: String) {
    STANDARD("standard"),
    HARDENED("hardened"),
    DISPOSABLE("disposable"),
    CUSTOM("custom"),
    ;

    data class ProfileSpec(
        val trackingProtectionLevel: String,
        val cookiePolicy: String,
        val cookieBannerMode: String,
        val queryParameterStrippingMode: String,
        val bounceTrackingProtectionMode: String,
        val fingerprintingProtectionMode: String,
        val httpsOnlyMode: String,
        val globalPrivacyControlEnabled: Boolean,
        val privateFlagSecureEnabled: Boolean,
        val webrtcPolicy: String,
        val refererTrimmingPolicy: String,
        val clearDataOnQuitEnabled: Boolean,
        val clearOnQuitCategories: Set<String>? = null,
    )

    data class ApplyResult(
        val profile: PrivacyProfile,
        val requiresRestart: Boolean,
    )

    companion object {
        val SELECTABLE_PROFILES: List<PrivacyProfile> = listOf(STANDARD, HARDENED, DISPOSABLE)

        val MANAGED_PREF_KEYS: Set<String> = setOf(
            CorsacPreferences.KEY_TRACKING_PROTECTION,
            CorsacPreferences.KEY_COOKIE_POLICY,
            CorsacPreferences.KEY_COOKIE_BANNER_MODE,
            CorsacPreferences.KEY_QUERY_PARAM_STRIPPING,
            CorsacPreferences.KEY_BOUNCE_TRACKING_PROTECTION,
            CorsacPreferences.KEY_FINGERPRINTING_PROTECTION,
            CorsacPreferences.KEY_HTTPS_ONLY_MODE,
            CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL,
            CorsacPreferences.KEY_PRIVATE_FLAG_SECURE,
            CorsacPreferences.KEY_WEBRTC_POLICY,
            CorsacPreferences.KEY_REFERER_TRIMMING,
            CorsacPreferences.KEY_CLEAR_ON_QUIT,
            CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES,
        )

        private val DISPOSABLE_QUIT_CATEGORIES: Set<String> = setOf(
            CorsacPreferences.CLEAR_CAT_OPEN_TABS,
            CorsacPreferences.CLEAR_CAT_HISTORY,
            CorsacPreferences.CLEAR_CAT_COOKIES,
            CorsacPreferences.CLEAR_CAT_CACHE,
        )

        private val STANDARD_SPEC = ProfileSpec(
            trackingProtectionLevel = CorsacPreferences.TRACKING_STANDARD,
            cookiePolicy = CorsacPreferences.COOKIE_ISOLATE_TRACKERS,
            cookieBannerMode = CorsacPreferences.COOKIE_BANNER_OFF,
            queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_OFF,
            bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_OFF,
            fingerprintingProtectionMode = CorsacPreferences.FPP_OFF,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_OFF,
            globalPrivacyControlEnabled = true,
            privateFlagSecureEnabled = true,
            webrtcPolicy = CorsacPreferences.WEBRTC_ENABLED,
            refererTrimmingPolicy = CorsacPreferences.REFERER_FULL,
            clearDataOnQuitEnabled = false,
            clearOnQuitCategories = null,
        )

        private val HARDENED_SPEC = ProfileSpec(
            trackingProtectionLevel = CorsacPreferences.TRACKING_STRICT,
            cookiePolicy = CorsacPreferences.COOKIE_ISOLATE_TRACKERS,
            cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT,
            queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_ALWAYS,
            bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_ENABLED,
            fingerprintingProtectionMode = CorsacPreferences.FPP_ALWAYS,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS,
            globalPrivacyControlEnabled = true,
            privateFlagSecureEnabled = true,
            webrtcPolicy = CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP,
            refererTrimmingPolicy = CorsacPreferences.REFERER_ORIGIN_ONLY,
            clearDataOnQuitEnabled = false,
            clearOnQuitCategories = null,
        )

        private val DISPOSABLE_SPEC = ProfileSpec(
            trackingProtectionLevel = CorsacPreferences.TRACKING_STRICT,
            cookiePolicy = CorsacPreferences.COOKIE_BLOCK_THIRD_PARTY,
            cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT,
            queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_ALWAYS,
            bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_ENABLED,
            fingerprintingProtectionMode = CorsacPreferences.FPP_ALWAYS,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS,
            globalPrivacyControlEnabled = true,
            privateFlagSecureEnabled = true,
            webrtcPolicy = CorsacPreferences.WEBRTC_DISABLED,
            refererTrimmingPolicy = CorsacPreferences.REFERER_ORIGIN_ONLY,
            clearDataOnQuitEnabled = true,
            clearOnQuitCategories = DISPOSABLE_QUIT_CATEGORIES,
        )

        fun specFor(profile: PrivacyProfile): ProfileSpec? = when (profile) {
            STANDARD -> STANDARD_SPEC
            HARDENED -> HARDENED_SPEC
            DISPOSABLE -> DISPOSABLE_SPEC
            CUSTOM -> null
        }

        fun detect(prefs: CorsacPreferences): PrivacyProfile {
            return SELECTABLE_PROFILES.firstOrNull { profile ->
                val spec = specFor(profile) ?: return@firstOrNull false
                matches(prefs, spec)
            } ?: CUSTOM
        }

        fun apply(profile: PrivacyProfile, prefs: CorsacPreferences): ApplyResult {
            val spec = specFor(profile) ?: return ApplyResult(CUSTOM, requiresRestart = false)
            val requiresRestart = prefs.webrtcPolicy != spec.webrtcPolicy ||
                prefs.refererTrimmingPolicy != spec.refererTrimmingPolicy
            prefs.applyPrivacyProfileSpec(spec)
            return ApplyResult(profile, requiresRestart = requiresRestart)
        }

        private fun matches(prefs: CorsacPreferences, spec: ProfileSpec): Boolean {
            if (prefs.trackingProtectionLevel != spec.trackingProtectionLevel) return false
            if (prefs.cookiePolicy != spec.cookiePolicy) return false
            if (prefs.cookieBannerMode != spec.cookieBannerMode) return false
            if (prefs.queryParameterStrippingMode != spec.queryParameterStrippingMode) return false
            if (prefs.bounceTrackingProtectionMode != spec.bounceTrackingProtectionMode) return false
            if (prefs.fingerprintingProtectionMode != spec.fingerprintingProtectionMode) return false
            if (prefs.httpsOnlyMode != spec.httpsOnlyMode) return false
            if (prefs.globalPrivacyControlEnabled != spec.globalPrivacyControlEnabled) return false
            if (prefs.privateFlagSecureEnabled != spec.privateFlagSecureEnabled) return false
            if (prefs.webrtcPolicy != spec.webrtcPolicy) return false
            if (prefs.refererTrimmingPolicy != spec.refererTrimmingPolicy) return false
            if (prefs.clearDataOnQuitEnabled != spec.clearDataOnQuitEnabled) return false
            val expectedCategories = spec.clearOnQuitCategories
            if (expectedCategories != null && prefs.clearOnQuitCategories != expectedCategories) {
                return false
            }
            return true
        }
    }
}
