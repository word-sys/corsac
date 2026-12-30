// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import io.github.word_sys.corsac.TestStateResetRule
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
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
class FaviconCacheTest {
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
    fun runtimeScopedCacheReusesByIdentityAndClears() {
        data class FakeKey(val id: String)
        class FakeValue(val key: FakeKey)

        var factoryCalls = 0
        val cache = RuntimeScopedCache<FakeKey, FakeValue> { key ->
            factoryCalls++
            FakeValue(key)
        }

        val key1 = FakeKey("same")
        val key2 = FakeKey("same") // Equal via ==, different object identity.

        val v1a = cache.get(key1)
        val v1b = cache.get(key1)
        assertSame(v1a, v1b)
        assertEquals(1, factoryCalls)

        val v2 = cache.get(key2)
        assertNotSame(v1a, v2)
        assertEquals(2, factoryCalls)

        cache.clear()
        val v2AfterClear = cache.get(key2)
        assertNotSame(v2, v2AfterClear)
        assertEquals(3, factoryCalls)
    }

    @Test
    fun diskCacheHitSkipsMtimeTouchUntilStaleBeyond24Hours() = runBlocking {
        val dir = tempFolder.newFolder("favicons-mtime")
        val startMs = 1_700_000_000_000L
        var nowMs = startMs
        val url = "https://example.org/page"
        val key = FaviconCache.sha256Hex(FaviconCache.originForUrl(url)!!)
        val diskFile = File(dir, "$key.png")

        val writer = FaviconCache(
            context = context,
            diskDir = dir,
            ioDispatcher = Dispatchers.Unconfined,
            nowMs = { nowMs },
        )
        val sample = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        try {
            writer.put(url, sample)
            assertTrue(diskFile.exists())
            diskFile.setLastModified(startMs)
            val initialMod = diskFile.lastModified()

            // Fresh reader misses memory cache and hits disk within 24h -> must NOT touch mtime.
            nowMs = startMs + 60L * 60L * 1000L // +1h
            val readerFresh = FaviconCache(
                context = context,
                diskDir = dir,
                ioDispatcher = Dispatchers.Unconfined,
                nowMs = { nowMs },
            )
            readerFresh.getFavicon(url)
            assertEquals(initialMod, diskFile.lastModified())

            // Advancing past 24h causes next disk hit to refresh lastModified.
            nowMs = startMs + FaviconCache.MTIME_TOUCH_INTERVAL_MS + 1_000L
            val readerStale = FaviconCache(
                context = context,
                diskDir = dir,
                ioDispatcher = Dispatchers.Unconfined,
                nowMs = { nowMs },
            )
            readerStale.getFavicon(url)
            assertEquals(nowMs, diskFile.lastModified())
        } finally {
            sample.recycle()
        }
    }

    @Test
    fun writeSweepIsThrottledAndExplicitSweepEvictsOldestOverBudget() = runBlocking {
        val dir = tempFolder.newFolder("favicons-sweep")
        val cache = FaviconCache(
            context = context,
            diskDir = dir,
            ioDispatcher = Dispatchers.Unconfined,
            maxDiskBytes = 10_000_000L,
            diskSweepIntervalWrites = FaviconCache.DEFAULT_DISK_SWEEP_INTERVAL_WRITES,
        )
        val sample = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        try {
            for (i in 1 until FaviconCache.DEFAULT_DISK_SWEEP_INTERVAL_WRITES) {
                cache.put("https://site$i.example/", sample)
            }
            assertEquals(0, cache.diskSweepCount)

            cache.put("https://site16.example/", sample)
            assertEquals(1, cache.diskSweepCount)

            // A few more writes stay below the next threshold until explicit sweepDiskCache().
            cache.put("https://site17.example/", sample)
            cache.put("https://site18.example/", sample)
            assertEquals(1, cache.diskSweepCount)

            cache.sweepDiskCache()
            assertEquals(2, cache.diskSweepCount)

            // Explicit sweep resets counter: next 15 puts must not trigger another sweep.
            for (i in 1 until FaviconCache.DEFAULT_DISK_SWEEP_INTERVAL_WRITES) {
                cache.put("https://after$i.example/", sample)
            }
            assertEquals(2, cache.diskSweepCount)

            // Budget eviction test using a separate tight-budget cache instance.
            val tightDir = tempFolder.newFolder("favicons-tight")
            val olderUrl = "https://older.example/"
            val newerUrl = "https://newer.example/"
            val olderFile = File(tightDir, "${FaviconCache.sha256Hex(FaviconCache.originForUrl(olderUrl)!!)}.png")
            val newerFile = File(tightDir, "${FaviconCache.sha256Hex(FaviconCache.originForUrl(newerUrl)!!)}.png")
            val seedCache = FaviconCache(
                context = context,
                diskDir = tightDir,
                ioDispatcher = Dispatchers.Unconfined,
                maxDiskBytes = 10_000_000L,
                diskSweepIntervalWrites = 100,
            )
            seedCache.put(olderUrl, sample)
            seedCache.put(newerUrl, sample)
            val singleFileSize = newerFile.length()
            assertTrue(singleFileSize > 0L)
            olderFile.setLastModified(1_000_000L)
            newerFile.setLastModified(2_000_000L)

            val tightCache = FaviconCache(
                context = context,
                diskDir = tightDir,
                ioDispatcher = Dispatchers.Unconfined,
                maxDiskBytes = singleFileSize,
                diskSweepIntervalWrites = 100,
            )
            assertEquals(0, tightCache.diskSweepCount)

            tightCache.sweepDiskCache()
            assertEquals(1, tightCache.diskSweepCount)
            assertTrue(!olderFile.exists())
            assertTrue(newerFile.exists())
        } finally {
            sample.recycle()
        }
    }
}
