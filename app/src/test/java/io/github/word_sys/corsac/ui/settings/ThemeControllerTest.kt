// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ThemeControllerTest {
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
    fun fromPrefValueParsesValidAndRejectsInvalid() {
        assertEquals(ColorSchemeMode.LIGHT, ColorSchemeMode.fromPrefValue("light"))
        assertEquals(ColorSchemeMode.DARK, ColorSchemeMode.fromPrefValue("DARK"))
        assertEquals(ColorSchemeMode.FOLLOW_SYSTEM, ColorSchemeMode.fromPrefValue("system"))
        assertNull(ColorSchemeMode.fromPrefValue("sepia"))
        assertNull(ColorSchemeMode.fromPrefValue(null))
    }

    @Test
    fun defaultsFollowApiLevelThreshold() {
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.defaultAppMode(Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.defaultWebMode(Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.FOLLOW_SYSTEM, ThemeController.defaultAppMode(Build.VERSION_CODES.Q))
        assertEquals(ColorSchemeMode.FOLLOW_SYSTEM, ThemeController.defaultWebMode(Build.VERSION_CODES.Q))
    }

    @Test
    fun toAppCompatNightModeMapsAllModesForApi23AndApi29() {
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_NO,
            ThemeController.toAppCompatNightMode(ColorSchemeMode.LIGHT, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeController.toAppCompatNightMode(ColorSchemeMode.DARK, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_NO,
            ThemeController.toAppCompatNightMode(ColorSchemeMode.FOLLOW_SYSTEM, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            ThemeController.toAppCompatNightMode(ColorSchemeMode.FOLLOW_SYSTEM, Build.VERSION_CODES.Q),
        )
    }

    @Test
    fun toGeckoColorSchemeMapsAllModes() {
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_LIGHT,
            ThemeController.toGeckoColorScheme(ColorSchemeMode.LIGHT),
        )
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_DARK,
            ThemeController.toGeckoColorScheme(ColorSchemeMode.DARK),
        )
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM,
            ThemeController.toGeckoColorScheme(ColorSchemeMode.FOLLOW_SYSTEM),
        )
    }

    @Test
    fun appAndWebPreferencesPersistIndependently() {
        ThemeController.setAppTheme(context, ColorSchemeMode.DARK, Build.VERSION_CODES.M)

        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getWebColorScheme(context, Build.VERSION_CODES.M))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())

        ThemeController.setWebColorScheme(context, ColorSchemeMode.FOLLOW_SYSTEM)

        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(
            ColorSchemeMode.FOLLOW_SYSTEM,
            ThemeController.getWebColorScheme(context, Build.VERSION_CODES.Q),
        )
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM,
            ThemeController.resolveGeckoColorScheme(context, Build.VERSION_CODES.Q),
        )
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())

        ThemeController.setWebColorScheme(context, ColorSchemeMode.LIGHT)
        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getWebColorScheme(context, Build.VERSION_CODES.M))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
    }

    @Test
    fun legacyThemePrefActsAsFallbackUntilNewKeysAreWritten() {
        context.getSharedPreferences("corsac_theme", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_mode", "dark")
            .commit()

        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.DARK, ThemeController.getWebColorScheme(context, Build.VERSION_CODES.M))

        ThemeController.setAppTheme(context, ColorSchemeMode.LIGHT, Build.VERSION_CODES.M)
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.DARK, ThemeController.getWebColorScheme(context, Build.VERSION_CODES.M))

        ThemeController.setWebColorScheme(context, ColorSchemeMode.FOLLOW_SYSTEM)
        assertEquals(ColorSchemeMode.LIGHT, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))
        assertEquals(
            ColorSchemeMode.FOLLOW_SYSTEM,
            ThemeController.getWebColorScheme(context, Build.VERSION_CODES.Q),
        )
    }

    @Test
    fun appThemePaletteParsesAllFiveValuesAndRejectsInvalid() {
        assertEquals(AppThemePalette.LIGHT, AppThemePalette.fromPrefValue("light"))
        assertEquals(AppThemePalette.DARK, AppThemePalette.fromPrefValue("DARK"))
        assertEquals(AppThemePalette.AMOLED, AppThemePalette.fromPrefValue("amoled"))
        assertEquals(AppThemePalette.CLASSIC_GRAY, AppThemePalette.fromPrefValue("CLASSIC_GRAY"))
        assertEquals(AppThemePalette.FOLLOW_SYSTEM, AppThemePalette.fromPrefValue("system"))
        assertNull(AppThemePalette.fromPrefValue("sepia"))
        assertNull(AppThemePalette.fromPrefValue(null))
    }

    @Test
    fun appThemePaletteMapsNightModeAndStyleResources() {
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_NO,
            ThemeController.toAppCompatNightMode(AppThemePalette.LIGHT, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_NO,
            ThemeController.toAppCompatNightMode(AppThemePalette.CLASSIC_GRAY, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeController.toAppCompatNightMode(AppThemePalette.DARK, Build.VERSION_CODES.M),
        )
        assertEquals(
            AppCompatDelegate.MODE_NIGHT_YES,
            ThemeController.toAppCompatNightMode(AppThemePalette.AMOLED, Build.VERSION_CODES.M),
        )
        assertEquals(R.style.Theme_Corsac, ThemeController.themeStyleRes(AppThemePalette.LIGHT))
        assertEquals(R.style.Theme_Corsac, ThemeController.themeStyleRes(AppThemePalette.DARK))
        assertEquals(R.style.Theme_Corsac_Amoled, ThemeController.themeStyleRes(AppThemePalette.AMOLED))
        assertEquals(
            R.style.Theme_Corsac_ClassicGray,
            ThemeController.themeStyleRes(AppThemePalette.CLASSIC_GRAY),
        )
        assertEquals(
            R.style.Theme_Corsac,
            ThemeController.themeStyleRes(AppThemePalette.FOLLOW_SYSTEM),
        )
    }

    @Test
    fun setAppThemePaletteReportsNightModeChangeForSamePolaritySwitching() {
        assertTrue(ThemeController.setAppThemePalette(context, AppThemePalette.DARK, Build.VERSION_CODES.M))
        assertFalse(ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED, Build.VERSION_CODES.M))
        assertEquals(AppThemePalette.AMOLED, ThemeController.getAppThemePalette(context, Build.VERSION_CODES.M))
        assertEquals(ColorSchemeMode.DARK, ThemeController.getAppTheme(context, Build.VERSION_CODES.M))

        assertTrue(ThemeController.setAppThemePalette(context, AppThemePalette.CLASSIC_GRAY, Build.VERSION_CODES.M))
        assertFalse(ThemeController.setAppThemePalette(context, AppThemePalette.LIGHT, Build.VERSION_CODES.M))
        assertEquals(AppThemePalette.LIGHT, ThemeController.getAppThemePalette(context, Build.VERSION_CODES.M))
    }

    @Test
    fun applySavedAppThemeAppliesStoredNightMode() {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(ThemeController.KEY_APP_THEME, ColorSchemeMode.DARK.prefValue)
            .commit()

        ThemeController.applySavedAppTheme(context, Build.VERSION_CODES.M)
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode())
    }
}
