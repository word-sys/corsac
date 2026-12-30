// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import io.github.word_sys.corsac.engine.CorsacSession
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class TabStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun tabStoreCrudReorderAndParentFallback() {
        val store = TabStore()
        val snapshots = mutableListOf<TabStore.Snapshot>()
        val listener = TabStore.Listener { snapshots.add(it) }
        store.addListener(listener)

        val t0 = TabModel(id = "t0", url = "https://zero.example/")
        val t1 = TabModel(id = "t1", url = "https://one.example/", parentTabId = "t0")
        val p0 = TabModel(id = "p0", url = "https://private.example/", isPrivate = true)

        store.add(t0, select = true)
        store.add(t1, select = true)
        store.add(p0, select = false)

        assertEquals(listOf("t0", "t1", "p0"), store.allTabs().map { it.id })
        assertEquals(listOf("t0", "t1"), store.normalTabs().map { it.id })
        assertEquals(listOf("p0"), store.privateTabs().map { it.id })
        assertEquals(listOf("t1"), store.findByParent("t0").map { it.id })
        assertEquals("t1", store.activeTabId())

        assertTrue(store.reorder(0, 2))
        assertEquals(listOf("t1", "p0", "t0"), store.allTabs().map { it.id })
        assertFalse(store.reorder(0, 0))
        assertFalse(store.reorder(-1, 1))

        store.update("t1") { it.copy(title = "One") }
        assertEquals("One", store.getTab("t1")?.title)

        // Removing active child falls back to parentTabId.
        val removed = store.remove("t1")
        assertNotNull(removed)
        assertEquals("t0", store.activeTabId())
        assertTrue(snapshots.isNotEmpty())
    }

    @Test
    fun sessionStateSerializerNeverWritesPrivateTabsToDisk() {
        val sessionsDir = tempFolder.newFolder("sessions")
        val serializer = SessionStateSerializer(sessionsDir)

        val normal1 = TabModel(
            id = "n1",
            url = "https://normal1.example/",
            title = "Normal One",
            isPrivate = false,
            serializedState = "{\"tab\":\"n1\"}",
        )
        val normal2 = TabModel(
            id = "n2",
            url = "https://normal2.example/",
            title = "Normal Two",
            isPrivate = false,
            serializedState = "{\"tab\":\"n2\"}",
        )
        val private1 = TabModel(
            id = "p1",
            url = "https://secret1.example/",
            title = "Secret One",
            isPrivate = true,
            serializedState = "{\"tab\":\"p1\"}",
        )
        val private2 = TabModel(
            id = "p2",
            url = "https://secret2.example/",
            title = "Secret Two",
            isPrivate = true,
            serializedState = "{\"tab\":\"p2\"}",
        )

        serializer.save(listOf(normal1, private1, normal2, private2), activeTabId = "p1")

        val tabsJson = File(sessionsDir, SessionStateSerializer.TABS_FILE_NAME).readText(Charsets.UTF_8)
        assertTrue(tabsJson.contains("n1"))
        assertTrue(tabsJson.contains("n2"))
        assertFalse(tabsJson.contains("p1"))
        assertFalse(tabsJson.contains("p2"))
        assertFalse(tabsJson.contains("secret1.example"))
        assertFalse(tabsJson.contains("Secret One"))
        assertTrue(File(sessionsDir, "state_n1.json").exists())
        assertTrue(File(sessionsDir, "state_n2.json").exists())
        assertFalse(File(sessionsDir, "state_p1.json").exists())
        assertFalse(File(sessionsDir, "state_p2.json").exists())

        // Seed orphan state and temp files to verify load() prunes them.
        val orphanFile = File(sessionsDir, "state_orphan.json").apply { writeText("stale") }
        val tmpFile = File(sessionsDir, "tabs.json.tmp").apply { writeText("partial") }

        val restored = serializer.load()
        assertEquals(listOf("n1", "n2"), restored.tabs.map { it.id })
        assertTrue(restored.tabs.all { it.isSuspended && !it.isPrivate })
        assertEquals("{\"tab\":\"n1\"}", restored.tabs[0].serializedState)
        assertEquals(null, restored.tabs[1].serializedState)
        assertTrue(File(sessionsDir, "state_n2.json").exists())
        assertEquals("{\"tab\":\"n2\"}", serializer.loadTabState("n2"))
        assertEquals("n1", restored.activeTabId)
        assertFalse(orphanFile.exists())
        assertFalse(tmpFile.exists())
    }

    @Test
    fun undoCloseRestoresTabAtExactOriginalIndex() {
        val harness = createManagerHarness()
        val t0 = TabModel(id = "t0", url = "https://zero.example/")
        val t1 = TabModel(id = "t1", url = "https://one.example/")
        val t2 = TabModel(id = "t2", url = "https://two.example/")
        harness.store.add(t0, select = false)
        harness.store.add(t1, select = true)
        harness.store.add(t2, select = false)

        val warm = harness.pool.acquire(t1, runtime = null) as FakeCorsacSession
        warm.updateState { it.copy(lastSessionState = "{\"idx\":1}") }

        val batch = harness.manager.closeTab("t1")
        assertNotNull(batch)
        assertEquals(listOf("t0", "t2"), harness.store.allTabs().map { it.id })
        assertEquals(1, warm.closedCount)
        assertFalse(harness.pool.contains("t1"))

        val restored = harness.manager.undoClose()
        assertNotNull(restored)
        assertEquals(listOf("t0", "t1", "t2"), harness.store.allTabs().map { it.id })
        assertEquals("t1", harness.store.activeTabId())
        assertEquals("{\"idx\":1}", harness.store.getTab("t1")?.serializedState)
    }

    @Test
    fun undoCloseRestoresCloseAllBatchAtExactOriginalIndices() {
        val harness = createManagerHarness()
        harness.store.add(TabModel(id = "n0", url = "https://n0.example/"), select = false)
        harness.store.add(TabModel(id = "p0", url = "https://p0.example/", isPrivate = true), select = false)
        harness.store.add(TabModel(id = "n1", url = "https://n1.example/"), select = true)
        harness.store.add(TabModel(id = "n2", url = "https://n2.example/"), select = false)

        val batch = harness.manager.closeAllTabs(isPrivate = false)
        assertNotNull(batch)
        assertEquals(3, batch!!.count)
        assertEquals(listOf("p0"), harness.store.allTabs().map { it.id })

        val restored = harness.manager.undoClose()
        assertNotNull(restored)
        assertEquals(listOf("n0", "p0", "n1", "n2"), harness.store.allTabs().map { it.id })
        assertEquals("n1", harness.store.activeTabId())
    }

    @Test
    fun undoExpiryClearsBufferAndDeletesPersistedState() {
        val harness = createManagerHarness()
        val tab = TabModel(
            id = "exp1",
            url = "https://expire.example/",
            serializedState = "{\"saved\":true}",
        )
        harness.store.add(tab, select = true)
        harness.manager.persistNow()
        val stateFile = File(harness.sessionsDir, "state_exp1.json")
        assertTrue(stateFile.exists())

        harness.manager.closeTab("exp1")
        assertNotNull(harness.pendingExpiry)
        harness.pendingExpiry!!.invoke()

        assertNull(harness.manager.undoClose())
        assertFalse(stateFile.exists())
    }

    @Test
    fun childTabsInheritIsPrivateAndBackClosesChildToParent() {
        val harness = createManagerHarness()
        val privateOpener = harness.manager.createTab(
            url = "https://private-opener.example/",
            isPrivate = true,
            select = true,
            desktopMode = true,
        )
        val normalOpener = harness.manager.createTab(
            url = "https://normal-opener.example/",
            isPrivate = false,
            select = false,
        )

        val privateChild = harness.manager.openChildTabForNewSession(
            privateOpener.id,
            "https://private-child.example/",
        )
        assertTrue(privateChild.tab.isPrivate)
        assertTrue(privateChild.tab.isDesktopMode)
        assertEquals(privateOpener.id, privateChild.tab.parentTabId)
        assertFalse(privateChild.session.isOpen)
        assertEquals(CorsacSession.PRIVATE_CONTEXT_ID, privateChild.session.contextId)
        assertTrue(privateChild.session.session.settings.usePrivateMode)
        assertEquals(CorsacSession.PRIVATE_CONTEXT_ID, privateChild.session.session.settings.contextId)

        val normalChild = harness.manager.openChildTabForNewSession(
            normalOpener.id,
            "https://normal-child.example/",
        )
        assertFalse(normalChild.tab.isPrivate)
        assertEquals(normalOpener.id, normalChild.tab.parentTabId)
        assertFalse(normalChild.session.isOpen)
        assertNull(normalChild.session.contextId)

        harness.manager.selectTab(privateChild.tab.id)
        val closedBatch = harness.manager.closeChildTabToParent()
        assertNotNull(closedBatch)
        assertEquals(privateOpener.id, harness.store.activeTabId())
        assertNull(harness.store.getTab(privateChild.tab.id))
    }

    @Test
    fun privateNotificationCountAndImmediateCloseIsolation() {
        val harness = createManagerHarness()
        harness.manager.createTab(url = "https://normal.example/", isPrivate = false, select = true)
        val p1 = harness.manager.createTab(url = "https://p1.example/", isPrivate = true, select = true)
        val p2 = harness.manager.openChildTabForNewSession(p1.id, "https://p2.example/").tab
        harness.manager.closeTab(p2.id)

        val closedCount = harness.manager.closePrivateTabsImmediately()
        assertEquals(1, closedCount)
        assertTrue(harness.store.privateTabs().isEmpty())
        assertEquals(1, harness.store.normalTabs().size)
        assertNull(harness.manager.pendingUndoBatch())
        assertEquals(0, harness.privateCounts.last())
        assertEquals(1, harness.clearPrivateCount)
    }

    private data class ManagerHarness(
        val store: TabStore,
        val pool: SessionPool,
        val sessionsDir: File,
        val manager: TabManager,
        val privateCounts: MutableList<Int>,
        var clearPrivateCount: Int,
        var pendingExpiry: (() -> Unit)?,
    )

    private fun createManagerHarness(): ManagerHarness {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder()
        val thumbsDir = tempFolder.newFolder()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab) },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )
        val privateCounts = mutableListOf<Int>()
        lateinit var harness: ManagerHarness
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(sessionsDir),
            thumbnailManager = TabThumbnailManager(thumbsDir),
            runtimeProvider = { error("GeckoRuntime should not be invoked in JVM unit test") },
            scheduleUndoExpiry = { _, onExpire ->
                harness.pendingExpiry = onExpire
                val cancel: () -> Unit = {
                    if (harness.pendingExpiry === onExpire) {
                        harness.pendingExpiry = null
                    }
                }
                cancel
            },
            runIo = { task -> task() },
            onPrivateTabCountChanged = { count -> privateCounts.add(count) },
            clearPrivateContext = { harness.clearPrivateCount++ },
        )
        harness = ManagerHarness(
            store = store,
            pool = pool,
            sessionsDir = sessionsDir,
            manager = manager,
            privateCounts = privateCounts,
            clearPrivateCount = 0,
            pendingExpiry = null,
        )
        return harness
    }

    @Test
    fun deactivateWarmSessionsSetsAllOpenWarmSessionsInactive() {
        val harness = createManagerHarness()
        val t1 = harness.store.add(TabModel(id = "t1", url = "https://one.example/"), select = false)
        val t2 = harness.store.add(TabModel(id = "t2", url = "https://two.example/"), select = true)
        val s1 = harness.pool.acquire(t1, runtime = null, activeTabId = t2.id) as FakeCorsacSession
        val s2 = harness.pool.acquire(t2, runtime = null, activeTabId = t2.id) as FakeCorsacSession
        s1.setActive(true)
        s2.setActive(true)

        harness.manager.deactivateWarmSessions()

        assertEquals(listOf(true, false), s1.activeChanges)
        assertEquals(listOf(true, false), s2.activeChanges)
    }

    @Test
    fun updateWithIdentityTransformSkipsListenerNotification() {
        val store = TabStore()
        store.add(TabModel(id = "t1", url = "https://one.example/", title = "One"), select = true)
        var notifications = 0
        store.addListener(TabStore.Listener { notifications++ })

        store.update("t1") { it }
        assertEquals(0, notifications)

        store.update("t1") { it.copy(title = "Updated") }
        assertEquals(1, notifications)
    }
}
