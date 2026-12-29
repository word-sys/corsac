// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun allTenBuiltInPalettesResolveColorsAndPassWcagAaContrast() {
        assertEquals(10, AppThemePalette.values().size)
        val expectedPrefMap = mapOf(
            "light" to AppThemePalette.LIGHT,
            "dark" to AppThemePalette.DARK,
            "amoled" to AppThemePalette.AMOLED,
            "classic_gray" to AppThemePalette.CLASSIC_GRAY,
            "nord" to AppThemePalette.NORD,
            "catppuccin_mocha" to AppThemePalette.CATPPUCCIN_MOCHA,
            "solarized_dark" to AppThemePalette.SOLARIZED_DARK,
            "gruvbox_dark" to AppThemePalette.GRUVBOX_DARK,
            "slate_blue" to AppThemePalette.SLATE_BLUE,
            "system" to AppThemePalette.FOLLOW_SYSTEM,
        )
        for ((pref, palette) in expectedPrefMap) {
            assertEquals(palette, AppThemePalette.fromPrefValue(pref))
            assertEquals(palette, AppThemePalette.fromPrefValue(pref.uppercase()))
            assertTrue(context.getString(ThemeController.paletteLabelRes(palette)).isNotBlank())
        }

        val entries = context.resources.getStringArray(R.array.pref_app_theme_entries)
        val values = context.resources.getStringArray(R.array.pref_app_theme_values)
        assertEquals(10, entries.size)
        assertEquals(10, values.size)

        val concrete = listOf(
            AppThemePalette.LIGHT to false,
            AppThemePalette.DARK to true,
            AppThemePalette.AMOLED to true,
            AppThemePalette.CLASSIC_GRAY to false,
            AppThemePalette.NORD to true,
            AppThemePalette.CATPPUCCIN_MOCHA to true,
            AppThemePalette.SOLARIZED_DARK to true,
            AppThemePalette.GRUVBOX_DARK to true,
            AppThemePalette.SLATE_BLUE to false,
        )

        fun assertAa(label: String, fg: Int, bg: Int) {
            val ratio = ColorUtils.calculateContrast(fg, bg)
            assertTrue(
                "$label contrast=${"%.2f".format(ratio)} < 4.5 (fg=#${Integer.toHexString(fg)}, bg=#${Integer.toHexString(bg)})",
                ratio >= 4.5,
            )
        }

        val newPresets = setOf(
            AppThemePalette.NORD,
            AppThemePalette.CATPPUCCIN_MOCHA,
            AppThemePalette.SOLARIZED_DARK,
            AppThemePalette.GRUVBOX_DARK,
            AppThemePalette.SLATE_BLUE,
        )

        for ((palette, isNight) in concrete) {
            assertEquals(!isNight, ThemeController.isLightPalette(context, palette))
            val config = Configuration(context.resources.configuration).apply {
                val nightFlag = if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightFlag
            }
            val themed = ContextThemeWrapper(
                context.createConfigurationContext(config),
                ThemeController.themeStyleRes(palette),
            )
            val bg = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeBg, R.color.chrome_bg)
            val surface = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeSurface, R.color.chrome_surface)
            val elevated = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeSurfaceElevated, R.color.chrome_surface_elevated)
            val textPrimary = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
            val textSecondary = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary)
            val accent = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeAccent, R.color.chrome_accent)
            val onAccent = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeOnAccent, R.color.chrome_on_accent)

            assertAa("$palette textPrimary on bg", textPrimary, bg)
            assertAa("$palette textPrimary on surface", textPrimary, surface)
            assertAa("$palette textPrimary on elevated", textPrimary, elevated)
            assertAa("$palette textSecondary on bg", textSecondary, bg)
            assertAa("$palette textSecondary on surface", textSecondary, surface)
            if (palette in newPresets) {
                assertAa("$palette accent on bg", accent, bg)
                assertAa("$palette onAccent on accent", onAccent, accent)
            } else {
                assertNotEquals("$palette accent differs from bg", bg, accent)
            }
        }
    }

    @Test
    fun runtimeSettingsBuilderPreservesSavedWebColorSchemeAfterBuild() {
        val manager = GeckoRuntimeManager(context)
        val prefs = CorsacPreferences(context)
        val configFile = File(context.cacheDir, "test-config.yaml")

        ThemeController.setWebColorScheme(context, ColorSchemeMode.DARK)
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_DARK,
            manager.buildRuntimeSettings(prefs, configFile).preferredColorScheme,
        )

        ThemeController.setWebColorScheme(context, ColorSchemeMode.LIGHT)
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_LIGHT,
            manager.buildRuntimeSettings(prefs, configFile).preferredColorScheme,
        )

        ThemeController.setWebColorScheme(context, ColorSchemeMode.FOLLOW_SYSTEM)
        assertEquals(
            GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM,
            manager.buildRuntimeSettings(prefs, configFile).preferredColorScheme,
        )
    }
}
