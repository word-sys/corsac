// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.storage.ContainerStore
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class TabContainerTest {
    private lateinit var store: ContainerStore
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(ContainerStore.PREFS_NAME, 0).edit().clear().commit()
        store = ContainerStore(context)
        tempDir = Files.createTempDirectory("corsac-container-test").toFile()
    }

    @Test
    fun containerStoreProvidesDefaultsAndManagesCustomContainers() {
        val defaults = store.getAllContainers()
        assertEquals(5, defaults.size)
        assertEquals(
            listOf("personal", "work", "social", "shopping", "disposable"),
            defaults.map { it.id },
        )
        assertTrue(store.isDisposable(TabContainer.ID_DISPOSABLE))
        assertFalse(store.isDisposable(TabContainer.ID_WORK))

        assertNull(store.addCustomContainer("   ", colorIndex = 2))
        assertFalse(store.removeCustomContainer(TabContainer.ID_WORK))

        val added = store.addCustomContainer("Finance", colorIndex = 3, isDisposable = true)
        assertNotNull(added)
        assertFalse(added!!.isBuiltIn)
        assertTrue(added.isDisposable)

        val other = ContainerStore(RuntimeEnvironment.getApplication())
        assertEquals(6, other.getAllContainers().size)
        assertEquals("Finance", store.findById(added.id)?.name)
        assertTrue(store.isDisposable(added.id))

        assertTrue(other.removeCustomContainer(added.id))
        assertNull(store.findById(added.id))
        assertEquals(5, store.getAllContainers().size)
    }

    @Test
    fun tabModelComputesDistinctContextIdsForNormalPrivateAndContainer() {
        val normal = TabModel(id = "t1", url = "https://example.com")
        assertNull(normal.effectiveContextId())

        val work = TabModel(id = "t2", url = "https://work.example", containerId = TabContainer.ID_WORK)
        assertEquals("container:work", work.effectiveContextId())

        val privateTab = TabModel(
            id = "t3",
            url = "https://private.example",
            isPrivate = true,
            containerId = TabContainer.ID_WORK,
        )
        assertEquals(CorsacSession.PRIVATE_CONTEXT_ID, privateTab.effectiveContextId())
    }

    @Test
    fun serializerPersistsContainersAndSkipsDisposableTabs() {
        val serializer = SessionStateSerializer(tempDir)
        val personal = TabModel(
            id = "p1",
            url = "https://personal.example",
            containerId = TabContainer.ID_PERSONAL,
        )
        val work = TabModel(
            id = "w1",
            url = "https://work.example",
            containerId = TabContainer.ID_WORK,
        )
        val disposable = TabModel(
            id = "d1",
            url = "https://temp.example",
            containerId = TabContainer.ID_DISPOSABLE,
        )
        val customDisposable = TabModel(
            id = "c1",
            url = "https://custom-temp.example",
            containerId = "custom-temp",
        )

        serializer.save(
            tabs = listOf(personal, work, disposable, customDisposable),
            activeTabId = work.id,
            isDisposableContainer = { it == TabContainer.ID_DISPOSABLE || it == "custom-temp" },
        )

        val restored = serializer.load()
        assertEquals(listOf("p1", "w1"), restored.tabs.map { it.id })
        assertEquals(TabContainer.ID_PERSONAL, restored.tabs[0].containerId)
        assertEquals(TabContainer.ID_WORK, restored.tabs[1].containerId)
        assertEquals("w1", restored.activeTabId)
    }

    @Test
    fun tabManagerIsolatesDisposableCleanupAndClearsContainerData() {
        val clearedContexts = mutableListOf<String>()
        val tabStore = TabStore()
        val pool = SessionPool(
            tabStore = tabStore,
            maxWarmSessions = 3,
            sessionFactory = { tab ->
                CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate, contextId = tab.effectiveContextId())
            },
            sessionOpener = { _, _ -> },
        )
        val manager = TabManager(
            tabStore = tabStore,
            sessionPool = pool,
            serializer = SessionStateSerializer(tempDir),
            thumbnailManager = TabThumbnailManager(File(tempDir, "thumbs")),
            runtimeProvider = { error("GeckoRuntime not needed in unit test") },
            scheduleUndoExpiry = { _, _ -> { } },
            runIo = { it() },
            clearSessionContext = { ctxId -> clearedContexts.add(ctxId) },
            isDisposableContainer = { store.isDisposable(it) },
        )

        val privateWithContainer = manager.createTab(
            url = "https://private.example",
            isPrivate = true,
            containerId = TabContainer.ID_WORK,
        )
        assertNull(privateWithContainer.containerId)

        val disposable = manager.createTab(
            url = "https://disposable.example",
            containerId = TabContainer.ID_DISPOSABLE,
        )
        assertEquals(TabContainer.ID_DISPOSABLE, disposable.containerId)

        val child = manager.openChildTabForNewSession(disposable.id, "https://child.example")
        assertEquals(TabContainer.ID_DISPOSABLE, child.tab.containerId)

        manager.closeTab(disposable.id)
        manager.commitPendingUndo()
        assertTrue(clearedContexts.isEmpty())

        manager.closeTab(child.tab.id)
        assertTrue(clearedContexts.isEmpty())

        manager.commitPendingUndo()
        assertEquals(listOf("container:disposable"), clearedContexts)

        val personal = manager.createTab(url = "https://personal.example", containerId = TabContainer.ID_PERSONAL)
        val work1 = manager.createTab(url = "https://w1.example", containerId = TabContainer.ID_WORK)
        val work2 = manager.createTab(url = "https://w2.example", containerId = TabContainer.ID_WORK)

        val closedWork = manager.clearContainerData(TabContainer.ID_WORK)
        assertEquals(2, closedWork)
        assertNull(tabStore.getTab(work1.id))
        assertNull(tabStore.getTab(work2.id))
        assertNotNull(tabStore.getTab(personal.id))
        assertTrue(clearedContexts.contains("container:work"))
    }
}
