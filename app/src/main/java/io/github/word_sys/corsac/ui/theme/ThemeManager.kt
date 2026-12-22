// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.theme

import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import org.mozilla.geckoview.GeckoRuntimeSettings

enum class AppThemeMode(val prefValue: String) {
    LIGHT("light"),
    DARK("dark"),
    FOLLOW_SYSTEM("system"),
    ;

    companion object {
        fun fromPrefValue(value: String?): AppThemeMode? =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) }
    }
}

object ThemeManager {
    private const val PREFS_NAME = "corsac_theme"
    private const val KEY_THEME_MODE = "theme_mode"

    fun defaultMode(): AppThemeMode =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            AppThemeMode.LIGHT
        } else {
            AppThemeMode.FOLLOW_SYSTEM
        }

    fun getMode(context: Context): AppThemeMode {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AppThemeMode.fromPrefValue(prefs.getString(KEY_THEME_MODE, null)) ?: defaultMode()
    }

    fun toGeckoColorScheme(mode: AppThemeMode): Int = when (mode) {
        AppThemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        AppThemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        AppThemeMode.FOLLOW_SYSTEM -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        } else {
            GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        }
    }

    fun applyNightMode(mode: AppThemeMode) {
        val nightMode = when (mode) {
            AppThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            AppThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            AppThemeMode.FOLLOW_SYSTEM -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                AppCompatDelegate.MODE_NIGHT_NO
            } else {
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }

    fun applySavedTheme(context: Context) {
        applyNightMode(getMode(context))
    }

    fun setMode(
        context: Context,
        mode: AppThemeMode,
        runtimeManager: GeckoRuntimeManager? = null,
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_MODE, mode.prefValue).apply()
        runtimeManager?.updateSettings(preferredColorScheme = toGeckoColorScheme(mode))
        applyNightMode(mode)
    }
}
