// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.perf

import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntime
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class NonBlockingStartupAndIoTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingExecutor : Executor {
        val tasks = mutableListOf<Runnable>()
        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun runAll() {
            val copy = tasks.toList()
            tasks.clear()
            copy.forEach { it.run() }
        }
    }

    private class TestWakeSession(
        tab: TabModel,
    ) : CorsacSession(
        tabId = tab.id,
        isPrivate = tab.isPrivate,
        contextId = null,
        desktopMode = tab.isDesktopMode,
    ) {
        var openFlag = false
        val restoredStates = mutableListOf<String>()
        val loadedUrls = mutableListOf<String>()

        override val isOpen: Boolean
            get() = openFlag

        override fun open(runtime: GeckoRuntime) {
            openFlag = true
        }

        override fun close() {
            openFlag = false
        }

        override fun restoreState(serializedState: String): Boolean {
            restoredStates.add(serializedState)
            return true
        }

        override fun loadUrl(url: String) {
            loadedUrls.add(url)
        }
    }

    @After
    fun tearDown() {
        CorsacPreferences.preloadExecutorForTesting = null
    }

    @Test
    fun persistRuntimeConfigPrefsReturnsImmediatelyAndWritesYamlAtomically() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = CorsacPreferences(app)
        val manager = GeckoRuntimeManager(app)
        val executor = RecordingExecutor()
        manager.configWriteExecutorForTesting = executor
        val configFile = File(app.filesDir, "corsac-geckoview-config.yaml")
        if (configFile.exists()) configFile.delete()

        manager.persistRuntimeConfigPrefs(prefs, sendDoNotTrack = true)

        assertEquals(1, executor.tasks.size)
        assertFalse(configFile.exists())

        executor.runAll()

        assertTrue(configFile.exists())
        assertTrue(configFile.readText(Charsets.UTF_8).contains("privacy.donottrackheader.enabled: true"))
        assertFalse(File(app.filesDir, "corsac-geckoview-config.yaml.tmp").exists())
        manager.configWriteExecutorForTesting = null
    }

    @Test
    fun preloadDefaultPrefsOnIoQueuesNonBlockingWithoutGet() {
        val app = RuntimeEnvironment.getApplication()
        val executor = RecordingExecutor()
        CorsacPreferences.preloadExecutorForTesting = executor

        CorsacPreferences.preloadDefaultPrefsOnIo(app)

        assertEquals(1, executor.tasks.size)
        executor.runAll()
        assertTrue(executor.tasks.isEmpty())
    }

    @Test
    fun loadTabStateAsyncDeliversUnloadedDiskStateOffThread() {
        val dir = tempFolder.newFolder("async_state")
        val serializer = SessionStateSerializer(dir)
        val tab1 = TabModel(
            id = "tab1",
            url = "https://example.com",
            title = "Example",
            serializedState = "{\"history\":[\"https://example.com\"]}",
        )
        val tab2 = TabModel(
            id = "tab2",
            url = "https://two.example",
            title = "Two",
            serializedState = "{\"history\":[\"https://two.example\"]}",
        )
        serializer.save(listOf(tab1, tab2), activeTabId = "tab1")
        val reloaded = serializer.load(eagerAllStates = false)
        assertTrue(reloaded.tabs.first { it.id == "tab2" }.serializedState.isNullOrEmpty())
        assertTrue(serializer.hasUnloadedTabState("tab2"))

        val delivered = AtomicReference<String?>(null)
        serializer.loadTabStateAsync("tab2", callbackOnMain = true) { state ->
            delivered.set(state)
        }
        TestStateResetRule.waitForMainLooperCondition(timeoutMs = 2_000L) {
            delivered.get() != null
        }
        assertEquals("{\"history\":[\"https://two.example\"]}", delivered.get())
        assertFalse(serializer.hasUnloadedTabState("tab2"))
    }

    @Test
    fun sessionPoolAcquireWakesAsynchronouslySkipsMissingStateAndIgnoresStaleCallbacks() {
        val store = TabStore()
        val tabWithState = TabModel(id = "t1", url = "https://a.example", isSuspended = true)
        val tabNoState = TabModel(id = "t2", url = "https://b.example", isSuspended = true)
        store.addAll(listOf(tabWithState, tabNoState), activeId = "t1")

        val created = mutableMapOf<String, TestWakeSession>()
        val pendingCallbacks = mutableMapOf<String, (String?) -> Unit>()
        var asyncCalls = 0

        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab ->
                TestWakeSession(tab).also { created[tab.id] = it }
            },
            sessionOpener = { session, _ ->
                (session as TestWakeSession).openFlag = true
            },
        ).apply {
            hasUnloadedStateCheck = { id -> id == "t1" }
            asyncStateLoader = { id, cb ->
                asyncCalls++
                pendingCallbacks[id] = cb
            }
        }

        // t1 wakes asynchronously without blocking acquire().
        val s1 = pool.acquire(tabWithState, activeTabId = "t1") as TestWakeSession
        assertTrue(s1.restoredStates.isEmpty())
        assertTrue(s1.loadedUrls.isEmpty())
        assertEquals(1, asyncCalls)

        // Callback restores state and caches it silently on TabStore.
        pendingCallbacks.remove("t1")!!.invoke("{\"k\":\"restored\"}")
        assertEquals(listOf("{\"k\":\"restored\"}"), s1.restoredStates)
        assertEquals("{\"k\":\"restored\"}", store.snapshot().tabs.first { it.id == "t1" }.serializedState)

        // t2 has no unloaded disk state -> loads URL immediately without calling asyncStateLoader.
        val s2 = pool.acquire(tabNoState, activeTabId = "t2") as TestWakeSession
        assertEquals(1, asyncCalls)
        assertEquals(listOf("https://b.example"), s2.loadedUrls)

        // Stale callback after release is ignored safely.
        val tabStale = TabModel(id = "t3", url = "https://c.example", isSuspended = true)
        store.add(tabStale, select = true)
        pool.hasUnloadedStateCheck = { true }
        val s3 = pool.acquire(tabStale, activeTabId = "t3") as TestWakeSession
        pool.release("t3", closeSession = true)
        pendingCallbacks.remove("t3")!!.invoke("{\"k\":\"stale\"}")
        assertTrue(s3.restoredStates.isEmpty())
        assertTrue(s3.loadedUrls.isEmpty())
    }
}
