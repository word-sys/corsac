// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.menu.TabHistoryPopup
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SessionHistoryNavigationTest {
    private lateinit var context: Context
    private lateinit var db: CorsacDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private class FakeHistoryItem(
        private val itemUri: String,
        private val itemTitle: String,
    ) : GeckoSession.HistoryDelegate.HistoryItem {
        override fun getUri(): String = itemUri
        override fun getTitle(): String = itemTitle
    }

    private class FakeHistoryList(
        items: List<FakeHistoryItem>,
        private val current: Int,
    ) : java.util.AbstractList<GeckoSession.HistoryDelegate.HistoryItem>(),
        GeckoSession.HistoryDelegate.HistoryList {
        private val backing = items.toList()
        override val size: Int get() = backing.size
        override fun get(index: Int): GeckoSession.HistoryDelegate.HistoryItem = backing[index]
        override fun getCurrentIndex(): Int = current
    }

    @Test
    fun historySnapshotOrdersBackAndForwardEntriesAndRejectsInvalidIndices() {
        val entries = listOf(
            SessionHistoryEntry(index = 0, url = "https://zero.example", title = "Zero"),
            SessionHistoryEntry(index = 1, url = "https://one.example", title = "One"),
            SessionHistoryEntry(index = 2, url = "https://two.example", title = "Two"),
            SessionHistoryEntry(index = 3, url = "https://three.example", title = "Three"),
            SessionHistoryEntry(index = 4, url = "https://four.example", title = "Four"),
        )
        val snapshot = SessionHistorySnapshot(entries = entries, currentIndex = 2)

        assertEquals(listOf(1, 0), snapshot.backEntries().map { it.index })
        assertEquals(listOf(3, 4), snapshot.forwardEntries().map { it.index })
        assertTrue(snapshot.isValidTargetIndex(0))
        assertTrue(snapshot.isValidTargetIndex(1))
        assertTrue(snapshot.isValidTargetIndex(3))
        assertTrue(snapshot.isValidTargetIndex(4))
        assertFalse(snapshot.isValidTargetIndex(2))
        assertFalse(snapshot.isValidTargetIndex(-1))
        assertFalse(snapshot.isValidTargetIndex(5))

        val atStart = SessionHistorySnapshot(entries = entries, currentIndex = 0)
        assertTrue(atStart.backEntries().isEmpty())
        assertEquals(listOf(1, 2, 3, 4), atStart.forwardEntries().map { it.index })

        val atEnd = SessionHistorySnapshot(entries = entries, currentIndex = 4)
        assertEquals(listOf(3, 2, 1, 0), atEnd.backEntries().map { it.index })
        assertTrue(atEnd.forwardEntries().isEmpty())

        val empty = SessionHistorySnapshot()
        assertFalse(empty.isValidTargetIndex(0))
    }

    @Test
    fun sessionHistoryDelegateSyncsSnapshotForBothNormalAndPrivateTabs() = runBlocking {
        val repo = HistoryRepository(db.historyDao(), Dispatchers.Unconfined)
        val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val fakeSession = GeckoSession()

        var normalSnapshot = SessionHistorySnapshot()
        val normalDelegate = SessionHistoryDelegate(
            isPrivate = false,
            historyRepository = repo,
            scope = syncScope,
            onHistorySnapshotChanged = { normalSnapshot = it },
        )
        val list = FakeHistoryList(
            items = listOf(
                FakeHistoryItem("https://a.example", "Page A"),
                FakeHistoryItem("https://b.example", ""),
                FakeHistoryItem("https://c.example", "Page C"),
            ),
            current = 1,
        )
        normalDelegate.onHistoryStateChange(fakeSession, list)
        assertEquals(1, normalSnapshot.currentIndex)
        assertEquals(3, normalSnapshot.entries.size)
        assertEquals("https://b.example", normalSnapshot.entries[1].title)
        assertEquals(listOf(0), normalSnapshot.backEntries().map { it.index })
        assertEquals(listOf(2), normalSnapshot.forwardEntries().map { it.index })

        // Empty list clears snapshot
        normalDelegate.onHistoryStateChange(fakeSession, FakeHistoryList(emptyList(), -1))
        assertTrue(normalSnapshot.entries.isEmpty())
        assertEquals(-1, normalSnapshot.currentIndex)

        // Private delegate still syncs in-memory snapshot for navigation popup without persisting to Room
        var privateSnapshot = SessionHistorySnapshot()
        val privateDelegate = SessionHistoryDelegate(
            isPrivate = true,
            historyRepository = repo,
            scope = syncScope,
            onHistorySnapshotChanged = { privateSnapshot = it },
        )
        privateDelegate.onHistoryStateChange(fakeSession, list)
        assertEquals(3, privateSnapshot.entries.size)
        assertEquals(1, privateSnapshot.currentIndex)
        assertTrue(repo.listRecent(10).isEmpty())
    }

    @Test
    fun corsacSessionGotoHistoryIndexIgnoresStaleAndOutOfBoundsIndices() {
        val session = CorsacSession(tabId = "tab-history-1")
        session.updateHistorySnapshot(
            SessionHistorySnapshot(
                entries = listOf(
                    SessionHistoryEntry(index = 0, url = "https://one.example", title = "One"),
                    SessionHistoryEntry(index = 1, url = "https://two.example", title = "Two"),
                ),
                currentIndex = 1,
            ),
        )
        // Closed session or invalid index returns false cleanly without throwing
        assertFalse(session.gotoHistoryIndex(-1))
        assertFalse(session.gotoHistoryIndex(1))
        assertFalse(session.gotoHistoryIndex(99))
        assertFalse(session.gotoHistoryIndex(0)) // session is not open
        session.close()
        assertTrue(session.historySnapshot.entries.isEmpty())
    }

    @Test
    fun overflowMenuLongPressBackAndForwardAndTabHistoryPopupSelection() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        ThemeController.setUiSurfaceStyle(context, UiSurfaceStyle(shapeStyle = UiShapeStyle.ROUNDED))
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val anchor = View(activity)
            activity.setContentView(anchor)

            var backClicks = 0
            var backLongClicks = 0
            var forwardClicks = 0
            var forwardLongClicks = 0
            val menu = BrowserOverflowMenu(activity)
            val callbacks = object : BrowserOverflowMenu.Callbacks {
                override fun onBack() { backClicks++ }
                override fun onBackLongClick() { backLongClicks++ }
                override fun onForward() { forwardClicks++ }
                override fun onForwardLongClick() { forwardLongClicks++ }
            }

            // Disabled back, enabled forward
            menu.show(
                anchor = anchor,
                toolbarPosition = ToolbarPosition.TOP,
                state = BrowserOverflowMenu.State(
                    canGoBack = false,
                    canGoForward = true,
                    isLoading = false,
                    isBookmarked = false,
                    isDesktopMode = false,
                    isReaderable = false,
                    isReaderActive = false,
                ),
                callbacks = callbacks,
            )
            val content1 = menu.popupContentView!!
            assertFalse(content1.findViewById<View>(R.id.menu_btn_back).isEnabled)
            assertFalse(content1.findViewById<View>(R.id.menu_btn_back).performLongClick())
            assertTrue(content1.findViewById<View>(R.id.menu_btn_forward).performLongClick())
            assertEquals(0, backLongClicks)
            assertEquals(1, forwardLongClicks)
            assertFalse(menu.isShowing)

            // Enabled back long-press & forward click
            menu.show(
                anchor = anchor,
                toolbarPosition = ToolbarPosition.BOTTOM,
                state = BrowserOverflowMenu.State(
                    canGoBack = true,
                    canGoForward = true,
                    isLoading = false,
                    isBookmarked = false,
                    isDesktopMode = false,
                    isReaderable = false,
                    isReaderActive = false,
                ),
                callbacks = callbacks,
            )
            val content2 = menu.popupContentView!!
            assertTrue(content2.findViewById<View>(R.id.menu_btn_back).performLongClick())
            assertEquals(1, backLongClicks)

            // TabHistoryPopup shows themed entries and dispatches exact clicked entry
            val entries = listOf(
                SessionHistoryEntry(index = 1, url = "https://one.example", title = "One"),
                SessionHistoryEntry(index = 0, url = "https://zero.example", title = "Zero"),
            )
            var selected: SessionHistoryEntry? = null
            val popup = TabHistoryPopup(activity)
            popup.show(
                anchor = anchor,
                toolbarPosition = ToolbarPosition.TOP,
                title = activity.getString(R.string.tab_history_back_title),
                entries = entries,
                onEntrySelected = { selected = it },
            )
            assertTrue(popup.isShowing)
            val popupRoot = popup.popupContentView!!
            assertTrue(popupRoot.background is GradientDrawable)
            val list = popupRoot.findViewById<LinearLayout>(R.id.tab_history_list)
            assertEquals(2, list.childCount)
            assertEquals("One", list.getChildAt(0).findViewById<TextView>(R.id.tab_history_item_title).text.toString())
            list.getChildAt(1).performClick()
            assertFalse(popup.isShowing)
            assertNotNull(selected)
            assertEquals(0, selected!!.index)
            assertEquals("https://zero.example", selected!!.url)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
