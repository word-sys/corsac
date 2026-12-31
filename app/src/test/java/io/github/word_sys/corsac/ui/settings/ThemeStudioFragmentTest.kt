// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.widget.Toolbar
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ThemeStore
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
class ThemeStudioFragmentTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var themeStore: ThemeStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        themeStore = ThemeStore(context)
    }

    private fun cornerRadiusOf(drawable: GradientDrawable): Float {
        val stateField = GradientDrawable::class.java.getDeclaredField("mGradientState")
        stateField.isAccessible = true
        val state = stateField.get(drawable)!!
        val radiusField = state.javaClass.getDeclaredField("mRadius")
        radiusField.isAccessible = true
        return radiusField.getFloat(state)
    }

    private fun openStudio(activity: SettingsActivity): ThemeStudioFragment {
        activity.openSubScreen(AppearanceSettingsFragment(), activity.getString(R.string.settings_appearance_title))
        activity.supportFragmentManager.executePendingTransactions()
        val appearance = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AppearanceSettingsFragment
        val studioPref = appearance.findPreference<Preference>(AppearanceSettingsFragment.KEY_OPEN_THEME_STUDIO)
        assertNotNull(studioPref)
        studioPref!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()
        return activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as ThemeStudioFragment
    }

    @Test
    fun opensFromAppearanceSettingsAndRendersAllBuiltInSwatches() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.pref_theme_studio_title), toolbar.title.toString())

        val swatchContainer = studio.requireView().findViewById<LinearLayout>(R.id.theme_studio_swatch_container)
        assertTrue(swatchContainer.childCount >= AppThemePalette.values().size)
        assertEquals(10, swatchContainer.childCount)

        controller.pause().stop().destroy()
    }

    @Test
    fun selectingPillAndComfortableUpdatesLivePreviewImmediately() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)
        val root = studio.requireView()
        val density = activity.resources.displayMetrics.density

        root.findViewById<MaterialButton>(R.id.theme_shape_pill).performClick()
        root.findViewById<MaterialButton>(R.id.theme_density_comfortable).performClick()

        val previewCard = root.findViewById<View>(R.id.theme_preview_card)
        val cardBg = previewCard.background as GradientDrawable
        assertEquals(UiShapeStyle.PILL.mediumRadiusDp * density, cornerRadiusOf(cardBg), 0.5f)

        val previewUrl = root.findViewById<View>(R.id.theme_preview_url_bar)
        val urlBg = previewUrl.background as GradientDrawable
        assertEquals(UiShapeStyle.PILL.pillRadiusDp * density, cornerRadiusOf(urlBg), 0.5f)

        val previewToolbar = root.findViewById<View>(R.id.theme_preview_toolbar)
        assertEquals(
            (ToolbarDensity.COMFORTABLE.toolbarHeightDp * density).toInt(),
            previewToolbar.layoutParams.height,
        )

        controller.pause().stop().destroy()
    }

    @Test
    fun lowContrastSelectionShowsContrastWarningBanner() {
        val lowContrast = CustomThemeSpec(
            id = "custom-low-contrast",
            name = "Foggy",
            isDark = false,
            bg = Color.rgb(200, 200, 200),
            surface = Color.rgb(205, 205, 205),
            surfaceElevated = Color.rgb(210, 210, 210),
            divider = Color.rgb(180, 180, 180),
            textPrimary = Color.rgb(190, 190, 190),
            textSecondary = Color.rgb(195, 195, 195),
            accent = Color.rgb(190, 190, 190),
            onAccent = Color.rgb(200, 200, 200),
            touchHighlight = Color.argb(40, 0, 0, 0),
        )
        themeStore.save(lowContrast, autoFixOnAccent = false)
        ThemeController.setActiveCustomTheme(context, lowContrast)

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)
        val warning = studio.requireView().findViewById<View>(R.id.theme_studio_contrast_warning)
        val warningText = studio.requireView().findViewById<TextView>(R.id.theme_studio_contrast_warning_text)

        assertEquals(View.VISIBLE, warning.visibility)
        assertTrue(warningText.text.toString().contains("4.5:1"))

        controller.pause().stop().destroy()
    }

    @Test
    fun colorPickerDialogUpdatesTokenColorViaHexInput() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)
        val root = studio.requireView()

        root.findViewById<View>(R.id.theme_token_bg).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
        assertNotNull(dialog)

        val hexInput = dialog!!.findViewById<EditText>(R.id.picker_hex_input)!!
        val targetHex = CustomThemeSpec.formatHexRgb(Color.rgb(18, 52, 86))
        hexInput.setText(targetHex)
        val ch1 = dialog.findViewById<SeekBar>(R.id.picker_ch1_seek)!!
        assertEquals(18, ch1.progress)

        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(targetHex, root.findViewById<TextView>(R.id.theme_token_bg_hex).text.toString())

        controller.pause().stop().destroy()
    }

    @Test
    fun saveDuplicateDeleteAndResetPersistInThemeStoreAndUpdateAppearanceSummary() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)
        val root = studio.requireView()

        // Save new custom theme
        root.findViewById<EditText>(R.id.theme_studio_name_input).setText("Sunset Lab")
        root.findViewById<MaterialButton>(R.id.theme_btn_save).performClick()
        themeStore.invalidateCache()
        assertEquals(1, themeStore.getAll().size)
        val saved = themeStore.getAll().first()
        assertEquals("Sunset Lab", saved.name)

        // Duplicate saved custom theme
        root.findViewById<MaterialButton>(R.id.theme_btn_duplicate).performClick()
        themeStore.invalidateCache()
        assertEquals(2, themeStore.getAll().size)
        val duplicate = themeStore.getAll().last()
        assertTrue(duplicate.name.contains("Copy"))

        // Activate duplicate to verify Appearance summary reflects custom theme
        ThemeController.setActiveCustomTheme(context, duplicate)
        val appearanceCheck = AppearanceSettingsFragment()
        activity.openSubScreen(appearanceCheck, "Appearance")
        activity.supportFragmentManager.executePendingTransactions()
        val appThemePref = appearanceCheck.findPreference<ListPreference>(CorsacPreferences.KEY_APP_THEME)
        assertEquals(
            activity.getString(R.string.pref_app_theme_custom_summary, duplicate.name),
            appThemePref?.summary?.toString(),
        )

        // Pop back to studio and delete duplicate
        activity.supportFragmentManager.popBackStackImmediate()
        root.findViewById<MaterialButton>(R.id.theme_btn_delete).performClick()
        themeStore.invalidateCache()
        assertEquals(1, themeStore.getAll().size)
        assertEquals(saved.id, themeStore.getAll().first().id)

        // Reset restores sharp default shape
        root.findViewById<MaterialButton>(R.id.theme_shape_pill).performClick()
        root.findViewById<MaterialButton>(R.id.theme_btn_reset).performClick()
        val cardBg = root.findViewById<View>(R.id.theme_preview_card).background as GradientDrawable
        assertEquals(0f, cornerRadiusOf(cardBg), 0.01f)
        assertFalse(root.findViewById<MaterialButton>(R.id.theme_btn_delete).isEnabled)
        shadowOf(Looper.getMainLooper()).idle()

        controller.pause().stop().destroy()
    }

    @Test
    fun selectingAmoledSwatchUpdatesEditorAndHostToolbarLiveAndRestoresOnBack() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        val amoledTokens = ThemeController.activeTokens(context)
        ThemeController.setAppThemePalette(context, AppThemePalette.LIGHT)
        val lightTokens = ThemeController.activeTokens(context)

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val studio = openStudio(activity)
        val root = studio.requireView()
        val swatchContainer = root.findViewById<LinearLayout>(R.id.theme_studio_swatch_container)
        val amoledIndex = AppThemePalette.values().indexOf(AppThemePalette.AMOLED)
        assertTrue(amoledIndex >= 0)

        swatchContainer.getChildAt(amoledIndex).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(Color.BLACK, (root.findViewById<View>(R.id.theme_studio_root).background as ColorDrawable).color)
        assertEquals(amoledTokens.textPrimary, root.findViewById<EditText>(R.id.theme_studio_name_input).currentTextColor)
        assertEquals(amoledTokens.textPrimary, root.findViewById<SwitchCompat>(R.id.theme_studio_borders_switch).currentTextColor)
        assertEquals(amoledTokens.textPrimary, root.findViewById<SwitchCompat>(R.id.theme_studio_dark_switch).currentTextColor)
        assertEquals(amoledTokens.textPrimary, root.findViewById<TextView>(R.id.theme_token_bg_label).currentTextColor)
        assertEquals(Color.BLACK, (activity.findViewById<Toolbar>(R.id.settings_toolbar).background as ColorDrawable).color)

        activity.supportFragmentManager.popBackStackImmediate()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(lightTokens.bg, (activity.findViewById<Toolbar>(R.id.settings_toolbar).background as ColorDrawable).color)

        controller.pause().stop().destroy()
    }
}
