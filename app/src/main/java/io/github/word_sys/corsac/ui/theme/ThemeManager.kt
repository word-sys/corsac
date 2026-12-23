// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.theme

import android.content.Context
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.ui.settings.ColorSchemeMode
import io.github.word_sys.corsac.ui.settings.ThemeController

enum class AppThemeMode(val prefValue: String) {
    LIGHT("light"),
    DARK("dark"),
    FOLLOW_SYSTEM("system"),
    ;

    internal fun toColorSchemeMode(): ColorSchemeMode = when (this) {
        LIGHT -> ColorSchemeMode.LIGHT
        DARK -> ColorSchemeMode.DARK
        FOLLOW_SYSTEM -> ColorSchemeMode.FOLLOW_SYSTEM
    }

    companion object {
        fun fromPrefValue(value: String?): AppThemeMode? =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) }

        internal fun fromColorSchemeMode(mode: ColorSchemeMode): AppThemeMode = when (mode) {
            ColorSchemeMode.LIGHT -> LIGHT
            ColorSchemeMode.DARK -> DARK
            ColorSchemeMode.FOLLOW_SYSTEM -> FOLLOW_SYSTEM
        }
    }
}

object ThemeManager {
    fun defaultMode(): AppThemeMode =
        AppThemeMode.fromColorSchemeMode(ThemeController.defaultAppMode())

    fun getMode(context: Context): AppThemeMode =
        AppThemeMode.fromColorSchemeMode(ThemeController.getAppTheme(context))

    fun toGeckoColorScheme(mode: AppThemeMode): Int =
        ThemeController.toGeckoColorScheme(mode.toColorSchemeMode())

    fun applyNightMode(mode: AppThemeMode) {
        ThemeController.applyAppTheme(mode.toColorSchemeMode())
    }

    fun applySavedTheme(context: Context) {
        ThemeController.applySavedAppTheme(context)
    }

    fun setMode(
        context: Context,
        mode: AppThemeMode,
        runtimeManager: GeckoRuntimeManager? = null,
    ) {
        val mapped = mode.toColorSchemeMode()
        ThemeController.setAppTheme(context, mapped)
        ThemeController.setWebColorScheme(context, mapped, runtimeManager)
    }
}
