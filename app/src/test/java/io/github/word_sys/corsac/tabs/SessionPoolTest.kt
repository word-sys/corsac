// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import android.content.ComponentCallbacks2
import io.github.word_sys.corsac.engine.CorsacSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntime
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal class FakeCorsacSession(
    tab: TabModel,
    private val restoreSucceeds: Boolean = true,
) : CorsacSession(
    tabId = tab.id,
    isPrivate = tab.isPrivate,
    contextId = if (tab.isPrivate) PRIVATE_CONTEXT_ID else null,
    desktopMode = tab.isDesktopMode,
) {
    var fakeOpen: Boolean = false
    var closedCount: Int = 0
    var detachedCount: Int = 0
    val activeChanges = mutableListOf<Boolean>()
    val loadedUrls = mutableListOf<String>()
    val restoredStates = mutableListOf<String>()

    override val isOpen: Boolean
        get() = fakeOpen

    fun simulateOpen() {
        fakeOpen = true
    }

    override fun open(runtime: GeckoRuntime) {
        fakeOpen = true
    }

    override fun close() {
        fakeOpen = false
        closedCount++
    }

    override fun setActive(active: Boolean) {
        activeChanges.add(active)
    }

    override fun detachActivityDelegates() {
        detachedCount++
        super.detachActivityDelegates()
    }

    override fun loadUrl(url: String) {
        loadedUrls.add(url)
    }

    override fun restoreState(serializedState: String): Boolean {
        restoredStates.add(serializedState)
        if (!restoreSucceeds) return false
        updateState { it.copy(lastSessionState = serializedState) }
        return true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SessionPoolTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun lruEvictionOrderingKeepsActiveTabAlive() {
        val store = TabStore()
        val created = mutableMapOf<String, FakeCorsacSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab).also { created[tab.id] = it } },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://1.example/"), select = true)
        val t2 = store.add(TabModel(id = "t2", url = "https://2.example/"), select = false)
        val t3 = store.add(TabModel(id = "t3", url = "https://3.example/"), select = false)
        val t4 = store.add(TabModel(id = "t4", url = "https://4.example/"), select = false)
        val t5 = store.add(TabModel(id = "t5", url = "https://5.example/"), select = false)

        pool.acquire(t1, runtime = null)
        pool.acquire(t2, runtime = null)
        pool.acquire(t3, runtime = null)
        // Re-access t1 so t2 becomes least-recently-used.
        pool.acquire(t1, runtime = null)
        store.selectTab("t1")

        pool.acquire(t4, runtime = null)
        assertEquals(listOf("t3", "t1", "t4"), pool.warmTabIds())
        assertTrue(store.getTab("t2")!!.isSuspended)
        assertEquals(1, created["t2"]!!.closedCount)
        assertEquals(1, created["t2"]!!.detachedCount)
        assertEquals(false, created["t2"]!!.activeChanges.last())

        // Re-access t4 while t1 remains active; order is [t3, t1, t4].
        pool.acquire(t4, runtime = null)
        store.selectTab("t1")
        // Acquiring t5 evicts t3 (LRU) while keeping active t1 alive.
        pool.acquire(t5, runtime = null)
        assertTrue(pool.contains("t1"))
        assertFalse(pool.contains("t3"))
        assertTrue(store.getTab("t3")!!.isSuspended)
        assertEquals(3, pool.size())
    }

    @Test
    fun suspendedTabStateRestoresCleanlyOnReacquisition() {
        val store = TabStore()
        val created = mutableListOf<FakeCorsacSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 2,
            sessionFactory = { tab -> FakeCorsacSession(tab).also { created.add(it) } },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://article.example/"), select = true)
        val firstSession = pool.acquire(t1, runtime = null) as FakeCorsacSession
        firstSession.updateState { it.copy(lastSessionState = "{\"scrollY\":420}") }

        pool.evictAllExcept(protectedTabId = "t2")
        val suspended = store.getTab("t1")!!
        assertTrue(suspended.isSuspended)
        assertEquals("{\"scrollY\":420}", suspended.serializedState)
        assertEquals(1, firstSession.closedCount)

        val restoredSession = pool.acquire(suspended, runtime = null) as FakeCorsacSession
        assertEquals(listOf("{\"scrollY\":420}"), restoredSession.restoredStates)
        assertTrue(restoredSession.loadedUrls.isEmpty())
        assertFalse(store.getTab("t1")!!.isSuspended)
    }

    @Test
    fun suspendedTabWithoutRestorableStateFallsBackToLoadUrl() {
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 2,
            sessionFactory = { tab -> FakeCorsacSession(tab, restoreSucceeds = false) },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val tab = store.add(
            TabModel(
                id = "t1",
                url = "https://fallback.example/",
                isSuspended = true,
                serializedState = null,
            ),
            select = true,
        )
        val session = pool.acquire(tab, runtime = null) as FakeCorsacSession
        assertEquals(listOf("https://fallback.example/"), session.loadedUrls)
        assertFalse(store.getTab("t1")!!.isSuspended)
    }

    @Test
    fun reacquiringWarmOpenSessionReusesInstanceWithoutDuplicate() {
        val store = TabStore()
        var createdCount = 0
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 2,
            sessionFactory = { tab ->
                createdCount++
                FakeCorsacSession(tab)
            },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://reuse.example/"), select = true)
        val s1 = pool.acquire(t1, runtime = null)
        val s2 = pool.acquire(t1, runtime = null)

        assertEquals(1, createdCount)
        assertSame(s1, s2)
    }

    @Test
    fun evictToCapacityAndEvictAllExceptProtectActiveTab() {
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 4,
            sessionFactory = { tab -> FakeCorsacSession(tab) },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1"), select = true)
        val t2 = store.add(TabModel(id = "t2"), select = false)
        val t3 = store.add(TabModel(id = "t3"), select = false)
        pool.acquire(t1, runtime = null)
        pool.acquire(t2, runtime = null)
        pool.acquire(t3, runtime = null)

        val evictedToOne = pool.evictToCapacity(1, protectedTabId = "t1")
        assertEquals(listOf("t2", "t3"), evictedToOne)
        assertEquals(listOf("t1"), pool.warmTabIds())

        pool.acquire(t2, runtime = null, activeTabId = "t1")
        val evictedAll = pool.evictAllExcept(protectedTabId = "t1")
        assertEquals(listOf("t2"), evictedAll)
        assertEquals(listOf("t1"), pool.warmTabIds())
    }

    @Test
    @Suppress("DEPRECATION")
    fun memoryPressureManagerEvictsSessionsAndTrimsThumbnails() {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder("pressure-sessions")
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab) },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )
        var halvedCount = 0
        var clearedCount = 0

        val manager = MemoryPressureManager().apply {
            tabStoreProvider = { store }
            sessionPoolProvider = { pool }
            serializerProvider = { SessionStateSerializer(sessionsDir) }
            onTrimThumbnailsToHalf = { halvedCount++ }
            onClearThumbnails = { clearedCount++ }
        }

        val t1 = store.add(TabModel(id = "t1", url = "https://1.example/"), select = true)
        val t2 = store.add(TabModel(id = "t2", url = "https://2.example/"), select = false)
        val t3 = store.add(TabModel(id = "t3", url = "https://3.example/"), select = false)
        pool.acquire(t1, runtime = null)
        pool.acquire(t2, runtime = null)
        pool.acquire(t3, runtime = null)

        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(listOf("t1"), pool.warmTabIds())
        assertEquals(1, halvedCount)

        pool.acquire(t2, runtime = null, activeTabId = "t1")
        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(listOf("t1"), pool.warmTabIds())
        assertEquals(1, clearedCount)
    }

    @Test
    fun pendingUnopenedSessionIsPreservedAcrossAcquireUntilOpenedAndClosed() {
        val store = TabStore()
        var openerCalls = 0
        val created = mutableListOf<FakeCorsacSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab).also { created.add(it) } },
            sessionOpener = { session, _ ->
                openerCalls++
                (session as FakeCorsacSession).simulateOpen()
            },
        )

        val tab = store.add(TabModel(id = "ext-tab", url = "about:blank"), select = false)
        val pending = pool.registerUnopened(tab) as FakeCorsacSession
        assertFalse(pending.isOpen)

        val acquiredWhilePending = pool.acquire(tab, runtime = null)
        assertSame(pending, acquiredWhilePending)
        assertEquals(0, openerCalls)
        assertEquals(0, pending.closedCount)

        // Once Gecko opens the session and it later closes, acquire replaces it cleanly.
        pending.simulateOpen()
        val acquiredWhileOpen = pool.acquire(tab, runtime = null)
        assertSame(pending, acquiredWhileOpen)
        assertEquals(0, openerCalls)

        pending.close()
        val replaced = pool.acquire(tab, runtime = null) as FakeCorsacSession
        assertEquals(2, created.size)
        assertEquals(1, openerCalls)
        assertTrue(replaced.isOpen)
    }

    @Test
    fun computeMaxWarmSessionsScalesByMemoryAndExtensionCount() {
        val smP550Bytes = 1_982_521_344L
        assertEquals(2, SessionPool.computeMaxWarmSessions(smP550Bytes, isLowRamDevice = false, activeExtensionCount = 0))
        assertEquals(1, SessionPool.computeMaxWarmSessions(smP550Bytes, isLowRamDevice = false, activeExtensionCount = 1))
        assertEquals(1, SessionPool.computeMaxWarmSessions(smP550Bytes, isLowRamDevice = false, activeExtensionCount = 3))
        assertEquals(2, SessionPool.computeMaxWarmSessions(smP550Bytes, isLowRamDevice = false, activeExtensionCount = -1))

        val ultraBoundary = SessionPool.ULTRA_LOW_RAM_THRESHOLD_BYTES
        assertEquals(2, SessionPool.computeMaxWarmSessions(ultraBoundary, isLowRamDevice = false, activeExtensionCount = 0))
        assertEquals(1, SessionPool.computeMaxWarmSessions(ultraBoundary, isLowRamDevice = false, activeExtensionCount = 1))
        assertEquals(3, SessionPool.computeMaxWarmSessions(ultraBoundary + 1L, isLowRamDevice = false, activeExtensionCount = 0))
        assertEquals(2, SessionPool.computeMaxWarmSessions(ultraBoundary + 1L, isLowRamDevice = false, activeExtensionCount = 1))

        val note4Bytes = 2_965_512_192L
        assertEquals(3, SessionPool.computeMaxWarmSessions(note4Bytes, isLowRamDevice = false, activeExtensionCount = 0))
        assertEquals(2, SessionPool.computeMaxWarmSessions(note4Bytes, isLowRamDevice = false, activeExtensionCount = 1))
        assertEquals(2, SessionPool.computeMaxWarmSessions(note4Bytes, isLowRamDevice = false, activeExtensionCount = 2))
        assertEquals(2, SessionPool.computeMaxWarmSessions(note4Bytes, isLowRamDevice = false, activeExtensionCount = 5))
        assertEquals(3, SessionPool.computeMaxWarmSessions(note4Bytes, isLowRamDevice = false, activeExtensionCount = -2))

        val sixGib = 6L * 1024L * 1024L * 1024L
        assertEquals(3, SessionPool.computeMaxWarmSessions(sixGib, isLowRamDevice = true, activeExtensionCount = 0))
        assertEquals(2, SessionPool.computeMaxWarmSessions(sixGib, isLowRamDevice = true, activeExtensionCount = 1))

        val eightGib = 8L * 1024L * 1024L * 1024L
        assertEquals(5, SessionPool.computeMaxWarmSessions(eightGib, isLowRamDevice = false, activeExtensionCount = 0))
        assertEquals(5, SessionPool.computeMaxWarmSessions(eightGib, isLowRamDevice = false, activeExtensionCount = 1))
        assertEquals(4, SessionPool.computeMaxWarmSessions(eightGib, isLowRamDevice = false, activeExtensionCount = 2))
        assertEquals(3, SessionPool.computeMaxWarmSessions(eightGib, isLowRamDevice = false, activeExtensionCount = 4))
    }

    @Test
    fun updateMaxWarmSessionsEvictsLruWhileProtectingActiveTab() {
        val store = TabStore()
        val created = mutableMapOf<String, FakeCorsacSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab).also { created[tab.id] = it } },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://a.example"), select = false)
        val t2 = store.add(TabModel(id = "t2", url = "https://b.example"), select = false)
        val t3 = store.add(TabModel(id = "t3", url = "https://c.example"), select = true)
        pool.acquire(t1, runtime = null, activeTabId = "t3")
        pool.acquire(t2, runtime = null, activeTabId = "t3")
        pool.acquire(t3, runtime = null, activeTabId = "t3")

        val evicted = pool.updateMaxWarmSessions(2, protectedTabId = "t3")
        assertEquals(listOf("t1"), evicted)
        assertEquals(2, pool.maxWarmSessions)
        assertEquals(listOf("t2", "t3"), pool.warmTabIds())
        assertTrue(store.getTab("t1")!!.isSuspended)
        assertEquals(1, created["t1"]!!.closedCount)
        assertEquals(0, created["t3"]!!.closedCount)
    }

    @Test
    fun updateMaxWarmSessionsIsNoOpWhenAlreadyWithinCapacity() {
        val store = TabStore()
        val created = mutableMapOf<String, FakeCorsacSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab).also { created[tab.id] = it } },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://a.example"), select = true)
        val t2 = store.add(TabModel(id = "t2", url = "https://b.example"), select = false)
        pool.acquire(t1, runtime = null, activeTabId = "t1")
        pool.acquire(t2, runtime = null, activeTabId = "t1")

        assertEquals(emptyList<String>(), pool.updateMaxWarmSessions(3, protectedTabId = "t1"))
        assertEquals(3, pool.maxWarmSessions)
        assertEquals(emptyList<String>(), pool.updateMaxWarmSessions(5, protectedTabId = "t1"))
        assertEquals(5, pool.maxWarmSessions)
        assertEquals(2, pool.size())
        assertEquals(0, created["t1"]!!.closedCount)
        assertEquals(0, created["t2"]!!.closedCount)
    }

    @Test
    fun evictIdleSessionsReturnsEmptyWhenPoolEmptyOrNotStale() {
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> FakeCorsacSession(tab) },
            sessionOpener = { session, _ -> (session as FakeCorsacSession).simulateOpen() },
        )

        assertEquals(emptyList<String>(), pool.evictIdleSessions(maxIdleMs = 1_000L, nowMs = 10_000L))

        val fresh = store.add(
            TabModel(id = "t1", url = "https://fresh.example", lastAccessedAt = 9_500L),
            select = false,
        )
        pool.acquire(fresh, runtime = null, activeTabId = "other")
        assertEquals(emptyList<String>(), pool.evictIdleSessions(maxIdleMs = 1_000L, nowMs = 10_000L))
        assertEquals(1, pool.size())
    }

    @Test
    @Suppress("DEPRECATION")
    fun memoryPressureManagerTrimsExtensionIconsOnLowAndCriticalMemory() {
        var trimmedCount = 0
        val manager = MemoryPressureManager().apply {
            onTrimExtensionIcons = { trimmedCount++ }
        }

        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(0, trimmedCount)

        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(1, trimmedCount)

        manager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertEquals(2, trimmedCount)

        manager.onLowMemory()
        assertEquals(3, trimmedCount)
    }
}
