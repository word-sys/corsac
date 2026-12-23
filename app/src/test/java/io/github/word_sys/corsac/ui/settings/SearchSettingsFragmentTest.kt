// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.appcompat.widget.Toolbar
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.SearchEngineStore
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class SearchSettingsFragmentTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences("corsac_search_engines", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun clickingSearchOpensFragmentWithBundledEnginesAndDefaultToggles() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment

        main.findPreference<Preference>(MainSettingsFragment.KEY_SEARCH)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_search_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as SearchSettingsFragment
        val defaultEngine = fragment.findPreference<ListPreference>(SearchSettingsFragment.KEY_DEFAULT_ENGINE)
        val suggest = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEARCH_SUGGESTIONS)
        val privateSuggest = fragment.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEARCH_SUGGESTIONS_PRIVATE)
        val customGroup = fragment.findPreference<PreferenceCategory>(SearchSettingsFragment.KEY_CUSTOM_ENGINES_GROUP)

        assertNotNull(defaultEngine)
        assertEquals(SearchEngineStore.BUNDLED_ENGINES.size, defaultEngine!!.entries.size)
        assertEquals("duckduckgo", defaultEngine.value)
        assertEquals("DuckDuckGo", defaultEngine.summary.toString())
        assertEquals(true, suggest?.isChecked)
        assertEquals(false, privateSuggest?.isChecked)
        assertEquals(false, customGroup?.isVisible)

        controller.pause().stop().destroy()
    }

    @Test
    fun changingDefaultEngineUpdatesStoreAndSummary() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(SearchSettingsFragment(), "Search")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as SearchSettingsFragment
        val defaultEngine = fragment.findPreference<ListPreference>(SearchSettingsFragment.KEY_DEFAULT_ENGINE)!!

        assertTrue(defaultEngine.callChangeListener("startpage"))
        assertEquals("startpage", SearchEngineStore(context).getActiveEngine().id)
        assertEquals("Startpage", defaultEngine.summary.toString())

        controller.pause().stop().destroy()
    }

    @Test
    fun validateCustomEngineInputChecksNameAndTemplates() {
        val store = SearchEngineStore(context)
        assertEquals(
            R.string.custom_engine_error_name,
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "   ",
                "https://example.com/?q=%s",
                null,
            ),
        )
        assertEquals(
            R.string.custom_engine_error_search_url,
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "Example",
                "https://example.com/search",
                null,
            ),
        )
        assertEquals(
            R.string.custom_engine_error_search_url,
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "Example",
                "javascript:alert(%s)",
                null,
            ),
        )
        assertEquals(
            R.string.custom_engine_error_suggest_url,
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "Example",
                "https://example.com/?q=%s",
                "https://example.com/suggest",
            ),
        )
        assertNull(
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "Example",
                "https://example.com/?q=%s",
                "",
            ),
        )
        assertNull(
            SearchSettingsFragment.validateCustomEngineInput(
                store,
                "Example",
                "https://example.com/?q=%s",
                "https://example.com/suggest?q=%s",
            ),
        )
    }

    @Test
    fun addingAndRemovingCustomEngineUpdatesListsAndResetsActive() {
        val store = SearchEngineStore(context)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(SearchSettingsFragment(), "Search")
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as SearchSettingsFragment
        val defaultEngine = fragment.findPreference<ListPreference>(SearchSettingsFragment.KEY_DEFAULT_ENGINE)!!
        val customGroup = fragment.findPreference<PreferenceCategory>(SearchSettingsFragment.KEY_CUSTOM_ENGINES_GROUP)!!

        val custom = store.addCustomEngine("Kagi", "https://kagi.com/search?q=%s", null)!!
        assertTrue(store.setActiveEngine(custom.id))
        fragment.refreshEnginesUi()

        assertTrue(customGroup.isVisible)
        assertEquals(1, customGroup.preferenceCount)
        assertEquals(custom.id, defaultEngine.value)
        assertEquals(SearchEngineStore.BUNDLED_ENGINES.size + 1, defaultEngine.entryValues.size)

        assertTrue(store.removeCustomEngine(custom.id))
        fragment.refreshEnginesUi()

        assertFalse(customGroup.isVisible)
        assertEquals(0, customGroup.preferenceCount)
        assertEquals("duckduckgo", defaultEngine.value)
        assertEquals(SearchEngineStore.BUNDLED_ENGINES.size, defaultEngine.entryValues.size)

        controller.pause().stop().destroy()
    }

    @Test
    fun searchSuggestionPreferencesPersistIndependently() {
        val prefs = CorsacPreferences(context)
        assertTrue(prefs.searchSuggestionsEnabled)
        assertFalse(prefs.privateSearchSuggestionsEnabled)

        prefs.privateSearchSuggestionsEnabled = true
        assertTrue(prefs.searchSuggestionsEnabled)
        assertTrue(prefs.privateSearchSuggestionsEnabled)

        prefs.searchSuggestionsEnabled = false
        assertFalse(prefs.searchSuggestionsEnabled)
        assertTrue(prefs.privateSearchSuggestionsEnabled)
    }
}
