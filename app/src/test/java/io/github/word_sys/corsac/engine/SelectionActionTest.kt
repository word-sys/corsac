// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import android.content.Context
import android.view.Menu
import android.widget.PopupMenu
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.SearchEngine
import io.github.word_sys.corsac.storage.SearchEngineStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class SelectionActionTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    private class TestableSelectionDelegate(
        activity: Activity,
        searchEngineProvider: () -> SearchEngine,
        onSearchSelectedText: (query: String, searchUrl: String, isPrivate: Boolean) -> Unit,
    ) : CorsacSelectionActionDelegate(activity, searchEngineProvider, onSearchSelectedText) {
        var fakeText: String? = null
        var fakeCollapsed: Boolean = false
        var fakeSession: GeckoSession? = null

        override fun currentSelectionText(): String? = fakeText
        override fun isSelectionCollapsed(): Boolean = fakeCollapsed
        override fun currentSession(): GeckoSession? = fakeSession

        fun exposedAllActions(): Array<String> = allActions
        fun exposedIsActionAvailable(id: String): Boolean = isActionAvailable(id)
        fun exposedPrepareAction(id: String, item: android.view.MenuItem) = prepareAction(id, item)
        fun exposedPerformAction(id: String, item: android.view.MenuItem): Boolean = performAction(id, item)
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    private fun createMenu(activity: Activity): Menu =
        PopupMenu(activity, android.view.View(activity)).menu

    @Test
    fun actionLabelTracksActiveBundledAndCustomSearchEngines() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val store = SearchEngineStore(context)
            val delegate = TestableSelectionDelegate(
                activity = activity,
                searchEngineProvider = { store.getActiveEngine() },
                onSearchSelectedText = { _, _, _ -> },
            )
            val actions = delegate.exposedAllActions()
            val copyIdx = actions.indexOf(GeckoSession.SelectionActionDelegate.ACTION_COPY)
            val searchIdx = actions.indexOf(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB)
            assertTrue(copyIdx >= 0)
            assertEquals(copyIdx + 1, searchIdx)

            val item = createMenu(activity).add("placeholder")
            delegate.exposedPrepareAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item)
            assertEquals("Search with DuckDuckGo", item.title.toString())

            assertTrue(store.setActiveEngine("google"))
            delegate.exposedPrepareAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item)
            assertEquals("Search with Google", item.title.toString())

            val custom = store.addCustomEngine("Kagi", "https://kagi.com/search?q=%s")!!
            assertTrue(store.setActiveEngine(custom.id))
            delegate.exposedPrepareAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item)
            assertEquals("Search with Kagi", item.title.toString())
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun emptyWhitespaceAndCollapsedSelectionsHideAndBlockSearchAction() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            var invocations = 0
            val delegate = TestableSelectionDelegate(
                activity = activity,
                searchEngineProvider = { SearchEngineStore.BUNDLED_ENGINES.first() },
                onSearchSelectedText = { _, _, _ -> invocations++ },
            )
            val item = createMenu(activity).add("Search")

            val invalidCases = listOf(
                null to false,
                "" to false,
                "   \n\t  " to false,
                "valid text" to true,
            )
            for ((text, collapsed) in invalidCases) {
                delegate.fakeText = text
                delegate.fakeCollapsed = collapsed
                assertFalse(delegate.exposedIsActionAvailable(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB))
                assertFalse(delegate.exposedPerformAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item))
            }
            assertEquals(0, invocations)

            assertEquals("hello world", CorsacSelectionActionDelegate.normalizeSelectedQuery("  hello\n\t  world  "))
            val longText = "a".repeat(CorsacSelectionActionDelegate.MAX_SEARCH_QUERY_LENGTH + 40)
            assertEquals(
                CorsacSelectionActionDelegate.MAX_SEARCH_QUERY_LENGTH,
                CorsacSelectionActionDelegate.normalizeSelectedQuery(longText)?.length,
            )
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun performActionInheritsNormalAndPrivateSessionModesAndBuildsActiveEngineUrl() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val store = SearchEngineStore(context)
            assertTrue(store.setActiveEngine("startpage"))
            val captured = mutableListOf<Triple<String, String, Boolean>>()
            val delegate = TestableSelectionDelegate(
                activity = activity,
                searchEngineProvider = { store.getActiveEngine() },
                onSearchSelectedText = { query, url, isPrivate ->
                    captured.add(Triple(query, url, isPrivate))
                },
            )
            val item = createMenu(activity).add("Search")

            val normalSession = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(false).build())
            delegate.fakeSession = normalSession
            delegate.fakeText = "  corsac\nbrowser "
            delegate.fakeCollapsed = false
            assertTrue(delegate.exposedIsActionAvailable(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB))
            assertTrue(delegate.exposedPerformAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item))

            val privateSession = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(true).build())
            delegate.fakeSession = privateSession
            delegate.fakeText = "privacy check"
            assertTrue(delegate.exposedPerformAction(CorsacSelectionActionDelegate.ACTION_SEARCH_WEB, item))

            assertEquals(2, captured.size)
            assertEquals("corsac browser", captured[0].first)
            assertEquals("https://www.startpage.com/do/search?q=corsac+browser", captured[0].second)
            assertFalse(captured[0].third)

            assertEquals("privacy check", captured[1].first)
            assertEquals("https://www.startpage.com/do/search?q=privacy+check", captured[1].second)
            assertTrue(captured[1].third)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun detachActivityDelegatesClearsSelectionActionDelegateToPreventActivityLeak() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val corsacSession = CorsacSession(tabId = "leak-check", isPrivate = false)
            val delegate = CorsacSelectionActionDelegate(
                activity = activity,
                searchEngineProvider = { SearchEngineStore.BUNDLED_ENGINES.first() },
                onSearchSelectedText = { _, _, _ -> },
            )
            corsacSession.session.selectionActionDelegate = delegate
            assertTrue(corsacSession.session.selectionActionDelegate === delegate)

            corsacSession.detachActivityDelegates()
            assertNull(corsacSession.session.selectionActionDelegate)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
