// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class AppearanceSettingsFragmentTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        clearPrefs()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences("corsac_theme", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun normalizeHomepageUrlHandlesValidBlankBareAndUnsafeInputs() {
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl(null))
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl("   "))
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl("ABOUT:HOME"))
        assertEquals("https://example.com", CorsacPreferences.normalizeHomepageUrl("example.com"))
        assertEquals("https://example.com:8080/home", CorsacPreferences.normalizeHomepageUrl("https://example.com:8080/home"))
        assertEquals("https://localhost:8080", CorsacPreferences.normalizeHomepageUrl("localhost:8080"))
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl("javascript:alert(1)"))
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl("file:///etc/passwd"))
        assertEquals("about:home", CorsacPreferences.normalizeHomepageUrl("ftp://example.com"))
    }

    @Test
    fun clickingAppearanceOpensFragmentWithExpectedPreferencesAndDefaults() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager.findFragmentById(R.id.settings_container) as MainSettingsFragment
        val appearancePref = main.findPreference<androidx.preference.Preference>(MainSettingsFragment.KEY_APPEARANCE)
        assertNotNull(appearancePref)

        appearancePref!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_appearance_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager.findFragmentById(R.id.settings_container)
        assertTrue(fragment is AppearanceSettingsFragment)
        val appearance = fragment as AppearanceSettingsFragment

        val homepage = appearance.findPreference<EditTextPreference>(CorsacPreferences.KEY_HOMEPAGE_URL)
        val restoreTabs = appearance.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_RESTORE_TABS_ON_STARTUP)
        val pullToRefresh = appearance.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_PULL_TO_REFRESH)
        val toolbarPos = appearance.findPreference<ListPreference>(CorsacPreferences.KEY_TOOLBAR_POSITION)
        val hideToolbar = appearance.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HIDE_TOOLBAR_ON_SCROLL)
        val appTheme = appearance.findPreference<ListPreference>(CorsacPreferences.KEY_APP_THEME)
        val webScheme = appearance.findPreference<ListPreference>(CorsacPreferences.KEY_WEB_COLOR_SCHEME)

        assertEquals("about:home", homepage?.text)
        assertEquals(true, restoreTabs?.isChecked)
        assertEquals(true, pullToRefresh?.isChecked)
        assertEquals("top", toolbarPos?.value)
        assertEquals(true, hideToolbar?.isChecked)
        assertEquals("light", appTheme?.value)
        assertEquals("light", webScheme?.value)

        controller.pause().stop().destroy()
    }

    @Test
    fun appThemeAndWebColorSchemeChangeIndependently() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AppearanceSettingsFragment(), "Appearance")
        activity.supportFragmentManager.executePendingTransactions()

        val appearance = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AppearanceSettingsFragment
        val appTheme = appearance.findPreference<ListPreference>(CorsacPreferences.KEY_APP_THEME)!!
        val webScheme = appearance.findPreference<ListPreference>(CorsacPreferences.KEY_WEB_COLOR_SCHEME)!!

        assertTrue(appTheme.callChangeListener("dark"))
        appTheme.value = "dark"
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getWebColorScheme(context))

        assertTrue(webScheme.callChangeListener("system"))
        webScheme.value = "system"
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context))
        assertEquals(ColorSchemeMode.FOLLOW_SYSTEM, ThemeController.getWebColorScheme(context))

        controller.pause().stop().destroy()
    }

    @Test
    fun amoledAndClassicGrayPalettesResolveExpectedChromeBgAndKeepWebSchemeIndependent() {
        ThemeController.setWebColorScheme(context, ColorSchemeMode.LIGHT)
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)

        val amoledController = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val amoledBg = ThemeController.resolveThemeColor(
            amoledController.get(),
            R.attr.corsacChromeBg,
            R.color.chrome_bg,
        )
        assertEquals(0xFF000000.toInt(), amoledBg)
        assertEquals(AppThemePalette.AMOLED, ThemeController.getAppThemePalette(context))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getWebColorScheme(context))
        amoledController.pause().stop().destroy()

        ThemeController.setAppThemePalette(context, AppThemePalette.CLASSIC_GRAY)
        val grayController = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val grayBg = ThemeController.resolveThemeColor(
            grayController.get(),
            R.attr.corsacChromeBg,
            R.color.chrome_bg,
        )
        assertEquals(0xFFDCDCD8.toInt(), grayBg)
        assertEquals(AppThemePalette.CLASSIC_GRAY, ThemeController.getAppThemePalette(context))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getWebColorScheme(context))
        grayController.pause().stop().destroy()
    }

    @Test
    fun restoreOrCreateInitialTabSkipsSavedTabsWhenDisabled() {
        val serializer = SessionStateSerializer(context)
        serializer.save(
            tabs = listOf(TabModel(id = "saved-1", url = "https://saved.example")),
            activeTabId = "saved-1",
        )
        val store = TabStore()
        val manager = TabManager(
            tabStore = store,
            sessionPool = SessionPool(context, store),
            serializer = serializer,
            thumbnailManager = TabThumbnailManager(context),
            runtimeProvider = { error("GeckoRuntime not needed") },
            scheduleUndoExpiry = { _, _ -> {} },
            runIo = { it() },
        )

        val initial = manager.restoreOrCreateInitialTab(
            initialUrl = null,
            defaultUrl = "https://example.com",
            restoreSavedTabs = false,
        )

        assertEquals("https://example.com", initial.url)
        assertEquals(1, store.snapshot().tabs.size)
    }
}
