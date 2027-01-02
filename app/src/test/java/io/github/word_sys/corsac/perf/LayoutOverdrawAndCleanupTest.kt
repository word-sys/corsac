// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.perf

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.awesome.AwesomeScreenController
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import io.github.word_sys.corsac.ui.tabs.TabTrayAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class LayoutOverdrawAndCleanupTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun browserRootHasNoRedundantBackground() {
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val root = LayoutInflater.from(themed).inflate(R.layout.activity_browser, null, false)
        assertNull(root.findViewById<View>(R.id.browser_root).background)
    }

    @Test
    fun awesomeScreenChildBarsKeepNullBackgroundBeforeAndAfterApplyTokens() {
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val binding = ViewAwesomeScreenBinding.inflate(LayoutInflater.from(themed))
        val urlBarParent = binding.awesomeUrlBox.parent as View

        assertNotNull(binding.awesomeRoot.background)
        assertNull(urlBarParent.background)
        assertNull(binding.awesomeCurrentPageBar.background)
        assertNull(binding.awesomePasteContainer.background)
        assertNull(binding.awesomeEngineStripScroll.background)
        assertNull(binding.awesomePanelTabs.background)

        val controller = AwesomeScreenController(binding = binding, onNavigate = {})
        controller.applyTokens(ThemeController.activeTokens(themed))

        assertNotNull(binding.awesomeRoot.background)
        assertNull(urlBarParent.background)
        assertNull(binding.awesomeCurrentPageBar.background)
        assertNull(binding.awesomePasteContainer.background)
        assertNull(binding.awesomeEngineStripScroll.background)
        assertNull(binding.awesomePanelTabs.background)
    }

    @Test
    fun tabCardRemovesOverwrittenXmlBackgroundsAndKeepsHeaderNullAfterBind() {
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val rawCard = LayoutInflater.from(themed).inflate(R.layout.item_tab_card, null, false)

        assertNull(rawCard.findViewById<View>(R.id.tab_card_root).background)
        assertNull(rawCard.findViewById<View>(R.id.tab_card_header).background)
        assertNull(rawCard.findViewById<View>(R.id.tab_card_initial).background)
        assertNull(rawCard.findViewById<View>(R.id.tab_card_preview).background)

        val adapter = TabTrayAdapter(
            onSelectTab = {},
            onCloseTab = {},
            loadThumbnail = { _, onLoaded -> onLoaded(null) },
        )
        adapter.submitList(listOf(TabModel(id = "t1", url = "https://example.com", title = "Example")))
        val holder = adapter.onCreateViewHolder(FrameLayout(themed), 0)
        adapter.onBindViewHolder(holder, 0)

        assertNotNull(holder.itemView.findViewById<View>(R.id.tab_card_root).background)
        assertNull(holder.itemView.findViewById<View>(R.id.tab_card_header).background)
        assertNotNull(holder.itemView.findViewById<View>(R.id.tab_card_preview).background)
    }

    @Test
    fun homeViewFlattensQuickChipsAndTopSitesSection() {
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val root = LinearLayout(themed).apply { orientation = LinearLayout.VERTICAL }
        LayoutInflater.from(themed).inflate(R.layout.view_home_page, root, true)

        val quickChips = root.findViewById<View>(R.id.home_quick_chips)
        assertTrue(quickChips is GridLayout)
        val grid = quickChips as GridLayout
        assertEquals(2, grid.columnCount)
        assertEquals(4, grid.childCount)
        for (index in 0 until grid.childCount) {
            val child = grid.getChildAt(index)
            assertNull(child.background)
            assertNull(child.foreground)
        }

        val topSitesSection = root.findViewById<View>(R.id.home_top_sites_section)
        assertTrue(topSitesSection is RelativeLayout)
    }

    @Test
    fun applySharpSnackbarStyleHonorsShapeStyleAndBordersInNormalAndPrivateModes() {
        val app = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildActivity(BrowserActivity::class.java).setup()
        val activity = controller.get()
        try {
            val density = activity.resources.displayMetrics.density
            val root = activity.findViewById<View>(R.id.browser_root)

            ThemeController.setUiSurfaceStyle(
                app,
                UiSurfaceStyle(
                    shapeStyle = UiShapeStyle.ROUNDED,
                    toolbarDensity = ToolbarDensity.STANDARD,
                    showBorders = true,
                ),
            )
            val roundedNormal = Snackbar.make(root, "Saved", Snackbar.LENGTH_SHORT)
            activity.applySharpSnackbarStyle(roundedNormal, isPrivate = false)
            val roundedNormalBg = roundedNormal.view.background as GradientDrawable
            assertEquals(
                UiShapeStyle.ROUNDED.radiusDp(ShapeSlot.MEDIUM) * density,
                roundedNormalBg.cornerRadius,
                0.01f,
            )

            val roundedPrivate = Snackbar.make(root, "Private", Snackbar.LENGTH_SHORT)
            activity.applySharpSnackbarStyle(roundedPrivate, isPrivate = true)
            val roundedPrivateBg = roundedPrivate.view.background as GradientDrawable
            assertEquals(
                UiShapeStyle.ROUNDED.radiusDp(ShapeSlot.MEDIUM) * density,
                roundedPrivateBg.cornerRadius,
                0.01f,
            )

            ThemeController.setUiSurfaceStyle(
                app,
                UiSurfaceStyle(
                    shapeStyle = UiShapeStyle.SHARP,
                    toolbarDensity = ToolbarDensity.STANDARD,
                    showBorders = false,
                ),
            )
            val sharpNormal = Snackbar.make(root, "Sharp", Snackbar.LENGTH_SHORT)
            activity.applySharpSnackbarStyle(sharpNormal, isPrivate = false)
            val sharpNormalBg = sharpNormal.view.background as GradientDrawable
            assertEquals(0f, sharpNormalBg.cornerRadius, 0.01f)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
