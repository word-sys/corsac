// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.fragment.app.Fragment
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.ui.BrowserActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class SettingsActivityTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun launchHostsMainSettingsFragmentWithAllRootCategories() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager.findFragmentById(R.id.settings_container)
        assertTrue(fragment is MainSettingsFragment)
        val main = fragment as MainSettingsFragment
        listOf(
            MainSettingsFragment.KEY_APPEARANCE,
            MainSettingsFragment.KEY_SEARCH,
            MainSettingsFragment.KEY_PRIVACY,
            MainSettingsFragment.KEY_ADVANCED,
            MainSettingsFragment.KEY_ABOUT,
        ).forEach { key ->
            assertNotNull("Missing root preference key: $key", main.findPreference(key))
        }
        TestStateResetRule.finishActivity(controller)
    }

    @Test
    fun openSubScreenAndBackNavigationUpdatesTitleAndPopsStack() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)

        activity.openSubScreen(DummySubFragment(), "Fallback")
        activity.supportFragmentManager.executePendingTransactions()

        assertEquals(1, activity.supportFragmentManager.backStackEntryCount)
        assertEquals("Dummy section", toolbar.title.toString())

        activity.onBackPressedDispatcher.onBackPressed()
        activity.supportFragmentManager.executePendingTransactions()

        assertFalse(activity.isFinishing)
        assertEquals(0, activity.supportFragmentManager.backStackEntryCount)
        assertEquals(activity.getString(R.string.settings_title), toolbar.title.toString())
        TestStateResetRule.finishActivity(controller)
    }

    @Test
    fun backAtRootFinishesActivity() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()

        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(activity.isFinishing)
        TestStateResetRule.finishActivity(controller)
    }

    @Test
    fun manifestDeclaresParentActivityAndNotExported() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, SettingsActivity::class.java),
            0,
        )
        assertFalse(info.exported)
        assertEquals(BrowserActivity::class.java.name, info.parentActivityName)
    }

    class DummySubFragment : Fragment(), SettingsTitleProvider {
        override fun onCreateView(
            inflater: LayoutInflater,
            container: ViewGroup?,
            savedInstanceState: Bundle?,
        ): View = View(requireContext())

        override fun getSettingsTitle(context: Context): CharSequence = "Dummy section"
    }
}
