// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceManager
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.bookmarks.BookmarksFragment
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.history.HistoryFragment
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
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
class ExtensionsThemeAndLayoutTest {
    private lateinit var context: Context
    private lateinit var themeStore: ThemeStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        themeStore = ThemeStore(context)
        CorsacDrawableFactory.clearCache()
        ExtensionsFragment.skipRuntimeSyncForTesting = true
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
        context.getSharedPreferences(ThemeController.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun fullScreenFragments(): List<Pair<String, () -> DialogFragment>> = listOf(
        ExtensionsFragment.TAG to { ExtensionsFragment.newInstance() },
        HistoryFragment.TAG to { HistoryFragment.newInstance() },
        TabTrayFragment.TAG to { TabTrayFragment.newInstance() },
        BookmarksFragment.TAG to { BookmarksFragment.newInstance() },
        DownloadsFragment.TAG to { DownloadsFragment.newInstance() },
    )

    private fun customAuditTheme(
        id: String,
        shapeStyle: UiShapeStyle,
        toolbarDensity: ToolbarDensity = ToolbarDensity.COMFORTABLE,
    ): CustomThemeSpec {
        val accent = Color.rgb(38, 128, 168)
        return CustomThemeSpec(
            id = id,
            name = "Dialog Audit",
            isDark = true,
            bg = Color.rgb(16, 22, 30),
            surface = Color.rgb(26, 34, 46),
            surfaceElevated = Color.rgb(34, 44, 58),
            divider = Color.rgb(58, 72, 92),
            textPrimary = Color.rgb(238, 242, 248),
            textSecondary = Color.rgb(184, 194, 208),
            accent = accent,
            onAccent = CustomThemeSpec.bestOnColor(accent),
            touchHighlight = CustomThemeSpec.defaultTouchHighlight(true, Color.WHITE),
            shapeStyle = shapeStyle,
            toolbarDensity = toolbarDensity,
            showBorders = true,
        )
    }

    @Suppress("DEPRECATION")
    @Test
    fun extensionsFragmentAmoledAndCustomThemesKeepEqualBottomBarButtonsAcrossAllShapes() {
        val scenarios = mutableListOf<Pair<String, () -> Unit>>()
        for (shape in listOf(UiShapeStyle.SHARP, UiShapeStyle.PILL)) {
            scenarios += "AMOLED/$shape" to {
                ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
                ThemeController.setUiSurfaceStyle(context, UiSurfaceStyle(shapeStyle = shape))
            }
            scenarios += "NORD/$shape" to {
                ThemeController.setAppThemePalette(context, AppThemePalette.NORD)
                ThemeController.setUiSurfaceStyle(context, UiSurfaceStyle(shapeStyle = shape))
            }
            scenarios += "CUSTOM/$shape" to {
                val saved = themeStore.save(
                    customAuditTheme("custom-ext-${shape.prefValue}", shapeStyle = shape),
                    autoFixOnAccent = false,
                )!!
                ThemeController.setActiveCustomTheme(context, saved)
            }
        }

        for ((label, activate) in scenarios) {
            activate()
            val tokens = ThemeController.activeTokens(context)
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            try {
                val fragment = ExtensionsFragment.newInstance()
                fragment.showNow(activity.supportFragmentManager, ExtensionsFragment.TAG)
                ShadowLooper.idleMainLooper()

                val root = fragment.view!!
                val dialog = fragment.dialog!!
                assertEquals("$label root bg", tokens.bg, (root.background as ColorDrawable).color)
                assertEquals("$label statusBarColor", tokens.bg, dialog.window!!.statusBarColor)
                assertEquals("$label navigationBarColor", tokens.bg, dialog.window!!.navigationBarColor)

                val density = root.resources.displayMetrics.density
                val widthPx = (360f * density).roundToInt()
                val heightPx = (640f * density).roundToInt()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, widthPx, heightPx)

                val installBtn = root.findViewById<MaterialButton>(R.id.extensions_btn_install_local)
                val browseBtn = root.findViewById<MaterialButton>(R.id.extensions_btn_browse_amo)
                val minTouchPx = root.resources.getDimensionPixelSize(R.dimen.touch_target_min)

                assertEquals("$label equal height", browseBtn.measuredHeight, installBtn.measuredHeight)
                assertEquals("$label equal width", browseBtn.measuredWidth, installBtn.measuredWidth)
                assertTrue("$label height >= touch_target_min", installBtn.measuredHeight >= minTouchPx)
                assertEquals("$label install insetTop", 0, installBtn.insetTop)
                assertEquals("$label install insetBottom", 0, installBtn.insetBottom)
                assertEquals("$label browse insetTop", 0, browseBtn.insetTop)
                assertEquals("$label browse insetBottom", 0, browseBtn.insetBottom)
                assertEquals("$label browse accent tint", tokens.accent, browseBtn.backgroundTintList?.defaultColor)

                fragment.dismissAllowingStateLoss()
                activity.supportFragmentManager.executePendingTransactions()
                ShadowLooper.idleMainLooper()
            } finally {
                controller.pause().stop().destroy()
            }
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun allFiveFullScreenDialogFragmentsMaintainThemeAndContrastAcrossCuratedAndCustomPalettes() {
        val scenarios = listOf<Pair<String, () -> Unit>>(
            "AMOLED" to { ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED) },
            "NORD" to { ThemeController.setAppThemePalette(context, AppThemePalette.NORD) },
            "CATPPUCCIN_MOCHA" to { ThemeController.setAppThemePalette(context, AppThemePalette.CATPPUCCIN_MOCHA) },
            "SOLARIZED_DARK" to { ThemeController.setAppThemePalette(context, AppThemePalette.SOLARIZED_DARK) },
            "GRUVBOX_DARK" to { ThemeController.setAppThemePalette(context, AppThemePalette.GRUVBOX_DARK) },
            "SLATE_BLUE" to { ThemeController.setAppThemePalette(context, AppThemePalette.SLATE_BLUE) },
            "CUSTOM" to {
                val saved = themeStore.save(
                    customAuditTheme(
                        id = "custom-dialog-audit",
                        shapeStyle = UiShapeStyle.ROUNDED,
                        toolbarDensity = ToolbarDensity.COMFORTABLE,
                    ),
                    autoFixOnAccent = false,
                )!!
                ThemeController.setActiveCustomTheme(context, saved)
            },
        )

        for ((label, activate) in scenarios) {
            activate()
            val tokens = ThemeController.activeTokens(context)
            assertTrue(
                "$label textPrimary/bg >= 4.5",
                CustomThemeSpec.contrastRatio(tokens.textPrimary, tokens.bg) >= CustomThemeSpec.MIN_AA_CONTRAST,
            )

            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            try {
                for ((tag, factory) in fullScreenFragments()) {
                    val fragment = factory()
                    fragment.showNow(activity.supportFragmentManager, tag)
                    ShadowLooper.idleMainLooper()

                    val dialog = fragment.dialog
                    val root = fragment.view
                    assertNotNull("$label/$tag dialog", dialog)
                    assertNotNull("$label/$tag root", root)
                    assertEquals(
                        "$label/$tag root bg",
                        tokens.bg,
                        (root!!.background as ColorDrawable).color,
                    )
                    assertEquals("$label/$tag statusBarColor", tokens.bg, dialog!!.window!!.statusBarColor)
                    assertEquals("$label/$tag navigationBarColor", tokens.bg, dialog.window!!.navigationBarColor)

                    fragment.dismissAllowingStateLoss()
                    activity.supportFragmentManager.executePendingTransactions()
                    ShadowLooper.idleMainLooper()
                }
            } finally {
                controller.pause().stop().destroy()
            }
        }
    }
}
