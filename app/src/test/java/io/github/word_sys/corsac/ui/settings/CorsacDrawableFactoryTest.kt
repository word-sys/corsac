// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class CorsacDrawableFactoryTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @Test
    fun uiShapeStyleAndToolbarDensityParseAndPersistCorrectly() {
        assertEquals(UiShapeStyle.SHARP, UiShapeStyle.fromPrefValue("sharp"))
        assertEquals(UiShapeStyle.SUBTLE, UiShapeStyle.fromPrefValue("SUBTLE"))
        assertEquals(UiShapeStyle.ROUNDED, UiShapeStyle.fromPrefValue("rounded"))
        assertEquals(UiShapeStyle.PILL, UiShapeStyle.fromPrefValue("Pill"))
        assertEquals(UiShapeStyle.SHARP, UiShapeStyle.fromPrefValue("unknown"))
        assertEquals(UiShapeStyle.SHARP, UiShapeStyle.fromPrefValue(null))

        assertEquals(ToolbarDensity.COMPACT, ToolbarDensity.fromPrefValue("compact"))
        assertEquals(ToolbarDensity.STANDARD, ToolbarDensity.fromPrefValue("STANDARD"))
        assertEquals(ToolbarDensity.COMFORTABLE, ToolbarDensity.fromPrefValue("comfortable"))
        assertEquals(ToolbarDensity.STANDARD, ToolbarDensity.fromPrefValue("bogus"))
        assertEquals(ToolbarDensity.STANDARD, ToolbarDensity.fromPrefValue(null))

        val prefs = CorsacPreferences(context)
        assertEquals(UiSurfaceStyle(), prefs.uiSurfaceStyle)

        val custom = UiSurfaceStyle(
            shapeStyle = UiShapeStyle.PILL,
            toolbarDensity = ToolbarDensity.COMFORTABLE,
            showBorders = false,
        )
        ThemeController.setUiSurfaceStyle(context, custom)
        assertEquals(custom, ThemeController.getUiSurfaceStyle(context))
        assertEquals(custom, prefs.uiSurfaceStyle)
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

    @Test
    @Config(sdk = [23], qualifiers = "xxxhdpi")
    fun cachedDrawablesPreserveExactStrokeAndRadiusOnHighDensityAndIsolateSizeMutations() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val density = themed.resources.displayMetrics.density
        assertTrue("Expected xxxhdpi density >= 3.5, got $density", density >= 3.5f)

        val tabStrokePx = themed.resources.getDimensionPixelSize(R.dimen.tab_counter_stroke)
        val missOutline = CorsacDrawableFactory.outlineStroke(
            themed,
            Color.WHITE,
            UiShapeStyle.SHARP,
            ShapeSlot.SMALL,
            tabStrokePx,
        )
        val hitOutline = CorsacDrawableFactory.outlineStroke(
            themed,
            Color.WHITE,
            UiShapeStyle.SHARP,
            ShapeSlot.SMALL,
            tabStrokePx,
        )
        assertTrue("Expected cache hit on second outlineStroke call", CorsacDrawableFactory.cacheHits >= 1)
        assertEquals(tabStrokePx, strokeWidthOf(missOutline))
        assertEquals(tabStrokePx, strokeWidthOf(hitOutline))

        val hairlinePx = themed.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
        val missSurface = CorsacDrawableFactory.surface(
            themed,
            Color.BLACK,
            Color.GRAY,
            UiShapeStyle.ROUNDED,
            ShapeSlot.MEDIUM,
            hairlinePx,
        )
        val hitSurface = CorsacDrawableFactory.surface(
            themed,
            Color.BLACK,
            Color.GRAY,
            UiShapeStyle.ROUNDED,
            ShapeSlot.MEDIUM,
            hairlinePx,
        )
        assertEquals(10f * density, cornerRadiusOf(missSurface), 0.01f)
        assertEquals(10f * density, cornerRadiusOf(hitSurface), 0.01f)
        assertEquals(hairlinePx, strokeWidthOf(missSurface))
        assertEquals(hairlinePx, strokeWidthOf(hitSurface))

        // switchThumb calls setSize() on its returned drawable; it must not poison surfaceCache.
        val thumb = CorsacDrawableFactory.switchThumb(
            themed,
            Color.WHITE,
            Color.BLACK,
            Color.GRAY,
            UiShapeStyle.SHARP,
        )
        assertNotNull(thumb.constantState)
        val unmutatedSurface = CorsacDrawableFactory.surface(
            themed,
            Color.WHITE,
            Color.GRAY,
            UiShapeStyle.SHARP,
            ShapeSlot.SMALL,
            hairlinePx,
        )
        assertEquals(-1, unmutatedSurface.intrinsicWidth)
        assertEquals(-1, unmutatedSurface.intrinsicHeight)
    }

    @Test
    fun drawableFactoryEmitsDistinctRadiiRespectsBorderlessAndReusesCache() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val density = themed.resources.displayMetrics.density

        val sharp = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.SHARP, ShapeSlot.PILL, 1)
        val subtle = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.SUBTLE, ShapeSlot.PILL, 1)
        val rounded = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.ROUNDED, ShapeSlot.MEDIUM, 1)
        val pill = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.PILL, ShapeSlot.PILL, 1)
        val pillCard = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.PILL, ShapeSlot.MEDIUM, 0)
        val pillSmall = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.PILL, ShapeSlot.SMALL, 1)

        assertEquals(0f, cornerRadiusOf(sharp), 0.01f)
        assertEquals(4f * density, cornerRadiusOf(subtle), 0.01f)
        assertEquals(10f * density, cornerRadiusOf(rounded), 0.01f)
        assertEquals(18f * density, cornerRadiusOf(pill), 0.01f)
        assertEquals(12f * density, cornerRadiusOf(pillCard), 0.01f)
        assertEquals(10f * density, cornerRadiusOf(pillSmall), 0.01f)

        val cachedCopy = CorsacDrawableFactory.surface(themed, Color.BLACK, Color.GRAY, UiShapeStyle.PILL, ShapeSlot.PILL, 1)
        assertTrue("Expected at least one cache hit", CorsacDrawableFactory.cacheHits >= 1)
        assertNotSame(pill, cachedCopy)
        assertEquals(cornerRadiusOf(pill), cornerRadiusOf(cachedCopy), 0.01f)

        val interactive = CorsacDrawableFactory.interactiveSurface(
            themed,
            Color.BLACK,
            Color.GRAY,
            Color.LTGRAY,
            UiShapeStyle.ROUNDED,
            ShapeSlot.PILL,
            1,
        )
        assertTrue(interactive is RippleDrawable)

        val thumb: StateListDrawable = CorsacDrawableFactory.switchThumb(themed, Color.WHITE, Color.GRAY, Color.DKGRAY, UiShapeStyle.ROUNDED)
        val track: StateListDrawable = CorsacDrawableFactory.switchTrack(themed, Color.WHITE, Color.GRAY, Color.DKGRAY, UiShapeStyle.PILL)
        assertNotNull(thumb.constantState)
        assertNotNull(track.constantState)
    }

    @Test
    fun browserToolbarViewAppliesDensityHeightsAndShapeRadii() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val density = themed.resources.displayMetrics.density
        val toolbar = BrowserToolbarView(themed)

        for (td in ToolbarDensity.values()) {
            toolbar.applySurfaceStyle(UiSurfaceStyle(UiShapeStyle.SHARP, td, showBorders = true))
            assertEquals(
                (td.toolbarHeightDp * density).roundToInt(),
                toolbar.binding.toolbarRow.layoutParams.height,
            )
            assertEquals(
                (td.urlBarHeightDp * density).roundToInt(),
                toolbar.binding.urlPill.layoutParams.height,
            )
            assertEquals(0f, cornerRadiusOf(toolbar.binding.urlPill.background as GradientDrawable), 0.01f)
        }

        toolbar.applySurfaceStyle(UiSurfaceStyle(UiShapeStyle.PILL, ToolbarDensity.STANDARD, showBorders = false))
        assertEquals(
            18f * density,
            cornerRadiusOf(toolbar.binding.urlPill.background as GradientDrawable),
            0.01f,
        )
        assertTrue(toolbar.binding.urlPill.clipToOutline)
    }

    @Test
    fun homeViewAppliesShapeStyleToQuickChips() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val density = themed.resources.displayMetrics.density
        val home = HomeView(themed)
        home.applySurfaceStyle(UiSurfaceStyle(UiShapeStyle.ROUNDED, ToolbarDensity.STANDARD, showBorders = true))
        home.render(isPrivate = false, topSites = emptyList())

        val chip = home.findViewById<TextView>(R.id.home_chip_bookmarks)
        assertTrue(chip.background is RippleDrawable)
        val content = (chip.background as RippleDrawable).getDrawable(0) as GradientDrawable
        assertEquals(10f * density, cornerRadiusOf(content), 0.01f)

        home.applySurfaceStyle(UiSurfaceStyle(UiShapeStyle.SHARP, ToolbarDensity.STANDARD, showBorders = true))
        val sharpContent = (chip.background as RippleDrawable).getDrawable(0) as GradientDrawable
        assertEquals(0f, cornerRadiusOf(sharpContent), 0.01f)
    }
}
