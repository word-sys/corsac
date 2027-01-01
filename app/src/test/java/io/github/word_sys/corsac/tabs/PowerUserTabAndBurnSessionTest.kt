// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ClearDataOptions
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class PowerUserTabAndBurnSessionTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createTabManagerHarness(): Triple<TabStore, SessionPool, TabManager> {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder()
        val thumbsDir = tempFolder.newFolder()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 10,
            sessionFactory = { tab ->
                CorsacSession(
                    tabId = tab.id,
                    isPrivate = tab.isPrivate,
                    contextId = tab.effectiveContextId(),
                )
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
        return Triple(store, pool, manager)
    }

    @Test
    fun sleepBackgroundTabsExemptsActivePinnedAndMediaTabs() {
        val (store, pool, manager) = createTabManagerHarness()
        val active = TabModel(id = "active", url = "https://active.example")
        val pinned = TabModel(id = "pinned", url = "https://pinned.example", isPinned = true)
        val media = TabModel(id = "media", url = "https://media.example")
        val idle1 = TabModel(id = "idle-1", url = "https://idle1.example")
        val idle2 = TabModel(id = "idle-2", url = "https://idle2.example", isPrivate = true)

        listOf(pinned, media, idle1, idle2, active).forEach { tab ->
            store.add(tab, select = (tab.id == active.id))
            pool.acquire(tab)
        }

        assertEquals(5, pool.size())
        assertEquals(2, manager.countSleepableBackgroundTabs(keepAliveTabIds = setOf("media")))

        val evicted = manager.sleepBackgroundTabs(keepAliveTabIds = setOf("media"))
        assertEquals(setOf("idle-1", "idle-2"), evicted.toSet())
        assertEquals(0, manager.countSleepableBackgroundTabs(keepAliveTabIds = setOf("media")))

        assertTrue(pool.contains("active"))
        assertTrue(pool.contains("pinned"))
        assertTrue(pool.contains("media"))
        assertFalse(pool.contains("idle-1"))
        assertFalse(pool.contains("idle-2"))
        assertTrue(store.getTab("idle-1")!!.isSuspended)
        assertTrue(store.getTab("idle-2")!!.isSuspended)
        assertFalse(store.getTab("active")!!.isSuspended)
        assertFalse(store.getTab("pinned")!!.isSuspended)
        assertFalse(store.getTab("media")!!.isSuspended)
    }

    @Test
    fun filterExportableTabsExcludesPrivateInternalAndRespectsContainer() {
        val tabs = listOf(
            TabModel(id = "n1", url = "https://example.com/a", title = "Example A", containerId = "work"),
            TabModel(id = "n2", url = "http://news.example/", title = "   ", containerId = "personal"),
            TabModel(id = "n3", url = "ftp://files.example/readme.txt", title = "Files"),
            TabModel(id = "priv", url = "https://secret.example/", title = "Secret", isPrivate = true),
            TabModel(id = "home", url = "about:home", title = "Home"),
            TabModel(id = "blank", url = "about:blank", title = "Blank"),
            TabModel(id = "empty", url = "   ", title = "Empty"),
            TabModel(id = "bad", url = "https://", title = "No Host"),
            TabModel(id = "js", url = "javascript:alert(1)", title = "JS"),
        )

        val allExportable = TabExportHelper.filterExportableTabs(tabs)
        assertEquals(
            listOf(
                TabExportHelper.ExportableTab("Example A", "https://example.com/a"),
                TabExportHelper.ExportableTab("http://news.example/", "http://news.example/"),
                TabExportHelper.ExportableTab("Files", "ftp://files.example/readme.txt"),
            ),
            allExportable,
        )

        val workOnly = TabExportHelper.filterExportableTabs(tabs, containerId = "work")
        assertEquals(
            listOf(TabExportHelper.ExportableTab("Example A", "https://example.com/a")),
            workOnly,
        )
    }

    @Test
    fun formatMarkdownAndPlainUrlsEscapeSpecialCharacters() {
        assertEquals("", TabExportHelper.formatMarkdown(emptyList(), headerTitle = "Header"))
        val tabs = listOf(
            TabExportHelper.ExportableTab(
                title = "Docs [v2]\nLine\tTwo",
                url = "https://example.com/wiki/Foo_(bar) baz",
            ),
            TabExportHelper.ExportableTab(
                title = "   ",
                url = "https://second.example/",
            ),
        )

        val md = TabExportHelper.formatMarkdown(tabs, headerTitle = "Open\nTabs")
        assertEquals(
            "# Open Tabs\n\n" +
                "- [Docs \\[v2\\] Line Two](https://example.com/wiki/Foo_(bar%29%20baz)\n" +
                "- [https://second.example/](https://second.example/)",
            md,
        )
        assertEquals(
            "https://example.com/wiki/Foo_(bar) baz\nhttps://second.example/",
            TabExportHelper.formatPlainUrls(tabs),
        )

        val fileName = TabExportHelper.defaultExportFileName(TabExportHelper.Format.MARKDOWN, nowMs = 0L)
        assertTrue(fileName.startsWith("corsac-tabs-"))
        assertTrue(fileName.endsWith(".md"))
    }

    @Test
    fun bookmarkTabsToNewFolderCreatesFolderAndInsertsInOrder() = runBlocking {
        val repo = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined)
        assertNull(repo.bookmarkTabsToNewFolder("Empty", listOf("" to "   ")))

        val result = repo.bookmarkTabsToNewFolder(
            folderTitle = "  Research Tabs  ",
            tabs = listOf(
                "First" to "https://first.example",
                "" to "https://second.example",
                "Skipped" to "   ",
            ),
        )
        assertNotNull(result)
        val (folder, count) = result!!
        assertEquals("Research Tabs", folder.title)
        assertTrue(folder.isFolder)
        assertEquals(2, count)

        val children = repo.listChildren(folder.id)
        assertEquals(2, children.size)
        assertEquals("First", children[0].title)
        assertEquals("https://first.example", children[0].url)
        assertEquals("https://second.example", children[1].title)
        assertEquals("https://second.example", children[1].url)
    }

    @Test
    fun burnSessionOptionsAndExecuteOrderHandleErrorsGracefully() = runBlocking {
        val options = ClearDataOptions.burnSession()
        assertTrue(options.openTabs)
        assertTrue(options.closedTabs)
        assertTrue(options.browsingHistory)
        assertTrue(options.cookies)
        assertTrue(options.domStorages)
        assertTrue(options.authSessions)
        assertTrue(options.cache)
        assertTrue(options.imageCache)
        assertTrue(options.favicons)
        assertFalse(options.siteSettings)
        assertFalse(options.downloads)

        val events = mutableListOf<String>()
        BrowserActivity.executeBurnSession(
            stopMediaAndTts = { events.add("stopMediaAndTts") },
            closePrivateTabs = { events.add("closePrivate") },
            clearAll = {
                events.add("clearAll:${it.openTabs}:${it.siteSettings}:${it.downloads}")
                throw IllegalStateException("storage failure")
            },
            clearSessionFiles = { events.add("clearSessions") },
            finishAndRemoveTask = { events.add("finishTask") },
        )
        assertEquals(
            listOf("stopMediaAndTts", "closePrivate", "clearAll:true:false:false", "clearSessions", "finishTask"),
            events,
        )
    }

    @Test
    fun overflowMenuShowsBurnSessionOnlyWhenEnabledAndTriggersCallback() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        val anchor = FrameLayout(activity)
        activity.setContentView(anchor)

        val menu = BrowserOverflowMenu(activity)
        var burned = false
        val callbacks = object : BrowserOverflowMenu.Callbacks {
            override fun onBurnSession() {
                burned = true
            }
        }

        menu.show(
            anchor = anchor,
            toolbarPosition = ToolbarPosition.TOP,
            state = BrowserOverflowMenu.State(
                canGoForward = false,
                isLoading = false,
                isBookmarked = false,
                isDesktopMode = false,
                isReaderable = false,
                isReaderActive = false,
                showBurnSession = false,
            ),
            callbacks = callbacks,
        )
        assertEquals(View.GONE, menu.popupContentView?.findViewById<View>(R.id.menu_burn_session)?.visibility)
        menu.dismiss()

        menu.show(
            anchor = anchor,
            toolbarPosition = ToolbarPosition.TOP,
            state = BrowserOverflowMenu.State(
                canGoForward = false,
                isLoading = false,
                isBookmarked = false,
                isDesktopMode = false,
                isReaderable = false,
                isReaderActive = false,
                showBurnSession = true,
            ),
            callbacks = callbacks,
        )
        val burnRow = menu.popupContentView?.findViewById<View>(R.id.menu_burn_session)
        assertNotNull(burnRow)
        assertEquals(View.VISIBLE, burnRow?.visibility)
        burnRow!!.performClick()

        assertTrue(burned)
        assertFalse(menu.isShowing)
        controller.pause().stop().destroy()
    }

    @Test
    fun showBurnSessionPreferenceDefaultsFalseAndRoundTripsThroughBackup() = runBlocking {
        val prefs = CorsacPreferences(context)
        assertFalse(prefs.showBurnSessionAction)

        prefs.showBurnSessionAction = true
        val repo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = ContainerStore(context),
            preferences = prefs,
            themeStore = ThemeStore(context),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val pass = "burn-backup-pass".toCharArray()
        val payload = repo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

        prefs.showBurnSessionAction = false
        assertFalse(prefs.showBurnSessionAction)

        val report = repo.importEncrypted(payload, pass)
        assertTrue(report.preferencesApplied > 0)
        assertTrue(prefs.showBurnSessionAction)
    }

    @Test
    fun tabTrayOverflowMenuExposesPowerActionsInNormalModeAndHidesExportInPrivateMode() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val host = TrayHostFragment().apply {
                sleepableCount = 2
                snapshot = TabStore.Snapshot(
                    tabs = listOf(
                        TabModel(id = "n1", url = "https://example.com", title = "Example"),
                        TabModel(id = "n2", url = "https://two.example", title = "Two"),
                        TabModel(id = "p1", url = "https://secret.example", title = "Secret", isPrivate = true),
                    ),
                    activeTabId = "n1",
                )
            }
            activity.supportFragmentManager.beginTransaction()
                .add(host, "tray_host")
                .commitNow()

            val normalTray = TabTrayFragment.newInstance(initialPrivate = false)
            normalTray.showNow(host.childFragmentManager, "normal_tray")
            ShadowLooper.idleMainLooper()

            normalTray.view!!.findViewById<View>(R.id.tab_tray_menu).performClick()
            ShadowLooper.idleMainLooper()
            val normalPopup = extractMenuPopup(normalTray)
            assertNotNull(normalPopup)
            val normalLabels = collectMenuLabels(normalPopup!!.contentView as LinearLayout)
            assertTrue(normalLabels.contains(context.getString(R.string.tab_tray_sleep_background_count, 2)))
            assertTrue(normalLabels.contains(context.getString(R.string.tab_tray_bookmark_all)))
            assertTrue(normalLabels.contains(context.getString(R.string.tab_tray_export_open_tabs)))
            normalPopup.dismiss()
            normalTray.dismissAllowingStateLoss()
            host.childFragmentManager.executePendingTransactions()

            val privateTray = TabTrayFragment.newInstance(initialPrivate = true)
            privateTray.showNow(host.childFragmentManager, "private_tray")
            ShadowLooper.idleMainLooper()

            privateTray.view!!.findViewById<View>(R.id.tab_tray_menu).performClick()
            ShadowLooper.idleMainLooper()
            val privatePopup = extractMenuPopup(privateTray)
            assertNotNull(privatePopup)
            val privateLabels = collectMenuLabels(privatePopup!!.contentView as LinearLayout)
            assertTrue(privateLabels.contains(context.getString(R.string.tab_tray_sleep_background_count, 2)))
            assertFalse(privateLabels.contains(context.getString(R.string.tab_tray_bookmark_all)))
            assertFalse(privateLabels.contains(context.getString(R.string.tab_tray_export_open_tabs)))
            privatePopup.dismiss()
            privateTray.dismissAllowingStateLoss()
            host.childFragmentManager.executePendingTransactions()
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    private fun extractMenuPopup(tray: TabTrayFragment): PopupWindow? {
        val field = TabTrayFragment::class.java.getDeclaredField("menuPopup")
        field.isAccessible = true
        return field.get(tray) as? PopupWindow
    }

    private fun collectMenuLabels(container: LinearLayout): List<String> =
        (0 until container.childCount)
            .mapNotNull { (container.getChildAt(it) as? TextView)?.text?.toString() }

    class TestHostActivity : AppCompatActivity()

    class TrayHostFragment :
        Fragment(),
        TabTrayFragment.Callbacks {
        var snapshot: TabStore.Snapshot = TabStore.Snapshot(emptyList(), null)
        var sleepableCount: Int = 0

        override fun getTabsSnapshot(): TabStore.Snapshot = snapshot
        override fun addTabsListener(listener: TabStore.Listener) = Unit
        override fun removeTabsListener(listener: TabStore.Listener) = Unit
        override fun onSelectTab(tab: TabModel) = Unit
        override fun onCloseTab(tab: TabModel) = Unit
        override fun onNewTab(isPrivate: Boolean) = Unit
        override fun onCloseAllTabs(isPrivate: Boolean) = Unit
        override fun loadTabThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit) = onResult(null)
        override fun onUndoCloseTab() = Unit
        override fun getSleepableBackgroundTabCount(): Int = sleepableCount
    }
}
