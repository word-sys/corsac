// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Application
import android.content.Intent
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.preference.Preference
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.ui.BrowserActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class AboutSettingsFragmentTest {

    @Test
    fun buildConfigExposesUpstreamEnvFields() {
        assertEquals("armeabi-v7a", BuildConfig.TARGET_ABI)
        assertTrue(BuildConfig.ESR_COMMIT.matches(Regex("^[0-9a-f]{40}$")))
        assertTrue(BuildConfig.ESR_TAG.isNotBlank() && BuildConfig.ESR_TAG != "unknown")
    }

    @Test
    fun clickingAboutOpensFragmentWithExpectedBuildAndLicenseSummaries() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment

        main.findPreference<Preference>(MainSettingsFragment.KEY_ABOUT)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_about_title), toolbar.title.toString())

        val about = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AboutSettingsFragment
        assertEquals(
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            about.findPreference<Preference>(AboutSettingsFragment.KEY_VERSION)?.summary.toString(),
        )
        assertEquals(
            "Gecko esr153 (${BuildConfig.ESR_COMMIT.take(10)})",
            about.findPreference<Preference>(AboutSettingsFragment.KEY_ENGINE)?.summary.toString(),
        )
        assertEquals(
            "armeabi-v7a",
            about.findPreference<Preference>(AboutSettingsFragment.KEY_ABI)?.summary.toString(),
        )
        assertTrue(
            about.findPreference<Preference>(AboutSettingsFragment.KEY_LICENSE)
                ?.summary
                .toString()
                .contains("MPL-2.0"),
        )

        controller.pause().stop().destroy()
    }

    @Test
    fun clickingGeckoLicenseLaunchesAboutLicenseInBrowserActivity() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AboutSettingsFragment(), "About")
        activity.supportFragmentManager.executePendingTransactions()

        val about = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AboutSettingsFragment
        about.findPreference<Preference>(AboutSettingsFragment.KEY_GECKO_LICENSE)!!.performClick()

        val launched = shadowOf(activity).nextStartedActivity
        assertNotNull(launched)
        assertEquals(BrowserActivity::class.java.name, launched.component?.className)
        assertEquals("about:license", launched.getStringExtra(BrowserActivity.EXTRA_OPEN_INTERNAL_URL))
        assertTrue(activity.isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    fun clickingSourceRepoLaunchesRepositoryUrlInBrowserActivity() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AboutSettingsFragment(), "About")
        activity.supportFragmentManager.executePendingTransactions()

        val about = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AboutSettingsFragment
        about.findPreference<Preference>(AboutSettingsFragment.KEY_SOURCE_REPO)!!.performClick()

        val launched = shadowOf(activity).nextStartedActivity
        assertNotNull(launched)
        assertEquals(Intent.ACTION_VIEW, launched.action)
        assertEquals(AboutSettingsFragment.SOURCE_REPO_URL, launched.dataString)
        assertTrue(activity.isFinishing)

        controller.pause().stop().destroy()
    }

    @Test
    fun clickingThirdPartyNoticesShowsBundledAssetDialog() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AboutSettingsFragment(), "About")
        activity.supportFragmentManager.executePendingTransactions()

        val about = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AboutSettingsFragment
        about.findPreference<Preference>(AboutSettingsFragment.KEY_THIRD_PARTY)!!.performClick()

        val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertNotNull(dialog)
        assertTrue(dialog.isShowing)
        val body = dialog.findViewById<TextView>(R.id.third_party_notices_text)?.text.toString()
        assertTrue(body.startsWith("# Third-Party Notices"))
        assertTrue(body.contains("MPL-2.0"))

        dialog.dismiss()
        controller.pause().stop().destroy()
    }
}
