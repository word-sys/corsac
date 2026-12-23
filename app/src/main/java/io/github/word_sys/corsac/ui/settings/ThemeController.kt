// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import org.mozilla.geckoview.GeckoRuntimeSettings

enum class ColorSchemeMode(val prefValue: String) {
    LIGHT("light"),
    DARK("dark"),
    FOLLOW_SYSTEM("system"),
    ;

    companion object {
        fun fromPrefValue(value: String?): ColorSchemeMode? =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) }
    }
}

object ThemeController {
    const val KEY_APP_THEME = CorsacPreferences.KEY_APP_THEME
    const val KEY_WEB_COLOR_SCHEME = CorsacPreferences.KEY_WEB_COLOR_SCHEME

    private const val LEGACY_PREFS_NAME = "corsac_theme"
    private const val LEGACY_KEY_THEME_MODE = "theme_mode"

    fun defaultAppMode(sdkInt: Int = Build.VERSION.SDK_INT): ColorSchemeMode =
        if (sdkInt < Build.VERSION_CODES.Q) {
            ColorSchemeMode.LIGHT
        } else {
            ColorSchemeMode.FOLLOW_SYSTEM
        }

    fun defaultWebMode(sdkInt: Int = Build.VERSION.SDK_INT): ColorSchemeMode =
        if (sdkInt < Build.VERSION_CODES.Q) {
            ColorSchemeMode.LIGHT
        } else {
            ColorSchemeMode.FOLLOW_SYSTEM
        }

    fun toAppCompatNightMode(
        mode: ColorSchemeMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Int = when (mode) {
        ColorSchemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        ColorSchemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        ColorSchemeMode.FOLLOW_SYSTEM -> if (sdkInt < Build.VERSION_CODES.Q) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    }

    fun toGeckoColorScheme(mode: ColorSchemeMode): Int = when (mode) {
        ColorSchemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        ColorSchemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        ColorSchemeMode.FOLLOW_SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
    }

    fun getAppTheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): ColorSchemeMode {
        val prefs = defaultPrefs(context)
        val raw = prefs.getString(KEY_APP_THEME, null)
            ?: readLegacyThemeValue(context)
        return ColorSchemeMode.fromPrefValue(raw) ?: defaultAppMode(sdkInt)
    }

    fun getWebColorScheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): ColorSchemeMode {
        val prefs = defaultPrefs(context)
        val raw = prefs.getString(KEY_WEB_COLOR_SCHEME, null)
            ?: readLegacyThemeValue(context)
        return ColorSchemeMode.fromPrefValue(raw) ?: defaultWebMode(sdkInt)
    }

    fun resolveGeckoColorScheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Int = toGeckoColorScheme(getWebColorScheme(context, sdkInt))

    fun applyAppTheme(
        mode: ColorSchemeMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        val nightMode = toAppCompatNightMode(mode, sdkInt)
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }

    fun applySavedAppTheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        applyAppTheme(getAppTheme(context, sdkInt), sdkInt)
    }

    fun setAppTheme(
        context: Context,
        mode: ColorSchemeMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        defaultPrefs(context).edit().putString(KEY_APP_THEME, mode.prefValue).apply()
        applyAppTheme(mode, sdkInt)
    }

    fun applyWebColorScheme(
        mode: ColorSchemeMode,
        runtimeManager: GeckoRuntimeManager,
    ) {
        if (runtimeManager.isInitialized) {
            runtimeManager.updateSettings(preferredColorScheme = toGeckoColorScheme(mode))
        }
    }

    fun applySavedWebColorScheme(
        context: Context,
        runtimeManager: GeckoRuntimeManager,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        applyWebColorScheme(getWebColorScheme(context, sdkInt), runtimeManager)
    }

    fun setWebColorScheme(
        context: Context,
        mode: ColorSchemeMode,
        runtimeManager: GeckoRuntimeManager? = null,
    ) {
        defaultPrefs(context).edit().putString(KEY_WEB_COLOR_SCHEME, mode.prefValue).apply()
        if (runtimeManager != null) {
            applyWebColorScheme(mode, runtimeManager)
        }
    }

    private fun defaultPrefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    private fun readLegacyThemeValue(context: Context): String? =
        context.applicationContext
            .getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(LEGACY_KEY_THEME_MODE, null)
}
