// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.TestStateResetRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ThemeControllerMemoizationTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun repeatedActiveTokensAndSignatureCallsHitCache() {
        val app = RuntimeEnvironment.getApplication()
        ThemeController.setAppThemePalette(app, AppThemePalette.NORD, sdkInt = Build.VERSION_CODES.Q)
        ThemeController.resetCacheForTesting()

        val first = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        val firstSig = ThemeController.getActiveThemeSignature(app, sdkInt = Build.VERSION_CODES.Q)
        val second = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        val secondSig = ThemeController.getActiveThemeSignature(app, sdkInt = Build.VERSION_CODES.Q)

        assertSame(first, second)
        assertSame(firstSig, secondSig)
        assertEquals(1, ThemeController.activeTokensComputeCountForTesting)
    }

    @Test
    fun paletteSurfaceStyleAndDirectPrefsWriteInvalidateCache() {
        val app = RuntimeEnvironment.getApplication()
        ThemeController.setAppThemePalette(app, AppThemePalette.LIGHT, sdkInt = Build.VERSION_CODES.Q)
        val light = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        val lightSig = ThemeController.getActiveThemeSignature(app, sdkInt = Build.VERSION_CODES.Q)
        assertFalse(light.isDark)

        ThemeController.setAppThemePalette(app, AppThemePalette.AMOLED, sdkInt = Build.VERSION_CODES.Q)
        val amoled = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        assertTrue(amoled.isDark)
        assertEquals(Color.BLACK, amoled.bg)
        assertNotEquals(lightSig, ThemeController.getActiveThemeSignature(app, sdkInt = Build.VERSION_CODES.Q))

        ThemeController.setUiSurfaceStyle(
            app,
            UiSurfaceStyle(
                shapeStyle = UiShapeStyle.ROUNDED,
                toolbarDensity = ToolbarDensity.COMPACT,
                showBorders = false,
            ),
        )
        val styled = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        assertEquals(UiShapeStyle.ROUNDED, styled.shapeStyle)
        assertEquals(ToolbarDensity.COMPACT, styled.toolbarDensity)
        assertFalse(styled.showBorders)

        // Direct SharedPreferences write bypassing ThemeController setter must still miss cache.
        PreferenceManager.getDefaultSharedPreferences(app)
            .edit()
            .putString(ThemeController.KEY_APP_THEME, AppThemePalette.CLASSIC_GRAY.prefValue)
            .commit()
        val gray = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        assertNotSame(styled, gray)
        assertFalse(gray.isDark)
    }

    @Test
    fun followSystemNightMaskChangeInvalidatesAndFlipsDarkFlag() {
        val app = RuntimeEnvironment.getApplication()
        ThemeController.setAppThemePalette(app, AppThemePalette.FOLLOW_SYSTEM, sdkInt = Build.VERSION_CODES.Q)

        val lightCfg = Configuration(app.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        val darkCfg = Configuration(app.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val lightCtx = app.createConfigurationContext(lightCfg)
        val darkCtx = app.createConfigurationContext(darkCfg)

        val lightTokens = ThemeController.activeTokens(lightCtx, sdkInt = Build.VERSION_CODES.Q)
        val darkTokens = ThemeController.activeTokens(darkCtx, sdkInt = Build.VERSION_CODES.Q)
        val lightRepeat = ThemeController.activeTokens(lightCtx, sdkInt = Build.VERSION_CODES.Q)

        assertFalse(lightTokens.isDark)
        assertTrue(darkTokens.isDark)
        assertFalse(lightRepeat.isDark)
        assertNotEquals(lightTokens.bg, darkTokens.bg)
    }

    @Test
    fun customThemeReusesApplicationSingletonThemeStoreAndInvalidatesOnSave() {
        val app = RuntimeEnvironment.getApplication() as CorsacApplication
        val store = ThemeController.resolveThemeStore(app)
        assertSame(app.themeStore, store)

        val initial = CustomThemeSpec.fromBuiltInPalette(
            context = app,
            palette = AppThemePalette.DARK,
            name = "Memo Test",
            id = "memo_test_1",
        ).copy(accent = Color.parseColor("#FF11AA"))
        val saved = store.save(initial, autoFixOnAccent = false)!!
        ThemeController.setActiveCustomTheme(app, saved, sdkInt = Build.VERSION_CODES.Q)
        ThemeController.resetCacheForTesting()

        val first = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        assertTrue(first.isCustom)
        assertEquals(Color.parseColor("#FF11AA"), first.accent)
        assertSame(first, ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q))
        assertEquals(1, ThemeController.activeTokensComputeCountForTesting)

        val updated = saved.copy(accent = Color.parseColor("#00CC66"))
        store.save(updated, autoFixOnAccent = false)
        val second = ThemeController.activeTokens(app, sdkInt = Build.VERSION_CODES.Q)
        assertEquals(Color.parseColor("#00CC66"), second.accent)
        assertEquals(2, ThemeController.activeTokensComputeCountForTesting)
        assertNotEquals(first.accent, second.accent)
    }
}
