// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.SiteJavaScriptStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePreferencesStore
import io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentPreset
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import java.io.File
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class PreReleaseHardeningTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun sessionStateSerializerSkipsUnchangedStateWritesAndRewritesOnChange() {
        val dir = tempFolder.newFolder("sessions")
        val serializer = SessionStateSerializer(dir)
        val t1 = TabModel(id = "t1", url = "https://one.example/", serializedState = "{\"v\":1}")
        val t2 = TabModel(id = "t2", url = "https://two.example/", serializedState = "{\"v\":2}")
        val t3 = TabModel(id = "t3", url = "https://three.example/", serializedState = "{\"v\":3}")

        serializer.save(listOf(t1, t2, t3), activeTabId = "t1")
        assertEquals(3, serializer.stateFileWriteCount)
        assertEquals(1, serializer.tabsFileWriteCount)

        // Identical save performs zero disk writes.
        serializer.save(listOf(t1, t2, t3), activeTabId = "t1")
        assertEquals(3, serializer.stateFileWriteCount)
        assertEquals(1, serializer.tabsFileWriteCount)

        // Changing a single tab rewrites only that tab's state file plus tabs.json.
        val t2Updated = t2.copy(serializedState = "{\"v\":20}", title = "Two Updated")
        serializer.save(listOf(t1, t2Updated, t3), activeTabId = "t1")
        assertEquals(4, serializer.stateFileWriteCount)
        assertEquals(2, serializer.tabsFileWriteCount)

        // A freshly constructed serializer that loads from disk seeds the cache.
        val reloaded = SessionStateSerializer(dir)
        val restored = reloaded.load()
        assertEquals(3, restored.tabs.size)
        assertEquals(0, reloaded.stateFileWriteCount)
        reloaded.save(restored.tabs, restored.activeTabId)
        assertEquals(0, reloaded.stateFileWriteCount)
    }

    @Test
    fun tabManagerCoalescesRapidPersistAsyncCallsAndFlushesImmediately() {
        val dir = tempFolder.newFolder("coalesce")
        val thumbsDir = tempFolder.newFolder("thumbs")
        val store = TabStore()
        val serializer = SessionStateSerializer(dir)
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate) },
            sessionOpener = { _, _ -> },
        )
        var scheduledCount = 0
        var canceledCount = 0
        var pendingTask: (() -> Unit)? = null

        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = serializer,
            thumbnailManager = TabThumbnailManager(thumbsDir),
            runtimeProvider = { error("GeckoRuntime not needed") },
            persistDebounceMs = TabManager.DEFAULT_PERSIST_DEBOUNCE_MS,
            schedulePersist = { _, task ->
                scheduledCount++
                pendingTask = task
                val cancel: () -> Unit = {
                    canceledCount++
                    if (pendingTask === task) {
                        pendingTask = null
                    }
                }
                cancel
            },
            runIo = { it() },
        )

        store.add(TabModel(id = "a", url = "https://a.example/"), select = true)
        manager.persistAsync()
        manager.persistAsync()
        manager.persistAsync()
        manager.persistAsync()

        assertEquals(4, scheduledCount)
        assertEquals(3, canceledCount)
        assertEquals(0, serializer.tabsFileWriteCount)

        pendingTask?.invoke()
        assertEquals(1, serializer.tabsFileWriteCount)

        // flushPersistAsync cancels any pending debounced write and persists right away.
        store.add(TabModel(id = "b", url = "https://b.example/"), select = true)
        manager.persistAsync()
        assertEquals(1, serializer.tabsFileWriteCount)
        manager.flushPersistAsync()
        assertNull(pendingTask)
        assertEquals(2, serializer.tabsFileWriteCount)
    }

    @Test
    fun thumbnailManagerThrottlesDuplicateCapturesWithinWindow() {
        var nowMs = 10_000L
        val manager = TabThumbnailManager(tempFolder.newFolder("thumb-throttle")) { nowMs }
        val sample = Bitmap.createBitmap(16, 16, Bitmap.Config.RGB_565)
        try {
            manager.recordCaptureForTesting("tab1", "https://example.com/", sample)
            assertTrue(manager.shouldSkipDuplicateCapture("tab1", "https://example.com/", nowMs + 1_000L))
            assertFalse(manager.shouldSkipDuplicateCapture("tab1", "https://other.example/", nowMs + 1_000L))
            assertFalse(
                manager.shouldSkipDuplicateCapture(
                    "tab1",
                    "https://example.com/",
                    nowMs + TabThumbnailManager.CAPTURE_MIN_INTERVAL_MS,
                ),
            )
            manager.clearMemoryCache()
            assertFalse(manager.shouldSkipDuplicateCapture("tab1", "https://example.com/", nowMs + 500L))
        } finally {
            sample.recycle()
            manager.shutdown()
        }
    }

    @Test
    fun siteZoomCacheSkipsRedundant100PercentAppliesAndResetsOnOverride() {
        val manager = GeckoRuntimeManager(context)
        assertTrue(manager.shouldSkipSiteZoomApply(100, prefsAutoFont = true, prefsBaseFactor = 1.0f))
        assertFalse(manager.shouldSkipSiteZoomApply(130, prefsAutoFont = true, prefsBaseFactor = 1.0f))

        manager.recordAppliedSiteZoomForTesting(130, prefsAutoFont = true, prefsBaseFactor = 1.0f)
        assertTrue(manager.shouldSkipSiteZoomApply(130, prefsAutoFont = true, prefsBaseFactor = 1.0f))
        assertFalse(manager.shouldSkipSiteZoomApply(100, prefsAutoFont = true, prefsBaseFactor = 1.0f))

        manager.recordAppliedSiteZoomForTesting(100, prefsAutoFont = true, prefsBaseFactor = 1.0f)
        assertTrue(manager.shouldSkipSiteZoomApply(100, prefsAutoFont = true, prefsBaseFactor = 1.0f))

        manager.resetSiteZoomCache()
        assertTrue(manager.shouldSkipSiteZoomApply(100, prefsAutoFont = false, prefsBaseFactor = 1.2f))
    }

    @Test
    @Suppress("DEPRECATION")
    fun memoryPressureManagerExcludesDisposableContainersAndProtectsMediaTab() {
        val dir = tempFolder.newFolder("mem-sessions")
        val serializer = SessionStateSerializer(dir)
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 5,
            sessionFactory = { tab -> CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate) },
            sessionOpener = { _, _ -> },
        )
        val activeTab = store.add(TabModel(id = "active", url = "https://active.example/"), select = true)
        val mediaTab = store.add(TabModel(id = "media", url = "https://audio.example/"), select = false)
        val disposableTab = store.add(
            TabModel(id = "disp", url = "https://temp.example/", containerId = "custom-disp"),
            select = false,
        )
        val idleTab = store.add(TabModel(id = "idle", url = "https://idle.example/"), select = false)

        pool.acquire(activeTab)
        pool.acquire(mediaTab)
        pool.acquire(disposableTab)
        pool.acquire(idleTab)

        val memManager = MemoryPressureManager().apply {
            tabStoreProvider = { store }
            sessionPoolProvider = { pool }
            serializerProvider = { serializer }
            isDisposableContainer = { it == "custom-disp" }
            protectedTabIdsProvider = { setOf("media") }
        }

        memManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertTrue(pool.contains("active"))
        assertTrue(pool.contains("media"))
        assertFalse(pool.contains("disp"))
        assertFalse(pool.contains("idle"))

        memManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertTrue(pool.contains("active"))
        assertTrue(pool.contains("media"))

        // Verify disposable container tab was never written to tabs.json.
        val tabsFile = File(dir, SessionStateSerializer.TABS_FILE_NAME)
        val deadline = System.currentTimeMillis() + 2_000L
        while (!tabsFile.exists() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10L)
        }
        assertTrue(tabsFile.exists())
        val content = tabsFile.readText(Charsets.UTF_8)
        assertTrue(content.contains("active"))
        assertTrue(content.contains("media"))
        assertFalse(content.contains("custom-disp"))
        assertFalse(content.contains("temp.example"))
    }

    @Test
    fun sharedPreloadPopulatesBothJavascriptAndPreferencesStoresFromSingleScan() {
        val directExecutor = Executor { it.run() }
        val db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        try {
            val repo = SitePermissionRepository(db.sitePermissionDao(), ioDispatcher = Dispatchers.Unconfined)
            val jsStore = SiteJavaScriptStore(repo)
            val prefsStore = SitePreferencesStore(repo)
            val now = System.currentTimeMillis()
            val sharedRows = listOf(
                SitePermissionEntity("https://nojs.example", SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT, false, now),
                SitePermissionEntity("https://zoom.example", "zoom:120", true, now),
                SitePermissionEntity("https://ua.example", "ua:preset:chrome_android", true, now),
            )
            jsStore.preloadFrom(sharedRows)
            prefsStore.preloadFrom(sharedRows)

            assertFalse(jsStore.isJavascriptAllowed("https://nojs.example", isPrivate = false))
            assertEquals(120, prefsStore.getZoomPercent("https://zoom.example", isPrivate = false))
            assertEquals(
                UserAgentPreset.CHROME_ANDROID.userAgent,
                prefsStore.getEffectiveUserAgent("https://ua.example", isPrivate = false),
            )
        } finally {
            db.close()
        }
    }
}
