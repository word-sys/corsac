// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.perf

import android.content.Context
import android.graphics.Bitmap
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.FaviconCache
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.util.CorsacExecutors
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PreReleaseEfficiencyTest {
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
    fun runtimeConfigYamlEmitsTieredRamBatteryAndCachePrefs() {
        val ultraYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
        )
        assertTrue(ultraYaml.contains("browser.cache.disk.max_chunks_memory_usage: 4096"))
        assertTrue(ultraYaml.contains("browser.cache.disk.max_priority_chunks_memory_usage: 4096"))
        assertTrue(ultraYaml.contains("browser.cache.disk.metadata_memory_limit: 512"))
        assertTrue(ultraYaml.contains("dom.ipc.keepProcessesAlive.web: 0"))
        assertTrue(ultraYaml.contains("image.mem.surfacecache.min_expiration_ms: 15000"))
        assertTrue(ultraYaml.contains("image.mem.surfacecache.discard_factor: 2"))
        assertTrue(ultraYaml.contains("dom.timeout.throttling_delay: 5000"))
        assertTrue(ultraYaml.contains("media.suspend-bkgnd-video.enabled: true"))
        assertTrue(ultraYaml.contains("media.suspend-bkgnd-video.delay-ms: 5000"))
        assertTrue(ultraYaml.contains("javascript.options.mem.gc_allocation_threshold_mb: 12"))
        assertTrue(ultraYaml.contains("dom.script_loader.delazification.strategy: 0"))
        assertTrue(ultraYaml.contains("network.http.max-connections: 64"))

        val legacyYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
        )
        assertTrue(legacyYaml.contains("browser.cache.disk.max_chunks_memory_usage: 8192"))
        assertTrue(legacyYaml.contains("browser.cache.disk.metadata_memory_limit: 512"))
        assertTrue(legacyYaml.contains("dom.ipc.keepProcessesAlive.web: 0"))
        assertTrue(legacyYaml.contains("image.mem.surfacecache.min_expiration_ms: 20000"))
        assertTrue(legacyYaml.contains("javascript.options.mem.gc_allocation_threshold_mb: 16"))
        assertTrue(legacyYaml.contains("dom.script_loader.delazification.strategy: 0"))
        assertTrue(legacyYaml.contains("network.http.max-connections: 96"))

        val balancedYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
        )
        assertTrue(balancedYaml.contains("browser.cache.disk.max_chunks_memory_usage: 16384"))
        assertTrue(balancedYaml.contains("browser.cache.disk.metadata_memory_limit: 1024"))
        assertTrue(balancedYaml.contains("dom.ipc.keepProcessesAlive.web: 1"))
        assertTrue(balancedYaml.contains("image.mem.surfacecache.min_expiration_ms: 30000"))
        assertTrue(balancedYaml.contains("dom.timeout.throttling_delay: 10000"))
        assertTrue(balancedYaml.contains("javascript.options.mem.gc_allocation_threshold_mb: 24"))
        assertTrue(balancedYaml.contains("dom.script_loader.delazification.strategy: 255"))
        assertTrue(balancedYaml.contains("network.http.max-connections: 128"))

        val modernYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        assertTrue(modernYaml.contains("browser.cache.disk.max_chunks_memory_usage: 32768"))
        assertTrue(modernYaml.contains("browser.cache.disk.max_priority_chunks_memory_usage: 32768"))
        assertTrue(modernYaml.contains("dom.ipc.keepProcessesAlive.web: 1"))
        assertTrue(modernYaml.contains("image.mem.surfacecache.min_expiration_ms: 60000"))
        assertTrue(modernYaml.contains("javascript.options.mem.gc_allocation_threshold_mb: 27"))
        assertTrue(modernYaml.contains("dom.script_loader.delazification.strategy: 255"))
        assertTrue(modernYaml.contains("network.http.max-connections: 128"))
    }

    @Test
    fun corsacExecutorsExpireIdleCoreThreadsAndPreserveSerialOrder() {
        assertTrue(CorsacExecutors.io.allowsCoreThreadTimeOut())
        assertTrue(CorsacExecutors.io.getKeepAliveTime(TimeUnit.SECONDS) >= 1L)
        assertTrue(CorsacExecutors.serialIo.allowsCoreThreadTimeOut())
        assertTrue(CorsacExecutors.serialIo.getKeepAliveTime(TimeUnit.SECONDS) >= 1L)

        val order = Collections.synchronizedList(mutableListOf<Int>())
        val latch = CountDownLatch(4)
        for (i in 1..4) {
            CorsacExecutors.serialIo.execute {
                order.add(i)
                latch.countDown()
            }
        }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        assertEquals(listOf(1, 2, 3, 4), order)

        val custom = CorsacExecutors.createTimeoutSingleThreadExecutor("corsac-test-idle", 5L)
        try {
            assertTrue(custom.allowsCoreThreadTimeOut())
            assertEquals(5L, custom.getKeepAliveTime(TimeUnit.SECONDS))
        } finally {
            custom.shutdownNow()
        }
    }

    @Test
    fun tabStoreSilentSerializedStateUpdateAndSyncAvoidListenerChurn() {
        val store = TabStore()
        var notifications = 0
        store.addListener(TabStore.Listener { notifications++ })

        val tab = TabModel(id = "t1", url = "https://example.com", title = "Example")
        store.add(tab, select = true)
        assertEquals(1, notifications)

        assertTrue(store.updateSerializedStateSilently("t1", "{\"h\":1}"))
        assertEquals("{\"h\":1}", store.getTab("t1")?.serializedState)
        assertEquals(1, notifications)
        assertFalse(store.updateSerializedStateSilently("t1", "{\"h\":1}"))
        assertEquals(1, notifications)

        val manager = TabManager(
            tabStore = store,
            sessionPool = SessionPool(context, store),
            serializer = SessionStateSerializer(tempFolder.newFolder("sess-silent")),
            thumbnailManager = TabThumbnailManager(tempFolder.newFolder("thumb-silent")),
            runtimeProvider = { error("No runtime needed") },
            runIo = { it() },
        )

        // Serialized-state-only change must NOT emit TabStore listener notification.
        manager.syncSessionState(
            "t1",
            TabState(
                tabId = "t1",
                url = "https://example.com",
                title = "Example",
                lastSessionState = "{\"h\":2}",
            ),
        )
        assertEquals("{\"h\":2}", store.getTab("t1")?.serializedState)
        assertEquals(1, notifications)

        // UI-visible change MUST still notify TabStore listeners.
        manager.syncSessionState(
            "t1",
            TabState(
                tabId = "t1",
                url = "https://example.com",
                title = "Updated Title",
                lastSessionState = "{\"h\":3}",
            ),
        )
        assertEquals("Updated Title", store.getTab("t1")?.title)
        assertEquals("{\"h\":3}", store.getTab("t1")?.serializedState)
        assertEquals(2, notifications)
    }

    @Test
    fun sessionStateSerializerHashDedupeDetectsSameLengthEditsAndSkipsUnchanged() {
        val dir = tempFolder.newFolder("hash-dedupe")
        val serializer = SessionStateSerializer(dir)
        val t1 = TabModel(id = "t1", url = "https://one.example", serializedState = "{\"k\":\"aaaa\"}")

        serializer.save(listOf(t1), activeTabId = "t1")
        assertEquals(1, serializer.stateFileWriteCount)
        assertEquals(1, serializer.tabsFileWriteCount)

        // Identical save skips both state and tabs writes.
        serializer.save(listOf(t1), activeTabId = "t1")
        assertEquals(1, serializer.stateFileWriteCount)
        assertEquals(1, serializer.tabsFileWriteCount)

        // Same-length change MUST trigger a rewrite (collision-safe SHA-256 signature).
        val t1Changed = t1.copy(serializedState = "{\"k\":\"bbbb\"}")
        serializer.save(listOf(t1Changed), activeTabId = "t1")
        assertEquals(2, serializer.stateFileWriteCount)
        assertEquals(1, serializer.tabsFileWriteCount)
        assertEquals("{\"k\":\"bbbb\"}", serializer.loadTabState("t1"))
    }

    @Test
    fun bitmapCachesScaleByRamTierAndMonogramsUseRgb565() {
        assertEquals(
            TabThumbnailManager.LOW_RAM_MAX_CACHE_BYTES,
            TabThumbnailManager.computeMemoryCacheBytes(
                totalMemBytes = 2L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
            ),
        )
        assertEquals(
            TabThumbnailManager.LOW_RAM_MAX_CACHE_BYTES,
            TabThumbnailManager.computeMemoryCacheBytes(
                totalMemBytes = 8L * 1024L * 1024L * 1024L,
                isLowRamDevice = true,
            ),
        )
        assertEquals(
            TabThumbnailManager.MAX_CACHE_BYTES,
            TabThumbnailManager.computeMemoryCacheBytes(
                totalMemBytes = 8L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
            ),
        )

        assertEquals(
            FaviconCache.LOW_RAM_MAX_MEMORY_BYTES,
            FaviconCache.computeMemoryCacheBytes(
                totalMemBytes = 3L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
            ),
        )
        assertEquals(
            FaviconCache.MAX_MEMORY_BYTES,
            FaviconCache.computeMemoryCacheBytes(
                totalMemBytes = 8L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
            ),
        )

        val cache = FaviconCache(context, diskDir = tempFolder.newFolder("favicons-565"))
        val monogram = cache.createMonogram("https://example.org")
        assertEquals(Bitmap.Config.RGB_565, monogram.config)
        assertEquals(monogram, cache.createMonogram("https://example.org"))
    }
}
