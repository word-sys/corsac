// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ThemeStudioTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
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

    private fun openStudio(activity: SettingsActivity): ThemeStudioFragment {
        val studio = ThemeStudioFragment()
        activity.openSubScreen(studio, activity.getString(R.string.pref_theme_studio_title))
        activity.supportFragmentManager.executePendingTransactions()
        return studio
    }

    @Test
    fun allTenBuiltInPalettesResolveReadableTokensAndUpdateStudioPreview() {
        val palettes = AppThemePalette.values()
        assertEquals(10, palettes.size)

        for (palette in palettes) {
            ThemeController.setAppThemePalette(context, palette)
            val tokens = ThemeController.activeTokens(context)
            assertFalse("$palette should not be custom", tokens.isCustom)
            assertEquals(
                "$palette polarity",
                !ThemeController.isLightPalette(context, palette),
                tokens.isDark,
            )
            assertTrue(
                "$palette textPrimary/bg >= 4.5",
                CustomThemeSpec.contrastRatio(tokens.textPrimary, tokens.bg) >= CustomThemeSpec.MIN_AA_CONTRAST,
            )
            assertTrue(
                "$palette textPrimary/surface >= 4.5",
                CustomThemeSpec.contrastRatio(tokens.textPrimary, tokens.surface) >= CustomThemeSpec.MIN_AA_CONTRAST,
            )
        }

        ThemeController.setAppThemePalette(context, AppThemePalette.LIGHT)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val studio = openStudio(activity)
            val root = studio.requireView()
            val swatchContainer = root.findViewById<LinearLayout>(R.id.theme_studio_swatch_container)
            assertEquals(10, swatchContainer.childCount)

            palettes.forEachIndexed { index, palette ->
                val expected = CustomThemeSpec.fromBuiltInPalette(
                    context = activity,
                    palette = palette,
                    name = activity.getString(ThemeController.paletteLabelRes(palette)),
                )
                swatchContainer.getChildAt(index).performClick()

                val previewToolbar = root.findViewById<View>(R.id.theme_preview_toolbar)
                val previewTitle = root.findViewById<TextView>(R.id.theme_preview_card_title)
                assertEquals(
                    "$palette preview toolbar bg",
                    expected.bg,
                    (previewToolbar.background as ColorDrawable).color,
                )
                assertEquals(
                    "$palette preview card title text color",
                    expected.textPrimary,
                    previewTitle.currentTextColor,
                )
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun allFourShapeStylesAndBorderToggleUpdatePreviewRadiiAndStrokes() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val studio = openStudio(activity)
            val root = studio.requireView()
            val density = activity.resources.displayMetrics.density
            val previewCard = root.findViewById<View>(R.id.theme_preview_card)
            val previewUrlBar = root.findViewById<View>(R.id.theme_preview_url_bar)
            val previewTabBadge = root.findViewById<View>(R.id.theme_preview_tab_badge)
            val bordersSwitch = root.findViewById<SwitchCompat>(R.id.theme_studio_borders_switch)

            val shapeCases = listOf(
                R.id.theme_shape_sharp to UiShapeStyle.SHARP,
                R.id.theme_shape_subtle to UiShapeStyle.SUBTLE,
                R.id.theme_shape_rounded to UiShapeStyle.ROUNDED,
                R.id.theme_shape_pill to UiShapeStyle.PILL,
            )
            for ((buttonId, shape) in shapeCases) {
                root.findViewById<MaterialButton>(buttonId).performClick()
                assertEquals(
                    "$shape card radius",
                    shape.radiusDp(ShapeSlot.MEDIUM) * density,
                    cornerRadiusOf(previewCard.background as GradientDrawable),
                    0.5f,
                )
                assertEquals(
                    "$shape url bar radius",
                    shape.radiusDp(ShapeSlot.PILL) * density,
                    cornerRadiusOf(previewUrlBar.background as GradientDrawable),
                    0.5f,
                )
                assertEquals(
                    "$shape tab badge radius",
                    shape.radiusDp(ShapeSlot.SMALL) * density,
                    cornerRadiusOf(previewTabBadge.background as GradientDrawable),
                    0.5f,
                )
                assertEquals(
                    "$shape clipToOutline",
                    shape != UiShapeStyle.SHARP,
                    previewCard.clipToOutline,
                )
            }

            bordersSwitch.isChecked = false
            assertTrue(strokeWidthOf(previewCard.background as GradientDrawable) <= 0)

            bordersSwitch.isChecked = true
            assertTrue(strokeWidthOf(previewCard.background as GradientDrawable) > 0)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun allThreeToolbarDensitiesUpdatePreviewAndBrowserToolbarHeights() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val studio = openStudio(activity)
            val root = studio.requireView()
            val density = activity.resources.displayMetrics.density
            val previewToolbar = root.findViewById<View>(R.id.theme_preview_toolbar)
            val previewUrlBar = root.findViewById<View>(R.id.theme_preview_url_bar)

            val browserToolbar = BrowserToolbarView(ThemeController.wrapWithActiveTheme(context))
            val toolbarDensity = browserToolbar.resources.displayMetrics.density

            val densityCases = listOf(
                R.id.theme_density_compact to ToolbarDensity.COMPACT,
                R.id.theme_density_standard to ToolbarDensity.STANDARD,
                R.id.theme_density_comfortable to ToolbarDensity.COMFORTABLE,
            )
            for ((buttonId, mode) in densityCases) {
                root.findViewById<MaterialButton>(buttonId).performClick()
                assertEquals(
                    "$mode preview toolbar height",
                    (mode.toolbarHeightDp * density).toInt(),
                    previewToolbar.layoutParams.height,
                )
                assertEquals(
                    "$mode preview url bar height",
                    (mode.urlBarHeightDp * density).toInt(),
                    previewUrlBar.layoutParams.height,
                )

                val tokens = ThemeController.activeTokens(context).copy(
                    surfaceStyle = UiSurfaceStyle(toolbarDensity = mode),
                )
                browserToolbar.applyTokens(tokens)
                assertEquals(
                    "$mode BrowserToolbarView row height",
                    (mode.toolbarHeightDp * toolbarDensity).roundToInt(),
                    browserToolbar.binding.toolbarRow.layoutParams.height,
                )
                assertEquals(
                    "$mode BrowserToolbarView urlPill height",
                    (mode.urlBarHeightDp * toolbarDensity).roundToInt(),
                    browserToolbar.binding.urlPill.layoutParams.height,
                )
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun colorPickerHslModeAndApplyPersistActiveCustomTheme() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val studio = openStudio(activity)
            val root = studio.requireView()

            root.findViewById<View>(R.id.theme_token_accent).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            assertNotNull(dialog)

            dialog!!.findViewById<MaterialButton>(R.id.picker_mode_hsl)!!.performClick()
            assertEquals(
                activity.getString(R.string.theme_picker_ch_h),
                dialog.findViewById<TextView>(R.id.picker_ch1_label)!!.text.toString(),
            )
            assertEquals(
                activity.getString(R.string.theme_picker_ch_s),
                dialog.findViewById<TextView>(R.id.picker_ch2_label)!!.text.toString(),
            )
            assertEquals(
                activity.getString(R.string.theme_picker_ch_l),
                dialog.findViewById<TextView>(R.id.picker_ch3_label)!!.text.toString(),
            )

            val darkTeal = Color.rgb(15, 76, 92)
            dialog.findViewById<EditText>(R.id.picker_hex_input)!!
                .setText(CustomThemeSpec.formatHexRgb(darkTeal))
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            root.findViewById<EditText>(R.id.theme_studio_name_input).setText("Studio Teal")
            root.findViewById<MaterialButton>(R.id.theme_btn_apply).performClick()
            shadowOf(Looper.getMainLooper()).idle()

            val active = ThemeController.getActiveCustomTheme(context)
            assertNotNull(active)
            assertEquals("Studio Teal", active!!.name)
            assertEquals(darkTeal, active.accent)
            assertTrue(
                "onAccent contrast >= 4.5",
                CustomThemeSpec.contrastRatio(active.onAccent, active.accent) >= CustomThemeSpec.MIN_AA_CONTRAST,
            )
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun switchVisualTokensMaintainHighCheckedVsUncheckedContrastAcrossAllDarkPalettes() {
        val darkPalettes = listOf(
            AppThemePalette.DARK,
            AppThemePalette.AMOLED,
            AppThemePalette.NORD,
            AppThemePalette.CATPPUCCIN_MOCHA,
            AppThemePalette.SOLARIZED_DARK,
            AppThemePalette.GRUVBOX_DARK,
        )
        for (palette in darkPalettes) {
            ThemeController.setAppThemePalette(context, palette)
            val tokens = ThemeController.activeTokens(context)
            val sw = ThemeStudioFragment.resolveSwitchVisualTokens(tokens)
            val checkedThumbVsTrack = ColorUtils.calculateContrast(sw.checkedThumb, sw.checkedTrack)
            val uncheckedThumbVsTrack = ColorUtils.calculateContrast(sw.uncheckedThumb, sw.uncheckedTrack)
            val checkedVsUncheckedTrack = ColorUtils.calculateContrast(sw.checkedTrack, sw.uncheckedTrack)
            assertTrue(
                "$palette checked thumb/track contrast=${"%.2f".format(checkedThumbVsTrack)} < 4.5",
                checkedThumbVsTrack >= 4.5,
            )
            assertTrue(
                "$palette unchecked thumb/track contrast=${"%.2f".format(uncheckedThumbVsTrack)} < 2.5",
                uncheckedThumbVsTrack >= 2.5,
            )
            assertTrue(
                "$palette checked/unchecked track contrast=${"%.2f".format(checkedVsUncheckedTrack)} < 2.5",
                checkedVsUncheckedTrack >= 2.5,
            )
            assertTrue(
                "$palette unchecked track must stay distinct from background",
                sw.uncheckedTrack != tokens.bg,
            )
        }
        // Phone default has unconstrained dialog_max_width (0dp).
        assertEquals(0, context.resources.getDimensionPixelSize(R.dimen.dialog_max_width))
        assertEquals(null, ThemeApplier.resolveDialogTargetWidthPx(0, 360))
    }

    @Test
    @Config(sdk = [23], qualifiers = "sw600dp-w768dp-h1024dp-mdpi")
    fun sw600dpTabletQualifiersResolveExpandedPaddingAndDialogMaxWidth() {
        val density = context.resources.displayMetrics.density
        assertEquals((28f * density).roundToInt(), context.resources.getDimensionPixelSize(R.dimen.content_padding_horizontal))
        assertEquals((24f * density).roundToInt(), context.resources.getDimensionPixelSize(R.dimen.bar_padding_horizontal))
        val maxWidthPx = context.resources.getDimensionPixelSize(R.dimen.dialog_max_width)
        assertEquals((520f * density).roundToInt(), maxWidthPx)
        val screenWidthPx = (768f * density).roundToInt()
        assertEquals(maxWidthPx, ThemeApplier.resolveDialogTargetWidthPx(maxWidthPx, screenWidthPx))
    }
}
