// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Context
import android.content.res.Configuration
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceManager
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ThemeController
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class UiConsistencyAuditTest {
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

    private fun assertContrastAa(label: String, fg: Int, bg: Int) {
        val ratio = ColorUtils.calculateContrast(fg, bg)
        assertTrue(
            "$label contrast=${"%.2f".format(ratio)} < 4.5 (fg=#${Integer.toHexString(fg)}, bg=#${Integer.toHexString(bg)})",
            ratio >= 4.5,
        )
    }

    @Test
    fun securityStatusColorsPassWcagAaAcrossAllPalettes() {
        val lightConfig = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        val lightCtx = context.createConfigurationContext(lightConfig)
        val lightSecure = ContextCompat.getColor(lightCtx, R.color.chrome_security_secure)
        val lightInsecure = ContextCompat.getColor(lightCtx, R.color.chrome_security_insecure)
        val lightBgs = listOf(
            "light_bg" to R.color.chrome_bg,
            "light_surface" to R.color.chrome_surface,
            "light_elevated" to R.color.chrome_surface_elevated,
            "classic_gray_bg" to R.color.classic_gray_chrome_bg,
            "classic_gray_elevated" to R.color.classic_gray_chrome_surface_elevated,
        )
        for ((name, resId) in lightBgs) {
            val bg = ContextCompat.getColor(lightCtx, resId)
            assertContrastAa("light secure on $name", lightSecure, bg)
            assertContrastAa("light insecure on $name", lightInsecure, bg)
        }

        val nightConfig = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val nightCtx = context.createConfigurationContext(nightConfig)
        val nightSecure = ContextCompat.getColor(nightCtx, R.color.chrome_security_secure)
        val nightInsecure = ContextCompat.getColor(nightCtx, R.color.chrome_security_insecure)
        val darkBgs = listOf(
            "dark_bg" to R.color.chrome_bg,
            "dark_surface" to R.color.chrome_surface,
            "dark_elevated" to R.color.chrome_surface_elevated,
            "amoled_bg" to R.color.amoled_chrome_bg,
            "amoled_surface" to R.color.amoled_chrome_surface,
            "amoled_elevated" to R.color.amoled_chrome_surface_elevated,
        )
        for ((name, resId) in darkBgs) {
            val bg = ContextCompat.getColor(nightCtx, resId)
            assertContrastAa("night secure on $name", nightSecure, bg)
            assertContrastAa("night insecure on $name", nightInsecure, bg)
        }
    }

    @Test
    fun keyLayoutsPreserveTouchTargetsAndZeroInsetsAtLargeFontScale() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        val largeFontConfig = Configuration(context.resources.configuration).apply {
            fontScale = 1.3f
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val themedCtx = ThemeController.wrapWithActiveTheme(
            context.createConfigurationContext(largeFontConfig),
        )
        val inflater = LayoutInflater.from(themedCtx)
        val widthPx = (360f * themedCtx.resources.displayMetrics.density).roundToInt()
        val minTouchPx = themedCtx.resources.getDimensionPixelSize(R.dimen.touch_target_min)

        fun measureView(view: View) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            view.layout(0, 0, widthPx, view.measuredHeight)
        }

        val homeRoot = LinearLayout(themedCtx).apply { orientation = LinearLayout.VERTICAL }
        inflater.inflate(R.layout.view_home_page, homeRoot, true)
        measureView(homeRoot)
        val chips = listOf(
            homeRoot.findViewById<TextView>(R.id.home_chip_bookmarks),
            homeRoot.findViewById<TextView>(R.id.home_chip_history),
            homeRoot.findViewById<TextView>(R.id.home_chip_downloads),
            homeRoot.findViewById<TextView>(R.id.home_chip_extensions),
        )
        for (chip in chips) {
            assertTrue("${chip.id} height >= touch_target_min", chip.measuredHeight >= minTouchPx)
            assertEquals(chips.first().measuredHeight, chip.measuredHeight)
        }

        val crashBanner = inflater.inflate(R.layout.view_crash_banner, null, false)
        measureView(crashBanner)
        val closeBtn = crashBanner.findViewById<View>(R.id.crash_banner_close)
        val reloadBtn = crashBanner.findViewById<View>(R.id.crash_banner_reload)
        assertEquals(closeBtn.measuredHeight, reloadBtn.measuredHeight)
        assertTrue(closeBtn.measuredHeight >= minTouchPx)
        if (closeBtn is MaterialButton) {
            assertEquals(0, closeBtn.insetTop)
            assertEquals(0, closeBtn.insetBottom)
        }
        if (reloadBtn is MaterialButton) {
            assertEquals(0, reloadBtn.insetTop)
            assertEquals(0, reloadBtn.insetBottom)
        }

        val awesomeRoot = inflater.inflate(R.layout.view_awesome_screen, null, false)
        awesomeRoot.visibility = View.VISIBLE
        measureView(awesomeRoot)
        val cancelBtn = awesomeRoot.findViewById<View>(R.id.awesome_btn_cancel)
        val panelTabs = awesomeRoot.findViewById<View>(R.id.awesome_panel_tabs)
        assertTrue("awesome_btn_cancel height >= touch_target_min", cancelBtn.measuredHeight >= minTouchPx)
        assertTrue("awesome_panel_tabs height >= touch_target_min", panelTabs.measuredHeight >= minTouchPx)

        val menuPopup = inflater.inflate(R.layout.popup_browser_menu, null, false)
        measureView(menuPopup)
        for (id in listOf(R.id.menu_new_tab, R.id.menu_extensions, R.id.menu_settings)) {
            val row = menuPopup.findViewById<TextView>(id)
            assertTrue("menu row $id height >= touch_target_min", row.measuredHeight >= minTouchPx)
            assertEquals(TextUtils.TruncateAt.END, row.ellipsize)
        }
    }
}
