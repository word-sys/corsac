// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.appcompat.widget.Toolbar
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class PrivacySettingsFragmentTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun clickingPrivacyOpensFragmentWithExpectedPreferencesAndDefaults() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment

        main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_privacy_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        val tracking = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_TRACKING_PROTECTION)
        val cookies = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_POLICY)
        val cookieBanner = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_BANNER_MODE)
        val qps = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_QUERY_PARAM_STRIPPING)
        val btp = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_BOUNCE_TRACKING_PROTECTION)
        val fpp = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_FINGERPRINTING_PROTECTION)
        val httpsOnly = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)
        val safeBrowsing = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SAFE_BROWSING)
        val safeBrowsingRealTime =
            fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SAFE_BROWSING_REALTIME)
        val gpc = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL)
        val dnt = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEND_DNT)
        val flagSecure = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_PRIVATE_FLAG_SECURE)
        val webrtc = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_WEBRTC_POLICY)
        val referer = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_REFERER_TRIMMING)
        val clearData = fragment.findPreference<Preference>(PrivacySettingsFragment.KEY_CLEAR_BROWSING_DATA)
        val clearOnQuit = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_CLEAR_ON_QUIT)
        val clearCats = fragment.findPreference<MultiSelectListPreference>(
            CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES,
        )

        assertEquals("standard", tracking?.value)
        assertEquals("isolate_trackers", cookies?.value)
        assertEquals("off", cookieBanner?.value)
        assertEquals("off", qps?.value)
        assertEquals("off", btp?.value)
        assertEquals("off", fpp?.value)
        assertEquals("off", httpsOnly?.value)
        assertEquals(false, safeBrowsing?.isChecked)
        assertEquals(false, safeBrowsingRealTime?.isChecked)
        assertEquals(false, safeBrowsingRealTime?.isEnabled)
        assertEquals(true, gpc?.isChecked)
        assertEquals(false, dnt?.isChecked)
        assertEquals(true, flagSecure?.isChecked)
        assertEquals(CorsacPreferences.WEBRTC_ENABLED, webrtc?.value)
        assertEquals(CorsacPreferences.REFERER_FULL, referer?.value)
        assertNotNull(clearData)
        assertEquals(false, clearOnQuit?.isChecked)
        assertEquals(CorsacPreferences.DEFAULT_CLEAR_ON_QUIT_CATEGORIES, clearCats?.values)
        assertTrue(clearCats?.summary.toString().contains("Browsing history"))

        val dohMode = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_DOH_MODE)
        val dohProvider = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_DOH_PROVIDER)
        val dohCustomUri = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_CUSTOM_URI)
        val dohExcluded = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_EXCLUDED_DOMAINS)

        assertEquals(CorsacPreferences.DOH_MODE_OFF, dohMode?.value)
        assertEquals(CorsacPreferences.DOH_PROVIDER_QUAD9, dohProvider?.value)
        assertFalse(dohProvider!!.isEnabled)
        assertFalse(dohExcluded!!.isEnabled)
        assertFalse(dohCustomUri!!.isVisible)
        assertFalse(dohCustomUri.isEnabled)
        assertTrue(dohProvider.summary.toString().contains(CorsacPreferences.DOH_URL_QUAD9))

        controller.pause().stop().destroy()
    }

    @Test
    fun dohPreferenceUiTransitionsEnableControlsWarnOnStrictAndRevealCustomUri() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment

        main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        val dohMode = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_DOH_MODE)!!
        val dohProvider = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_DOH_PROVIDER)!!
        val dohCustomUri = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_CUSTOM_URI)!!
        val dohExcluded = fragment.findPreference<EditTextPreference>(CorsacPreferences.KEY_DOH_EXCLUDED_DOMAINS)!!

        assertTrue(dohMode.callChangeListener(CorsacPreferences.DOH_MODE_ONLY))
        dohMode.value = CorsacPreferences.DOH_MODE_ONLY
        assertTrue(dohProvider.isEnabled)
        assertTrue(dohExcluded.isEnabled)
        assertFalse(dohCustomUri.isVisible)
        assertTrue(dohMode.summary.toString().contains("Captive portals"))

        assertTrue(dohProvider.callChangeListener(CorsacPreferences.DOH_PROVIDER_CUSTOM))
        dohProvider.value = CorsacPreferences.DOH_PROVIDER_CUSTOM
        assertTrue(dohCustomUri.isVisible)
        assertTrue(dohCustomUri.isEnabled)
        assertTrue(dohProvider.summary.toString().contains("Not configured"))

        assertFalse(dohCustomUri.callChangeListener("http://insecure.example/dns-query"))
        assertTrue(dohCustomUri.text.isNullOrEmpty())

        assertTrue(dohCustomUri.callChangeListener("https://dns.example.org/dns-query"))
        dohCustomUri.text = "https://dns.example.org/dns-query"
        assertEquals("https://dns.example.org/dns-query", dohCustomUri.summary.toString())

        assertFalse(dohExcluded.callChangeListener(" .LOCAL, lan;  local "))
        assertEquals("local, lan", dohExcluded.text)
        assertEquals("local, lan", dohExcluded.summary.toString())

        controller.pause().stop().destroy()
    }

    @Test
    fun dohMappingsValidationAndFallbacksWorkCorrectly() {
        assertEquals(GeckoRuntimeSettings.TRR_MODE_OFF, GeckoRuntimeManager.mapDohMode(CorsacPreferences.DOH_MODE_OFF))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_FIRST, GeckoRuntimeManager.mapDohMode(CorsacPreferences.DOH_MODE_FIRST))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_ONLY, GeckoRuntimeManager.mapDohMode(CorsacPreferences.DOH_MODE_ONLY))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_DISABLED, GeckoRuntimeManager.mapDohMode(CorsacPreferences.DOH_MODE_DISABLED))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_OFF, GeckoRuntimeManager.mapDohMode("unknown"))

        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_FIRST to CorsacPreferences.DOH_URL_QUAD9,
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_FIRST,
                CorsacPreferences.DOH_PROVIDER_QUAD9,
                "",
            ),
        )
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_ONLY to CorsacPreferences.DOH_URL_CLOUDFLARE,
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_ONLY,
                CorsacPreferences.DOH_PROVIDER_CLOUDFLARE,
                "",
            ),
        )
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_FIRST to CorsacPreferences.DOH_URL_CLOUDFLARE_SECURITY,
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_FIRST,
                CorsacPreferences.DOH_PROVIDER_CLOUDFLARE_SECURITY,
                "",
            ),
        )
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_FIRST to CorsacPreferences.DOH_URL_ADGUARD,
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_FIRST,
                CorsacPreferences.DOH_PROVIDER_ADGUARD,
                "",
            ),
        )
        // Custom provider with missing/invalid URI must never enable TRR_MODE_FIRST/ONLY with empty URI.
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_OFF to "",
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_ONLY,
                CorsacPreferences.DOH_PROVIDER_CUSTOM,
                "",
            ),
        )
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_OFF to "",
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_FIRST,
                CorsacPreferences.DOH_PROVIDER_CUSTOM,
                "http://example.com/dns-query",
            ),
        )
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_ONLY to "https://custom.example/dns-query",
            GeckoRuntimeManager.resolveEffectiveDohConfig(
                CorsacPreferences.DOH_MODE_ONLY,
                CorsacPreferences.DOH_PROVIDER_CUSTOM,
                "HTTPS://custom.example/dns-query",
            ),
        )

        assertEquals(
            "https://dns.nextdns.io/abc123",
            CorsacPreferences.normalizeCustomDohUri("  https://dns.nextdns.io/abc123  "),
        )
        assertEquals(null, CorsacPreferences.normalizeCustomDohUri(""))
        assertEquals(null, CorsacPreferences.normalizeCustomDohUri("http://dns.example/dns-query"))
        assertEquals(null, CorsacPreferences.normalizeCustomDohUri("https://"))
        assertEquals(null, CorsacPreferences.normalizeCustomDohUri("https://bad host/dns-query"))
        assertEquals(null, CorsacPreferences.normalizeCustomDohUri("not-a-url"))

        assertEquals(
            listOf("local", "lan", "home.arpa", "intranet.corp"),
            CorsacPreferences.parseDohExcludedDomains(
                " .Local, lan; home.arpa  INTRANET.CORP, lan, bad_domain, https://nope ",
            ),
        )
        assertEquals(emptyList<String>(), CorsacPreferences.parseDohExcludedDomains("   ,,,  "))

        controllerCleanupCheck()
    }

    private fun controllerCleanupCheck() {
        // Ensure Mullvad DoH is never shipped as a preset option.
        assertFalse(CorsacPreferences.resolveDohUri("mullvad", "").contains("mullvad", ignoreCase = true))
        val providerEntries = context.resources.getStringArray(R.array.pref_doh_provider_entries)
        assertFalse(providerEntries.any { it.contains("mullvad", ignoreCase = true) })
    }

    @Test
    fun runtimeMappingsMatchExpectedGeckoConstants() {
        assertEquals(
            ContentBlocking.EtpLevel.NONE to ContentBlocking.AntiTracking.NONE,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_OFF),
        )
        assertEquals(
            ContentBlocking.EtpLevel.DEFAULT to GeckoRuntimeManager.ANTI_TRACKING_STANDARD,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_STANDARD),
        )
        assertEquals(
            ContentBlocking.EtpLevel.STRICT to GeckoRuntimeManager.ANTI_TRACKING_STRICT,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_STRICT),
        )
        assertEquals(
            0,
            GeckoRuntimeManager.ANTI_TRACKING_STRICT and ContentBlocking.AntiTracking.CONTENT,
        )
        assertEquals(
            ContentBlocking.EtpLevel.DEFAULT to GeckoRuntimeManager.ANTI_TRACKING_STANDARD,
            GeckoRuntimeManager.mapTrackingProtection("unknown"),
        )

        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_ALL,
            GeckoRuntimeManager.mapCookieBehavior(CorsacPreferences.COOKIE_ACCEPT_ALL),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            GeckoRuntimeManager.mapCookieBehavior(CorsacPreferences.COOKIE_ISOLATE_TRACKERS),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY,
            GeckoRuntimeManager.mapCookieBehavior(CorsacPreferences.COOKIE_BLOCK_THIRD_PARTY),
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_NONE,
            GeckoRuntimeManager.mapCookieBehavior(CorsacPreferences.COOKIE_BLOCK_ALL),
        )

        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            GeckoRuntimeManager.mapCookieBannerMode(CorsacPreferences.COOKIE_BANNER_OFF),
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT,
            GeckoRuntimeManager.mapCookieBannerMode(CorsacPreferences.COOKIE_BANNER_REJECT),
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT_OR_ACCEPT,
            GeckoRuntimeManager.mapCookieBannerMode(CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT),
        )
        assertEquals(
            ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            GeckoRuntimeManager.mapCookieBannerMode("unknown"),
        )

        assertEquals(
            GeckoRuntimeSettings.ALLOW_ALL,
            GeckoRuntimeManager.mapHttpsOnlyMode(CorsacPreferences.HTTPS_ONLY_OFF),
        )
        assertEquals(
            GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE,
            GeckoRuntimeManager.mapHttpsOnlyMode(CorsacPreferences.HTTPS_ONLY_PRIVATE),
        )
        assertEquals(
            GeckoRuntimeSettings.HTTPS_ONLY,
            GeckoRuntimeManager.mapHttpsOnlyMode(CorsacPreferences.HTTPS_ONLY_ALWAYS),
        )

        assertEquals(
            false to false,
            GeckoRuntimeManager.mapQueryParameterStripping(CorsacPreferences.QUERY_STRIPPING_OFF),
        )
        assertEquals(
            false to true,
            GeckoRuntimeManager.mapQueryParameterStripping(CorsacPreferences.QUERY_STRIPPING_PRIVATE),
        )
        assertEquals(
            true to true,
            GeckoRuntimeManager.mapQueryParameterStripping(CorsacPreferences.QUERY_STRIPPING_ALWAYS),
        )
        assertEquals(
            false to false,
            GeckoRuntimeManager.mapQueryParameterStripping("unknown"),
        )

        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED,
            GeckoRuntimeManager.mapBounceTrackingProtectionMode(CorsacPreferences.BOUNCE_TRACKING_OFF),
        )
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED_STANDBY,
            GeckoRuntimeManager.mapBounceTrackingProtectionMode(CorsacPreferences.BOUNCE_TRACKING_STANDBY),
        )
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED,
            GeckoRuntimeManager.mapBounceTrackingProtectionMode(CorsacPreferences.BOUNCE_TRACKING_ENABLED),
        )
        assertEquals(
            ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED,
            GeckoRuntimeManager.mapBounceTrackingProtectionMode("unknown"),
        )

        // ContentBlocking.listsToPref forbids commas and URLQueryStrippingListService splits on spaces.
        val stripList = GeckoRuntimeManager.DEFAULT_QUERY_STRIP_LIST
        assertFalse(stripList.contains(','))
        val stripTokens = stripList.split(' ').toSet()
        assertTrue(stripTokens.contains("fbclid"))
        assertTrue(stripTokens.contains("gclid"))
        assertTrue(stripTokens.contains("utm_source"))

        assertEquals(
            false to false,
            GeckoRuntimeManager.mapFingerprintingProtection(CorsacPreferences.FPP_OFF),
        )
        assertEquals(
            false to true,
            GeckoRuntimeManager.mapFingerprintingProtection(CorsacPreferences.FPP_PRIVATE),
        )
        assertEquals(
            true to true,
            GeckoRuntimeManager.mapFingerprintingProtection(CorsacPreferences.FPP_ALWAYS),
        )
        assertEquals(
            false to false,
            GeckoRuntimeManager.mapFingerprintingProtection("unknown"),
        )

        assertEquals(
            GeckoRuntimeManager.SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.NONE,
                v5Enabled = false,
                globalCacheEnabled = false,
                realTimeEnabled = false,
            ),
            GeckoRuntimeManager.mapSafeBrowsing(enabled = false, realTimeEnabled = false),
        )
        // Real-time flag must remain false when Safe Browsing master toggle is disabled.
        assertEquals(
            GeckoRuntimeManager.SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.NONE,
                v5Enabled = false,
                globalCacheEnabled = false,
                realTimeEnabled = false,
            ),
            GeckoRuntimeManager.mapSafeBrowsing(enabled = false, realTimeEnabled = true),
        )
        assertEquals(
            GeckoRuntimeManager.SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.DEFAULT,
                v5Enabled = true,
                globalCacheEnabled = true,
                realTimeEnabled = false,
            ),
            GeckoRuntimeManager.mapSafeBrowsing(enabled = true, realTimeEnabled = false),
        )
        assertEquals(
            GeckoRuntimeManager.SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.DEFAULT,
                v5Enabled = true,
                globalCacheEnabled = true,
                realTimeEnabled = true,
            ),
            GeckoRuntimeManager.mapSafeBrowsing(enabled = true, realTimeEnabled = true),
        )

        assertEquals(
            GeckoRuntimeManager.WebRtcPrefs(
                enabled = true,
                defaultAddressOnly = false,
                proxyOnly = false,
                proxyOnlyIfBehindProxy = false,
            ),
            GeckoRuntimeManager.mapWebRtcPolicy(CorsacPreferences.WEBRTC_ENABLED),
        )
        assertEquals(
            GeckoRuntimeManager.WebRtcPrefs(
                enabled = true,
                defaultAddressOnly = true,
                proxyOnly = false,
                proxyOnlyIfBehindProxy = true,
            ),
            GeckoRuntimeManager.mapWebRtcPolicy(CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP),
        )
        assertEquals(
            GeckoRuntimeManager.WebRtcPrefs(
                enabled = false,
                defaultAddressOnly = true,
                proxyOnly = true,
                proxyOnlyIfBehindProxy = true,
            ),
            GeckoRuntimeManager.mapWebRtcPolicy(CorsacPreferences.WEBRTC_DISABLED),
        )
        assertEquals(0, GeckoRuntimeManager.mapRefererTrimmingPolicy(CorsacPreferences.REFERER_FULL))
        assertEquals(1, GeckoRuntimeManager.mapRefererTrimmingPolicy(CorsacPreferences.REFERER_STRIP_QUERY))
        assertEquals(2, GeckoRuntimeManager.mapRefererTrimmingPolicy(CorsacPreferences.REFERER_ORIGIN_ONLY))
        assertEquals(0, GeckoRuntimeManager.mapRefererTrimmingPolicy("unknown"))
    }

    @Test
    fun toClearDataOptionsMapsSelectedCategoriesAccurately() {
        val empty = CorsacPreferences.toClearDataOptions(emptySet())
        assertFalse(empty.openTabs)
        assertFalse(empty.browsingHistory)
        assertFalse(empty.cookies)
        assertFalse(empty.cache)
        assertFalse(empty.siteSettings)
        assertFalse(empty.downloads)

        val defaultOpts = CorsacPreferences.toClearDataOptions(
            CorsacPreferences.DEFAULT_CLEAR_ON_QUIT_CATEGORIES,
        )
        assertFalse(defaultOpts.openTabs)
        assertTrue(defaultOpts.browsingHistory)
        assertTrue(defaultOpts.cookies)
        assertTrue(defaultOpts.domStorages)
        assertTrue(defaultOpts.authSessions)
        assertTrue(defaultOpts.cache)
        assertTrue(defaultOpts.imageCache)
        assertTrue(defaultOpts.favicons)
        assertFalse(defaultOpts.siteSettings)
        assertFalse(defaultOpts.downloads)

        val allSelected = CorsacPreferences.toClearDataOptions(
            setOf(
                CorsacPreferences.CLEAR_CAT_OPEN_TABS,
                CorsacPreferences.CLEAR_CAT_HISTORY,
                CorsacPreferences.CLEAR_CAT_COOKIES,
                CorsacPreferences.CLEAR_CAT_CACHE,
                CorsacPreferences.CLEAR_CAT_SITE_PERMISSIONS,
                CorsacPreferences.CLEAR_CAT_DOWNLOADS,
            ),
        )
        assertTrue(allSelected.openTabs)
        assertTrue(allSelected.closedTabs)
        assertTrue(allSelected.siteSettings)
        assertTrue(allSelected.downloads)
    }

    @Test
    fun formatSelectedCategoriesSummaryHandlesEmptyAndSelectionOrder() {
        val entries = arrayOf<CharSequence>("Open tabs", "History", "Cookies")
        val values = arrayOf<CharSequence>("open_tabs", "browsing_history", "cookies")

        assertEquals(
            "None selected",
            PrivacySettingsFragment.formatSelectedCategoriesSummary(
                emptySet(),
                entries,
                values,
                "None selected",
            ),
        )
        assertEquals(
            "Open tabs, Cookies",
            PrivacySettingsFragment.formatSelectedCategoriesSummary(
                setOf("cookies", "open_tabs"),
                entries,
                values,
                "None selected",
            ),
        )
    }
}
