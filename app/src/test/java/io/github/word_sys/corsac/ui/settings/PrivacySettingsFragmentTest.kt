// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.appcompat.widget.Toolbar
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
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
        val httpsOnly = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)
        val gpc = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL)
        val dnt = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEND_DNT)
        val clearData = fragment.findPreference<Preference>(PrivacySettingsFragment.KEY_CLEAR_BROWSING_DATA)
        val clearOnQuit = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_CLEAR_ON_QUIT)
        val clearCats = fragment.findPreference<MultiSelectListPreference>(
            CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES,
        )

        assertEquals("standard", tracking?.value)
        assertEquals("isolate_trackers", cookies?.value)
        assertEquals("off", httpsOnly?.value)
        assertEquals(true, gpc?.isChecked)
        assertEquals(false, dnt?.isChecked)
        assertNotNull(clearData)
        assertEquals(false, clearOnQuit?.isChecked)
        assertEquals(CorsacPreferences.DEFAULT_CLEAR_ON_QUIT_CATEGORIES, clearCats?.values)
        assertTrue(clearCats?.summary.toString().contains("Browsing history"))

        controller.pause().stop().destroy()
    }

    @Test
    fun runtimeMappingsMatchExpectedGeckoConstants() {
        assertEquals(
            ContentBlocking.EtpLevel.NONE to ContentBlocking.AntiTracking.NONE,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_OFF),
        )
        assertEquals(
            ContentBlocking.EtpLevel.DEFAULT to ContentBlocking.AntiTracking.DEFAULT,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_STANDARD),
        )
        assertEquals(
            ContentBlocking.EtpLevel.STRICT to ContentBlocking.AntiTracking.STRICT,
            GeckoRuntimeManager.mapTrackingProtection(CorsacPreferences.TRACKING_STRICT),
        )
        assertEquals(
            ContentBlocking.EtpLevel.DEFAULT to ContentBlocking.AntiTracking.DEFAULT,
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
