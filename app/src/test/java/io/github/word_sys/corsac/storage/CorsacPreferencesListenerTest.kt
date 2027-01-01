// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import android.content.Context
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.ui.settings.ColorSchemeMode
import io.github.word_sys.corsac.ui.settings.ThemeController
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class CorsacPreferencesListenerTest {
    private lateinit var context: Context
    private lateinit var prefs: CorsacPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        prefs = CorsacPreferences(context)
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun registerAndUnregisterControlDelivery() {
        val seen = mutableListOf<String>()
        val listener = CorsacPreferences.ChangeListener { seen.add(it) }

        prefs.registerListener(listener)
        prefs.toolbarPositionValue = CorsacPreferences.TOOLBAR_POSITION_BOTTOM
        prefs.hideToolbarOnScroll = false
        assertEquals(
            listOf(
                CorsacPreferences.KEY_TOOLBAR_POSITION,
                CorsacPreferences.KEY_HIDE_TOOLBAR_ON_SCROLL,
            ),
            seen,
        )

        prefs.unregisterListener(listener)
        prefs.pullToRefreshEnabled = false
        assertEquals(2, seen.size)
    }

    @Test
    fun runtimeManagerDispatchesLiveUpdatesForAllRuntimeKeys() {
        val manager = GeckoRuntimeManager(context)
        val updates = mutableListOf<GeckoRuntimeManager.RuntimeSettingUpdate>()
        manager.onApplyRuntimeUpdate = { updates.add(it) }
        manager.attachPreferences(prefs)

        prefs.trackingProtectionLevel = CorsacPreferences.TRACKING_STRICT
        assertEquals(ContentBlocking.EtpLevel.STRICT, updates.last().etpLevel)
        assertEquals(ContentBlocking.EtpCategory.STRICT, updates.last().etpCategory)
        assertEquals(
            GeckoRuntimeManager.ANTI_TRACKING_STRICT,
            updates.last().contentBlockingAntiTracking,
        )
        assertEquals(0, updates.last().contentBlockingAntiTracking!! and ContentBlocking.AntiTracking.CONTENT)
        assertEquals(true, updates.last().strictSocialTrackingProtection)
        assertEquals(true, updates.last().cookiePurging)

        prefs.cookiePolicy = CorsacPreferences.COOKIE_BLOCK_ALL
        assertEquals(ContentBlocking.CookieBehavior.ACCEPT_NONE, updates.last().cookieBehavior)
        assertEquals(ContentBlocking.CookieBehavior.ACCEPT_NONE, updates.last().cookieBehaviorPrivateMode)

        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT,
            updates.last().cookieBannerMode,
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT,
            updates.last().cookieBannerModePrivateBrowsing,
        )
        assertEquals(true, updates.last().cookieBannerGlobalRulesEnabled)
        assertEquals(true, updates.last().cookieBannerGlobalRulesSubFramesEnabled)

        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT_OR_ACCEPT,
            updates.last().cookieBannerMode,
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT_OR_ACCEPT,
            updates.last().cookieBannerModePrivateBrowsing,
        )
        assertEquals(true, updates.last().cookieBannerGlobalRulesEnabled)
        assertEquals(true, updates.last().cookieBannerGlobalRulesSubFramesEnabled)

        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_OFF
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            updates.last().cookieBannerMode,
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            updates.last().cookieBannerModePrivateBrowsing,
        )
        assertEquals(false, updates.last().cookieBannerGlobalRulesEnabled)
        assertEquals(false, updates.last().cookieBannerGlobalRulesSubFramesEnabled)

        prefs.queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_PRIVATE
        assertEquals(false, updates.last().queryParameterStrippingEnabled)
        assertEquals(true, updates.last().queryParameterStrippingPrivateBrowsingEnabled)

        prefs.queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_ALWAYS
        assertEquals(true, updates.last().queryParameterStrippingEnabled)
        assertEquals(true, updates.last().queryParameterStrippingPrivateBrowsingEnabled)

        prefs.queryParameterStrippingMode = CorsacPreferences.QUERY_STRIPPING_OFF
        assertEquals(false, updates.last().queryParameterStrippingEnabled)
        assertEquals(false, updates.last().queryParameterStrippingPrivateBrowsingEnabled)

        prefs.bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_STANDBY
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED_STANDBY,
            updates.last().bounceTrackingProtectionMode,
        )

        prefs.bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_ENABLED
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED,
            updates.last().bounceTrackingProtectionMode,
        )

        prefs.bounceTrackingProtectionMode = CorsacPreferences.BOUNCE_TRACKING_OFF
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED,
            updates.last().bounceTrackingProtectionMode,
        )

        prefs.fingerprintingProtectionMode = CorsacPreferences.FPP_PRIVATE
        assertEquals(false, updates.last().fingerprintingProtection)
        assertEquals(true, updates.last().fingerprintingProtectionPrivateBrowsing)

        prefs.fingerprintingProtectionMode = CorsacPreferences.FPP_ALWAYS
        assertEquals(true, updates.last().fingerprintingProtection)
        assertEquals(true, updates.last().fingerprintingProtectionPrivateBrowsing)

        prefs.fingerprintingProtectionMode = CorsacPreferences.FPP_OFF
        assertEquals(false, updates.last().fingerprintingProtection)
        assertEquals(false, updates.last().fingerprintingProtectionPrivateBrowsing)

        prefs.httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS
        assertEquals(GeckoRuntimeSettings.HTTPS_ONLY, updates.last().allowInsecureConnections)

        prefs.safeBrowsingEnabled = true
        assertEquals(ContentBlocking.SafeBrowsing.DEFAULT, updates.last().safeBrowsingCategories)
        assertEquals(true, updates.last().safeBrowsingV5Enabled)
        assertEquals(true, updates.last().safeBrowsingGlobalCacheEnabled)
        assertEquals(false, updates.last().safeBrowsingRealTimeEnabled)

        prefs.safeBrowsingRealTimeEnabled = true
        assertEquals(ContentBlocking.SafeBrowsing.DEFAULT, updates.last().safeBrowsingCategories)
        assertEquals(true, updates.last().safeBrowsingRealTimeEnabled)

        prefs.safeBrowsingEnabled = false
        assertEquals(ContentBlocking.SafeBrowsing.NONE, updates.last().safeBrowsingCategories)
        assertEquals(false, updates.last().safeBrowsingV5Enabled)
        assertEquals(false, updates.last().safeBrowsingGlobalCacheEnabled)
        assertEquals(false, updates.last().safeBrowsingRealTimeEnabled)

        prefs.dohMode = CorsacPreferences.DOH_MODE_FIRST
        assertEquals(GeckoRuntimeSettings.TRR_MODE_FIRST, updates.last().trrMode)
        assertEquals(CorsacPreferences.DOH_URL_QUAD9, updates.last().trrUri)

        prefs.dohProvider = CorsacPreferences.DOH_PROVIDER_ADGUARD
        assertEquals(GeckoRuntimeSettings.TRR_MODE_FIRST, updates.last().trrMode)
        assertEquals(CorsacPreferences.DOH_URL_ADGUARD, updates.last().trrUri)

        prefs.dohProvider = CorsacPreferences.DOH_PROVIDER_CUSTOM
        assertEquals(GeckoRuntimeSettings.TRR_MODE_OFF, updates.last().trrMode)
        assertEquals("", updates.last().trrUri)

        prefs.dohCustomUri = "https://dns.example.org/dns-query"
        assertEquals(GeckoRuntimeSettings.TRR_MODE_FIRST, updates.last().trrMode)
        assertEquals("https://dns.example.org/dns-query", updates.last().trrUri)

        prefs.dohMode = CorsacPreferences.DOH_MODE_ONLY
        assertEquals(GeckoRuntimeSettings.TRR_MODE_ONLY, updates.last().trrMode)
        assertEquals("https://dns.example.org/dns-query", updates.last().trrUri)

        prefs.dohExcludedDomains = listOf("local", "lan")
        assertEquals(listOf("local", "lan"), updates.last().trrExcludedDomains)

        prefs.globalPrivacyControlEnabled = false
        assertEquals(false, updates.last().globalPrivacyControl)

        ThemeController.setWebColorScheme(context, ColorSchemeMode.DARK)
        assertEquals(GeckoRuntimeSettings.COLOR_SCHEME_DARK, updates.last().preferredColorScheme)

        // While automaticFontSizing is true, fontSizePercent must not push fontSizeFactor.
        val countBeforeAutoFont = updates.size
        prefs.fontSizePercent = 140
        assertEquals(countBeforeAutoFont, updates.size)

        prefs.automaticFontSizing = false
        assertEquals(false, updates.last().automaticFontSizeAdjustment)
        assertEquals(1.4f, updates.last().fontSizeFactor!!, 0.001f)

        prefs.fontSizePercent = 125
        assertNull(updates.last().automaticFontSizeAdjustment)
        assertEquals(1.25f, updates.last().fontSizeFactor!!, 0.001f)

        prefs.remoteDebuggingEnabled = true
        assertEquals(true, updates.last().remoteDebuggingEnabled)

        manager.detachPreferences()
        val countAfterDetach = updates.size
        prefs.remoteDebuggingEnabled = false
        assertEquals(countAfterDetach, updates.size)
    }

    @Test
    fun browserChromeKeysNotifyUiListenerWithoutRuntimeUpdate() {
        val manager = GeckoRuntimeManager(context)
        val updates = mutableListOf<GeckoRuntimeManager.RuntimeSettingUpdate>()
        manager.onApplyRuntimeUpdate = { updates.add(it) }
        manager.attachPreferences(prefs)

        val chromeKeys = mutableListOf<String>()
        val uiListener = CorsacPreferences.ChangeListener { key ->
            if (key in CorsacPreferences.BROWSER_CHROME_KEYS) {
                chromeKeys.add(key)
            }
        }
        prefs.registerListener(uiListener)

        prefs.toolbarPositionValue = CorsacPreferences.TOOLBAR_POSITION_BOTTOM
        prefs.hideToolbarOnScroll = false
        prefs.pullToRefreshEnabled = false

        assertTrue(updates.isEmpty())
        assertEquals(
            listOf(
                CorsacPreferences.KEY_TOOLBAR_POSITION,
                CorsacPreferences.KEY_HIDE_TOOLBAR_ON_SCROLL,
                CorsacPreferences.KEY_PULL_TO_REFRESH,
            ),
            chromeKeys,
        )
        assertFalse(CorsacPreferences.KEY_TOOLBAR_POSITION in CorsacPreferences.RUNTIME_SETTING_KEYS)

        prefs.unregisterListener(uiListener)
        manager.detachPreferences()
    }

    @Test
    fun runtimeConfigYamlDisablesBaselineChromeCspAndWebAuthn() {
        val yamlDntOn = GeckoRuntimeManager.buildRuntimeConfigYaml(sendDoNotTrack = true)
        assertTrue(yamlDntOn.contains("  security.chrome_baseline_csp.enabled: false\n"))
        assertTrue(yamlDntOn.contains("  pdfjs.disabled: false\n"))
        assertTrue(yamlDntOn.contains("  dom.ipc.processCount: 1\n"))
        assertTrue(yamlDntOn.contains("  fission.webContentIsolationStrategy: 2\n"))
        assertTrue(yamlDntOn.contains("  browser.cache.memory.capacity: 16384\n"))
        assertTrue(yamlDntOn.contains("  image.mem.surfacecache.max_size_kb: 32768\n"))
        assertTrue(yamlDntOn.contains("  media.memory_cache_max_size: 8192\n"))
        assertTrue(yamlDntOn.contains("  security.webauth.webauthn: false\n"))
        assertTrue(yamlDntOn.contains("  security.webauth.webauthn_enable_android_fido2: false\n"))
        assertTrue(yamlDntOn.contains("  security.webauth.webauthn_enable_android_fido2.residentkey: false\n"))
        assertTrue(yamlDntOn.contains("  security.webauth.enable_conditional_mediation: false\n"))
        assertTrue(yamlDntOn.contains("  browser.safebrowsing.downloads.remote.enabled: false\n"))
        assertTrue(yamlDntOn.contains("  privacy.donottrackheader.enabled: true\n"))
        assertTrue(yamlDntOn.contains("  privacy.resistFingerprinting: false\n"))

        val yamlDntOff = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            resistFingerprinting = true,
        )
        assertTrue(yamlDntOff.contains("  security.chrome_baseline_csp.enabled: false\n"))
        assertTrue(yamlDntOff.contains("  privacy.donottrackheader.enabled: false\n"))
        assertTrue(yamlDntOff.contains("  privacy.resistFingerprinting: true\n"))
        assertTrue(yamlDntOff.contains("  media.peerconnection.enabled: true\n"))
        assertTrue(yamlDntOff.contains("  media.peerconnection.ice.default_address_only: false\n"))
        assertTrue(yamlDntOff.contains("  network.http.referer.XOriginTrimmingPolicy: 0\n"))

        val yamlHardened = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = true,
            resistFingerprinting = false,
            webrtcPolicy = CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP,
            refererTrimmingPolicy = CorsacPreferences.REFERER_ORIGIN_ONLY,
        )
        assertTrue(yamlHardened.contains("  media.peerconnection.enabled: true\n"))
        assertTrue(yamlHardened.contains("  media.peerconnection.ice.default_address_only: true\n"))
        assertTrue(yamlHardened.contains("  media.peerconnection.ice.proxy_only: false\n"))
        assertTrue(yamlHardened.contains("  media.peerconnection.ice.proxy_only_if_behind_proxy: true\n"))
        assertTrue(yamlHardened.contains("  network.http.referer.XOriginTrimmingPolicy: 2\n"))

        val yamlWebRtcOff = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            webrtcPolicy = CorsacPreferences.WEBRTC_DISABLED,
            refererTrimmingPolicy = CorsacPreferences.REFERER_STRIP_QUERY,
        )
        assertTrue(yamlWebRtcOff.contains("  media.peerconnection.enabled: false\n"))
        assertTrue(yamlWebRtcOff.contains("  media.peerconnection.ice.proxy_only: true\n"))
        assertTrue(yamlWebRtcOff.contains("  network.http.referer.XOriginTrimmingPolicy: 1\n"))
        assertTrue(yamlWebRtcOff.contains("  gfx.webrender.use-optimized-shaders: false\n"))
        assertTrue(yamlWebRtcOff.contains("  gfx.webrender.max-partial-present-rects: 0\n"))
        assertTrue(yamlWebRtcOff.contains("  gfx.webrender.allow-partial-present-buffer-age: false\n"))

        val yamlModern = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        assertTrue(yamlModern.contains("  dom.ipc.processCount: 4\n"))
        assertTrue(yamlModern.contains("  dom.ipc.processPrelaunch.enabled: true\n"))
        assertTrue(yamlModern.contains("  fission.webContentIsolationStrategy: 1\n"))
        assertTrue(yamlModern.contains("  browser.cache.memory.capacity: 65536\n"))
        assertTrue(yamlModern.contains("  image.mem.surfacecache.max_size_kb: 131072\n"))
        assertTrue(yamlModern.contains("  media.memory_cache_max_size: 32768\n"))
        assertTrue(yamlModern.contains("  gfx.webrender.use-optimized-shaders: true\n"))
        assertTrue(yamlModern.contains("  gfx.webrender.max-partial-present-rects: 1\n"))
        assertTrue(yamlModern.contains("  gfx.webrender.allow-partial-present-buffer-age: true\n"))
        assertTrue(yamlModern.contains("  javascript.options.mem.gc_parallel_marking: true\n"))
        assertTrue(yamlModern.contains("  gfx.canvas.accelerated.cache-size: 256\n"))
    }

    @Test
    fun engineTuningProfileSelectsLegacyOrModernAppropriately() {
        val note4 = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 23,
            totalMemBytes = 3_000_000_000L,
            isLowRamDevice = false,
            targetAbi = "armeabi-v7a",
        )
        assertEquals(GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING, note4)

        val modern32Bit = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 31,
            totalMemBytes = 8_000_000_000L,
            isLowRamDevice = false,
            targetAbi = "armeabi-v7a",
        )
        assertEquals(GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING, modern32Bit)

        val lowRamArm64 = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 31,
            totalMemBytes = 3_000_000_000L,
            isLowRamDevice = false,
            targetAbi = "arm64-v8a",
        )
        assertEquals(GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING, lowRamArm64)

        val flaggedLowRamArm64 = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 31,
            totalMemBytes = 8_000_000_000L,
            isLowRamDevice = true,
            targetAbi = "arm64-v8a",
        )
        assertEquals(GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING, flaggedLowRamArm64)

        val s10Plus = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 31,
            totalMemBytes = 8_000_000_000L,
            isLowRamDevice = false,
            targetAbi = "arm64-v8a",
        )
        assertEquals(GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING, s10Plus)
    }
}
