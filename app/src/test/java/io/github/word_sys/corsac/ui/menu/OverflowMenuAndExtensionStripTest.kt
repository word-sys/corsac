// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.menu

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.extensions.ExtensionActionType
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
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
class OverflowMenuAndExtensionStripTest {
    private lateinit var context: Context
    private lateinit var themeStore: ThemeStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        themeStore = ThemeStore(context)
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        clearPrefs()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun cornerRadiusOf(drawable: GradientDrawable): Float {
        val stateField = GradientDrawable::class.java.getDeclaredField("mGradientState").apply {
            isAccessible = true
        }
        val state = stateField.get(drawable)!!
        val radiusField = state.javaClass.getDeclaredField("mRadius").apply {
            isAccessible = true
        }
        return radiusField.getFloat(state)
    }

    private fun strokeWidthOf(drawable: GradientDrawable): Int {
        val stateField = GradientDrawable::class.java.getDeclaredField("mGradientState").apply {
            isAccessible = true
        }
        val state = stateField.get(drawable)!!
        val strokeField = state.javaClass.getDeclaredField("mStrokeWidth").apply {
            isAccessible = true
        }
        return strokeField.getInt(state)
    }

    private fun makeCustomTheme(
        id: String,
        shapeStyle: UiShapeStyle,
        showBorders: Boolean,
    ): CustomThemeSpec {
        val accent = Color.rgb(64, 156, 255)
        return CustomThemeSpec(
            id = id,
            name = "Menu Audit",
            isDark = true,
            bg = Color.rgb(12, 16, 24),
            surface = Color.rgb(20, 26, 38),
            surfaceElevated = Color.rgb(28, 36, 52),
            divider = Color.rgb(64, 76, 98),
            textPrimary = Color.rgb(240, 244, 250),
            textSecondary = Color.rgb(176, 188, 204),
            accent = accent,
            onAccent = CustomThemeSpec.bestOnColor(accent),
            touchHighlight = CustomThemeSpec.defaultTouchHighlight(true, Color.WHITE),
            shapeStyle = shapeStyle,
            toolbarDensity = ToolbarDensity.STANDARD,
            showBorders = showBorders,
        )
    }

    @Test
    fun overflowMenuAppliesTokensShapeAndUniformQuickActionGeometryAcrossAllPalettes() {
        val shapes = UiShapeStyle.values()
        val scenarios = mutableListOf<Pair<String, () -> Unit>>()
        AppThemePalette.values().forEachIndexed { idx, palette ->
            val shape = shapes[idx % shapes.size]
            scenarios += "$palette/$shape" to {
                ThemeController.setAppThemePalette(context, palette)
                ThemeController.setUiSurfaceStyle(context, UiSurfaceStyle(shapeStyle = shape))
            }
        }
        scenarios += "CUSTOM/ROUNDED/noBorders" to {
            val saved = themeStore.save(
                makeCustomTheme("custom-menu-borderless", UiShapeStyle.ROUNDED, showBorders = false),
                autoFixOnAccent = false,
            )!!
            ThemeController.setActiveCustomTheme(context, saved)
        }

        for ((label, activate) in scenarios) {
            activate()
            val tokens = ThemeController.activeTokens(context)
            assertTrue(
                "$label textPrimary/surfaceElevated >= 4.5",
                CustomThemeSpec.contrastRatio(tokens.textPrimary, tokens.surfaceElevated) >=
                    CustomThemeSpec.MIN_AA_CONTRAST,
            )

            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            try {
                val anchor = View(activity)
                activity.setContentView(anchor)
                val menu = BrowserOverflowMenu(activity)
                menu.show(
                    anchor = anchor,
                    toolbarPosition = ToolbarPosition.TOP,
                    state = BrowserOverflowMenu.State(
                        canGoBack = true,
                        canGoForward = true,
                        isLoading = false,
                        isBookmarked = false,
                        isDesktopMode = true,
                        isReaderable = true,
                        isReaderActive = false,
                    ),
                    callbacks = object : BrowserOverflowMenu.Callbacks {},
                )

                val root = menu.popupContentView!!
                val density = root.resources.displayMetrics.density
                val widthPx = (268f * density).roundToInt()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                root.layout(0, 0, widthPx, root.measuredHeight)

                val quickButtons = listOf(
                    R.id.menu_btn_back,
                    R.id.menu_btn_forward,
                    R.id.menu_btn_reload_stop,
                    R.id.menu_btn_bookmark,
                    R.id.menu_btn_share,
                    R.id.menu_btn_site_info,
                ).map { root.findViewById<View>(it) }

                val minTouchPx = root.resources.getDimensionPixelSize(R.dimen.touch_target_min)
                val firstW = quickButtons.first().measuredWidth
                val firstH = quickButtons.first().measuredHeight
                assertTrue("$label quick btn width >= 44dp", firstW >= minTouchPx)
                assertTrue("$label quick btn height >= 44dp", firstH >= minTouchPx)
                quickButtons.forEach { btn ->
                    assertTrue("$label quick btn width >= 44dp", btn.measuredWidth >= minTouchPx)
                    assertTrue(
                        "$label uniform width (within 1px rounding)",
                        kotlin.math.abs(firstW - btn.measuredWidth) <= 1,
                    )
                    assertEquals("$label uniform height", firstH, btn.measuredHeight)
                }

                assertEquals(
                    "$label quick row bg",
                    tokens.bg,
                    (root.findViewById<View>(R.id.menu_quick_actions_row).background as ColorDrawable).color,
                )
                assertEquals(
                    "$label desktop label color",
                    tokens.textPrimary,
                    root.findViewById<TextView>(R.id.menu_desktop_site_label).currentTextColor,
                )
                for (divId in listOf(
                    R.id.menu_divider_top,
                    R.id.menu_divider_tabs,
                    R.id.menu_divider_tools,
                    R.id.menu_divider_settings,
                )) {
                    assertEquals(
                        "$label divider $divId",
                        tokens.divider,
                        (root.findViewById<View>(divId).background as ColorDrawable).color,
                    )
                }

                val popupBg = root.background as GradientDrawable
                assertEquals(
                    "$label popup radius",
                    tokens.shapeStyle.mediumRadiusDp * density,
                    cornerRadiusOf(popupBg),
                    0.5f,
                )
                assertTrue("$label popup always keeps hairline border", strokeWidthOf(popupBg) > 0)

                menu.dismiss()
            } finally {
                controller.pause().stop().destroy()
            }
        }
    }

    @Test
    fun extensionStripAppliesCustomThemeTokensShapeBadgesAndWcagContrast() {
        val saved = themeStore.save(
            makeCustomTheme("custom-ext-strip", UiShapeStyle.PILL, showBorders = true),
            autoFixOnAccent = false,
        )!!
        ThemeController.setActiveCustomTheme(context, saved)
        val tokens = ThemeController.activeTokens(context)

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val anchor = View(activity)
            activity.setContentView(anchor)
            val menu = BrowserOverflowMenu(activity)
            val actions = listOf(
                ExtensionActionState(
                    extensionId = "ext-1@corsac.local",
                    extensionName = "Blocker",
                    type = ExtensionActionType.BROWSER_ACTION,
                    title = "Blocker",
                    badgeText = "42",
                    badgeBackgroundColor = null,
                    badgeTextColor = null,
                    enabled = true,
                    iconBitmap = null,
                    rawAction = null,
                ),
                ExtensionActionState(
                    extensionId = "ext-2@corsac.local",
                    extensionName = "Highlighter",
                    type = ExtensionActionType.BROWSER_ACTION,
                    title = "Highlighter",
                    badgeText = "7",
                    badgeBackgroundColor = Color.rgb(255, 240, 0),
                    badgeTextColor = null,
                    enabled = true,
                    iconBitmap = null,
                    rawAction = null,
                ),
            )
            menu.show(
                anchor = anchor,
                toolbarPosition = ToolbarPosition.TOP,
                state = BrowserOverflowMenu.State(
                    canGoBack = false,
                    canGoForward = false,
                    isLoading = false,
                    isBookmarked = false,
                    isDesktopMode = false,
                    isReaderable = false,
                    isReaderActive = false,
                ),
                callbacks = object : BrowserOverflowMenu.Callbacks {},
                extensionActions = actions,
            )

            val root = menu.popupContentView!!
            val density = root.resources.displayMetrics.density
            val widthPx = (268f * density).roundToInt()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            root.layout(0, 0, widthPx, root.measuredHeight)

            val slot = root.findViewById<LinearLayout>(R.id.menu_extensions_slot)
            assertEquals(View.VISIBLE, slot.visibility)
            assertEquals(3, slot.childCount) // 2 action rows + 1 divider

            val minTouchPx = root.resources.getDimensionPixelSize(R.dimen.touch_target_min)
            val row1 = slot.getChildAt(0)
            assertTrue(row1.measuredHeight >= minTouchPx)
            assertEquals(row1.paddingStart, row1.paddingEnd)
            assertEquals(tokens.textPrimary, row1.findViewById<TextView>(R.id.ext_action_title).currentTextColor)
            val badge1 = row1.findViewById<TextView>(R.id.ext_action_badge)
            assertEquals(tokens.onAccent, badge1.currentTextColor)
            assertEquals(
                tokens.shapeStyle.radiusDp(ShapeSlot.SMALL) * density,
                cornerRadiusOf(badge1.background as GradientDrawable),
                0.5f,
            )

            val row2 = slot.getChildAt(1)
            val badge2 = row2.findViewById<TextView>(R.id.ext_action_badge)
            assertEquals(Color.BLACK, badge2.currentTextColor)
            assertTrue(
                CustomThemeSpec.contrastRatio(badge2.currentTextColor, Color.rgb(255, 240, 0)) >=
                    CustomThemeSpec.MIN_AA_CONTRAST,
            )

            val stripDivider = slot.getChildAt(2)
            assertEquals(tokens.divider, (stripDivider.background as ColorDrawable).color)

            menu.dismiss()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
