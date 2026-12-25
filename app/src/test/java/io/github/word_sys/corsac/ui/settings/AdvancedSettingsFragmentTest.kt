// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class AdvancedSettingsFragmentTest {

    @Before
    fun setUp() {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication())
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication())
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun clickingAdvancedOpensFragmentWithExpectedDefaults() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment

        main.findPreference<Preference>(MainSettingsFragment.KEY_ADVANCED)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_advanced_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        val autoFont = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_AUTOMATIC_FONT_SIZING)
        val fontSize = fragment.findPreference<SeekBarPreference>(CorsacPreferences.KEY_FONT_SIZE_PERCENT)
        val openLinks = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_OPEN_LINKS_IN_APPS)
        val rfp = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_RESIST_FINGERPRINTING)
        val remoteDebug = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_REMOTE_DEBUGGING)

        assertEquals(true, autoFont?.isChecked)
        assertEquals(100, fontSize?.value)
        assertEquals(false, fontSize?.isEnabled)
        assertEquals("ask", openLinks?.value)
        assertEquals(false, rfp?.isChecked)
        assertEquals(false, remoteDebug?.isChecked)

        controller.pause().stop().destroy()
    }

    @Test
    fun resistFingerprintingShowsBreakageWarningBeforeEnabling() {
        val context = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AdvancedSettingsFragment(), "Advanced")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        val rfp = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_RESIST_FINGERPRINTING)!!

        // Cancel leaves switch off.
        assertFalse(rfp.callChangeListener(true))
        val cancelDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertTrue(cancelDialog.isShowing)
        assertTrue(cancelDialog.findViewById<android.widget.TextView>(android.R.id.message)!!.text.toString().contains("UTC"))
        cancelDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        ShadowLooper.idleMainLooper()
        assertFalse(rfp.isChecked)
        assertFalse(CorsacPreferences(context).resistFingerprintingEnabled)

        // Confirming Enable flips switch on and persists pref.
        assertFalse(rfp.callChangeListener(true))
        val confirmDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        confirmDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.idleMainLooper()
        assertTrue(rfp.isChecked)
        assertTrue(CorsacPreferences(context).resistFingerprintingEnabled)

        // Turning off applies directly without warning dialog.
        assertTrue(rfp.callChangeListener(false))
        rfp.isChecked = false
        assertFalse(CorsacPreferences(context).resistFingerprintingEnabled)

        controller.pause().stop().destroy()
    }

    @Test
    fun fontSizeSliderEnablesWhenAutoOffAndClampsRange() {
        val context = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AdvancedSettingsFragment(), "Advanced")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        val autoFont = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_AUTOMATIC_FONT_SIZING)!!
        val fontSize = fragment.findPreference<SeekBarPreference>(CorsacPreferences.KEY_FONT_SIZE_PERCENT)!!

        assertTrue(autoFont.callChangeListener(false))
        autoFont.isChecked = false
        assertTrue(fontSize.isEnabled)
        assertEquals("100%", fontSize.summary.toString())

        assertTrue(fontSize.callChangeListener(150))
        fontSize.value = 150
        assertEquals("150%", fontSize.summary.toString())
        assertEquals(1.5f, CorsacPreferences(context).fontSizeFactor, 0.001f)

        assertFalse(fontSize.callChangeListener(300))
        assertEquals(200, fontSize.value)
        assertEquals("200%", fontSize.summary.toString())

        controller.pause().stop().destroy()
    }

    @Test
    fun aboutConfigShowsWarningDialogAndLaunchesBrowserActivity() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AdvancedSettingsFragment(), "Advanced")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        fragment.findPreference<Preference>(AdvancedSettingsFragment.KEY_OPEN_ABOUT_CONFIG)!!.performClick()

        val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertNotNull(dialog)
        assertTrue(dialog.isShowing)

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        ShadowLooper.idleMainLooper()

        val launched = shadowOf(activity).nextStartedActivity
        assertNotNull(launched)
        assertEquals(BrowserActivity::class.java.name, launched.component?.className)
        assertEquals("about:config", launched.getStringExtra(BrowserActivity.EXTRA_OPEN_INTERNAL_URL))
        assertTrue(activity.isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    fun openExtensionsLaunchesBrowserActivityWithFlag() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AdvancedSettingsFragment(), "Advanced")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        fragment.findPreference<Preference>(AdvancedSettingsFragment.KEY_OPEN_EXTENSIONS)!!.performClick()

        val launched = shadowOf(activity).nextStartedActivity
        assertNotNull(launched)
        assertEquals(BrowserActivity::class.java.name, launched.component?.className)
        assertTrue(launched.getBooleanExtra(BrowserActivity.EXTRA_OPEN_EXTENSIONS, false))
        assertTrue(activity.isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    @Suppress("DEPRECATION")
    fun externalAppPolicyNeverBlocksLaunchButAllowsFallbackAndTrustedCaller() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        CorsacPreferences(activity).openLinksInAppsPolicy = CorsacPreferences.OPEN_LINKS_NEVER

        val pm = shadowOf(activity.packageManager)
        val targetIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("mailto:test@example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        pm.addResolveInfoForIntent(
            targetIntent,
            ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = "com.example.mail"
                    name = "MailActivity"
                }
            },
        )

        var fallback: String? = null
        val handled = ExternalAppIntentHandler.handleUri(
            activity = activity,
            url = "mailto:test@example.com",
            onFallbackUrl = { fallback = it },
        )
        assertTrue(handled)
        assertNull(shadowOf(activity).nextStartedActivity)
        assertNull(fallback)

        val handledFallback = ExternalAppIntentHandler.handleUri(
            activity = activity,
            url = "intent://host#Intent;scheme=customapp;package=com.example.mail;S.browser_fallback_url=https://fallback.example;end",
            onFallbackUrl = { fallback = it },
        )
        assertFalse(handledFallback && fallback == null)
        assertEquals("https://fallback.example", fallback)

        val trustedHandled = ExternalAppIntentHandler.handleUri(
            activity = activity,
            url = "mailto:test@example.com",
            trustedAutoOpenPackage = "com.example.mail",
            onFallbackUrl = {},
        )
        assertTrue(trustedHandled)
        assertNotNull(shadowOf(activity).nextStartedActivity)

        controller.pause().stop().destroy()
    }

    class TestHostActivity : AppCompatActivity()
}
