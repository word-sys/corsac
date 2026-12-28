// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.extensions.ExtensionsFragment
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ThemePropagationEngineTest {
    private lateinit var context: Context
    private lateinit var themeStore: ThemeStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        ExtensionsFragment.skipRuntimeSyncForTesting = true
        themeStore = ThemeStore(context)
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        ExtensionsFragment.skipRuntimeSyncForTesting = false
        clearPrefs()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun sampleCustomTheme(): CustomThemeSpec = CustomThemeSpec(
        id = "custom-ocean",
        name = "Ocean Forge",
        isDark = true,
        bg = Color.parseColor("#112233"),
        surface = Color.parseColor("#1A3046"),
        surfaceElevated = Color.parseColor("#0C1824"),
        divider = Color.parseColor("#2E4A66"),
        textPrimary = Color.parseColor("#F0F6FC"),
        textSecondary = Color.parseColor("#B0C4D8"),
        accent = Color.parseColor("#FF6600"),
        onAccent = Color.parseColor("#0C1824"),
        touchHighlight = Color.parseColor("#2EF0F6FC"),
        shapeStyle = UiShapeStyle.PILL,
        toolbarDensity = ToolbarDensity.COMFORTABLE,
        showBorders = true,
    )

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

    @Test
    fun activeTokensSwitchCleanlyBetweenAmoledNordAndCustomTheme() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        val amoled = ThemeController.activeTokens(context)
        assertFalse(amoled.isCustom)
        assertTrue(amoled.isDark)
        assertEquals(Color.parseColor("#000000"), amoled.bg)

        ThemeController.setAppThemePalette(context, AppThemePalette.NORD)
        val nord = ThemeController.activeTokens(context)
        assertFalse(nord.isCustom)
        assertTrue(nord.isDark)
        assertEquals(Color.parseColor("#2E3440"), nord.bg)
        assertEquals(Color.parseColor("#88C0D0"), nord.accent)

        val saved = themeStore.save(sampleCustomTheme())!!
        ThemeController.setActiveCustomTheme(context, saved)
        val custom = ThemeController.activeTokens(context)
        assertTrue(custom.isCustom)
        assertEquals("custom-ocean", custom.customThemeId)
        assertEquals(Color.parseColor("#112233"), custom.bg)
        assertEquals(Color.parseColor("#FF6600"), custom.accent)
        assertEquals(UiShapeStyle.PILL, custom.shapeStyle)
        assertEquals(ToolbarDensity.COMFORTABLE, custom.toolbarDensity)
    }

    @Test
    fun toolbarAndHomeViewUpdateAcrossAmoledNordAndCustomTheme() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val density = themed.resources.displayMetrics.density
        val toolbar = BrowserToolbarView(themed)
        val home = HomeView(themed)

        val scenarios = listOf(
            { ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED) },
            { ThemeController.setAppThemePalette(context, AppThemePalette.NORD) },
            {
                val saved = themeStore.save(sampleCustomTheme())!!
                ThemeController.setActiveCustomTheme(context, saved)
                Unit
            },
        )
        for (activate in scenarios) {
            activate()
            val tokens = ThemeController.activeTokens(context)
            toolbar.applyTokens(tokens)
            home.applyTokens(tokens)
            home.render(isPrivate = false, topSites = emptyList())

            assertEquals(tokens.bg, (toolbar.background as ColorDrawable).color)
            assertEquals(
                (tokens.toolbarDensity.toolbarHeightDp * density).roundToInt(),
                toolbar.binding.toolbarRow.layoutParams.height,
            )
            assertEquals(
                tokens.shapeStyle.pillRadiusDp * density,
                cornerRadiusOf(toolbar.binding.urlPill.background as GradientDrawable),
                0.01f,
            )
            assertEquals(tokens.bg, (home.background as ColorDrawable).color)
            val chipBg = home.findViewById<TextView>(R.id.home_chip_bookmarks).background as RippleDrawable
            val chipContent = chipBg.getDrawable(0) as GradientDrawable
            assertEquals(tokens.shapeStyle.pillRadiusDp * density, cornerRadiusOf(chipContent), 0.01f)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun extensionsFragmentAndDialogsApplyCustomThemeTokens() {
        val saved = themeStore.save(sampleCustomTheme())!!
        ThemeController.setActiveCustomTheme(context, saved)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val expectedBg = Color.parseColor("#112233")
            val expectedElevated = Color.parseColor("#0C1824")
            val expectedAccent = Color.parseColor("#FF6600")

            val extFragment = ExtensionsFragment.newInstance()
            extFragment.showNow(activity.supportFragmentManager, ExtensionsFragment.TAG)
            ShadowLooper.idleMainLooper()

            val extRoot = extFragment.view!!
            assertEquals(expectedBg, (extRoot.background as ColorDrawable).color)
            assertEquals(expectedBg, extFragment.dialog!!.window!!.statusBarColor)
            assertEquals(expectedBg, extFragment.dialog!!.window!!.navigationBarColor)
            val browseBtn = extRoot.findViewById<MaterialButton>(R.id.extensions_btn_browse_amo)
            assertEquals(expectedAccent, browseBtn.backgroundTintList?.defaultColor)

            extFragment.dismissAllowingStateLoss()
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()

            val summaryDialog = ProtectionSummaryDialog.show(activity)
            assertNotNull(summaryDialog)
            val summaryTitle = summaryDialog!!.findViewById<TextView>(R.id.protection_summary_title)!!
            val summaryScroll = summaryTitle.parent.parent as android.view.View
            assertEquals(expectedElevated, (summaryScroll.background as ColorDrawable).color)
            summaryDialog.dismiss()

            val securityDialog = SecurityInfoDialog.show(
                activity = activity,
                state = TabState(tabId = "tab-1", url = "https://example.com", isSecure = true),
                trackingProtectionEnabled = true,
                onToggleTrackingProtection = {},
                onClearSiteData = {},
            )
            assertNotNull(securityDialog)
            val securityHost = securityDialog!!.findViewById<TextView>(R.id.security_host)!!
            val securityScroll = securityHost.parent.parent as android.view.View
            assertEquals(expectedElevated, (securityScroll.background as ColorDrawable).color)
            securityDialog.dismiss()
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
