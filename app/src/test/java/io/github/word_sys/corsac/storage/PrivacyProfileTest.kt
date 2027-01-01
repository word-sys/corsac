// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.PrivacySettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class PrivacyProfileTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var prefs: CorsacPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        prefs = CorsacPreferences(context)
    }

    @Test
    fun defaultsDetectAsStandardAndPresetsApplyAtomically() {
        assertEquals(PrivacyProfile.STANDARD, PrivacyProfile.detect(prefs))
        assertEquals(CorsacPreferences.COOKIE_BANNER_OFF, prefs.cookieBannerMode)

        val hardenedResult = PrivacyProfile.apply(PrivacyProfile.HARDENED, prefs)
        assertEquals(PrivacyProfile.HARDENED, hardenedResult.profile)
        assertTrue(hardenedResult.requiresRestart)
        assertEquals(PrivacyProfile.HARDENED, PrivacyProfile.detect(prefs))
        assertEquals(CorsacPreferences.TRACKING_STRICT, prefs.trackingProtectionLevel)
        assertEquals(CorsacPreferences.COOKIE_BANNER_REJECT, prefs.cookieBannerMode)
        assertEquals(CorsacPreferences.QUERY_STRIPPING_ALWAYS, prefs.queryParameterStrippingMode)
        assertEquals(CorsacPreferences.BOUNCE_TRACKING_ENABLED, prefs.bounceTrackingProtectionMode)
        assertEquals(CorsacPreferences.FPP_ALWAYS, prefs.fingerprintingProtectionMode)
        assertEquals(CorsacPreferences.HTTPS_ONLY_ALWAYS, prefs.httpsOnlyMode)
        assertEquals(CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP, prefs.webrtcPolicy)
        assertEquals(CorsacPreferences.REFERER_ORIGIN_ONLY, prefs.refererTrimmingPolicy)
        assertFalse(prefs.clearDataOnQuitEnabled)

        val reApplyHardened = PrivacyProfile.apply(PrivacyProfile.HARDENED, prefs)
        assertFalse(reApplyHardened.requiresRestart)

        val disposableResult = PrivacyProfile.apply(PrivacyProfile.DISPOSABLE, prefs)
        assertEquals(PrivacyProfile.DISPOSABLE, disposableResult.profile)
        assertTrue(disposableResult.requiresRestart)
        assertEquals(PrivacyProfile.DISPOSABLE, PrivacyProfile.detect(prefs))
        assertEquals(CorsacPreferences.COOKIE_BLOCK_THIRD_PARTY, prefs.cookiePolicy)
        assertEquals(CorsacPreferences.COOKIE_BANNER_REJECT, prefs.cookieBannerMode)
        assertEquals(CorsacPreferences.WEBRTC_DISABLED, prefs.webrtcPolicy)
        assertTrue(prefs.clearDataOnQuitEnabled)
        assertTrue(CorsacPreferences.CLEAR_CAT_OPEN_TABS in prefs.clearOnQuitCategories)
        assertTrue(CorsacPreferences.CLEAR_CAT_HISTORY in prefs.clearOnQuitCategories)
        assertTrue(CorsacPreferences.CLEAR_CAT_COOKIES in prefs.clearOnQuitCategories)
        assertTrue(CorsacPreferences.CLEAR_CAT_CACHE in prefs.clearOnQuitCategories)
    }

    @Test
    fun detectsCustomDriftAndIgnoresUnmanagedPrefs() {
        PrivacyProfile.apply(PrivacyProfile.HARDENED, prefs)
        prefs.dohMode = CorsacPreferences.DOH_MODE_FIRST
        prefs.sendDoNotTrackEnabled = true
        assertEquals(PrivacyProfile.HARDENED, PrivacyProfile.detect(prefs))

        prefs.httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_OFF
        assertEquals(PrivacyProfile.CUSTOM, PrivacyProfile.detect(prefs))

        prefs.httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS
        assertEquals(PrivacyProfile.HARDENED, PrivacyProfile.detect(prefs))

        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_OFF
        assertEquals(PrivacyProfile.CUSTOM, PrivacyProfile.detect(prefs))

        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT
        assertEquals(PrivacyProfile.HARDENED, PrivacyProfile.detect(prefs))
    }

    @Test
    fun fragmentUpdatesWidgetsAndSummaryOnProfileApplyAndDrift() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment
        main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        val profilePref = fragment.findPreference<Preference>(CorsacPreferences.KEY_PRIVACY_PROFILE)!!
        assertTrue(profilePref.summary.toString().startsWith("Standard"))

        fragment.applyProfile(PrivacyProfile.HARDENED)
        assertTrue(profilePref.summary.toString().startsWith("Hardened"))
        assertEquals(
            CorsacPreferences.TRACKING_STRICT,
            fragment.findPreference<ListPreference>(CorsacPreferences.KEY_TRACKING_PROTECTION)?.value,
        )
        assertEquals(
            CorsacPreferences.COOKIE_BANNER_REJECT,
            fragment.findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_BANNER_MODE)?.value,
        )
        assertEquals(
            CorsacPreferences.HTTPS_ONLY_ALWAYS,
            fragment.findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)?.value,
        )
        assertEquals(
            CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP,
            fragment.findPreference<ListPreference>(CorsacPreferences.KEY_WEBRTC_POLICY)?.value,
        )

        fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_CLEAR_ON_QUIT)?.isChecked = true
        assertTrue(profilePref.summary.toString().startsWith("Custom"))

        controller.pause().stop().destroy()
    }
}
