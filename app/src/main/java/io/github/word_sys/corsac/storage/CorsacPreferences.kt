// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.ui.home.HomeLayoutConfig
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import java.net.URI
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

enum class ReaderTheme(val prefValue: String, val cssClass: String) {
    LIGHT("light", "theme-light"),
    SEPIA("sepia", "theme-sepia"),
    DARK("dark", "theme-dark"),
    ;

    companion object {
        fun fromPrefValue(value: String?): ReaderTheme =
            values().firstOrNull { it.prefValue == value } ?: LIGHT
    }
}

enum class ReaderFont(val prefValue: String, val cssClass: String) {
    SANS_SERIF("sans", "font-sans"),
    SERIF("serif", "font-serif"),
    ;

    companion object {
        fun fromPrefValue(value: String?): ReaderFont =
            values().firstOrNull { it.prefValue == value } ?: SANS_SERIF
    }
}

data class ReaderAppearance(
    val theme: ReaderTheme = ReaderTheme.LIGHT,
    val font: ReaderFont = ReaderFont.SANS_SERIF,
    val fontSizePx: Int = CorsacPreferences.DEFAULT_READER_FONT_SIZE_PX,
)

enum class SitePermissionPolicy(val prefValue: String) {
    ALLOW("allow"),
    ASK("ask"),
    BLOCK("block"),
    ;

    companion object {
        fun fromPrefValue(
            value: String?,
            fallback: SitePermissionPolicy = ASK,
        ): SitePermissionPolicy =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: fallback
    }
}

enum class AutoplayPolicy(
    val prefValue: String,
    val audibleAllowed: Boolean,
    val inaudibleAllowed: Boolean,
) {
    ALLOW("allow", audibleAllowed = true, inaudibleAllowed = true),
    BLOCK_AUDIO("block_audio", audibleAllowed = false, inaudibleAllowed = true),
    BLOCK_AUDIO_AND_VIDEO("block_all", audibleAllowed = false, inaudibleAllowed = false),
    ;

    companion object {
        fun fromPrefValue(value: String?): AutoplayPolicy =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) }
                ?: BLOCK_AUDIO

        fun fromPermissions(audibleAllowed: Boolean, inaudibleAllowed: Boolean): AutoplayPolicy =
            when {
                audibleAllowed && inaudibleAllowed -> ALLOW
                !audibleAllowed && inaudibleAllowed -> BLOCK_AUDIO
                else -> BLOCK_AUDIO_AND_VIDEO
            }
    }
}

enum class SitePermissionType(
    val dbKey: String,
    val prefKey: String,
    val defaultPolicy: SitePermissionPolicy,
    val allowSilentGlobalAllow: Boolean,
) {
    NOTIFICATIONS("notifications", "pref_perm_notifications", SitePermissionPolicy.BLOCK, true),
    GEOLOCATION("geolocation", "pref_perm_geolocation", SitePermissionPolicy.ASK, true),
    CAMERA("camera", "pref_perm_camera", SitePermissionPolicy.ASK, false),
    MICROPHONE("microphone", "pref_perm_microphone", SitePermissionPolicy.ASK, false),
    AUTOPLAY_AUDIBLE("autoplay_audible", "pref_perm_autoplay_audible", SitePermissionPolicy.BLOCK, true),
    AUTOPLAY_INAUDIBLE("autoplay_inaudible", "pref_perm_autoplay_inaudible", SitePermissionPolicy.ALLOW, true),
    PERSISTENT_STORAGE("persistent_storage", "pref_perm_persistent_storage", SitePermissionPolicy.ASK, true),
    DRM("drm", "pref_perm_drm", SitePermissionPolicy.ASK, true),
    STORAGE_ACCESS("storage_access", "pref_perm_storage_access", SitePermissionPolicy.ASK, true),
    LOCAL_DEVICE("local_device", "pref_perm_local_device", SitePermissionPolicy.ASK, true),
    LOCAL_NETWORK("local_network", "pref_perm_local_network", SitePermissionPolicy.ASK, true),
    XR("xr", "pref_perm_xr", SitePermissionPolicy.ASK, true),
    ;

    companion object {
        fun fromDbKey(dbKey: String): SitePermissionType? =
            values().firstOrNull { it.dbKey == dbKey }
    }
}

class CorsacPreferences(context: Context) {
    fun interface ChangeListener {
        fun onPreferenceChanged(key: String)
    }

    private val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
    private val listeners = CopyOnWriteArraySet<ChangeListener>()
    private var spListenerRegistered = false
    private val spListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null) {
            notifyListeners(key)
        }
    }

    fun registerListener(listener: ChangeListener) {
        listeners.add(listener)
        synchronized(this) {
            if (!spListenerRegistered) {
                prefs.registerOnSharedPreferenceChangeListener(spListener)
                spListenerRegistered = true
            }
        }
    }

    fun unregisterListener(listener: ChangeListener) {
        listeners.remove(listener)
        synchronized(this) {
            if (listeners.isEmpty() && spListenerRegistered) {
                prefs.unregisterOnSharedPreferenceChangeListener(spListener)
                spListenerRegistered = false
            }
        }
    }

    private fun notifyListeners(key: String) {
        listeners.forEach { it.onPreferenceChanged(key) }
    }

    var pinnedExtensionId: String?
        get() = prefs.getString(KEY_PINNED_EXTENSION_ID, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) {
                    remove(KEY_PINNED_EXTENSION_ID)
                } else {
                    putString(KEY_PINNED_EXTENSION_ID, value)
                }
            }.apply()
        }

    var homepageUrl: String
        get() = normalizeHomepageUrl(prefs.getString(KEY_HOMEPAGE_URL, DEFAULT_HOMEPAGE_URL))
        set(value) {
            prefs.edit().putString(KEY_HOMEPAGE_URL, normalizeHomepageUrl(value)).apply()
        }

    var restoreTabsOnStartup: Boolean
        get() = prefs.getBoolean(KEY_RESTORE_TABS_ON_STARTUP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_RESTORE_TABS_ON_STARTUP, value).apply()
        }

    var idleTabSleepMode: String
        get() = when (prefs.getString(KEY_IDLE_TAB_SLEEP, IDLE_SLEEP_OFF)) {
            IDLE_SLEEP_15M -> IDLE_SLEEP_15M
            IDLE_SLEEP_1H -> IDLE_SLEEP_1H
            IDLE_SLEEP_6H -> IDLE_SLEEP_6H
            else -> IDLE_SLEEP_OFF
        }
        set(value) {
            val normalized = when (value) {
                IDLE_SLEEP_15M -> IDLE_SLEEP_15M
                IDLE_SLEEP_1H -> IDLE_SLEEP_1H
                IDLE_SLEEP_6H -> IDLE_SLEEP_6H
                else -> IDLE_SLEEP_OFF
            }
            prefs.edit().putString(KEY_IDLE_TAB_SLEEP, normalized).apply()
        }

    val idleTabSleepTimeoutMs: Long
        get() = idleTabSleepTimeoutMs(idleTabSleepMode)

    var blockWebFontsEnabled: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_WEB_FONTS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCK_WEB_FONTS, value).apply()
        }

    var reduceVisualEffectsEnabled: Boolean
        get() = prefs.getBoolean(KEY_REDUCE_VISUAL_EFFECTS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_REDUCE_VISUAL_EFFECTS, value).apply()
        }

    var enginePerformanceMode: String
        get() = normalizeEnginePerformanceMode(prefs.getString(KEY_ENGINE_PERFORMANCE_MODE, PERF_MODE_AUTO))
        set(value) {
            prefs.edit().putString(KEY_ENGINE_PERFORMANCE_MODE, normalizeEnginePerformanceMode(value)).apply()
        }

    var graphicsCompatibilityMode: String
        get() = normalizeGraphicsCompatibilityMode(
            prefs.getString(KEY_GRAPHICS_COMPAT_MODE, GRAPHICS_MODE_AUTO),
        )
        set(value) {
            prefs.edit()
                .putString(KEY_GRAPHICS_COMPAT_MODE, normalizeGraphicsCompatibilityMode(value))
                .apply()
        }

    var av1VideoCodecPolicy: String
        get() = normalizeAv1VideoCodecPolicy(
            prefs.getString(KEY_AV1_VIDEO_CODEC, AV1_POLICY_HARDWARE_ONLY),
        )
        set(value) {
            prefs.edit()
                .putString(KEY_AV1_VIDEO_CODEC, normalizeAv1VideoCodecPolicy(value))
                .apply()
        }

    var appThemeValue: String?
        get() = prefs.getString(KEY_APP_THEME, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) {
                    remove(KEY_APP_THEME)
                } else {
                    putString(KEY_APP_THEME, value.trim())
                }
            }.apply()
        }

    var uiShapeStyle: UiShapeStyle
        get() = UiShapeStyle.fromPrefValue(prefs.getString(KEY_UI_SHAPE_STYLE, null))
        set(value) {
            prefs.edit().putString(KEY_UI_SHAPE_STYLE, value.prefValue).apply()
        }

    var toolbarDensity: ToolbarDensity
        get() = ToolbarDensity.fromPrefValue(prefs.getString(KEY_TOOLBAR_DENSITY, null))
        set(value) {
            prefs.edit().putString(KEY_TOOLBAR_DENSITY, value.prefValue).apply()
        }

    var showCardBorders: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CARD_BORDERS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_CARD_BORDERS, value).apply()
        }

    val uiSurfaceStyle: UiSurfaceStyle
        get() = UiSurfaceStyle(
            shapeStyle = uiShapeStyle,
            toolbarDensity = toolbarDensity,
            showBorders = showCardBorders,
        )

    var homeShowWordmark: Boolean
        get() = prefs.getBoolean(KEY_HOME_SHOW_WORDMARK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_SHOW_WORDMARK, value).apply()
        }

    var homeShowQuickChips: Boolean
        get() = prefs.getBoolean(KEY_HOME_SHOW_QUICK_CHIPS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_SHOW_QUICK_CHIPS, value).apply()
        }

    var homeShowTopSites: Boolean
        get() = prefs.getBoolean(KEY_HOME_SHOW_TOP_SITES, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HOME_SHOW_TOP_SITES, value).apply()
        }

    val homeLayoutConfig: HomeLayoutConfig
        get() = HomeLayoutConfig(
            showWordmark = homeShowWordmark,
            showQuickChips = homeShowQuickChips,
            showTopSites = homeShowTopSites,
        )

    var imageLoadingPolicy: String
        get() = when (prefs.getString(KEY_IMAGE_LOADING_POLICY, IMAGES_ALLOW_ALL)) {
            IMAGES_FIRST_PARTY -> IMAGES_FIRST_PARTY
            IMAGES_BLOCK_ALL -> IMAGES_BLOCK_ALL
            else -> IMAGES_ALLOW_ALL
        }
        set(value) {
            val normalized = when (value) {
                IMAGES_FIRST_PARTY -> IMAGES_FIRST_PARTY
                IMAGES_BLOCK_ALL -> IMAGES_BLOCK_ALL
                else -> IMAGES_ALLOW_ALL
            }
            prefs.edit().putString(KEY_IMAGE_LOADING_POLICY, normalized).apply()
        }

    var toolbarPositionValue: String
        get() = when (prefs.getString(KEY_TOOLBAR_POSITION, TOOLBAR_POSITION_TOP)) {
            TOOLBAR_POSITION_BOTTOM -> TOOLBAR_POSITION_BOTTOM
            else -> TOOLBAR_POSITION_TOP
        }
        set(value) {
            val normalized = if (value == TOOLBAR_POSITION_BOTTOM) {
                TOOLBAR_POSITION_BOTTOM
            } else {
                TOOLBAR_POSITION_TOP
            }
            prefs.edit().putString(KEY_TOOLBAR_POSITION, normalized).apply()
        }

    val isBottomToolbar: Boolean
        get() = toolbarPositionValue == TOOLBAR_POSITION_BOTTOM

    var hideToolbarOnScroll: Boolean
        get() = prefs.getBoolean(KEY_HIDE_TOOLBAR_ON_SCROLL, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HIDE_TOOLBAR_ON_SCROLL, value).apply()
        }

    var urlBarSwipeToSwitchTabs: Boolean
        get() = prefs.getBoolean(KEY_URL_BAR_SWIPE_TABS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_URL_BAR_SWIPE_TABS, value).apply()
        }

    var toolbarPullToTabTrayEnabled: Boolean
        get() = prefs.getBoolean(KEY_TOOLBAR_PULL_TAB_TRAY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_TOOLBAR_PULL_TAB_TRAY, value).apply()
        }

    var tabletTabStripEnabled: Boolean
        get() = prefs.getBoolean(KEY_TABLET_TAB_STRIP, false)
        set(value) {
            prefs.edit().putBoolean(KEY_TABLET_TAB_STRIP, value).apply()
        }

    var pullToRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_PULL_TO_REFRESH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PULL_TO_REFRESH, value).apply()
        }

    var backgroundMediaPlaybackEnabled: Boolean
        get() = prefs.getBoolean(KEY_BACKGROUND_MEDIA_PLAYBACK, false)
        set(value) {
            prefs.edit().putBoolean(KEY_BACKGROUND_MEDIA_PLAYBACK, value).apply()
        }

    var pictureInPictureEnabled: Boolean
        get() = prefs.getBoolean(KEY_PICTURE_IN_PICTURE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PICTURE_IN_PICTURE, value).apply()
        }

    var searchSuggestionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_SUGGESTIONS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SEARCH_SUGGESTIONS, value).apply()
        }

    var privateSearchSuggestionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_SUGGESTIONS_PRIVATE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SEARCH_SUGGESTIONS_PRIVATE, value).apply()
        }

    var trackingProtectionLevel: String
        get() = when (prefs.getString(KEY_TRACKING_PROTECTION, TRACKING_STANDARD)) {
            TRACKING_OFF -> TRACKING_OFF
            TRACKING_STRICT -> TRACKING_STRICT
            else -> TRACKING_STANDARD
        }
        set(value) {
            val normalized = when (value) {
                TRACKING_OFF -> TRACKING_OFF
                TRACKING_STRICT -> TRACKING_STRICT
                else -> TRACKING_STANDARD
            }
            prefs.edit().putString(KEY_TRACKING_PROTECTION, normalized).apply()
        }

    var cookiePolicy: String
        get() = when (prefs.getString(KEY_COOKIE_POLICY, COOKIE_ISOLATE_TRACKERS)) {
            COOKIE_ACCEPT_ALL -> COOKIE_ACCEPT_ALL
            COOKIE_BLOCK_THIRD_PARTY -> COOKIE_BLOCK_THIRD_PARTY
            COOKIE_BLOCK_ALL -> COOKIE_BLOCK_ALL
            else -> COOKIE_ISOLATE_TRACKERS
        }
        set(value) {
            val normalized = when (value) {
                COOKIE_ACCEPT_ALL -> COOKIE_ACCEPT_ALL
                COOKIE_BLOCK_THIRD_PARTY -> COOKIE_BLOCK_THIRD_PARTY
                COOKIE_BLOCK_ALL -> COOKIE_BLOCK_ALL
                else -> COOKIE_ISOLATE_TRACKERS
            }
            prefs.edit().putString(KEY_COOKIE_POLICY, normalized).apply()
        }

    var cookieBannerMode: String
        get() = normalizeCookieBannerMode(
            prefs.getString(KEY_COOKIE_BANNER_MODE, COOKIE_BANNER_OFF),
        )
        set(value) {
            prefs.edit()
                .putString(KEY_COOKIE_BANNER_MODE, normalizeCookieBannerMode(value))
                .apply()
        }

    var queryParameterStrippingMode: String
        get() = when (prefs.getString(KEY_QUERY_PARAM_STRIPPING, QUERY_STRIPPING_OFF)) {
            QUERY_STRIPPING_PRIVATE -> QUERY_STRIPPING_PRIVATE
            QUERY_STRIPPING_ALWAYS -> QUERY_STRIPPING_ALWAYS
            else -> QUERY_STRIPPING_OFF
        }
        set(value) {
            val normalized = when (value) {
                QUERY_STRIPPING_PRIVATE -> QUERY_STRIPPING_PRIVATE
                QUERY_STRIPPING_ALWAYS -> QUERY_STRIPPING_ALWAYS
                else -> QUERY_STRIPPING_OFF
            }
            prefs.edit().putString(KEY_QUERY_PARAM_STRIPPING, normalized).apply()
        }

    var stripTrackingOnShareEnabled: Boolean
        get() = prefs.getBoolean(KEY_STRIP_TRACKING_ON_SHARE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_STRIP_TRACKING_ON_SHARE, value).apply()
        }

    var bounceTrackingProtectionMode: String
        get() = when (prefs.getString(KEY_BOUNCE_TRACKING_PROTECTION, BOUNCE_TRACKING_OFF)) {
            BOUNCE_TRACKING_STANDBY -> BOUNCE_TRACKING_STANDBY
            BOUNCE_TRACKING_ENABLED -> BOUNCE_TRACKING_ENABLED
            else -> BOUNCE_TRACKING_OFF
        }
        set(value) {
            val normalized = when (value) {
                BOUNCE_TRACKING_STANDBY -> BOUNCE_TRACKING_STANDBY
                BOUNCE_TRACKING_ENABLED -> BOUNCE_TRACKING_ENABLED
                else -> BOUNCE_TRACKING_OFF
            }
            prefs.edit().putString(KEY_BOUNCE_TRACKING_PROTECTION, normalized).apply()
        }

    var fingerprintingProtectionMode: String
        get() = when (prefs.getString(KEY_FINGERPRINTING_PROTECTION, FPP_OFF)) {
            FPP_PRIVATE -> FPP_PRIVATE
            FPP_ALWAYS -> FPP_ALWAYS
            else -> FPP_OFF
        }
        set(value) {
            val normalized = when (value) {
                FPP_PRIVATE -> FPP_PRIVATE
                FPP_ALWAYS -> FPP_ALWAYS
                else -> FPP_OFF
            }
            prefs.edit().putString(KEY_FINGERPRINTING_PROTECTION, normalized).apply()
        }

    var resistFingerprintingEnabled: Boolean
        get() = prefs.getBoolean(KEY_RESIST_FINGERPRINTING, false)
        set(value) {
            prefs.edit().putBoolean(KEY_RESIST_FINGERPRINTING, value).apply()
        }

    var defaultJavascriptEnabled: Boolean
        get() = prefs.getBoolean(KEY_DEFAULT_JAVASCRIPT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_DEFAULT_JAVASCRIPT, value).apply()
        }

    var hardenedJsNoJitEnabled: Boolean
        get() = prefs.getBoolean(KEY_HARDENED_JS_NO_JIT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_HARDENED_JS_NO_JIT, value).apply()
        }

    var httpsOnlyMode: String
        get() = when (prefs.getString(KEY_HTTPS_ONLY_MODE, HTTPS_ONLY_OFF)) {
            HTTPS_ONLY_PRIVATE -> HTTPS_ONLY_PRIVATE
            HTTPS_ONLY_ALWAYS -> HTTPS_ONLY_ALWAYS
            else -> HTTPS_ONLY_OFF
        }
        set(value) {
            val normalized = when (value) {
                HTTPS_ONLY_PRIVATE -> HTTPS_ONLY_PRIVATE
                HTTPS_ONLY_ALWAYS -> HTTPS_ONLY_ALWAYS
                else -> HTTPS_ONLY_OFF
            }
            prefs.edit().putString(KEY_HTTPS_ONLY_MODE, normalized).apply()
        }

    var safeBrowsingEnabled: Boolean
        get() = prefs.getBoolean(KEY_SAFE_BROWSING, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SAFE_BROWSING, value).apply()
        }

    var safeBrowsingRealTimeEnabled: Boolean
        get() = prefs.getBoolean(KEY_SAFE_BROWSING_REALTIME, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SAFE_BROWSING_REALTIME, value).apply()
        }

    var dohMode: String
        get() = when (prefs.getString(KEY_DOH_MODE, DOH_MODE_OFF)) {
            DOH_MODE_FIRST -> DOH_MODE_FIRST
            DOH_MODE_ONLY -> DOH_MODE_ONLY
            DOH_MODE_DISABLED -> DOH_MODE_DISABLED
            else -> DOH_MODE_OFF
        }
        set(value) {
            val normalized = when (value) {
                DOH_MODE_FIRST -> DOH_MODE_FIRST
                DOH_MODE_ONLY -> DOH_MODE_ONLY
                DOH_MODE_DISABLED -> DOH_MODE_DISABLED
                else -> DOH_MODE_OFF
            }
            prefs.edit().putString(KEY_DOH_MODE, normalized).apply()
        }

    var dohProvider: String
        get() = when (prefs.getString(KEY_DOH_PROVIDER, DOH_PROVIDER_QUAD9)) {
            DOH_PROVIDER_CLOUDFLARE -> DOH_PROVIDER_CLOUDFLARE
            DOH_PROVIDER_CLOUDFLARE_SECURITY -> DOH_PROVIDER_CLOUDFLARE_SECURITY
            DOH_PROVIDER_ADGUARD -> DOH_PROVIDER_ADGUARD
            DOH_PROVIDER_CUSTOM -> DOH_PROVIDER_CUSTOM
            else -> DOH_PROVIDER_QUAD9
        }
        set(value) {
            val normalized = when (value) {
                DOH_PROVIDER_CLOUDFLARE -> DOH_PROVIDER_CLOUDFLARE
                DOH_PROVIDER_CLOUDFLARE_SECURITY -> DOH_PROVIDER_CLOUDFLARE_SECURITY
                DOH_PROVIDER_ADGUARD -> DOH_PROVIDER_ADGUARD
                DOH_PROVIDER_CUSTOM -> DOH_PROVIDER_CUSTOM
                else -> DOH_PROVIDER_QUAD9
            }
            prefs.edit().putString(KEY_DOH_PROVIDER, normalized).apply()
        }

    var dohCustomUri: String
        get() = normalizeCustomDohUri(prefs.getString(KEY_DOH_CUSTOM_URI, "")).orEmpty()
        set(value) {
            val normalized = if (value.isBlank()) "" else normalizeCustomDohUri(value).orEmpty()
            prefs.edit().putString(KEY_DOH_CUSTOM_URI, normalized).apply()
        }

    var dohExcludedDomainsRaw: String
        get() = prefs.getString(KEY_DOH_EXCLUDED_DOMAINS, "").orEmpty()
        set(value) {
            val formatted = formatDohExcludedDomains(parseDohExcludedDomains(value))
            prefs.edit().putString(KEY_DOH_EXCLUDED_DOMAINS, formatted).apply()
        }

    var dohExcludedDomains: List<String>
        get() = parseDohExcludedDomains(dohExcludedDomainsRaw)
        set(value) {
            dohExcludedDomainsRaw = formatDohExcludedDomains(value)
        }

    var proxyMode: String
        get() = ProxyConfig.normalizeMode(prefs.getString(KEY_PROXY_MODE, ProxyConfig.MODE_SYSTEM))
        set(value) {
            prefs.edit().putString(KEY_PROXY_MODE, ProxyConfig.normalizeMode(value)).apply()
        }

    var proxyHost: String
        get() = ProxyConfig.normalizeHost(prefs.getString(KEY_PROXY_HOST, "")).orEmpty()
        set(value) {
            val normalized = if (value.isBlank()) "" else ProxyConfig.normalizeHost(value).orEmpty()
            prefs.edit().putString(KEY_PROXY_HOST, normalized).apply()
        }

    var proxyPort: Int
        get() = prefs.getString(KEY_PROXY_PORT, "").let { ProxyConfig.parsePort(it) ?: 0 }
        set(value) {
            val stored = if (value in ProxyConfig.MIN_PORT..ProxyConfig.MAX_PORT) value.toString() else ""
            prefs.edit().putString(KEY_PROXY_PORT, stored).apply()
        }

    var proxyNoProxyFor: String
        get() = ProxyConfig.formatBypassList(prefs.getString(KEY_PROXY_NO_PROXY, ""))
        set(value) {
            prefs.edit().putString(KEY_PROXY_NO_PROXY, ProxyConfig.formatBypassList(value)).apply()
        }

    val proxyConfig: ProxyConfig
        get() = ProxyConfig(
            mode = proxyMode,
            host = proxyHost,
            port = proxyPort,
            noProxyFor = proxyNoProxyFor,
        )

    var globalPrivacyControlEnabled: Boolean
        get() = prefs.getBoolean(KEY_GLOBAL_PRIVACY_CONTROL, true)
        set(value) {
            prefs.edit().putBoolean(KEY_GLOBAL_PRIVACY_CONTROL, value).apply()
        }

    var sendDoNotTrackEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEND_DNT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SEND_DNT, value).apply()
        }

    var privateFlagSecureEnabled: Boolean
        get() = prefs.getBoolean(KEY_PRIVATE_FLAG_SECURE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PRIVATE_FLAG_SECURE, value).apply()
        }

    var privateAutoCloseMode: String
        get() = when (prefs.getString(KEY_PRIVATE_AUTO_CLOSE, PRIVATE_AUTO_CLOSE_OFF)) {
            PRIVATE_AUTO_CLOSE_SCREEN_OFF -> PRIVATE_AUTO_CLOSE_SCREEN_OFF
            PRIVATE_AUTO_CLOSE_5M -> PRIVATE_AUTO_CLOSE_5M
            PRIVATE_AUTO_CLOSE_15M -> PRIVATE_AUTO_CLOSE_15M
            else -> PRIVATE_AUTO_CLOSE_OFF
        }
        set(value) {
            prefs.edit().putString(KEY_PRIVATE_AUTO_CLOSE, value).apply()
        }

    var lockPrivateAndBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCK_PRIVATE_AND_BACKUP, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LOCK_PRIVATE_AND_BACKUP, value).apply()
        }

    var webrtcPolicy: String
        get() = when (prefs.getString(KEY_WEBRTC_POLICY, WEBRTC_ENABLED)) {
            WEBRTC_NO_NON_PROXIED_UDP -> WEBRTC_NO_NON_PROXIED_UDP
            WEBRTC_DISABLED -> WEBRTC_DISABLED
            else -> WEBRTC_ENABLED
        }
        set(value) {
            val normalized = when (value) {
                WEBRTC_NO_NON_PROXIED_UDP -> WEBRTC_NO_NON_PROXIED_UDP
                WEBRTC_DISABLED -> WEBRTC_DISABLED
                else -> WEBRTC_ENABLED
            }
            prefs.edit().putString(KEY_WEBRTC_POLICY, normalized).apply()
        }

    var refererTrimmingPolicy: String
        get() = when (prefs.getString(KEY_REFERER_TRIMMING, REFERER_FULL)) {
            REFERER_STRIP_QUERY -> REFERER_STRIP_QUERY
            REFERER_ORIGIN_ONLY -> REFERER_ORIGIN_ONLY
            else -> REFERER_FULL
        }
        set(value) {
            val normalized = when (value) {
                REFERER_STRIP_QUERY -> REFERER_STRIP_QUERY
                REFERER_ORIGIN_ONLY -> REFERER_ORIGIN_ONLY
                else -> REFERER_FULL
            }
            prefs.edit().putString(KEY_REFERER_TRIMMING, normalized).apply()
        }

    var clearDataOnQuitEnabled: Boolean
        get() = prefs.getBoolean(KEY_CLEAR_ON_QUIT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_CLEAR_ON_QUIT, value).apply()
        }

    var customDownloadFolderUri: String?
        get() = prefs.getString(KEY_DOWNLOAD_FOLDER_URI, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            val cleaned = value?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) {
                prefs.edit().remove(KEY_DOWNLOAD_FOLDER_URI).apply()
            } else {
                prefs.edit().putString(KEY_DOWNLOAD_FOLDER_URI, cleaned).apply()
            }
        }

    var customDownloadFolderLabel: String?
        get() = prefs.getString(KEY_DOWNLOAD_FOLDER_LABEL, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) {
            val cleaned = value?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) {
                prefs.edit().remove(KEY_DOWNLOAD_FOLDER_LABEL).apply()
            } else {
                prefs.edit().putString(KEY_DOWNLOAD_FOLDER_LABEL, cleaned).apply()
            }
        }

    fun clearCustomDownloadFolder() {
        prefs.edit()
            .remove(KEY_DOWNLOAD_FOLDER_URI)
            .remove(KEY_DOWNLOAD_FOLDER_LABEL)
            .apply()
    }

    var cachedInstalledExtensionsJson: String?
        get() = prefs.getString(KEY_CACHED_INSTALLED_EXTENSIONS, null)?.takeIf { it.isNotBlank() }
        set(value) {
            if (value.isNullOrBlank()) {
                prefs.edit().remove(KEY_CACHED_INSTALLED_EXTENSIONS).apply()
            } else {
                prefs.edit().putString(KEY_CACHED_INSTALLED_EXTENSIONS, value).apply()
            }
        }

    var showBurnSessionAction: Boolean
        get() = prefs.getBoolean(KEY_SHOW_BURN_SESSION, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_BURN_SESSION, value).apply()
        }

    fun applyPrivacyProfileSpec(spec: PrivacyProfile.ProfileSpec) {
        val editor = prefs.edit()
            .putString(KEY_TRACKING_PROTECTION, spec.trackingProtectionLevel)
            .putString(KEY_COOKIE_POLICY, spec.cookiePolicy)
            .putString(KEY_COOKIE_BANNER_MODE, spec.cookieBannerMode)
            .putString(KEY_QUERY_PARAM_STRIPPING, spec.queryParameterStrippingMode)
            .putString(KEY_BOUNCE_TRACKING_PROTECTION, spec.bounceTrackingProtectionMode)
            .putString(KEY_FINGERPRINTING_PROTECTION, spec.fingerprintingProtectionMode)
            .putString(KEY_HTTPS_ONLY_MODE, spec.httpsOnlyMode)
            .putBoolean(KEY_GLOBAL_PRIVACY_CONTROL, spec.globalPrivacyControlEnabled)
            .putBoolean(KEY_PRIVATE_FLAG_SECURE, spec.privateFlagSecureEnabled)
            .putString(KEY_WEBRTC_POLICY, spec.webrtcPolicy)
            .putString(KEY_REFERER_TRIMMING, spec.refererTrimmingPolicy)
            .putBoolean(KEY_CLEAR_ON_QUIT, spec.clearDataOnQuitEnabled)
        spec.clearOnQuitCategories?.let { categories ->
            editor.putStringSet(KEY_CLEAR_ON_QUIT_CATEGORIES, categories.toSet())
        }
        editor.apply()
    }

    var clearOnQuitCategories: Set<String>
        get() = prefs.getStringSet(KEY_CLEAR_ON_QUIT_CATEGORIES, DEFAULT_CLEAR_ON_QUIT_CATEGORIES)
            ?.toSet()
            ?: DEFAULT_CLEAR_ON_QUIT_CATEGORIES
        set(value) {
            prefs.edit().putStringSet(KEY_CLEAR_ON_QUIT_CATEGORIES, value.toSet()).apply()
        }

    var automaticFontSizing: Boolean
        get() = prefs.getBoolean(KEY_AUTOMATIC_FONT_SIZING, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTOMATIC_FONT_SIZING, value).apply()
        }

    var fontSizePercent: Int
        get() = prefs.getInt(KEY_FONT_SIZE_PERCENT, DEFAULT_FONT_SIZE_PERCENT)
            .coerceIn(MIN_FONT_SIZE_PERCENT, MAX_FONT_SIZE_PERCENT)
        set(value) {
            val clamped = value.coerceIn(MIN_FONT_SIZE_PERCENT, MAX_FONT_SIZE_PERCENT)
            prefs.edit().putInt(KEY_FONT_SIZE_PERCENT, clamped).apply()
        }

    val fontSizeFactor: Float
        get() = fontSizePercent / 100f

    var openLinksInAppsPolicy: String
        get() = when (prefs.getString(KEY_OPEN_LINKS_IN_APPS, OPEN_LINKS_ASK)) {
            OPEN_LINKS_NEVER -> OPEN_LINKS_NEVER
            else -> OPEN_LINKS_ASK
        }
        set(value) {
            val normalized = if (value == OPEN_LINKS_NEVER) OPEN_LINKS_NEVER else OPEN_LINKS_ASK
            prefs.edit().putString(KEY_OPEN_LINKS_IN_APPS, normalized).apply()
        }

    val allowOpenLinksInApps: Boolean
        get() = openLinksInAppsPolicy != OPEN_LINKS_NEVER

    var remoteDebuggingEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMOTE_DEBUGGING, false)
        set(value) {
            prefs.edit().putBoolean(KEY_REMOTE_DEBUGGING, value).apply()
        }

    fun clearOnQuitOptions(): ClearDataOptions = toClearDataOptions(clearOnQuitCategories)

    fun getSitePermissionPolicy(type: SitePermissionType): SitePermissionPolicy {
        val raw = prefs.getString(type.prefKey, type.defaultPolicy.prefValue)
        val parsed = SitePermissionPolicy.fromPrefValue(raw, type.defaultPolicy)
        return if (!type.allowSilentGlobalAllow && parsed == SitePermissionPolicy.ALLOW) {
            SitePermissionPolicy.ASK
        } else {
            parsed
        }
    }

    fun hasExplicitAutoplayPolicy(): Boolean = prefs.contains(KEY_AUTOPLAY_POLICY)

    var autoplayPolicy: AutoplayPolicy
        get() {
            val raw = prefs.getString(KEY_AUTOPLAY_POLICY, null)
            if (raw != null) {
                return AutoplayPolicy.fromPrefValue(raw)
            }
            val audibleAllowed =
                getSitePermissionPolicy(SitePermissionType.AUTOPLAY_AUDIBLE) == SitePermissionPolicy.ALLOW
            val inaudibleAllowed =
                getSitePermissionPolicy(SitePermissionType.AUTOPLAY_INAUDIBLE) != SitePermissionPolicy.BLOCK
            return AutoplayPolicy.fromPermissions(audibleAllowed, inaudibleAllowed)
        }
        set(value) {
            prefs.edit()
                .putString(KEY_AUTOPLAY_POLICY, value.prefValue)
                .putString(
                    SitePermissionType.AUTOPLAY_AUDIBLE.prefKey,
                    if (value.audibleAllowed) SitePermissionPolicy.ALLOW.prefValue else SitePermissionPolicy.BLOCK.prefValue,
                )
                .putString(
                    SitePermissionType.AUTOPLAY_INAUDIBLE.prefKey,
                    if (value.inaudibleAllowed) SitePermissionPolicy.ALLOW.prefValue else SitePermissionPolicy.BLOCK.prefValue,
                )
                .apply()
        }

    fun setSitePermissionPolicy(type: SitePermissionType, policy: SitePermissionPolicy) {
        val effective = if (!type.allowSilentGlobalAllow && policy == SitePermissionPolicy.ALLOW) {
            SitePermissionPolicy.ASK
        } else {
            policy
        }
        prefs.edit().apply {
            putString(type.prefKey, effective.prefValue)
            if (type == SitePermissionType.AUTOPLAY_AUDIBLE ||
                type == SitePermissionType.AUTOPLAY_INAUDIBLE
            ) {
                remove(KEY_AUTOPLAY_POLICY)
            }
        }.apply()
    }

    var readerTheme: ReaderTheme
        get() = ReaderTheme.fromPrefValue(prefs.getString(KEY_READER_THEME, ReaderTheme.LIGHT.prefValue))
        set(value) {
            prefs.edit().putString(KEY_READER_THEME, value.prefValue).apply()
        }

    val explicitReaderTheme: ReaderTheme?
        get() = prefs.getString(KEY_READER_THEME, null)
            ?.takeIf { it.isNotBlank() }
            ?.let { ReaderTheme.fromPrefValue(it) }

    fun clearExplicitReaderTheme() {
        prefs.edit().remove(KEY_READER_THEME).apply()
    }

    fun effectiveReaderAppearance(isAppPaletteDark: Boolean): ReaderAppearance = ReaderAppearance(
        theme = io.github.word_sys.corsac.extensions.ReaderModeController.resolveEffectiveReaderTheme(
            explicitTheme = explicitReaderTheme,
            isAppPaletteDark = isAppPaletteDark,
        ),
        font = readerFont,
        fontSizePx = readerFontSizePx,
    )

    var readerFont: ReaderFont
        get() = ReaderFont.fromPrefValue(prefs.getString(KEY_READER_FONT, ReaderFont.SANS_SERIF.prefValue))
        set(value) {
            prefs.edit().putString(KEY_READER_FONT, value.prefValue).apply()
        }

    var readerFontSizePx: Int
        get() = prefs.getInt(KEY_READER_FONT_SIZE_PX, DEFAULT_READER_FONT_SIZE_PX)
            .coerceIn(MIN_READER_FONT_SIZE_PX, MAX_READER_FONT_SIZE_PX)
        set(value) {
            val clamped = value.coerceIn(MIN_READER_FONT_SIZE_PX, MAX_READER_FONT_SIZE_PX)
            prefs.edit().putInt(KEY_READER_FONT_SIZE_PX, clamped).apply()
        }

    val readerAppearance: ReaderAppearance
        get() = ReaderAppearance(
            theme = readerTheme,
            font = readerFont,
            fontSizePx = readerFontSizePx,
        )

    fun togglePinnedExtension(extensionId: String): Boolean {
        return if (pinnedExtensionId == extensionId) {
            pinnedExtensionId = null
            false
        } else {
            pinnedExtensionId = extensionId
            true
        }
    }

    companion object {
        const val KEY_PINNED_EXTENSION_ID = "pinned_extension_id"
        const val KEY_READER_THEME = "reader_theme"
        const val KEY_READER_FONT = "reader_font"
        const val KEY_READER_FONT_SIZE_PX = "reader_font_size_px"
        const val KEY_APP_THEME = "pref_app_theme"
        const val KEY_WEB_COLOR_SCHEME = "pref_web_color_scheme"
        const val KEY_UI_SHAPE_STYLE = "pref_ui_shape_style"
        const val KEY_TOOLBAR_DENSITY = "pref_toolbar_density"
        const val KEY_SHOW_CARD_BORDERS = "pref_show_card_borders"
        const val KEY_HOMEPAGE_URL = "pref_homepage_url"
        const val KEY_RESTORE_TABS_ON_STARTUP = "pref_restore_tabs_on_startup"
        const val KEY_IDLE_TAB_SLEEP = "pref_idle_tab_sleep"
        const val IDLE_SLEEP_OFF = "off"
        const val IDLE_SLEEP_15M = "15m"
        const val IDLE_SLEEP_1H = "1h"
        const val IDLE_SLEEP_6H = "6h"
        const val KEY_BLOCK_WEB_FONTS = "pref_block_web_fonts"
        const val KEY_REDUCE_VISUAL_EFFECTS = "pref_reduce_visual_effects"
        const val KEY_ENGINE_PERFORMANCE_MODE = "pref_engine_performance_mode"
        const val PERF_MODE_AUTO = "auto"
        const val PERF_MODE_BALANCED = "balanced"
        const val PERF_MODE_MAX_SPEED = "max_speed"
        const val PERF_MODE_LOW_MEMORY = "low_memory"
        const val PERF_MODE_ULTRA_LOW_MEMORY = "ultra_low_memory"
        const val KEY_GRAPHICS_COMPAT_MODE = "pref_graphics_compat_mode"
        const val GRAPHICS_MODE_AUTO = "auto"
        const val GRAPHICS_MODE_HARDWARE = "hardware"
        const val GRAPHICS_MODE_SOFTWARE = "software"
        const val KEY_AV1_VIDEO_CODEC = "pref_av1_video_codec"
        const val AV1_POLICY_HARDWARE_ONLY = "hardware_only"
        const val AV1_POLICY_ALWAYS = "always"
        const val KEY_IMAGE_LOADING_POLICY = "pref_image_loading_policy"

        fun normalizeAv1VideoCodecPolicy(raw: String?): String =
            if (raw == AV1_POLICY_ALWAYS) AV1_POLICY_ALWAYS else AV1_POLICY_HARDWARE_ONLY

        fun normalizeEnginePerformanceMode(raw: String?): String = when (raw) {
            PERF_MODE_BALANCED -> PERF_MODE_BALANCED
            PERF_MODE_MAX_SPEED -> PERF_MODE_MAX_SPEED
            PERF_MODE_LOW_MEMORY -> PERF_MODE_LOW_MEMORY
            PERF_MODE_ULTRA_LOW_MEMORY -> PERF_MODE_ULTRA_LOW_MEMORY
            else -> PERF_MODE_AUTO
        }

        fun normalizeGraphicsCompatibilityMode(raw: String?): String = when (raw) {
            GRAPHICS_MODE_HARDWARE -> GRAPHICS_MODE_HARDWARE
            GRAPHICS_MODE_SOFTWARE -> GRAPHICS_MODE_SOFTWARE
            else -> GRAPHICS_MODE_AUTO
        }
        const val IMAGES_ALLOW_ALL = "allow_all"
        const val IMAGES_FIRST_PARTY = "first_party"
        const val IMAGES_BLOCK_ALL = "block_all"

        fun idleTabSleepTimeoutMs(mode: String): Long = when (mode) {
            IDLE_SLEEP_15M -> 15L * 60_000L
            IDLE_SLEEP_1H -> 60L * 60_000L
            IDLE_SLEEP_6H -> 6L * 60L * 60_000L
            else -> 0L
        }
        const val KEY_TOOLBAR_POSITION = "pref_toolbar_position"
        const val KEY_HIDE_TOOLBAR_ON_SCROLL = "pref_hide_toolbar_on_scroll"
        const val KEY_URL_BAR_SWIPE_TABS = "pref_url_bar_swipe_tabs"
        const val KEY_TOOLBAR_PULL_TAB_TRAY = "pref_toolbar_pull_tab_tray"
        const val KEY_TABLET_TAB_STRIP = "pref_tablet_tab_strip"
        const val KEY_PULL_TO_REFRESH = "pref_pull_to_refresh"
        const val KEY_BACKGROUND_MEDIA_PLAYBACK = "pref_background_media_playback"
        const val KEY_PICTURE_IN_PICTURE = "pref_picture_in_picture"
        const val KEY_HOME_SHOW_WORDMARK = "pref_home_show_wordmark"
        const val KEY_HOME_SHOW_QUICK_CHIPS = "pref_home_show_quick_chips"
        const val KEY_HOME_SHOW_TOP_SITES = "pref_home_show_top_sites"
        const val KEY_SEARCH_SUGGESTIONS = "pref_search_suggestions"
        const val KEY_SEARCH_SUGGESTIONS_PRIVATE = "pref_search_suggestions_private"
        const val KEY_TRACKING_PROTECTION = "pref_tracking_protection"
        const val KEY_COOKIE_POLICY = "pref_cookie_policy"
        const val KEY_COOKIE_BANNER_MODE = "pref_cookie_banner_mode"
        const val KEY_QUERY_PARAM_STRIPPING = "pref_query_param_stripping"
        const val KEY_STRIP_TRACKING_ON_SHARE = "pref_strip_tracking_on_share"
        const val KEY_BOUNCE_TRACKING_PROTECTION = "pref_bounce_tracking_protection"
        const val KEY_FINGERPRINTING_PROTECTION = "pref_fingerprinting_protection"
        const val KEY_RESIST_FINGERPRINTING = "pref_resist_fingerprinting"
        const val KEY_DEFAULT_JAVASCRIPT = "pref_default_javascript"
        const val KEY_AUTOPLAY_POLICY = "pref_autoplay_policy"
        const val KEY_HARDENED_JS_NO_JIT = "pref_hardened_js_no_jit"
        const val KEY_HTTPS_ONLY_MODE = "pref_https_only_mode"
        const val KEY_SAFE_BROWSING = "pref_safe_browsing"
        const val KEY_SAFE_BROWSING_REALTIME = "pref_safe_browsing_realtime"
        const val KEY_DOH_MODE = "pref_doh_mode"
        const val KEY_DOH_PROVIDER = "pref_doh_provider"
        const val KEY_DOH_CUSTOM_URI = "pref_doh_custom_uri"
        const val KEY_DOH_EXCLUDED_DOMAINS = "pref_doh_excluded_domains"
        const val KEY_PROXY_MODE = "pref_proxy_mode"
        const val KEY_PROXY_HOST = "pref_proxy_host"
        const val KEY_PROXY_PORT = "pref_proxy_port"
        const val KEY_PROXY_NO_PROXY = "pref_proxy_no_proxy"
        const val KEY_GLOBAL_PRIVACY_CONTROL = "pref_global_privacy_control"
        const val KEY_SEND_DNT = "pref_send_dnt"
        const val KEY_PRIVATE_FLAG_SECURE = "pref_private_flag_secure"
        const val KEY_PRIVATE_AUTO_CLOSE = "pref_private_auto_close"
        const val PRIVATE_AUTO_CLOSE_OFF = "off"
        const val PRIVATE_AUTO_CLOSE_SCREEN_OFF = "screen_off"
        const val PRIVATE_AUTO_CLOSE_5M = "5m"
        const val PRIVATE_AUTO_CLOSE_15M = "15m"
        const val KEY_LOCK_PRIVATE_AND_BACKUP = "pref_lock_private_and_backup"
        const val KEY_WEBRTC_POLICY = "pref_webrtc_policy"
        const val KEY_REFERER_TRIMMING = "pref_referer_trimming"
        const val KEY_CLEAR_ON_QUIT = "pref_clear_on_quit"
        const val KEY_SHOW_BURN_SESSION = "pref_show_burn_session"
        const val KEY_PRIVACY_PROFILE = "pref_privacy_profile"
        const val KEY_CLEAR_ON_QUIT_CATEGORIES = "pref_clear_on_quit_categories"
        const val KEY_AUTOMATIC_FONT_SIZING = "pref_automatic_font_sizing"
        const val KEY_FONT_SIZE_PERCENT = "pref_font_size_percent"
        const val KEY_OPEN_LINKS_IN_APPS = "pref_open_links_in_apps"
        const val KEY_REMOTE_DEBUGGING = "pref_remote_debugging"
        const val KEY_DOWNLOAD_FOLDER_URI = "pref_download_folder_uri"
        const val KEY_DOWNLOAD_FOLDER_LABEL = "pref_download_folder_label"
        const val KEY_CACHED_INSTALLED_EXTENSIONS = "pref_cached_installed_extensions"
        val RUNTIME_SETTING_KEYS: Set<String> = setOf(
            KEY_TRACKING_PROTECTION,
            KEY_COOKIE_POLICY,
            KEY_COOKIE_BANNER_MODE,
            KEY_QUERY_PARAM_STRIPPING,
            KEY_BOUNCE_TRACKING_PROTECTION,
            KEY_FINGERPRINTING_PROTECTION,
            KEY_RESIST_FINGERPRINTING,
            KEY_HTTPS_ONLY_MODE,
            KEY_SAFE_BROWSING,
            KEY_SAFE_BROWSING_REALTIME,
            KEY_DOH_MODE,
            KEY_DOH_PROVIDER,
            KEY_DOH_CUSTOM_URI,
            KEY_DOH_EXCLUDED_DOMAINS,
            KEY_GLOBAL_PRIVACY_CONTROL,
            KEY_SEND_DNT,
            KEY_WEBRTC_POLICY,
            KEY_REFERER_TRIMMING,
            KEY_WEB_COLOR_SCHEME,
            KEY_AUTOMATIC_FONT_SIZING,
            KEY_FONT_SIZE_PERCENT,
            KEY_REMOTE_DEBUGGING,
        )
        val BROWSER_CHROME_KEYS: Set<String> = setOf(
            KEY_TOOLBAR_POSITION,
            KEY_HIDE_TOOLBAR_ON_SCROLL,
            KEY_URL_BAR_SWIPE_TABS,
            KEY_TOOLBAR_PULL_TAB_TRAY,
            KEY_TABLET_TAB_STRIP,
            KEY_PULL_TO_REFRESH,
            KEY_BACKGROUND_MEDIA_PLAYBACK,
            KEY_PRIVATE_FLAG_SECURE,
            KEY_HOME_SHOW_WORDMARK,
            KEY_HOME_SHOW_QUICK_CHIPS,
            KEY_HOME_SHOW_TOP_SITES,
        )
        const val MIN_FONT_SIZE_PERCENT = 75
        const val MAX_FONT_SIZE_PERCENT = 200
        const val DEFAULT_FONT_SIZE_PERCENT = 100
        const val OPEN_LINKS_ASK = "ask"
        const val OPEN_LINKS_NEVER = "never"
        const val TRACKING_OFF = "off"
        const val TRACKING_STANDARD = "standard"
        const val TRACKING_STRICT = "strict"
        const val COOKIE_ACCEPT_ALL = "accept_all"
        const val COOKIE_ISOLATE_TRACKERS = "isolate_trackers"
        const val COOKIE_BLOCK_THIRD_PARTY = "block_third_party"
        const val COOKIE_BLOCK_ALL = "block_all"
        const val COOKIE_BANNER_OFF = "off"
        const val COOKIE_BANNER_REJECT = "reject"
        const val COOKIE_BANNER_REJECT_OR_ACCEPT = "reject_or_accept"

        fun normalizeCookieBannerMode(raw: String?): String = when (raw) {
            COOKIE_BANNER_REJECT -> COOKIE_BANNER_REJECT
            COOKIE_BANNER_REJECT_OR_ACCEPT -> COOKIE_BANNER_REJECT_OR_ACCEPT
            else -> COOKIE_BANNER_OFF
        }
        const val QUERY_STRIPPING_OFF = "off"
        const val QUERY_STRIPPING_PRIVATE = "private_only"
        const val QUERY_STRIPPING_ALWAYS = "always"
        const val BOUNCE_TRACKING_OFF = "off"
        const val BOUNCE_TRACKING_STANDBY = "standby"
        const val BOUNCE_TRACKING_ENABLED = "enabled"
        const val FPP_OFF = "off"
        const val FPP_PRIVATE = "private_only"
        const val FPP_ALWAYS = "always"
        const val HTTPS_ONLY_OFF = "off"
        const val HTTPS_ONLY_PRIVATE = "private_only"
        const val HTTPS_ONLY_ALWAYS = "always"
        const val WEBRTC_ENABLED = "enabled"
        const val WEBRTC_NO_NON_PROXIED_UDP = "no_non_proxied_udp"
        const val WEBRTC_DISABLED = "disabled"
        const val REFERER_FULL = "full"
        const val REFERER_STRIP_QUERY = "strip_query"
        const val REFERER_ORIGIN_ONLY = "origin_only"
        const val DOH_MODE_OFF = "off"
        const val DOH_MODE_FIRST = "first"
        const val DOH_MODE_ONLY = "only"
        const val DOH_MODE_DISABLED = "disabled"
        const val DOH_PROVIDER_QUAD9 = "quad9"
        const val DOH_PROVIDER_CLOUDFLARE = "cloudflare"
        const val DOH_PROVIDER_CLOUDFLARE_SECURITY = "cloudflare_security"
        const val DOH_PROVIDER_ADGUARD = "adguard"
        const val DOH_PROVIDER_CUSTOM = "custom"
        const val DOH_URL_QUAD9 = "https://dns.quad9.net/dns-query"
        const val DOH_URL_CLOUDFLARE = "https://cloudflare-dns.com/dns-query"
        const val DOH_URL_CLOUDFLARE_SECURITY = "https://security.cloudflare-dns.com/dns-query"
        const val DOH_URL_ADGUARD = "https://dns.adguard-dns.com/dns-query"
        private val DOH_DOMAIN_SPLIT_REGEX = Regex("[\\s,;]+")
        private val DOH_DOMAIN_VALID_REGEX =
            Regex("^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)*$")

        fun normalizeCustomDohUri(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
            val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = parsed.scheme ?: return null
            if (!scheme.equals("https", ignoreCase = true)) return null
            if (parsed.host.isNullOrBlank()) return null
            return if (scheme == "https") {
                trimmed
            } else {
                "https" + trimmed.substring(scheme.length)
            }
        }

        fun resolveDohUri(provider: String, customUri: String?): String = when (provider) {
            DOH_PROVIDER_CLOUDFLARE -> DOH_URL_CLOUDFLARE
            DOH_PROVIDER_CLOUDFLARE_SECURITY -> DOH_URL_CLOUDFLARE_SECURITY
            DOH_PROVIDER_ADGUARD -> DOH_URL_ADGUARD
            DOH_PROVIDER_CUSTOM -> normalizeCustomDohUri(customUri).orEmpty()
            else -> DOH_URL_QUAD9
        }

        fun parseDohExcludedDomains(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            val result = LinkedHashSet<String>()
            for (token in raw.split(DOH_DOMAIN_SPLIT_REGEX)) {
                val cleaned = token.trim().trim('.').lowercase(Locale.ROOT)
                if (cleaned.isNotEmpty() && DOH_DOMAIN_VALID_REGEX.matches(cleaned)) {
                    result.add(cleaned)
                }
            }
            return result.toList()
        }

        fun formatDohExcludedDomains(domains: List<String>): String =
            domains.joinToString(", ")
        const val CLEAR_CAT_OPEN_TABS = "open_tabs"
        const val CLEAR_CAT_HISTORY = "browsing_history"
        const val CLEAR_CAT_COOKIES = "cookies"
        const val CLEAR_CAT_CACHE = "cache"
        const val CLEAR_CAT_SITE_PERMISSIONS = "site_permissions"
        const val CLEAR_CAT_DOWNLOADS = "downloads"
        val DEFAULT_CLEAR_ON_QUIT_CATEGORIES: Set<String> = setOf(
            CLEAR_CAT_HISTORY,
            CLEAR_CAT_COOKIES,
            CLEAR_CAT_CACHE,
        )

        fun toClearDataOptions(categories: Set<String>): ClearDataOptions {
            val clearTabs = CLEAR_CAT_OPEN_TABS in categories
            val clearCookies = CLEAR_CAT_COOKIES in categories
            val clearCache = CLEAR_CAT_CACHE in categories
            return ClearDataOptions(
                openTabs = clearTabs,
                closedTabs = clearTabs,
                browsingHistory = CLEAR_CAT_HISTORY in categories,
                cookies = clearCookies,
                domStorages = clearCookies,
                authSessions = clearCookies,
                cache = clearCache,
                imageCache = clearCache,
                siteSettings = CLEAR_CAT_SITE_PERMISSIONS in categories,
                downloads = CLEAR_CAT_DOWNLOADS in categories,
                favicons = clearCache,
            )
        }
        const val DEFAULT_HOMEPAGE_URL = "about:home"
        const val TOOLBAR_POSITION_TOP = "top"
        const val TOOLBAR_POSITION_BOTTOM = "bottom"
        const val MIN_READER_FONT_SIZE_PX = 12
        const val MAX_READER_FONT_SIZE_PX = 28
        const val DEFAULT_READER_FONT_SIZE_PX = 18
        const val READER_FONT_STEP_PX = 2

        fun normalizeHomepageUrl(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.equals(DEFAULT_HOMEPAGE_URL, ignoreCase = true)) {
                return DEFAULT_HOMEPAGE_URL
            }
            val lower = trimmed.lowercase(java.util.Locale.ROOT)
            if (lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("about:")
            ) {
                return trimmed
            }
            if (trimmed.contains("://")) {
                return DEFAULT_HOMEPAGE_URL
            }
            val schemeIndex = trimmed.indexOf(':')
            if (schemeIndex > 0) {
                val prefix = lower.substring(0, schemeIndex)
                val looksLikeScheme = prefix.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
                val remainder = trimmed.substring(schemeIndex + 1)
                val looksLikePort = remainder.takeWhile { it != '/' && it != '?' && it != '#' }.all { it.isDigit() } &&
                    remainder.isNotEmpty() && remainder[0].isDigit()
                if (looksLikeScheme && !looksLikePort) {
                    return DEFAULT_HOMEPAGE_URL
                }
            }
            return "https://$trimmed"
        }

        private val prefsIoExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "CorsacPrefsIO").apply {
                isDaemon = true
            }
        }

        // Warm only the theme preference synchronously; load secondary stores off the critical path.
        fun preloadDefaultPrefsOnIo(context: Context) {
            val appContext = context.applicationContext
            runCatching {
                prefsIoExecutor.submit {
                    val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
                    val appTheme = prefs.getString(KEY_APP_THEME, null)
                    if (appTheme == null) {
                        appContext.getSharedPreferences(
                            io.github.word_sys.corsac.ui.settings.ThemeController.LEGACY_PREFS_NAME,
                            Context.MODE_PRIVATE,
                        ).getString(
                            io.github.word_sys.corsac.ui.settings.ThemeController.LEGACY_KEY_THEME_MODE,
                            null,
                        )
                    } else if (appTheme.startsWith("custom:")) {
                        appContext.getSharedPreferences(
                            ThemeStore.PREFS_NAME,
                            Context.MODE_PRIVATE,
                        ).contains(ThemeStore.KEY_CUSTOM_THEMES)
                    }
                }.get()
            }
            runCatching {
                prefsIoExecutor.execute {
                    appContext.getSharedPreferences(
                        TopSitesStore.PREFS_NAME,
                        Context.MODE_PRIVATE,
                    ).contains(TopSitesStore.KEY_TOP_SITES)
                    appContext.getSharedPreferences(
                        SearchEngineStore.PREFS_NAME,
                        Context.MODE_PRIVATE,
                    ).contains(SearchEngineStore.KEY_ACTIVE_ENGINE_ID)
                    appContext.getSharedPreferences(
                        ContainerStore.PREFS_NAME,
                        Context.MODE_PRIVATE,
                    ).contains(ContainerStore.KEY_CUSTOM_CONTAINERS)
                    appContext.getSharedPreferences(
                        ThemeStore.PREFS_NAME,
                        Context.MODE_PRIVATE,
                    ).contains(ThemeStore.KEY_CUSTOM_THEMES)
                }
            }
        }
    }
}
