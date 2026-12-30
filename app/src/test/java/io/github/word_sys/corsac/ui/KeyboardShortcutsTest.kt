// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Context
import android.content.res.Configuration
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.BrowserActivity.KeyboardShortcut
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class KeyboardShortcutsTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    private fun keyEvent(
        keyCode: Int,
        action: Int = KeyEvent.ACTION_DOWN,
        metaState: Int = 0,
        repeatCount: Int = 0,
    ): KeyEvent = KeyEvent(0L, 0L, action, keyCode, repeatCount, metaState)

    @Test
    fun allDesktopKeyboardShortcutsResolveAccuratelyAndIgnoreTypingAndRepeats() {
        val ctrl = KeyEvent.META_CTRL_ON
        val shift = KeyEvent.META_SHIFT_ON
        val alt = KeyEvent.META_ALT_ON

        assertEquals(KeyboardShortcut.FOCUS_URL_BAR, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_L, metaState = ctrl)))
        assertEquals(KeyboardShortcut.NEW_TAB, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T, metaState = ctrl)))
        assertEquals(KeyboardShortcut.REOPEN_CLOSED_TAB, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T, metaState = ctrl or shift)))
        assertEquals(KeyboardShortcut.CLOSE_TAB, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_W, metaState = ctrl)))
        assertEquals(KeyboardShortcut.FIND_IN_PAGE, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_F, metaState = ctrl)))
        assertEquals(KeyboardShortcut.RELOAD, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_R, metaState = ctrl)))
        assertEquals(KeyboardShortcut.RELOAD_BYPASS_CACHE, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_R, metaState = ctrl or shift)))
        assertEquals(KeyboardShortcut.NEXT_TAB, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_TAB, metaState = ctrl)))
        assertEquals(KeyboardShortcut.PREV_TAB, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_TAB, metaState = ctrl or shift)))
        assertEquals(KeyboardShortcut.GO_BACK, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_DPAD_LEFT, metaState = alt)))
        assertEquals(KeyboardShortcut.GO_FORWARD, BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, metaState = alt)))

        // Unmodified typing, ACTION_UP, repeats, and Ctrl+Alt combinations must return null.
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T)))
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_L)))
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_A)))
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T, action = KeyEvent.ACTION_UP, metaState = ctrl)))
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T, metaState = ctrl, repeatCount = 1)))
        assertNull(BrowserActivity.resolveKeyboardShortcut(keyEvent(KeyEvent.KEYCODE_T, metaState = ctrl or alt)))
    }

    @Test
    fun ctrlTabWrapAroundMatchesAdjacentTabResolution() {
        val tabs = listOf(
            TabModel(id = "n1", url = "https://n1.example/"),
            TabModel(id = "p1", url = "https://p1.example/", isPrivate = true),
            TabModel(id = "n2", url = "https://n2.example/"),
            TabModel(id = "p2", url = "https://p2.example/", isPrivate = true),
        )
        assertEquals("n2", BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = 1, wrap = true))
        assertEquals("n1", BrowserToolbarView.resolveAdjacentTabId(tabs, "n2", direction = 1, wrap = true))
        assertEquals("n2", BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = -1, wrap = true))
        assertEquals("p1", BrowserToolbarView.resolveAdjacentTabId(tabs, "p2", direction = 1, wrap = true))
        assertEquals("p2", BrowserToolbarView.resolveAdjacentTabId(tabs, "p1", direction = -1, wrap = true))
    }

    @Test
    fun tabletTabStripVisibilityFollowsOptInWideViewportAndSplitScreenRules() {
        val prefs = CorsacPreferences(context)
        assertFalse(prefs.tabletTabStripEnabled)
        assertTrue(CorsacPreferences.KEY_TABLET_TAB_STRIP in CorsacPreferences.BROWSER_CHROME_KEYS)

        val seen = mutableListOf<String>()
        val listener = CorsacPreferences.ChangeListener { seen.add(it) }
        prefs.registerListener(listener)
        prefs.tabletTabStripEnabled = true
        assertTrue(prefs.tabletTabStripEnabled)
        assertEquals(listOf(CorsacPreferences.KEY_TABLET_TAB_STRIP), seen)
        prefs.unregisterListener(listener)

        // Disabled opt-in always hides the strip.
        assertFalse(BrowserToolbarView.shouldShowTabStrip(false, 768, 768, Configuration.ORIENTATION_PORTRAIT))
        // SM-P550 tablet (768x1024, sw768dp) shows in both portrait and landscape.
        assertTrue(BrowserToolbarView.shouldShowTabStrip(true, 768, 768, Configuration.ORIENTATION_PORTRAIT))
        assertTrue(BrowserToolbarView.shouldShowTabStrip(true, 1024, 768, Configuration.ORIENTATION_LANDSCAPE))
        // Phone portrait hides, phone landscape >=600dp shows.
        assertFalse(BrowserToolbarView.shouldShowTabStrip(true, 360, 360, Configuration.ORIENTATION_PORTRAIT))
        assertTrue(BrowserToolbarView.shouldShowTabStrip(true, 640, 360, Configuration.ORIENTATION_LANDSCAPE))
        // Narrow split-screen window on a sw600dp tablet hides the strip.
        assertFalse(BrowserToolbarView.shouldShowTabStrip(true, 360, 768, Configuration.ORIENTATION_PORTRAIT))
    }

    @Test
    fun toolbarTabStripRendersThemedTabsPinBadgeAndDispatchesCallbacks() {
        ThemeController.setAppThemePalette(context, AppThemePalette.NORD)
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val toolbar = BrowserToolbarView(activity)
            activity.setContentView(toolbar)
            assertFalse(toolbar.isTabStripVisible)
            assertEquals(View.GONE, toolbar.binding.tabStripRow.visibility)

            var selectedId: String? = null
            var closedId: String? = null
            var newTabClicks = 0
            toolbar.onStripTabSelected = { selectedId = it.id }
            toolbar.onStripTabClosed = { closedId = it.id }
            toolbar.onStripNewTabClicked = { newTabClicks++ }
            toolbar.resolveStripContainer = { id -> TabContainer.DEFAULT_CONTAINERS.firstOrNull { it.id == id } }

            toolbar.setTabStripVisible(true)
            assertTrue(toolbar.isTabStripVisible)

            val tabs = listOf(
                TabModel(id = "u1", url = "https://unpinned.example/", title = "Unpinned", containerId = "work"),
                TabModel(id = "p1", url = "https://pinned.example/", title = "Pinned", isPinned = true),
            )
            toolbar.applyTokens(ThemeController.activeTokens(activity))
            toolbar.updateTabStrip(tabs, activeTabId = "u1", isPrivate = false)
            ShadowLooper.idleMainLooper()

            val recycler = toolbar.binding.tabStripRecycler
            val adapter = recycler.adapter!!
            assertEquals(2, adapter.itemCount)

            val widthSpec = View.MeasureSpec.makeMeasureSpec(1024, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.AT_MOST)
            toolbar.measure(widthSpec, heightSpec)
            toolbar.layout(0, 0, 1024, toolbar.measuredHeight)

            val firstHolder = recycler.findViewHolderForAdapterPosition(0)
                ?: adapter.createViewHolder(recycler, 0).also { adapter.onBindViewHolder(it, 0) }
            assertEquals(View.VISIBLE, firstHolder.itemView.findViewById<View>(R.id.tab_strip_pin_icon).visibility)

            firstHolder.itemView.findViewById<View>(R.id.tab_strip_item_root).performClick()
            assertEquals("p1", selectedId)

            val secondHolder = recycler.findViewHolderForAdapterPosition(1)
                ?: adapter.createViewHolder(recycler, 1).also { adapter.onBindViewHolder(it, 1) }
            assertEquals(View.VISIBLE, secondHolder.itemView.findViewById<View>(R.id.tab_strip_container_dot).visibility)
            secondHolder.itemView.findViewById<ImageButton>(R.id.tab_strip_close).performClick()
            assertEquals("u1", closedId)

            // Verify AMOLED theme switch does not crash strip rendering.
            ThemeController.setAppThemePalette(activity, AppThemePalette.AMOLED)
            toolbar.applyTokens(ThemeController.activeTokens(activity))
            toolbar.binding.btnTabStripAdd.performClick()
            assertEquals(1, newTabClicks)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
