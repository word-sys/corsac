// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import android.view.Window
import android.view.WindowManager
import androidx.annotation.AttrRes
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ThemeStore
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

enum class AppThemePalette(val prefValue: String) {
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled"),
    CLASSIC_GRAY("classic_gray"),
    NORD("nord"),
    CATPPUCCIN_MOCHA("catppuccin_mocha"),
    SOLARIZED_DARK("solarized_dark"),
    GRUVBOX_DARK("gruvbox_dark"),
    SLATE_BLUE("slate_blue"),
    FOLLOW_SYSTEM("system"),
    ;

    fun toColorSchemeMode(): ColorSchemeMode = when (this) {
        LIGHT, CLASSIC_GRAY, SLATE_BLUE -> ColorSchemeMode.LIGHT
        DARK, AMOLED, NORD, CATPPUCCIN_MOCHA, SOLARIZED_DARK, GRUVBOX_DARK -> ColorSchemeMode.DARK
        FOLLOW_SYSTEM -> ColorSchemeMode.FOLLOW_SYSTEM
    }

    companion object {
        fun fromPrefValue(value: String?): AppThemePalette? =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) }

        fun fromColorSchemeMode(mode: ColorSchemeMode): AppThemePalette = when (mode) {
            ColorSchemeMode.LIGHT -> LIGHT
            ColorSchemeMode.DARK -> DARK
            ColorSchemeMode.FOLLOW_SYSTEM -> FOLLOW_SYSTEM
        }
    }
}

object ThemeController {
    const val KEY_APP_THEME = CorsacPreferences.KEY_APP_THEME
    const val KEY_WEB_COLOR_SCHEME = CorsacPreferences.KEY_WEB_COLOR_SCHEME
    const val KEY_UI_SHAPE_STYLE = CorsacPreferences.KEY_UI_SHAPE_STYLE
    const val KEY_TOOLBAR_DENSITY = CorsacPreferences.KEY_TOOLBAR_DENSITY
    const val KEY_SHOW_CARD_BORDERS = CorsacPreferences.KEY_SHOW_CARD_BORDERS

    internal const val LEGACY_PREFS_NAME = "corsac_theme"
    internal const val LEGACY_KEY_THEME_MODE = "theme_mode"

    private data class ActiveTokensCacheKey(
        val appContextIdentity: Int,
        val rawTheme: String?,
        val uiModeNightMask: Int,
        val sdkInt: Int,
        val shapeRaw: String?,
        val densityRaw: String?,
        val showBorders: Boolean,
        val customThemesRaw: String?,
    )

    private data class CachedTokensEntry(
        val key: ActiveTokensCacheKey,
        val tokens: ResolvedThemeTokens,
        val signature: String,
    )

    @Volatile
    private var cachedTokensEntry: CachedTokensEntry? = null

    @Volatile
    private var fallbackThemeStore: Pair<Int, ThemeStore>? = null

    @Volatile
    internal var activeTokensComputeCountForTesting: Int = 0

    fun invalidateTokenCache() {
        cachedTokensEntry = null
        fallbackThemeStore = null
    }

    internal fun resetCacheForTesting() {
        invalidateTokenCache()
        activeTokensComputeCountForTesting = 0
    }

    internal fun resolveThemeStore(context: Context): ThemeStore {
        val appContext = context.applicationContext
        if (appContext is CorsacApplication) {
            return appContext.themeStore
        }
        val identity = System.identityHashCode(appContext)
        val cached = fallbackThemeStore
        if (cached != null && cached.first == identity) {
            return cached.second
        }
        return ThemeStore(appContext).also { store ->
            fallbackThemeStore = identity to store
        }
    }

    fun getUiSurfaceStyle(context: Context): UiSurfaceStyle {
        val prefs = defaultPrefs(context)
        return UiSurfaceStyle(
            shapeStyle = UiShapeStyle.fromPrefValue(prefs.getString(KEY_UI_SHAPE_STYLE, null)),
            toolbarDensity = ToolbarDensity.fromPrefValue(prefs.getString(KEY_TOOLBAR_DENSITY, null)),
            showBorders = prefs.getBoolean(KEY_SHOW_CARD_BORDERS, true),
        )
    }

    fun setUiSurfaceStyle(context: Context, style: UiSurfaceStyle) {
        defaultPrefs(context).edit()
            .putString(KEY_UI_SHAPE_STYLE, style.shapeStyle.prefValue)
            .putString(KEY_TOOLBAR_DENSITY, style.toolbarDensity.prefValue)
            .putBoolean(KEY_SHOW_CARD_BORDERS, style.showBorders)
            .apply()
        invalidateTokenCache()
    }

    fun defaultAppPalette(sdkInt: Int = Build.VERSION.SDK_INT): AppThemePalette =
        if (sdkInt < Build.VERSION_CODES.Q) {
            AppThemePalette.LIGHT
        } else {
            AppThemePalette.FOLLOW_SYSTEM
        }

    fun defaultAppMode(sdkInt: Int = Build.VERSION.SDK_INT): ColorSchemeMode =
        defaultAppPalette(sdkInt).toColorSchemeMode()

    fun defaultWebMode(sdkInt: Int = Build.VERSION.SDK_INT): ColorSchemeMode =
        if (sdkInt < Build.VERSION_CODES.Q) {
            ColorSchemeMode.LIGHT
        } else {
            ColorSchemeMode.FOLLOW_SYSTEM
        }

    fun toAppCompatNightMode(
        palette: AppThemePalette,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Int = toAppCompatNightMode(palette.toColorSchemeMode(), sdkInt)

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

    @StyleRes
    fun themeStyleRes(palette: AppThemePalette): Int = when (palette) {
        AppThemePalette.AMOLED -> R.style.Theme_Corsac_Amoled
        AppThemePalette.CLASSIC_GRAY -> R.style.Theme_Corsac_ClassicGray
        AppThemePalette.NORD -> R.style.Theme_Corsac_Nord
        AppThemePalette.CATPPUCCIN_MOCHA -> R.style.Theme_Corsac_CatppuccinMocha
        AppThemePalette.SOLARIZED_DARK -> R.style.Theme_Corsac_SolarizedDark
        AppThemePalette.GRUVBOX_DARK -> R.style.Theme_Corsac_GruvboxDark
        AppThemePalette.SLATE_BLUE -> R.style.Theme_Corsac_SlateBlue
        AppThemePalette.LIGHT,
        AppThemePalette.DARK,
        AppThemePalette.FOLLOW_SYSTEM,
        -> R.style.Theme_Corsac
    }

    @StringRes
    fun paletteLabelRes(palette: AppThemePalette): Int = when (palette) {
        AppThemePalette.LIGHT -> R.string.theme_preset_light
        AppThemePalette.DARK -> R.string.theme_preset_dark
        AppThemePalette.AMOLED -> R.string.theme_preset_amoled
        AppThemePalette.CLASSIC_GRAY -> R.string.theme_preset_classic_gray
        AppThemePalette.NORD -> R.string.theme_preset_nord
        AppThemePalette.CATPPUCCIN_MOCHA -> R.string.theme_preset_catppuccin_mocha
        AppThemePalette.SOLARIZED_DARK -> R.string.theme_preset_solarized_dark
        AppThemePalette.GRUVBOX_DARK -> R.string.theme_preset_gruvbox_dark
        AppThemePalette.SLATE_BLUE -> R.string.theme_preset_slate_blue
        AppThemePalette.FOLLOW_SYSTEM -> R.string.theme_preset_follow_system
    }

    @StyleRes
    fun dialogThemeStyleRes(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Int = themeStyleRes(getAppThemePalette(context, sdkInt))

    fun wrapWithActiveTheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Context = ContextThemeWrapper(context, dialogThemeStyleRes(context, sdkInt))

    fun isLightPalette(
        context: Context,
        palette: AppThemePalette = getAppThemePalette(context),
    ): Boolean = when (palette) {
        AppThemePalette.LIGHT,
        AppThemePalette.CLASSIC_GRAY,
        AppThemePalette.SLATE_BLUE,
        -> true
        AppThemePalette.DARK,
        AppThemePalette.AMOLED,
        AppThemePalette.NORD,
        AppThemePalette.CATPPUCCIN_MOCHA,
        AppThemePalette.SOLARIZED_DARK,
        AppThemePalette.GRUVBOX_DARK,
        -> false
        AppThemePalette.FOLLOW_SYSTEM ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) !=
                Configuration.UI_MODE_NIGHT_YES
    }

    fun applySystemBars(
        window: Window?,
        barColor: Int,
        lightBars: Boolean,
    ) {
        val win = window ?: return
        win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        win.statusBarColor = barColor
        @Suppress("DEPRECATION")
        win.navigationBarColor = barColor
        WindowInsetsControllerCompat(win, win.decorView).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    fun applyDialogSystemBars(
        dialog: Dialog?,
        context: Context,
        forceDarkBarColor: Int? = null,
    ) {
        val barColor = forceDarkBarColor
            ?: resolveThemeColor(context, R.attr.corsacChromeBg, R.color.chrome_bg)
        val lightBars = if (forceDarkBarColor != null) false else isLightPalette(context)
        applySystemBars(dialog?.window, barColor, lightBars)
    }

    fun applySheetNavigationBar(
        dialog: Dialog?,
        context: Context,
        includeStatusBar: Boolean = false,
    ) {
        val win = dialog?.window ?: return
        val navColor = resolveThemeColor(
            context,
            R.attr.corsacChromeSurfaceElevated,
            R.color.chrome_surface_elevated,
        )
        val lightBars = isLightPalette(context)
        win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        win.navigationBarColor = navColor
        if (includeStatusBar) {
            @Suppress("DEPRECATION")
            win.statusBarColor = resolveThemeColor(context, R.attr.corsacChromeBg, R.color.chrome_bg)
        }
        WindowInsetsControllerCompat(win, win.decorView).apply {
            isAppearanceLightNavigationBars = lightBars
            if (includeStatusBar) {
                isAppearanceLightStatusBars = lightBars
            }
        }
    }

    fun toGeckoColorScheme(mode: ColorSchemeMode): Int = when (mode) {
        ColorSchemeMode.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        ColorSchemeMode.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        ColorSchemeMode.FOLLOW_SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
    }

    fun getActiveCustomThemeId(context: Context): String? {
        val raw = defaultPrefs(context).getString(KEY_APP_THEME, null) ?: return null
        if (!raw.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)) return null
        return raw.removePrefix(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)
            .takeIf { CustomThemeSpec.isValidId(it) }
    }

    fun getActiveCustomTheme(context: Context): CustomThemeSpec? {
        val customId = getActiveCustomThemeId(context) ?: return null
        return resolveThemeStore(context).findById(customId)
    }

    fun setActiveCustomTheme(
        context: Context,
        spec: CustomThemeSpec,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        defaultPrefs(context).edit()
            .putString(KEY_APP_THEME, "${CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX}${spec.id}")
            .putString(KEY_UI_SHAPE_STYLE, spec.shapeStyle.prefValue)
            .putString(KEY_TOOLBAR_DENSITY, spec.toolbarDensity.prefValue)
            .putBoolean(KEY_SHOW_CARD_BORDERS, spec.showBorders)
            .apply()
        invalidateTokenCache()
        val nightMode = if (spec.isDark) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
            return true
        }
        return false
    }

    fun getActiveThemeSignature(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String = resolveCachedTokensEntry(context, sdkInt).signature

    fun activeTokens(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): ResolvedThemeTokens = resolveCachedTokensEntry(context, sdkInt).tokens

    private fun resolveCachedTokensEntry(
        context: Context,
        sdkInt: Int,
    ): CachedTokensEntry {
        val appContext = context.applicationContext
        val prefs = defaultPrefs(appContext)
        val rawTheme = prefs.getString(KEY_APP_THEME, null)
            ?: readLegacyThemeValue(appContext)
        val isCustomPrefix = rawTheme != null &&
            rawTheme.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)
        val customThemesRaw = if (isCustomPrefix) {
            resolveThemeStore(appContext).rawThemesJson()
        } else {
            null
        }
        val shapeRaw = prefs.getString(KEY_UI_SHAPE_STYLE, null)
        val densityRaw = prefs.getString(KEY_TOOLBAR_DENSITY, null)
        val showBorders = prefs.getBoolean(KEY_SHOW_CARD_BORDERS, true)
        val uiModeNightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val key = ActiveTokensCacheKey(
            appContextIdentity = System.identityHashCode(appContext),
            rawTheme = rawTheme,
            uiModeNightMask = uiModeNightMask,
            sdkInt = sdkInt,
            shapeRaw = shapeRaw,
            densityRaw = densityRaw,
            showBorders = showBorders,
            customThemesRaw = customThemesRaw,
        )
        val cached = cachedTokensEntry
        if (cached != null && cached.key == key) {
            return cached
        }
        val computed = computeTokensEntry(
            context = context,
            key = key,
            surfaceStyle = UiSurfaceStyle(
                shapeStyle = UiShapeStyle.fromPrefValue(shapeRaw),
                toolbarDensity = ToolbarDensity.fromPrefValue(densityRaw),
                showBorders = showBorders,
            ),
            rawTheme = rawTheme,
            sdkInt = sdkInt,
        )
        activeTokensComputeCountForTesting++
        cachedTokensEntry = computed
        return computed
    }

    private fun computeTokensEntry(
        context: Context,
        key: ActiveTokensCacheKey,
        surfaceStyle: UiSurfaceStyle,
        rawTheme: String?,
        sdkInt: Int,
    ): CachedTokensEntry {
        val customId = rawTheme
            ?.takeIf { it.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX) }
            ?.removePrefix(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)
            ?.takeIf { CustomThemeSpec.isValidId(it) }
        val custom = if (customId != null) {
            resolveThemeStore(context).findById(customId)
        } else {
            null
        }
        val tokens: ResolvedThemeTokens
        val signaturePrefix: String
        if (custom != null) {
            tokens = ResolvedThemeTokens(
                isCustom = true,
                customThemeId = custom.id,
                isDark = custom.isDark,
                bg = custom.bg,
                surface = custom.surface,
                surfaceElevated = custom.surfaceElevated,
                divider = custom.divider,
                textPrimary = custom.textPrimary,
                textSecondary = custom.textSecondary,
                accent = custom.accent,
                onAccent = custom.onAccent,
                touchHighlight = custom.touchHighlight,
                privateAccent = custom.privateAccent,
                surfaceStyle = surfaceStyle,
            )
            signaturePrefix = "c:${custom.id}"
        } else {
            val palette = if (rawTheme != null && rawTheme.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)) {
                defaultAppPalette(sdkInt)
            } else {
                AppThemePalette.fromPrefValue(rawTheme) ?: defaultAppPalette(sdkInt)
            }
            val isDark = !isLightPalette(context, palette)
            val config = Configuration(context.resources.configuration).apply {
                val nightFlag = if (isDark) {
                    Configuration.UI_MODE_NIGHT_YES
                } else {
                    Configuration.UI_MODE_NIGHT_NO
                }
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightFlag
            }
            val themed = ContextThemeWrapper(
                context.createConfigurationContext(config),
                themeStyleRes(palette),
            )
            tokens = ResolvedThemeTokens(
                isCustom = false,
                customThemeId = null,
                isDark = isDark,
                bg = resolveThemeColor(themed, R.attr.corsacChromeBg, R.color.chrome_bg),
                surface = resolveThemeColor(themed, R.attr.corsacChromeSurface, R.color.chrome_surface),
                surfaceElevated = resolveThemeColor(
                    themed,
                    R.attr.corsacChromeSurfaceElevated,
                    R.color.chrome_surface_elevated,
                ),
                divider = resolveThemeColor(themed, R.attr.corsacChromeDivider, R.color.chrome_divider),
                textPrimary = resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTextPrimary,
                    R.color.chrome_text_primary,
                ),
                textSecondary = resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTextSecondary,
                    R.color.chrome_text_secondary,
                ),
                accent = resolveThemeColor(themed, R.attr.corsacChromeAccent, R.color.chrome_accent),
                onAccent = resolveThemeColor(themed, R.attr.corsacChromeOnAccent, R.color.chrome_on_accent),
                touchHighlight = resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTouchHighlight,
                    R.color.chrome_touch_highlight,
                ),
                privateAccent = null,
                surfaceStyle = surfaceStyle,
            )
            signaturePrefix = "b:${palette.prefValue}"
        }
        val signature = buildString {
            append(signaturePrefix)
            append('|').append(tokens.isDark)
            append('|').append(tokens.bg)
            append('|').append(tokens.surface)
            append('|').append(tokens.surfaceElevated)
            append('|').append(tokens.divider)
            append('|').append(tokens.textPrimary)
            append('|').append(tokens.textSecondary)
            append('|').append(tokens.accent)
            append('|').append(tokens.onAccent)
            append('|').append(tokens.touchHighlight)
            append('|').append(tokens.privateAccent)
            append('|').append(tokens.shapeStyle.prefValue)
            append('|').append(tokens.toolbarDensity.prefValue)
            append('|').append(tokens.showBorders)
        }
        return CachedTokensEntry(key = key, tokens = tokens, signature = signature)
    }

    fun getAppThemePalette(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): AppThemePalette {
        val prefs = defaultPrefs(context)
        val raw = prefs.getString(KEY_APP_THEME, null)
            ?: readLegacyThemeValue(context)
        if (raw != null && raw.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)) {
            val custom = getActiveCustomTheme(context)
            return if (custom != null) {
                if (custom.isDark) AppThemePalette.DARK else AppThemePalette.LIGHT
            } else {
                defaultAppPalette(sdkInt)
            }
        }
        return AppThemePalette.fromPrefValue(raw) ?: defaultAppPalette(sdkInt)
    }

    fun getAppTheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): ColorSchemeMode = getAppThemePalette(context, sdkInt).toColorSchemeMode()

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

    fun applyAppThemePalette(
        palette: AppThemePalette,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        val nightMode = toAppCompatNightMode(palette, sdkInt)
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
            return true
        }
        return false
    }

    fun applyAppTheme(
        mode: ColorSchemeMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        applyAppThemePalette(AppThemePalette.fromColorSchemeMode(mode), sdkInt)
    }

    fun applySavedAppTheme(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        applyAppThemePalette(getAppThemePalette(context, sdkInt), sdkInt)
    }

    fun applySavedActivityTheme(
        activity: AppCompatActivity,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): AppThemePalette {
        val palette = getAppThemePalette(activity, sdkInt)
        applyAppThemePalette(palette, sdkInt)
        activity.setTheme(themeStyleRes(palette))
        return palette
    }

    fun setAppThemePalette(
        context: Context,
        palette: AppThemePalette,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        defaultPrefs(context).edit().putString(KEY_APP_THEME, palette.prefValue).apply()
        invalidateTokenCache()
        return applyAppThemePalette(palette, sdkInt)
    }

    fun setAppTheme(
        context: Context,
        mode: ColorSchemeMode,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ) {
        setAppThemePalette(context, AppThemePalette.fromColorSchemeMode(mode), sdkInt)
    }

    private val typedValuePool = object : ThreadLocal<TypedValue>() {
        override fun initialValue(): TypedValue = TypedValue()
    }

    fun resolveThemeColor(
        context: Context,
        @AttrRes attrRes: Int,
        @ColorRes fallbackColorRes: Int,
    ): Int {
        val tv = typedValuePool.get() ?: TypedValue()
        if (context.theme.resolveAttribute(attrRes, tv, true)) {
            if (tv.resourceId != 0) {
                return ContextCompat.getColor(context, tv.resourceId)
            }
            if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data
            }
        }
        return ContextCompat.getColor(context, fallbackColorRes)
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
