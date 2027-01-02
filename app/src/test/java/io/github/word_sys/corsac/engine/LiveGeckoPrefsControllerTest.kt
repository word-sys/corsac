// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import androidx.preference.ListPreference
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.GeckoRuntimeManager.LiveGeckoPref
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ProxyConfig
import io.github.word_sys.corsac.ui.settings.AdvancedSettingsFragment
import io.github.word_sys.corsac.ui.settings.PrivacySettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoPreferenceController
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class LiveGeckoPrefsControllerTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private val syncExecutor = Executor { it.run() }

    @Test
    fun livePrefsDispatchDefaultBranchAndMatchYamlConfig() {
        val context = RuntimeEnvironment.getApplication()
        val manager = GeckoRuntimeManager(context)
        manager.configWriteExecutorForTesting = syncExecutor
        val dispatched = mutableListOf<Pair<List<LiveGeckoPref>, Int>>()
        manager.onApplyLiveGeckoPrefs = { prefs, branch ->
            dispatched.add(prefs to branch)
        }
        val configFile = File(context.filesDir, "corsac-geckoview-config.yaml")

        manager.persistDoNotTrackPref(true)
        assertEquals(
            listOf(LiveGeckoPref.BoolPref("privacy.donottrackheader.enabled", true)),
            dispatched.last().first,
        )
        assertEquals(GeckoPreferenceController.PREF_BRANCH_DEFAULT, dispatched.last().second)
        assertTrue(configFile.readText().contains("privacy.donottrackheader.enabled: true"))

        manager.persistBlockWebFontsPref(true)
        assertEquals(
            listOf(LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", false)),
            dispatched.last().first,
        )
        assertTrue(configFile.readText().contains("gfx.downloadable_fonts.enabled: false"))

        manager.persistImageLoadingPolicyPref(CorsacPreferences.IMAGES_FIRST_PARTY)
        assertEquals(
            listOf(LiveGeckoPref.IntPref("permissions.default.image", 3)),
            dispatched.last().first,
        )
        assertTrue(configFile.readText().contains("permissions.default.image: 3"))

        manager.persistRefererTrimmingPref(CorsacPreferences.REFERER_ORIGIN_ONLY)
        assertEquals(
            listOf(LiveGeckoPref.IntPref("network.http.referer.XOriginTrimmingPolicy", 2)),
            dispatched.last().first,
        )
        assertTrue(configFile.readText().contains("network.http.referer.XOriginTrimmingPolicy: 2"))

        manager.persistWebRtcPolicyPref(CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP)
        assertEquals(
            listOf(
                LiveGeckoPref.BoolPref("media.peerconnection.enabled", true),
                LiveGeckoPref.BoolPref("media.peerconnection.ice.default_address_only", true),
                LiveGeckoPref.BoolPref("media.peerconnection.ice.proxy_only", false),
                LiveGeckoPref.BoolPref("media.peerconnection.ice.proxy_only_if_behind_proxy", true),
            ),
            dispatched.last().first,
        )

        val socksProxy = ProxyConfig(
            mode = ProxyConfig.MODE_SOCKS5,
            host = "127.0.0.1",
            port = 1080,
            noProxyFor = "localhost",
        )
        manager.persistProxyConfigPref(socksProxy)
        val proxyPrefs = dispatched.last().first
        assertTrue(proxyPrefs.contains(LiveGeckoPref.IntPref("network.proxy.type", 1)))
        assertTrue(proxyPrefs.contains(LiveGeckoPref.StringPref("network.proxy.socks", "127.0.0.1")))
        assertTrue(proxyPrefs.contains(LiveGeckoPref.IntPref("network.proxy.socks_port", 1080)))
        assertTrue(proxyPrefs.contains(LiveGeckoPref.BoolPref("network.proxy.socks_remote_dns", true)))
        assertTrue(configFile.readText().contains("network.proxy.socks: \"127.0.0.1\""))

        val httpProxy = ProxyConfig(
            mode = ProxyConfig.MODE_HTTP,
            host = "10.0.0.2",
            port = 8080,
            noProxyFor = "127.0.0.1",
        )
        manager.persistProxyConfigPref(httpProxy)
        val httpPrefs = dispatched.last().first
        assertTrue(httpPrefs.contains(LiveGeckoPref.StringPref("network.proxy.http", "10.0.0.2")))
        assertTrue(httpPrefs.contains(LiveGeckoPref.IntPref("network.proxy.ssl_port", 8080)))
        assertTrue(httpPrefs.contains(LiveGeckoPref.BoolPref("network.proxy.socks_remote_dns", false)))

        manager.persistAv1VideoCodecPolicyPref(CorsacPreferences.AV1_POLICY_ALWAYS)
        assertEquals(
            listOf(LiveGeckoPref.BoolPref("media.av1.enabled", true)),
            dispatched.last().first,
        )
        manager.persistAv1VideoCodecPolicyPref(CorsacPreferences.AV1_POLICY_HARDWARE_ONLY)
        assertEquals(
            listOf(LiveGeckoPref.BoolPref("media.av1.enabled", false)),
            dispatched.last().first,
        )

        manager.persistReduceVisualEffectsPref(true)
        assertEquals(
            listOf(
                LiveGeckoPref.BoolPref("layout.css.backdrop-filter.enabled", false),
                LiveGeckoPref.BoolPref("layout.css.scroll-driven-animations.enabled", false),
            ),
            dispatched.last().first,
        )

        val cookieBannerPrefs = GeckoRuntimeManager.buildLiveCookieBannerPrefs(
            CorsacPreferences.COOKIE_BANNER_REJECT,
        )
        assertTrue(cookieBannerPrefs.contains(LiveGeckoPref.BoolPref("cookiebanners.service.enableGlobalRules", true)))
        assertTrue(
            cookieBannerPrefs.contains(
                LiveGeckoPref.BoolPref("cookiebanners.service.enableGlobalRules.subFrames", true),
            ),
        )
    }

    @Test
    fun fallbackBeforeRuntimeInitReturnsFalseWithoutStartingGeckoAndStillWritesYaml() {
        val context = RuntimeEnvironment.getApplication()
        val manager = GeckoRuntimeManager(context)
        manager.configWriteExecutorForTesting = syncExecutor
        assertFalse(manager.isInitialized)

        assertFalse(manager.setGeckoPrefs(listOf(LiveGeckoPref.BoolPref("privacy.donottrackheader.enabled", true))))
        assertFalse(manager.setGeckoPref(LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", false)))
        assertFalse(manager.clearGeckoUserPref("privacy.donottrackheader.enabled"))

        var gotPref: GeckoPreferenceController.GeckoPreference<*>? = null
        var callbackCalled = false
        manager.getGeckoPref("privacy.donottrackheader.enabled") { pref ->
            callbackCalled = true
            gotPref = pref
        }
        assertTrue(callbackCalled)
        assertNull(gotPref)
        assertFalse(manager.isInitialized)

        manager.persistDoNotTrackPref(true)
        assertFalse(manager.isInitialized)
        val configFile = File(context.filesDir, "corsac-geckoview-config.yaml")
        assertTrue(configFile.readText().contains("privacy.donottrackheader.enabled: true"))
    }

    @Test
    fun restartOnlyPrefsDoNotDispatchLiveGeckoPrefsAndClearHookWorks() {
        val context = RuntimeEnvironment.getApplication()
        val manager = GeckoRuntimeManager(context)
        manager.configWriteExecutorForTesting = syncExecutor
        val dispatched = mutableListOf<List<LiveGeckoPref>>()
        val cleared = mutableListOf<String>()
        manager.onApplyLiveGeckoPrefs = { prefs, _ -> dispatched.add(prefs) }
        manager.onClearGeckoUserPref = { name -> cleared.add(name) }

        val prefs = CorsacPreferences(context)
        manager.attachPreferences(prefs)
        try {
            prefs.hardenedJsNoJitEnabled = true
            prefs.resistFingerprintingEnabled = true
            prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_BALANCED
            prefs.graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_SOFTWARE
            assertTrue(dispatched.isEmpty())

            assertTrue(manager.clearGeckoUserPref("gfx.downloadable_fonts.enabled"))
            assertEquals(listOf("gfx.downloadable_fonts.enabled"), cleared)
        } finally {
            manager.detachPreferences()
        }
    }

    @Test
    fun settingsFragmentsSkipRestartToastForLivePrefsAndKeepItForRestartOnlyPrefs() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val restartNotice = activity.getString(R.string.pref_restart_required_notice)

            activity.openSubScreen(PrivacySettingsFragment(), "Privacy")
            activity.supportFragmentManager.executePendingTransactions()
            val privacyFrag = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as PrivacySettingsFragment

            ShadowToast.reset()
            val webrtcPref = privacyFrag.findPreference<ListPreference>(CorsacPreferences.KEY_WEBRTC_POLICY)!!
            assertTrue(webrtcPref.callChangeListener(CorsacPreferences.WEBRTC_DISABLED))
            assertNotEquals(restartNotice, ShadowToast.getTextOfLatestToast())

            ShadowToast.reset()
            val refererPref = privacyFrag.findPreference<ListPreference>(CorsacPreferences.KEY_REFERER_TRIMMING)!!
            assertTrue(refererPref.callChangeListener(CorsacPreferences.REFERER_ORIGIN_ONLY))
            assertNotEquals(restartNotice, ShadowToast.getTextOfLatestToast())

            activity.openSubScreen(AdvancedSettingsFragment(), "Advanced")
            activity.supportFragmentManager.executePendingTransactions()
            val advancedFrag = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment

            ShadowToast.reset()
            val webFontsPref = advancedFrag.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_BLOCK_WEB_FONTS)!!
            assertTrue(webFontsPref.callChangeListener(true))
            assertNotEquals(restartNotice, ShadowToast.getTextOfLatestToast())

            ShadowToast.reset()
            val imagePref = advancedFrag.findPreference<ListPreference>(CorsacPreferences.KEY_IMAGE_LOADING_POLICY)!!
            assertTrue(imagePref.callChangeListener(CorsacPreferences.IMAGES_FIRST_PARTY))
            assertNotEquals(restartNotice, ShadowToast.getTextOfLatestToast())

            ShadowToast.reset()
            val av1Pref = advancedFrag.findPreference<ListPreference>(CorsacPreferences.KEY_AV1_VIDEO_CODEC)!!
            assertTrue(av1Pref.callChangeListener(CorsacPreferences.AV1_POLICY_HARDWARE_ONLY))
            assertNotEquals(restartNotice, ShadowToast.getTextOfLatestToast())

            ShadowToast.reset()
            val noJitPref = advancedFrag.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HARDENED_JS_NO_JIT)!!
            assertTrue(noJitPref.callChangeListener(true))
            assertEquals(restartNotice, ShadowToast.getTextOfLatestToast())
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
