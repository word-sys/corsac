// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeckoRuntimeManagerTest {
    @Test
    fun computeEngineTuningProfileSelectsLegacyAndModernProfiles() {
        val note4 = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 23,
            totalMemBytes = 3L * 1024 * 1024 * 1024,
            isLowRamDevice = false,
            targetAbi = "armeabi-v7a",
        )
        assertEquals(GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING, note4)

        val s10Plus = GeckoRuntimeManager.computeEngineTuningProfile(
            sdkInt = 31,
            totalMemBytes = 8L * 1024 * 1024 * 1024,
            isLowRamDevice = false,
            targetAbi = "arm64-v8a",
        )
        assertEquals(GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING, s10Plus)
    }

    @Test
    fun legacyProfileDisablesBackdropFilterAndCapsDiskCache() {
        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            reduceVisualEffects = false,
        )
        assertTrue(yaml.contains("layout.css.backdrop-filter.enabled: false"))
        assertTrue(yaml.contains("layout.css.scroll-driven-animations.enabled: false"))
        assertTrue(yaml.contains("fission.webContentIsolationStrategy: 2"))
        assertTrue(yaml.contains("dom.ipc.processPrelaunch.enabled: false"))
        assertTrue(yaml.contains("gfx.webrender.allow-partial-present-buffer-age: false"))
        assertTrue(yaml.contains("javascript.options.spectre.disable_for_isolated_content: true"))
        assertTrue(yaml.contains("javascript.options.experimental.self_hosted_cache: false"))
        assertTrue(yaml.contains("javascript.options.baselinejit.offthread_compilation_strategy: 2"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking: false"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking_threshold_mb: 16"))
        assertTrue(yaml.contains("javascript.options.mem.gc_max_parallel_marking_threads: 2"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.min_kb: 256"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.max_kb: 16384"))
        assertTrue(yaml.contains("layout.css.stylo-threads: -1"))
        assertTrue(yaml.contains("gfx.canvas.accelerated: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.async-present: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-size: 64"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-items: 2048"))
        assertTrue(yaml.contains("browser.cache.disk.smart_size.enabled: false"))
        assertTrue(yaml.contains("browser.cache.disk.capacity: 51200"))
        assertTrue(yaml.contains("browser.cache.memory.max_entry_size: 2048"))
        assertTrue(yaml.contains("image.mem.decode_bytes_at_a_time: 32768"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.enabled: true"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.strategy: 1"))
        assertTrue(yaml.contains("network.dnsCacheEntries: 1600"))
        assertTrue(yaml.contains("network.dnsCacheExpiration: 300"))
        assertTrue(yaml.contains("gfx.webrender.precache-shaders: false"))
        assertTrue(yaml.contains("nglayout.initialpaint.delay: 5"))
        assertTrue(yaml.contains("network.http.http3.enable: true"))
    }

    @Test
    fun modernProfileKeepsBackdropFilterAndSmartDiskCacheByDefault() {
        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            reduceVisualEffects = false,
        )
        assertTrue(yaml.contains("dom.ipc.processCount: 4"))
        assertTrue(yaml.contains("dom.ipc.processPrelaunch.enabled: true"))
        assertTrue(yaml.contains("fission.webContentIsolationStrategy: 1"))
        assertTrue(yaml.contains("layout.css.backdrop-filter.enabled: true"))
        assertTrue(yaml.contains("layout.css.scroll-driven-animations.enabled: true"))
        assertTrue(yaml.contains("gfx.webrender.allow-partial-present-buffer-age: true"))
        assertTrue(yaml.contains("javascript.options.spectre.disable_for_isolated_content: true"))
        assertTrue(yaml.contains("javascript.options.experimental.self_hosted_cache: true"))
        assertTrue(yaml.contains("javascript.options.baselinejit.offthread_compilation_strategy: 3"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking: true"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking_threshold_mb: 8"))
        assertTrue(yaml.contains("javascript.options.mem.gc_max_parallel_marking_threads: 2"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.min_kb: 1024"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.max_kb: 131072"))
        assertTrue(yaml.contains("apz.overscroll.enabled: true"))
        assertTrue(yaml.contains("layout.css.stylo-threads: -1"))
        assertTrue(yaml.contains("gfx.canvas.accelerated: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.async-present: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-size: 256"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-items: 8192"))
        assertTrue(yaml.contains("browser.cache.disk.smart_size.enabled: true"))
        assertTrue(yaml.contains("browser.cache.memory.max_entry_size: 5120"))
        assertTrue(yaml.contains("image.mem.decode_bytes_at_a_time: 65536"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.enabled: true"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.strategy: 1"))
        assertTrue(yaml.contains("network.dnsCacheEntries: 2000"))
        assertTrue(yaml.contains("network.dnsCacheExpiration: 300"))
        assertTrue(yaml.contains("gfx.webrender.precache-shaders: true"))
        assertTrue(yaml.contains("nglayout.initialpaint.delay: 5"))
        assertTrue(yaml.contains("network.http.http3.enable: true"))
    }

    @Test
    fun reduceVisualEffectsToggleOverridesModernProfileWithoutLoweringCache() {
        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            reduceVisualEffects = true,
        )
        assertTrue(yaml.contains("dom.ipc.processCount: 4"))
        assertTrue(yaml.contains("dom.ipc.processPrelaunch.enabled: true"))
        assertTrue(yaml.contains("fission.webContentIsolationStrategy: 1"))
        assertTrue(yaml.contains("layout.css.backdrop-filter.enabled: false"))
        assertTrue(yaml.contains("layout.css.scroll-driven-animations.enabled: false"))
        assertTrue(yaml.contains("gfx.webrender.allow-partial-present-buffer-age: true"))
        assertTrue(yaml.contains("javascript.options.spectre.disable_for_isolated_content: true"))
        assertTrue(yaml.contains("javascript.options.experimental.self_hosted_cache: true"))
        assertTrue(yaml.contains("javascript.options.baselinejit.offthread_compilation_strategy: 3"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking: true"))
        assertTrue(yaml.contains("javascript.options.mem.gc_parallel_marking_threshold_mb: 8"))
        assertTrue(yaml.contains("javascript.options.mem.gc_max_parallel_marking_threads: 2"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.min_kb: 1024"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.max_kb: 131072"))
        assertTrue(yaml.contains("apz.overscroll.enabled: true"))
        assertTrue(yaml.contains("layout.css.stylo-threads: -1"))
        assertTrue(yaml.contains("gfx.canvas.accelerated: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.async-present: true"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-size: 256"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-items: 8192"))
        assertTrue(yaml.contains("browser.cache.disk.smart_size.enabled: true"))
        assertTrue(yaml.contains("browser.cache.memory.max_entry_size: 5120"))
        assertTrue(yaml.contains("image.mem.decode_bytes_at_a_time: 65536"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.enabled: true"))
        assertTrue(yaml.contains("dom.script_loader.bytecode_cache.strategy: 1"))
        assertTrue(yaml.contains("network.dnsCacheEntries: 2000"))
        assertTrue(yaml.contains("network.dnsCacheExpiration: 300"))
        assertTrue(yaml.contains("gfx.webrender.precache-shaders: true"))
        assertTrue(yaml.contains("nglayout.initialpaint.delay: 5"))
        assertTrue(yaml.contains("network.http.http3.enable: true"))
    }

    @Test
    fun hardenedJsNoJitKeepsSpectreMitigationsEnabled() {
        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            hardenedJsNoJit = true,
        )
        assertTrue(yaml.contains("javascript.options.ion: false"))
        assertTrue(yaml.contains("javascript.options.baselinejit: false"))
        assertTrue(yaml.contains("javascript.options.blinterp: false"))
        assertTrue(yaml.contains("javascript.options.wasm: false"))
        assertTrue(yaml.contains("javascript.options.spectre.disable_for_isolated_content: false"))
        assertTrue(yaml.contains("javascript.options.experimental.self_hosted_cache: false"))
        assertTrue(yaml.contains("javascript.options.baselinejit.offthread_compilation_strategy: 0"))
    }

    @Test
    fun computeEffectiveTuningProfileHonorsExplicitModeOverrides() {
        assertEquals(
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_MAX_SPEED,
                sdkInt = 23,
                totalMemBytes = 3L * 1024 * 1024 * 1024,
                isLowRamDevice = true,
                targetAbi = "armeabi-v7a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.BALANCED_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_BALANCED,
                sdkInt = 31,
                totalMemBytes = 8L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "arm64-v8a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_LOW_MEMORY,
                sdkInt = 31,
                totalMemBytes = 8L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "arm64-v8a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_AUTO,
                sdkInt = 31,
                totalMemBytes = 8L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "arm64-v8a",
            ),
        )
        val balancedYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
        )
        assertTrue(balancedYaml.contains("dom.ipc.processCount: 2"))
        assertTrue(balancedYaml.contains("fission.webContentIsolationStrategy: 2"))
        assertTrue(balancedYaml.contains("gfx.webrender.allow-partial-present-buffer-age: true"))
        assertTrue(balancedYaml.contains("gfx.canvas.accelerated.cache-size: 128"))
    }

    @Test
    fun ultraLowRamTierAppliesForTwoGigabyteDevicesAndOverride() {
        val smP550Bytes = 1_982_521_344L
        assertEquals(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(
                sdkInt = 25,
                totalMemBytes = smP550Bytes,
                isLowRamDevice = false,
                targetAbi = "armeabi-v7a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(
                sdkInt = 31,
                totalMemBytes = 2L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "arm64-v8a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(
                sdkInt = 23,
                totalMemBytes = 3L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "armeabi-v7a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_ULTRA_LOW_MEMORY,
                sdkInt = 31,
                totalMemBytes = 8L * 1024 * 1024 * 1024,
                isLowRamDevice = false,
                targetAbi = "arm64-v8a",
            ),
        )
        assertEquals(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEffectiveTuningProfile(
                performanceMode = io.github.word_sys.corsac.storage.CorsacPreferences.PERF_MODE_LOW_MEMORY,
                sdkInt = 25,
                totalMemBytes = smP550Bytes,
                isLowRamDevice = false,
                targetAbi = "armeabi-v7a",
            ),
        )

        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
        )
        assertTrue(yaml.contains("dom.ipc.processCount: 1"))
        assertTrue(yaml.contains("browser.cache.memory.capacity: 8192"))
        assertTrue(yaml.contains("image.mem.surfacecache.max_size_kb: 16384"))
        assertTrue(yaml.contains("media.memory_cache_max_size: 4096"))
        assertTrue(yaml.contains("browser.cache.disk.capacity: 32768"))
        assertTrue(yaml.contains("javascript.options.mem.nursery.max_kb: 8192"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-size: 32"))
        assertTrue(yaml.contains("gfx.canvas.accelerated.cache-items: 1024"))
        assertTrue(yaml.contains("layout.css.backdrop-filter.enabled: false"))
        assertTrue(yaml.contains("layout.css.scroll-driven-animations.enabled: false"))
        assertTrue(yaml.contains("browser.sessionhistory.max_total_viewers: 1"))
    }

    @Test
    fun tierRuntimeYamlEmitsNavigationCacheSpeculationBufferAndCompactGcPrefs() {
        val ultraYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
        )
        assertTrue(ultraYaml.contains("dom.script_loader.experimental.navigation_cache: false"))
        assertTrue(ultraYaml.contains("dom.script_loader.experimental.navigation_cache.check_memory_pressure: true"))
        assertTrue(ultraYaml.contains("dom.script_loader.external_scripts.speculate_async.enabled: false"))
        assertTrue(ultraYaml.contains("dom.script_loader.external_scripts.speculate_non_parser_inserted.enabled: false"))
        assertTrue(ultraYaml.contains("dom.script_loader.disk_cache_delay_ms: 10000"))
        assertTrue(ultraYaml.contains("network.buffer.cache.size: 16384"))
        assertTrue(ultraYaml.contains("javascript.options.compact_on_user_inactive_delay: 10000"))

        val legacyYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
        )
        assertTrue(legacyYaml.contains("dom.script_loader.experimental.navigation_cache: false"))
        assertTrue(legacyYaml.contains("dom.script_loader.experimental.navigation_cache.check_memory_pressure: true"))
        assertTrue(legacyYaml.contains("dom.script_loader.external_scripts.speculate_async.enabled: false"))
        assertTrue(legacyYaml.contains("dom.script_loader.external_scripts.speculate_non_parser_inserted.enabled: false"))
        assertTrue(legacyYaml.contains("dom.script_loader.disk_cache_delay_ms: 10000"))
        assertTrue(legacyYaml.contains("network.buffer.cache.size: 16384"))
        assertTrue(legacyYaml.contains("javascript.options.compact_on_user_inactive_delay: 15000"))

        val balancedYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
        )
        assertTrue(balancedYaml.contains("dom.script_loader.experimental.navigation_cache: true"))
        assertTrue(balancedYaml.contains("dom.script_loader.experimental.navigation_cache.check_memory_pressure: true"))
        assertTrue(balancedYaml.contains("dom.script_loader.external_scripts.speculate_async.enabled: true"))
        assertTrue(balancedYaml.contains("dom.script_loader.external_scripts.speculate_non_parser_inserted.enabled: true"))
        assertTrue(balancedYaml.contains("dom.script_loader.disk_cache_delay_ms: 6000"))
        assertTrue(balancedYaml.contains("network.buffer.cache.size: 16384"))
        assertTrue(balancedYaml.contains("javascript.options.compact_on_user_inactive_delay: 30000"))

        val modernYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        assertTrue(modernYaml.contains("dom.script_loader.experimental.navigation_cache: true"))
        assertTrue(modernYaml.contains("dom.script_loader.experimental.navigation_cache.check_memory_pressure: true"))
        assertTrue(modernYaml.contains("dom.script_loader.external_scripts.speculate_async.enabled: true"))
        assertTrue(modernYaml.contains("dom.script_loader.external_scripts.speculate_non_parser_inserted.enabled: true"))
        assertTrue(modernYaml.contains("dom.script_loader.disk_cache_delay_ms: 4000"))
        assertTrue(modernYaml.contains("network.buffer.cache.size: 32768"))
        assertTrue(modernYaml.contains("javascript.options.compact_on_user_inactive_delay: 60000"))
    }

    @Test
    fun allFourTuningTiersMaintainMonotonicMemoryBufferAndGcDelayBudgets() {
        val tiers = listOf(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            GeckoRuntimeManager.BALANCED_TUNING,
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        for (i in 0 until tiers.lastIndex) {
            val lower = tiers[i]
            val higher = tiers[i + 1]
            assertTrue(lower.memoryCacheCapacityKb <= higher.memoryCacheCapacityKb)
            assertTrue(lower.jsNurseryMaxKb <= higher.jsNurseryMaxKb)
            assertTrue(lower.bfcacheMaxTotalViewers <= higher.bfcacheMaxTotalViewers)
            assertTrue(lower.networkBufferCacheSize <= higher.networkBufferCacheSize)
            assertTrue(lower.jsCompactOnUserInactiveDelayMs <= higher.jsCompactOnUserInactiveDelayMs)
            assertTrue(lower.scriptDiskCacheDelayMs >= higher.scriptDiskCacheDelayMs)
        }
    }

    @Test
    fun hardenedJsModePreservesTierNetworkBufferAndCompactGcPrefs() {
        val yaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            hardenedJsNoJit = true,
        )
        assertTrue(yaml.contains("javascript.options.ion: false"))
        assertTrue(yaml.contains("javascript.options.wasm: false"))
        assertTrue(yaml.contains("network.buffer.cache.size: 32768"))
        assertTrue(yaml.contains("dom.script_loader.disk_cache_delay_ms: 4000"))
        assertTrue(yaml.contains("javascript.options.compact_on_user_inactive_delay: 60000"))
    }

    @Test
    fun cookieBannerModeMappingAndYamlEmissionWorkCorrectly() {
        assertEquals(
            org.mozilla.geckoview.ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            GeckoRuntimeManager.mapCookieBannerMode(io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_OFF),
        )
        assertEquals(
            org.mozilla.geckoview.ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT,
            GeckoRuntimeManager.mapCookieBannerMode(io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_REJECT),
        )
        assertEquals(
            org.mozilla.geckoview.ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT_OR_ACCEPT,
            GeckoRuntimeManager.mapCookieBannerMode(io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT),
        )
        assertEquals(
            org.mozilla.geckoview.ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED,
            GeckoRuntimeManager.mapCookieBannerMode("unknown"),
        )

        val offYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            cookieBannerMode = io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_OFF,
        )
        assertTrue(offYaml.contains("  cookiebanners.service.mode: 0\n"))
        assertTrue(offYaml.contains("  cookiebanners.service.mode.privateBrowsing: 0\n"))
        assertTrue(offYaml.contains("  cookiebanners.service.enableGlobalRules: false\n"))
        assertTrue(offYaml.contains("  cookiebanners.service.enableGlobalRules.subFrames: false\n"))

        val rejectYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            cookieBannerMode = io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_REJECT,
        )
        assertTrue(rejectYaml.contains("  cookiebanners.service.mode: 1\n"))
        assertTrue(rejectYaml.contains("  cookiebanners.service.mode.privateBrowsing: 1\n"))
        assertTrue(rejectYaml.contains("  cookiebanners.service.enableGlobalRules: true\n"))
        assertTrue(rejectYaml.contains("  cookiebanners.service.enableGlobalRules.subFrames: true\n"))

        val rejectOrAcceptYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            cookieBannerMode = io.github.word_sys.corsac.storage.CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT,
        )
        assertTrue(rejectOrAcceptYaml.contains("  cookiebanners.service.mode: 2\n"))
        assertTrue(rejectOrAcceptYaml.contains("  cookiebanners.service.mode.privateBrowsing: 2\n"))
        assertTrue(rejectOrAcceptYaml.contains("  cookiebanners.service.enableGlobalRules: true\n"))
        assertTrue(rejectOrAcceptYaml.contains("  cookiebanners.service.enableGlobalRules.subFrames: true\n"))
    }
}
