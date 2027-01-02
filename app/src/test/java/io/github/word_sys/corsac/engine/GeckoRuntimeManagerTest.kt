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

    @Test
    fun esr153PerfRamBatteryPrefsEmitExpectedTierValuesAndMonotonicBudgets() {
        val tiers = listOf(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            GeckoRuntimeManager.BALANCED_TUNING,
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        for (i in 0 until tiers.lastIndex) {
            val lower = tiers[i]
            val higher = tiers[i + 1]
            assertTrue(lower.mediaMemoryCachesCombinedLimitKb <= higher.mediaMemoryCachesCombinedLimitKb)
            assertTrue(lower.skiaFontCacheSizeMb <= higher.skiaFontCacheSizeMb)
            assertTrue(lower.jsGcMallocThresholdBaseMb <= higher.jsGcMallocThresholdBaseMb)
            assertTrue(lower.minBackgroundTimeoutMs >= higher.minBackgroundTimeoutMs)
            assertTrue(lower.processPriorityBackgroundGracePeriodMs <= higher.processPriorityBackgroundGracePeriodMs)
        }
        for (tier in tiers) {
            assertTrue(tier.mediaCacheResumeThresholdSec <= tier.mediaCacheReadaheadLimitSec)
        }

        val ultra = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
        )
        assertTrue(ultra.contains("  network.http.http3.slow_start_algorithm: 1\n"))
        assertTrue(ultra.contains("  network.http.http3.retry_different_ip_family: true\n"))
        assertTrue(ultra.contains("  network.http.speculative-parallel-limit: 0\n"))
        assertTrue(ultra.contains("  network.http.max-persistent-connections-per-server: 6\n"))
        assertTrue(ultra.contains("  network.dnsCacheExpirationGracePeriod: 1800\n"))
        assertTrue(ultra.contains("  network.ssl_tokens_cache_persistence: true\n"))
        assertTrue(ultra.contains("  javascript.options.mem.gc_balanced_heap_limits: true\n"))
        assertTrue(ultra.contains("  javascript.options.mem.gc_incremental_slice_ms: 5\n"))
        assertTrue(ultra.contains("  javascript.options.mem.gc_malloc_threshold_base_mb: 16\n"))
        assertTrue(ultra.contains("  javascript.options.mem.gc_high_frequency_small_heap_growth: 150\n"))
        assertTrue(ultra.contains("  javascript.options.mem.gc_low_frequency_heap_growth: 120\n"))
        assertTrue(ultra.contains("  javascript.options.mem.nursery_eager_collection_threshold_kb: 128\n"))
        assertTrue(ultra.contains("  gfx.content.skia-font-cache-size: 2\n"))
        assertTrue(ultra.contains("  image.mem.shared.unmap.min_expiration_ms: 15000\n"))
        assertTrue(ultra.contains("  nglayout.initialpaint.delay_in_oopif: 5\n"))
        assertTrue(ultra.contains("  media.memory_caches_combined_limit_kb: 16384\n"))
        assertTrue(ultra.contains("  media.cache_readahead_limit: 20\n"))
        assertTrue(ultra.contains("  media.cache_resume_threshold: 10\n"))
        assertTrue(ultra.contains("  dom.min_background_timeout_value: 2000\n"))
        assertTrue(ultra.contains("  dom.ipc.processPriorityManager.backgroundGracePeriodMS: 1000\n"))

        val legacy = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
        )
        assertTrue(legacy.contains("  network.http.speculative-parallel-limit: 0\n"))
        assertTrue(legacy.contains("  javascript.options.mem.gc_balanced_heap_limits: true\n"))
        assertTrue(legacy.contains("  javascript.options.mem.gc_malloc_threshold_base_mb: 24\n"))
        assertTrue(legacy.contains("  gfx.content.skia-font-cache-size: 3\n"))
        assertTrue(legacy.contains("  image.mem.shared.unmap.min_expiration_ms: 25000\n"))
        assertTrue(legacy.contains("  media.memory_caches_combined_limit_kb: 32768\n"))
        assertTrue(legacy.contains("  media.cache_readahead_limit: 30\n"))
        assertTrue(legacy.contains("  media.cache_resume_threshold: 15\n"))
        assertTrue(legacy.contains("  dom.min_background_timeout_value: 1500\n"))
        assertTrue(legacy.contains("  dom.ipc.processPriorityManager.backgroundGracePeriodMS: 1500\n"))

        val balanced = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
        )
        assertTrue(balanced.contains("  network.http.speculative-parallel-limit: 6\n"))
        assertTrue(balanced.contains("  javascript.options.mem.gc_balanced_heap_limits: false\n"))
        assertTrue(balanced.contains("  javascript.options.mem.gc_malloc_threshold_base_mb: 32\n"))
        assertTrue(balanced.contains("  gfx.content.skia-font-cache-size: 5\n"))
        assertTrue(balanced.contains("  media.memory_caches_combined_limit_kb: 65536\n"))
        assertTrue(balanced.contains("  dom.ipc.processPriorityManager.backgroundGracePeriodMS: 2500\n"))

        val modern = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        assertTrue(modern.contains("  network.http.speculative-parallel-limit: 12\n"))
        assertTrue(modern.contains("  network.http.max-persistent-connections-per-server: 8\n"))
        assertTrue(modern.contains("  javascript.options.mem.gc_balanced_heap_limits: false\n"))
        assertTrue(modern.contains("  javascript.options.mem.gc_incremental_slice_ms: 4\n"))
        assertTrue(modern.contains("  javascript.options.mem.gc_malloc_threshold_base_mb: 38\n"))
        assertTrue(modern.contains("  javascript.options.mem.gc_high_frequency_small_heap_growth: 300\n"))
        assertTrue(modern.contains("  javascript.options.mem.gc_low_frequency_heap_growth: 150\n"))
        assertTrue(modern.contains("  javascript.options.mem.nursery_eager_collection_threshold_kb: 512\n"))
        assertTrue(modern.contains("  gfx.content.skia-font-cache-size: 8\n"))
        assertTrue(modern.contains("  image.mem.shared.unmap.min_expiration_ms: 60000\n"))
        assertTrue(modern.contains("  media.memory_caches_combined_limit_kb: 131072\n"))
        assertTrue(modern.contains("  media.cache_readahead_limit: 60\n"))
        assertTrue(modern.contains("  media.cache_resume_threshold: 30\n"))
        assertTrue(modern.contains("  dom.min_background_timeout_value: 1000\n"))
        assertTrue(modern.contains("  dom.ipc.processPriorityManager.backgroundGracePeriodMS: 3000\n"))
    }

    @Test
    fun speculativeLimitAndSslTokenPersistenceRespectPrivacyAndProxyGates() {
        val defaultModern = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )
        assertTrue(defaultModern.contains("  network.http.speculative-parallel-limit: 12\n"))
        assertTrue(defaultModern.contains("  network.ssl_tokens_cache_persistence: true\n"))

        val privateYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            privateOnly = true,
        )
        assertTrue(privateYaml.contains("  network.http.speculative-parallel-limit: 0\n"))
        assertTrue(privateYaml.contains("  network.ssl_tokens_cache_persistence: false\n"))

        val rfpYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            resistFingerprinting = true,
        )
        assertTrue(rfpYaml.contains("  network.http.speculative-parallel-limit: 0\n"))
        assertTrue(rfpYaml.contains("  network.ssl_tokens_cache_persistence: false\n"))

        val proxyYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            proxyConfig = io.github.word_sys.corsac.storage.ProxyConfig(
                mode = io.github.word_sys.corsac.storage.ProxyConfig.MODE_ORBOT,
            ),
        )
        assertTrue(proxyYaml.contains("  network.http.speculative-parallel-limit: 0\n"))
        assertTrue(proxyYaml.contains("  network.ssl_tokens_cache_persistence: true\n"))

        val clearOnQuitYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            clearDataOnQuit = true,
        )
        assertTrue(clearOnQuitYaml.contains("  network.http.speculative-parallel-limit: 12\n"))
        assertTrue(clearOnQuitYaml.contains("  network.ssl_tokens_cache_persistence: false\n"))
    }

    @Test
    fun webRenderPboUploadsIsGatedToModernAndXclipseGpus() {
        val modernAuto = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.MODERN_GPU,
        )
        val xclipseAuto = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.SAMSUNG_XCLIPSE,
        )
        val modernHardware = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.MODERN_GPU,
            graphicsCompatibilityMode = io.github.word_sys.corsac.storage.CorsacPreferences.GRAPHICS_MODE_HARDWARE,
        )
        val modernSoftware = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.MODERN_GPU,
            graphicsCompatibilityMode = io.github.word_sys.corsac.storage.CorsacPreferences.GRAPHICS_MODE_SOFTWARE,
        )
        val adreno3xx = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.LEGACY_ADRENO_3XX,
        )
        val maliMidgard = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.LEGACY_MALI_MIDGARD,
        )
        val swgl = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            gpuProfile = GpuProfile.SWGL_FALLBACK_GPU,
        )

        assertTrue(modernAuto.contains("  gfx.webrender.pbo-uploads: true\n"))
        assertTrue(xclipseAuto.contains("  gfx.webrender.pbo-uploads: true\n"))
        assertTrue(modernHardware.contains("  gfx.webrender.pbo-uploads: true\n"))
        assertTrue(modernSoftware.contains("  gfx.webrender.pbo-uploads: false\n"))
        assertTrue(adreno3xx.contains("  gfx.webrender.pbo-uploads: false\n"))
        assertTrue(maliMidgard.contains("  gfx.webrender.pbo-uploads: false\n"))
        assertTrue(swgl.contains("  gfx.webrender.pbo-uploads: false\n"))
    }
}
