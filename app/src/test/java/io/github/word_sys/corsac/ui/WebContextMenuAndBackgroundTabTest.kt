// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class WebContextMenuAndBackgroundTabTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private class TestContextElement(
        linkUri: String? = null,
        title: String? = null,
        typeStr: String = "HTMLAnchorElement",
        srcUri: String? = null,
    ) : ContextElement(null, linkUri, title, null, typeStr, srcUri, null)

    private lateinit var tempDir: File
    private lateinit var clearedContexts: MutableList<String>
    private lateinit var tabStore: TabStore
    private lateinit var serializer: SessionStateSerializer
    private lateinit var tabManager: TabManager

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("corsac-bg-tab-test").toFile()
        clearedContexts = mutableListOf()
        tabStore = TabStore()
        serializer = SessionStateSerializer(tempDir)
        val pool = SessionPool(
            tabStore = tabStore,
            maxWarmSessions = 3,
            sessionFactory = { tab ->
                CorsacSession(
                    tabId = tab.id,
                    isPrivate = tab.isPrivate,
                    contextId = tab.effectiveContextId(),
                )
            },
            sessionOpener = { _, _ -> },
        )
        tabManager = TabManager(
            tabStore = tabStore,
            sessionPool = pool,
            serializer = serializer,
            thumbnailManager = TabThumbnailManager(File(tempDir, "thumbs")),
            runtimeProvider = { error("GeckoRuntime not needed in unit test") },
            scheduleUndoExpiry = { _, _ -> { } },
            runIo = { it() },
            clearSessionContext = { ctxId -> clearedContexts.add(ctxId) },
            isDisposableContainer = { it == TabContainer.ID_DISPOSABLE },
        )
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun openBackgroundTabLeavesActiveTabUnchangedAndInheritsParentContainerAndDesktopMode() {
        val active = tabManager.createTab(
            url = "https://work.example/index",
            isPrivate = false,
            select = true,
            desktopMode = true,
            containerId = TabContainer.ID_WORK,
        )
        tabManager.createTab(
            url = "https://other.example",
            isPrivate = false,
            select = false,
        )

        val bgTab = tabManager.openBackgroundTab(url = "https://work.example/article")

        assertEquals(active.id, tabStore.activeTabId())
        assertEquals(1, tabStore.indexOf(bgTab.id))
        assertEquals(active.id, bgTab.parentTabId)
        assertFalse(bgTab.isPrivate)
        assertEquals(TabContainer.ID_WORK, bgTab.containerId)
        assertTrue(bgTab.isDesktopMode)
        assertTrue(tabManager.warmSessions().isEmpty())

        tabManager.selectTab(bgTab.id)
        assertEquals(bgTab.id, tabStore.activeTabId())
    }

    @Test
    fun openBackgroundTabInheritsPrivateModeAndStripsContainer() {
        val privateTab = tabManager.createTab(
            url = "https://private.example",
            isPrivate = true,
            select = true,
        )

        val bgTab = tabManager.openBackgroundTab(
            url = "https://private.example/next",
            containerIdOverride = TabContainer.ID_WORK,
            useContainerOverride = true,
        )

        assertEquals(privateTab.id, tabStore.activeTabId())
        assertTrue(bgTab.isPrivate)
        assertNull(bgTab.containerId)
        assertEquals(privateTab.id, bgTab.parentTabId)

        tabManager.persistNow()
        val restored = serializer.load()
        assertTrue(restored.tabs.none { it.id == bgTab.id })
    }

    @Test
    fun openBackgroundTabSupportsExplicitContainerOverrideAndTracksDisposable() {
        val active = tabManager.createTab(
            url = "https://personal.example",
            isPrivate = false,
            select = true,
            containerId = TabContainer.ID_PERSONAL,
        )

        val disposableBg = tabManager.openBackgroundTab(
            url = "https://temp.example",
            containerIdOverride = TabContainer.ID_DISPOSABLE,
            useContainerOverride = true,
        )

        assertEquals(active.id, tabStore.activeTabId())
        assertEquals(TabContainer.ID_DISPOSABLE, disposableBg.containerId)
        assertFalse(disposableBg.isPrivate)

        tabManager.closeTab(disposableBg.id)
        tabManager.commitPendingUndo()
        assertEquals(listOf("container:disposable"), clearedContexts)
    }

    @Test
    fun contextMenuShowsBackgroundAndContainerActionsOnNormalTabAndDispatchesPicker() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).create()
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.start().resume()

        val linkUrl = "https://example.org/docs"
        val bgCalls = mutableListOf<String>()
        val containerCalls = mutableListOf<Pair<String, String>>()
        val callbacks = object : WebContextMenuDialog.Callbacks {
            override fun onOpenInNewTab(url: String, isPrivate: Boolean) {}
            override fun onOpenInBackgroundTab(url: String) {
                bgCalls.add(url)
            }
            override fun onOpenInContainer(url: String, containerId: String) {
                containerCalls.add(url to containerId)
            }
            override fun onViewImage(url: String) {}
            override fun onDownloadImage(url: String) {}
        }
        val element = TestContextElement(linkUri = linkUrl, title = "Docs")

        val menuDialog = WebContextMenuDialog.show(
            activity = activity,
            element = element,
            callbacks = callbacks,
            isPrivateTab = false,
            containers = TabContainer.DEFAULT_CONTAINERS,
            allowBackgroundTab = true,
        )
        assertNotNull(menuDialog)
        val menuItems = extractDialogItems(menuDialog!!)
        val bgIndex = menuItems.indexOf(activity.getString(R.string.context_open_background_tab))
        val containerIndex = menuItems.indexOf(activity.getString(R.string.context_open_in_container))
        assertTrue(bgIndex >= 0)
        assertTrue(containerIndex >= 0)

        menuDialog.listView.performItemClick(null, bgIndex, bgIndex.toLong())
        assertEquals(listOf(linkUrl), bgCalls)

        val secondMenu = WebContextMenuDialog.show(
            activity = activity,
            element = element,
            callbacks = callbacks,
            isPrivateTab = false,
            containers = TabContainer.DEFAULT_CONTAINERS,
            allowBackgroundTab = true,
        )!!
        secondMenu.listView.performItemClick(null, containerIndex, containerIndex.toLong())

        val pickerDialog = ShadowAlertDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertNotNull(pickerDialog)
        val pickerItems = extractDialogItems(pickerDialog)
        assertTrue("Work" in pickerItems)
        assertTrue("Disposable [Disposable]" in pickerItems)
        val workIndex = pickerItems.indexOf("Work")
        pickerDialog.listView.performItemClick(null, workIndex, workIndex.toLong())
        assertEquals(listOf(linkUrl to TabContainer.ID_WORK), containerCalls)

        controller.pause().stop().destroy()
    }

    @Test
    fun contextMenuHidesContainerActionInPrivateTabButKeepsBackgroundTab() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).create()
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.start().resume()

        val callbacks = object : WebContextMenuDialog.Callbacks {
            override fun onOpenInNewTab(url: String, isPrivate: Boolean) {}
            override fun onViewImage(url: String) {}
            override fun onDownloadImage(url: String) {}
        }
        val dialog = WebContextMenuDialog.show(
            activity = activity,
            element = TestContextElement(linkUri = "https://private.example"),
            callbacks = callbacks,
            isPrivateTab = true,
            containers = TabContainer.DEFAULT_CONTAINERS,
            allowBackgroundTab = true,
        )!!
        val items = extractDialogItems(dialog)
        assertTrue(activity.getString(R.string.context_open_background_tab) in items)
        assertFalse(activity.getString(R.string.context_open_in_container) in items)

        controller.pause().stop().destroy()
    }

    @Test
    fun contextMenuOmitsBackgroundAndContainerActionsWhenDisabled() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).create()
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.start().resume()

        val callbacks = object : WebContextMenuDialog.Callbacks {
            override fun onOpenInNewTab(url: String, isPrivate: Boolean) {}
            override fun onViewImage(url: String) {}
            override fun onDownloadImage(url: String) {}
        }
        val dialog = WebContextMenuDialog.show(
            activity = activity,
            element = TestContextElement(linkUri = "https://customtab.example"),
            callbacks = callbacks,
        )!!
        val items = extractDialogItems(dialog)
        assertFalse(activity.getString(R.string.context_open_background_tab) in items)
        assertFalse(activity.getString(R.string.context_open_in_container) in items)

        // Ensure shadow lookup stays referenced cleanly.
        assertNotNull(shadowOf(dialog))
        controller.pause().stop().destroy()
    }

    private fun extractDialogItems(dialog: androidx.appcompat.app.AlertDialog): List<String> {
        val adapter = dialog.listView.adapter
        return (0 until adapter.count).map { idx -> adapter.getItem(idx).toString() }
    }
}
