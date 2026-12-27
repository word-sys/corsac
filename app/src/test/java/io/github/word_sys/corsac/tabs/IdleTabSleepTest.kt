// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class IdleTabSleepTest {

    @Test
    fun idleTabSleepTimeoutMappingsAreExact() {
        assertEquals(0L, CorsacPreferences.idleTabSleepTimeoutMs(CorsacPreferences.IDLE_SLEEP_OFF))
        assertEquals(900_000L, CorsacPreferences.idleTabSleepTimeoutMs(CorsacPreferences.IDLE_SLEEP_15M))
        assertEquals(3_600_000L, CorsacPreferences.idleTabSleepTimeoutMs(CorsacPreferences.IDLE_SLEEP_1H))
        assertEquals(21_600_000L, CorsacPreferences.idleTabSleepTimeoutMs(CorsacPreferences.IDLE_SLEEP_6H))
        assertEquals(0L, CorsacPreferences.idleTabSleepTimeoutMs("invalid"))
    }

    @Test
    fun sleepsOnlyExpiredBackgroundTabsAndProtectsActiveTab() {
        val tempDir = Files.createTempDirectory("corsac-idle-sleep").toFile()
        val tabStore = TabStore()
        val pool = SessionPool(
            tabStore = tabStore,
            maxWarmSessions = 5,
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
        )

        val now = 10_000_000L
        val staleBg = TabModel(id = "stale-bg", url = "https://stale.example", lastAccessedAt = now - 2_000_000L)
        val freshBg = TabModel(id = "fresh-bg", url = "https://fresh.example", lastAccessedAt = now - 300_000L)
        val staleActive = TabModel(id = "active", url = "https://active.example", lastAccessedAt = now - 5_000_000L)

        tabStore.add(staleBg, select = false)
        tabStore.add(freshBg, select = false)
        tabStore.add(staleActive, select = true)

        pool.acquire(staleBg)
        pool.acquire(freshBg)
        pool.acquire(staleActive)
        assertEquals(3, pool.size())

        assertTrue(manager.sleepIdleTabs(maxIdleMs = 0L, nowMs = now).isEmpty())

        val evicted = manager.sleepIdleTabs(maxIdleMs = 900_000L, nowMs = now)
        assertEquals(listOf("stale-bg"), evicted)
        assertFalse(pool.contains("stale-bg"))
        assertTrue(pool.contains("fresh-bg"))
        assertTrue(pool.contains("active"))
        assertEquals(true, tabStore.getTab("stale-bg")?.isSuspended)
        assertEquals(false, tabStore.getTab("fresh-bg")?.isSuspended)
        assertEquals(false, tabStore.getTab("active")?.isSuspended)
    }

    @Test
    fun runtimeConfigYamlIncludesDataSaverFontAndImagePrefs() {
        val defaultYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(sendDoNotTrack = false)
        assertTrue(defaultYaml.contains("  gfx.downloadable_fonts.enabled: true\n"))
        assertTrue(defaultYaml.contains("  permissions.default.image: 1\n"))

        val liteFirstParty = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            blockWebFonts = true,
            imageLoadingPolicy = CorsacPreferences.IMAGES_FIRST_PARTY,
        )
        assertTrue(liteFirstParty.contains("  gfx.downloadable_fonts.enabled: false\n"))
        assertTrue(liteFirstParty.contains("  permissions.default.image: 3\n"))

        val liteNoImages = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            blockWebFonts = true,
            imageLoadingPolicy = CorsacPreferences.IMAGES_BLOCK_ALL,
        )
        assertTrue(liteNoImages.contains("  permissions.default.image: 2\n"))
    }
}
