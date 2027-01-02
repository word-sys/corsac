// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.downloads.DownloadsAdapter
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.tabs.TabTrayAdapter
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import io.github.word_sys.corsac.ui.toolbar.DynamicToolbarController
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.ui.toolbar.ToolbarPositionController
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class BrowserStartupTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun coldHomeCreateDoesNotInitializeDatabaseDownloadManagerOrExtensions() {
        val controller = Robolectric.buildActivity(BrowserActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        val app = CorsacApplication.from(activity)

        assertFalse(app.isDatabaseInitialized)
        assertFalse(app.isDownloadManagerInitialized)
        assertFalse(app.isExtensionManagerInitialized)
        assertFalse(activity.isSearchSuggestionClientInitializedForTesting)
        assertEquals(1, activity.toolbarPositionApplyCountForTesting)

        controller.pause().stop().destroy()

        assertFalse(app.isDatabaseInitialized)
        assertFalse(app.isDownloadManagerInitialized)
        assertFalse(app.isExtensionManagerInitialized)
    }

    @Test
    fun coldHomeWithBottomToolbarAppliesToolbarPositionExactlyOnce() {
        CorsacPreferences(context).toolbarPositionValue = CorsacPreferences.TOOLBAR_POSITION_BOTTOM

        val controller = Robolectric.buildActivity(BrowserActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        try {
            assertEquals(1, activity.toolbarPositionApplyCountForTesting)
            val toolbar = activity.findViewById<BrowserToolbarView>(io.github.word_sys.corsac.R.id.browser_toolbar)
            assertEquals(ToolbarPosition.BOTTOM, toolbar.toolbarPosition)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun toolbarPositionControllerSkipsRedundantSamePositionApply() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val toolbar = BrowserToolbarView(themed).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
                CoordinatorLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val content = View(themed).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val positionController = ToolbarPositionController(toolbar, content)

        positionController.apply(ToolbarPosition.TOP)
        assertEquals(1, positionController.applyCount)
        positionController.apply(ToolbarPosition.TOP)
        assertEquals(1, positionController.applyCount)

        positionController.apply(ToolbarPosition.BOTTOM)
        assertEquals(2, positionController.applyCount)
        positionController.apply(ToolbarPosition.BOTTOM)
        assertEquals(2, positionController.applyCount)
    }

    @Test
    fun coldHomeKeepsGeckoViewUninflatedAndInflatesCleanlyOnDemand() {
        val controller = Robolectric.buildActivity(BrowserActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        try {
            assertFalse(activity.isGeckoViewInflatedForTesting)
            assertNotNull(activity.findViewById<View>(R.id.gecko_view_stub))
            assertNull(activity.findViewById<View>(R.id.gecko_view))

            val inflated = activity.ensureGeckoViewForTesting()
            assertTrue(activity.isGeckoViewInflatedForTesting)
            assertSame(inflated, activity.findViewById<View>(R.id.gecko_view))
            assertSame(activity.findViewById<View>(R.id.gecko_view_container), inflated.parent)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun dynamicToolbarControllerHandlesNullGeckoViewAndSyncsOnAttach() {
        val themed = ThemeController.wrapWithActiveTheme(context)
        val toolbar = BrowserToolbarView(themed).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
                CoordinatorLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val content = View(themed).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val positionController = ToolbarPositionController(toolbar, content)
        val dynamic = DynamicToolbarController(toolbar, content, null, positionController)

        dynamic.onToolbarPositionChanged()
        dynamic.collapse(animate = false)
        dynamic.expand(animate = false)
        dynamic.setFullscreen(true)
        dynamic.setFullscreen(false)

        val geckoView = GeckoView(themed)
        dynamic.attachGeckoView(geckoView)
        dynamic.attachGeckoView(geckoView)
    }

    @Test
    fun coldHomeWithIntentToolbarPositionOverrideAppliesOnceWithoutEagerInit() {
        CorsacPreferences(context).toolbarPositionValue = CorsacPreferences.TOOLBAR_POSITION_TOP
        val intent = Intent(context, BrowserActivity::class.java).apply {
            putExtra("corsac.toolbar_position", "bottom")
        }

        val controller = Robolectric.buildActivity(BrowserActivity::class.java, intent)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        val app = CorsacApplication.from(activity)
        try {
            assertEquals(1, activity.toolbarPositionApplyCountForTesting)
            val toolbar = activity.findViewById<BrowserToolbarView>(R.id.browser_toolbar)
            assertEquals(ToolbarPosition.BOTTOM, toolbar.toolbarPosition)
            assertFalse(app.isDatabaseInitialized)
            assertFalse(app.isDownloadManagerInitialized)
            assertFalse(app.isExtensionManagerInitialized)
            assertFalse(activity.isGeckoViewInflatedForTesting)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun swipeRefreshWrapsPersistentGeckoContainerAcrossLazyInflation() {
        val controller = Robolectric.buildActivity(BrowserActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        try {
            val swipeRefresh = activity.findViewById<View>(R.id.swipe_refresh)
            val container = activity.findViewById<View>(R.id.gecko_view_container)
            assertSame(swipeRefresh, container.parent)
            assertNull(activity.findViewById<View>(R.id.gecko_view))

            val inflated = activity.ensureGeckoViewForTesting()
            assertSame(swipeRefresh, container.parent)
            assertSame(container, inflated.parent)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun milestone1ColdStartPreservesMemoizedThemeNonBlockingPrefsIndexesPayloadsAndLivePrefs() {
        val controller = Robolectric.buildActivity(BrowserActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()
        val app = CorsacApplication.from(activity)
        val db = CorsacDatabase.createInMemory(context)
        try {
            // V7.6: zero redundant background on browser_root & lazy cold-start invariants.
            assertNull(activity.findViewById<View>(R.id.browser_root).background)
            assertFalse(app.isDatabaseInitialized)
            assertFalse(app.isDownloadManagerInitialized)
            assertFalse(app.isExtensionManagerInitialized)
            assertFalse(activity.isGeckoViewInflatedForTesting)

            // V7.2: memoized ThemeController.activeTokens() & singleton ThemeStore.
            val firstTokens = ThemeController.activeTokens(activity)
            val computeAfterFirst = ThemeController.activeTokensComputeCountForTesting
            val secondTokens = ThemeController.activeTokens(activity)
            assertSame(firstTokens, secondTokens)
            assertEquals(computeAfterFirst, ThemeController.activeTokensComputeCountForTesting)
            assertSame(app.themeStore, ThemeController.resolveThemeStore(activity))

            // V7.3 & V7.10: non-blocking async YAML writes + live Gecko pref fallback/dispatch.
            val manager = GeckoRuntimeManager(context)
            val queued = mutableListOf<Runnable>()
            manager.configWriteExecutorForTesting = Executor { queued.add(it) }
            val prefs = CorsacPreferences(context)
            manager.persistRuntimeConfigPrefs(prefs)
            assertEquals(1, queued.size)
            assertFalse(manager.isInitialized)
            assertFalse(
                manager.setGeckoPref(
                    GeckoRuntimeManager.LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", false),
                ),
            )
            val dispatched = mutableListOf<List<GeckoRuntimeManager.LiveGeckoPref>>()
            manager.onApplyLiveGeckoPrefs = { live, _ -> dispatched.add(live) }
            manager.persistBlockWebFontsPref(true)
            assertEquals(
                listOf(GeckoRuntimeManager.LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", false)),
                dispatched.last(),
            )
            queued.forEach { it.run() }
            assertFalse(manager.isInitialized)

            // V7.7: v2 indexes present on CorsacDatabase.
            val indexNames = HashSet<String>()
            db.openHelper.writableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index'",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    indexNames.add(cursor.getString(0))
                }
            }
            assertTrue(indexNames.contains("index_history_host"))
            assertTrue(indexNames.contains("index_bookmarks_host"))
            assertTrue(indexNames.contains("index_bookmarks_parentId_isFolder_position"))

            // V7.4 & V7.12: partial payload constants & null-safe compositor toolbar callbacks.
            assertEquals("payload_active", TabTrayAdapter.PAYLOAD_ACTIVE)
            assertEquals("payload_progress", DownloadsAdapter.PAYLOAD_PROGRESS)
            val toolbar = activity.findViewById<BrowserToolbarView>(R.id.browser_toolbar)
            val content = activity.findViewById<View>(R.id.content_container)
            val posController = ToolbarPositionController(toolbar, content)
            val dynamic = DynamicToolbarController(toolbar, content, null, posController)
            dynamic.onShowDynamicToolbar()
            dynamic.onHideDynamicToolbar()
            dynamic.onToolbarHeightChanged()
        } finally {
            db.close()
            controller.pause().stop().destroy()
        }
    }
}
