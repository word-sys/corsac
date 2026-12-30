// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.ui.tabs.TabTrayAdapter
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import io.github.word_sys.corsac.ui.toolbar.TabCounterMenuPopup
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class RecentlyClosedAndPinTabTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    private data class Harness(
        val store: TabStore,
        val pool: SessionPool,
        val sessionsDir: File,
        val manager: TabManager,
    )

    private fun createHarness(): Harness {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder()
        val thumbsDir = tempFolder.newFolder()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 15,
            sessionFactory = { tab ->
                CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate, contextId = tab.effectiveContextId())
            },
            sessionOpener = { _, _ -> },
        )
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(sessionsDir),
            thumbnailManager = TabThumbnailManager(thumbsDir),
            runtimeProvider = { error("GeckoRuntime not needed in unit test") },
            scheduleUndoExpiry = { _, _ -> {} },
            runIo = { it() },
        )
        return Harness(store, pool, sessionsDir, manager)
    }

    @Test
    fun recentlyClosedCapsAtTenAndExcludesPrivateDisposableAndInternalTabs() {
        val harness = createHarness()

        for (i in 1..12) {
            val tab = TabModel(
                id = "n$i",
                url = "https://site$i.example/",
                title = "Site $i",
            )
            harness.store.add(tab, select = true)
            harness.manager.closeTab(tab.id)
        }

        // Excluded tabs must never enter recently closed.
        val privateTab = TabModel(id = "p1", url = "https://secret.example/", title = "Secret", isPrivate = true)
        val disposableTab = TabModel(
            id = "d1",
            url = "https://disp.example/",
            title = "Disposable",
            containerId = TabContainer.ID_DISPOSABLE,
        )
        val homeTab = TabModel(id = "h1", url = "about:home", title = "Home")
        val blankTab = TabModel(id = "b1", url = "about:blank", title = "")
        val emptyTab = TabModel(id = "e1", url = "   ", title = "Empty")
        listOf(privateTab, disposableTab, homeTab, blankTab, emptyTab).forEach { tab ->
            harness.store.add(tab, select = true)
            harness.manager.closeTab(tab.id)
        }

        val closed = harness.manager.recentlyClosedTabs()
        assertEquals(TabManager.MAX_RECENTLY_CLOSED_TABS, closed.size)
        assertEquals((12 downTo 3).map { "n$it" }, closed.map { it.id })

        // Reopen newest and verify list updates.
        val reopenedNewest = harness.manager.reopenRecentlyClosedTab()
        assertNotNull(reopenedNewest)
        assertEquals("https://site12.example/", reopenedNewest!!.url)
        assertEquals("Site 12", reopenedNewest.title)
        assertFalse(reopenedNewest.isPrivate)
        assertEquals(9, harness.manager.recentlyClosedTabs().size)

        // Reopen specific entry by id.
        val reopenedSpecific = harness.manager.reopenRecentlyClosedTab("n5")
        assertNotNull(reopenedSpecific)
        assertEquals("https://site5.example/", reopenedSpecific!!.url)
        assertFalse(harness.manager.recentlyClosedTabs().any { it.id == "n5" })

        // Close and undo deduplicates from recently closed.
        val undoTab = TabModel(id = "u1", url = "https://undo.example/", title = "Undo")
        harness.store.add(undoTab, select = true)
        harness.manager.closeTab("u1")
        assertEquals("u1", harness.manager.recentlyClosedTabs().first().id)
        harness.manager.undoClose()
        assertFalse(harness.manager.recentlyClosedTabs().any { it.id == "u1" })

        harness.manager.clearRecentlyClosedTabs()
        assertFalse(harness.manager.hasRecentlyClosedTabs())
        assertTrue(harness.manager.recentlyClosedTabs().isEmpty())
    }

    @Test
    fun isPinnedSerializesRoundTripAndDefaultsFalseForLegacyJson() {
        val sessionsDir = tempFolder.newFolder("sessions")
        val serializer = SessionStateSerializer(sessionsDir)
        val pinned = TabModel(id = "pin1", url = "https://pinned.example/", title = "Pinned", isPinned = true)
        val normal = TabModel(id = "norm1", url = "https://normal.example/", title = "Normal", isPinned = false)

        serializer.save(listOf(pinned, normal), activeTabId = "pin1")
        val restored = serializer.load()
        assertEquals(true, restored.tabs.first { it.id == "pin1" }.isPinned)
        assertEquals(false, restored.tabs.first { it.id == "norm1" }.isPinned)

        // Legacy JSON missing "isPinned" must default safely to false.
        val legacyFile = File(sessionsDir, SessionStateSerializer.TABS_FILE_NAME)
        legacyFile.writeText(
            """{"version":1,"activeTabId":"old1","tabs":[{"id":"old1","url":"https://old.example/","title":"Old"}]}""",
            Charsets.UTF_8,
        )
        val legacyRestored = serializer.load()
        assertEquals(1, legacyRestored.tabs.size)
        assertFalse(legacyRestored.tabs[0].isPinned)
    }

    @Test
    fun pinnedTabIsExemptFromIdleAutoSleep() {
        val harness = createHarness()
        val now = 20_000_000L
        val stalePinned = TabModel(
            id = "stale-pinned",
            url = "https://pinned.example/",
            lastAccessedAt = now - 5_000_000L,
            isPinned = true,
        )
        val staleUnpinned = TabModel(
            id = "stale-unpinned",
            url = "https://unpinned.example/",
            lastAccessedAt = now - 5_000_000L,
            isPinned = false,
        )
        val active = TabModel(
            id = "active",
            url = "https://active.example/",
            lastAccessedAt = now,
        )

        harness.store.add(stalePinned, select = false)
        harness.store.add(staleUnpinned, select = false)
        harness.store.add(active, select = true)
        harness.pool.acquire(stalePinned)
        harness.pool.acquire(staleUnpinned)
        harness.pool.acquire(active)

        val evicted = harness.manager.sleepIdleTabs(maxIdleMs = 900_000L, nowMs = now)
        assertEquals(listOf("stale-unpinned"), evicted)
        assertTrue(harness.pool.contains("stale-pinned"))
        assertFalse(harness.pool.contains("stale-unpinned"))
        assertEquals(false, harness.store.getTab("stale-pinned")?.isSuspended)
        assertEquals(true, harness.store.getTab("stale-unpinned")?.isSuspended)
    }

    @Test
    fun closeAllPreservesPinnedTabsAndPrivateTabsCannotBePinned() {
        val harness = createHarness()
        val pinnedWork = TabModel(
            id = "pw",
            url = "https://work-pin.example/",
            containerId = "work",
            isPinned = true,
        )
        val normalWork = TabModel(
            id = "nw",
            url = "https://work-normal.example/",
            containerId = "work",
            isPinned = false,
        )
        val normalGeneral = TabModel(id = "ng", url = "https://general.example/")
        val privateTab = TabModel(id = "p1", url = "https://priv.example/", isPrivate = true)

        harness.store.add(pinnedWork, select = false)
        harness.store.add(normalWork, select = false)
        harness.store.add(normalGeneral, select = true)
        harness.store.add(privateTab, select = false)

        assertNull(harness.manager.setTabPinned("p1", true))
        assertNull(harness.manager.toggleTabPinned("p1"))
        assertFalse(harness.store.getTab("p1")!!.isPinned)

        val containerBatch = harness.manager.closeAllTabsInContainer("work")
        assertNotNull(containerBatch)
        assertEquals(listOf("nw"), containerBatch!!.entries.map { it.tab.id })
        assertNotNull(harness.store.getTab("pw"))

        val allBatch = harness.manager.closeAllTabs(isPrivate = false)
        assertNotNull(allBatch)
        assertEquals(listOf("ng"), allBatch!!.entries.map { it.tab.id })
        assertNotNull(harness.store.getTab("pw"))

        val forceBatch = harness.manager.closeAllTabs(isPrivate = false, includePinned = true)
        assertNotNull(forceBatch)
        assertEquals(listOf("pw"), forceBatch!!.entries.map { it.tab.id })
        assertNull(harness.store.getTab("pw"))
    }

    @Test
    fun trayFilterAdapterAndTabCounterPopupRenderPinAndRecentlyClosedUi() {
        val tabs = listOf(
            TabModel(id = "u1", url = "https://u1.example/", title = "Unpinned 1"),
            TabModel(id = "p1", url = "https://p1.example/", title = "Pinned 1", isPinned = true),
            TabModel(id = "u2", url = "https://u2.example/", title = "Unpinned 2"),
            TabModel(id = "p2", url = "https://p2.example/", title = "Pinned 2", isPinned = true),
            TabModel(id = "priv", url = "https://priv.example/", title = "Private", isPrivate = true),
        )
        val filtered = TabTrayFragment.filterTabs(tabs, showingPrivate = false, containerId = null, query = "")
        assertEquals(listOf("p1", "p2", "u1", "u2"), filtered.map { it.id })

        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val toggled = mutableListOf<String>()
            val adapter = TabTrayAdapter(
                onSelectTab = {},
                onCloseTab = {},
                loadThumbnail = { _, cb -> cb(null) },
                onTogglePinTab = { toggled.add(it.id) },
            )
            adapter.submitList(listOf(tabs[1], tabs[0]))
            val parent = FrameLayout(activity)
            val pinnedHolder = adapter.onCreateViewHolder(parent, 0)
            adapter.onBindViewHolder(pinnedHolder, 0)
            assertEquals(View.VISIBLE, pinnedHolder.itemView.findViewById<View>(R.id.tab_card_pin_badge).visibility)
            assertEquals(View.VISIBLE, pinnedHolder.itemView.findViewById<View>(R.id.tab_card_pin).visibility)
            pinnedHolder.itemView.findViewById<ImageButton>(R.id.tab_card_pin).performClick()
            assertEquals(listOf("p1"), toggled)

            val unpinnedHolder = adapter.onCreateViewHolder(parent, 0)
            adapter.onBindViewHolder(unpinnedHolder, 1)
            assertEquals(View.GONE, unpinnedHolder.itemView.findViewById<View>(R.id.tab_card_pin_badge).visibility)
            assertEquals(View.VISIBLE, unpinnedHolder.itemView.findViewById<View>(R.id.tab_card_pin).visibility)

            adapter.setPrivacyMode(true)
            val privateHolder = adapter.onCreateViewHolder(parent, 0)
            adapter.submitList(listOf(tabs[4]))
            adapter.onBindViewHolder(privateHolder, 0)
            assertEquals(View.GONE, privateHolder.itemView.findViewById<View>(R.id.tab_card_pin).visibility)
            assertEquals(View.GONE, privateHolder.itemView.findViewById<View>(R.id.tab_card_pin_badge).visibility)

            val toolbar = BrowserToolbarView(activity)
            activity.setContentView(toolbar)
            val popup = TabCounterMenuPopup(activity)
            var recentlyClosedOpened = 0
            val callbacks = object : TabCounterMenuPopup.Callbacks {
                override fun onRecentlyClosed() {
                    recentlyClosedOpened++
                }
            }
            popup.show(
                anchor = toolbar.binding.btnTabs,
                toolbarPosition = ToolbarPosition.TOP,
                state = TabCounterMenuPopup.State(
                    canCloseCurrentTab = true,
                    canReopenClosedTab = true,
                    recentlyClosedCount = 3,
                ),
                callbacks = callbacks,
            )
            val item = popup.popupContentView!!.findViewById<TextView>(R.id.tab_counter_menu_recently_closed)
            assertTrue(item.isEnabled)
            assertEquals(activity.getString(R.string.tab_tray_recently_closed_count, 3), item.text.toString())
            item.performClick()
            assertEquals(1, recentlyClosedOpened)
            assertFalse(popup.isShowing)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
