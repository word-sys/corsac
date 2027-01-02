// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.graphics.Color
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ThemeController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class GeckoSurfaceClearColorTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun resolveGeckoSurfaceColorTracksBuiltInCustomAndPrivatePalettes() {
        val app = RuntimeEnvironment.getApplication()

        for (palette in listOf(
            AppThemePalette.LIGHT,
            AppThemePalette.DARK,
            AppThemePalette.AMOLED,
            AppThemePalette.NORD,
        )) {
            ThemeController.setAppThemePalette(app, palette)
            val controller = Robolectric.buildActivity(BrowserActivity::class.java).setup()
            val activity = controller.get()
            try {
                val expectedBg = ThemeController.activeTokens(activity).bg
                val expectedPrivateBg = ContextCompat.getColor(activity, R.color.private_chrome_bg)
                assertEquals("palette=$palette", expectedBg, activity.resolveGeckoSurfaceColor(isPrivate = false))
                assertEquals("private palette=$palette", expectedPrivateBg, activity.resolveGeckoSurfaceColor(isPrivate = true))
            } finally {
                TestStateResetRule.finishActivity(controller)
            }
        }

        val custom = CustomThemeSpec(
            id = "custom_clear_test",
            name = "Midnight",
            isDark = true,
            bg = Color.rgb(12, 18, 24),
            surface = Color.rgb(20, 28, 36),
            surfaceElevated = Color.rgb(28, 36, 44),
            divider = Color.rgb(48, 56, 64),
            textPrimary = Color.WHITE,
            textSecondary = Color.LTGRAY,
            accent = Color.rgb(232, 146, 58),
            onAccent = Color.BLACK,
            touchHighlight = Color.argb(40, 255, 255, 255),
        )
        ThemeController.resolveThemeStore(app).save(custom)
        ThemeController.setActiveCustomTheme(app, custom)

        val customController = Robolectric.buildActivity(BrowserActivity::class.java).setup()
        val customActivity = customController.get()
        try {
            val expectedPrivateBg = ContextCompat.getColor(customActivity, R.color.private_chrome_bg)
            assertEquals(custom.bg, customActivity.resolveGeckoSurfaceColor(isPrivate = false))
            assertEquals(expectedPrivateBg, customActivity.resolveGeckoSurfaceColor(isPrivate = true))
        } finally {
            TestStateResetRule.finishActivity(customController)
        }
    }

    @Test
    fun corsacSessionSetClearColorUpdatesCompositorAndSkipsDuplicateWrites() {
        val session = CorsacSession(tabId = "clear-test", isPrivate = false)
        val lightColor = Color.WHITE
        val darkColor = Color.rgb(18, 18, 18)
        val amoledColor = Color.BLACK

        session.setClearColor(lightColor)
        assertEquals(lightColor, session.lastAppliedClearColor)
        assertEquals(lightColor, session.session.compositorController.clearColor)

        session.setClearColor(darkColor)
        assertEquals(darkColor, session.lastAppliedClearColor)
        assertEquals(darkColor, session.session.compositorController.clearColor)

        session.setClearColor(amoledColor)
        assertEquals(amoledColor, session.lastAppliedClearColor)
        assertEquals(amoledColor, session.session.compositorController.clearColor)

        // Duplicate write is a no-op.
        session.setClearColor(amoledColor)
        assertEquals(amoledColor, session.lastAppliedClearColor)
    }

    @Test
    fun ensureGeckoViewAppliesCoverUntilFirstPaintWithoutInitializingRuntime() {
        val app = CorsacApplication.from(RuntimeEnvironment.getApplication())
        for (palette in listOf(
            AppThemePalette.LIGHT,
            AppThemePalette.DARK,
            AppThemePalette.AMOLED,
        )) {
            ThemeController.setAppThemePalette(app, palette)
            val controller = Robolectric.buildActivity(BrowserActivity::class.java).setup()
            val activity = controller.get()
            try {
                assertFalse(app.runtimeManager.isInitialized)
                val gv = activity.ensureGeckoViewForTesting()
                val expectedBg = activity.resolveGeckoSurfaceColor(isPrivate = false)
                val field = GeckoView::class.java.getDeclaredField("mLastCoverColor").apply {
                    isAccessible = true
                }
                assertEquals("palette=$palette", expectedBg, field.get(gv))
                assertFalse(app.runtimeManager.isInitialized)
            } finally {
                TestStateResetRule.finishActivity(controller)
            }
        }
    }
}
