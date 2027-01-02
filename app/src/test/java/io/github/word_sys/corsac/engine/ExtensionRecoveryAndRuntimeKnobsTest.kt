// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.extensions.ExtensionManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ExtensionRecoveryAndRuntimeKnobsTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extensionProcessRecoveryRetriesThreeTimesPerWindowThenThrottlesAndResets() {
        val manager = ExtensionManager { error("GeckoRuntime not needed in unit test") }
        var nowMs = 1_000L
        manager.clockForTesting = { nowMs }

        val recoveredAttempts = mutableListOf<Int>()
        var permanentlyDisabledCount = 0
        var enableCalls = 0
        manager.onExtensionProcessRecovered = { attempt -> recoveredAttempts.add(attempt) }
        manager.onExtensionProcessDisabledPermanently = { permanentlyDisabledCount++ }

        assertTrue(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        nowMs += 5_000L
        assertTrue(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        nowMs += 5_000L
        assertTrue(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        assertEquals(3, enableCalls)
        assertEquals(listOf(1, 2, 3), recoveredAttempts)
        assertEquals(0, permanentlyDisabledCount)

        // 4th disable inside 60s window must throttle recovery.
        nowMs += 5_000L
        assertFalse(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        assertEquals(3, enableCalls)
        assertEquals(1, permanentlyDisabledCount)

        // Advancing past the 60s window allows auto-recovery again.
        nowMs += ExtensionManager.EXTENSION_PROCESS_RECOVERY_WINDOW_MS
        assertTrue(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        assertEquals(4, enableCalls)
        assertEquals(listOf(1, 2, 3, 1), recoveredAttempts)

        // Explicit manual recovery resets counter immediately.
        manager.recoverExtensionProcess()
        assertTrue(manager.handleDisabledExtensionProcessSpawning { enableCalls++ })
        assertEquals(5, enableCalls)
        assertEquals(listOf(1, 2, 3, 1, 1), recoveredAttempts)
    }

    @Test
    fun computeGlMsaaLevelDisablesOnLegacyGpusAndLowRamTiers() {
        for (legacyGpu in listOf(
            GpuProfile.LEGACY_ADRENO_3XX,
            GpuProfile.LEGACY_MALI_MIDGARD,
            GpuProfile.SWGL_FALLBACK_GPU,
        )) {
            assertEquals(0, GeckoRuntimeManager.computeGlMsaaLevel(legacyGpu, GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING))
            assertEquals(0, GeckoRuntimeManager.computeGlMsaaLevel(legacyGpu, GeckoRuntimeManager.BALANCED_TUNING))
        }

        for (modernGpu in listOf(GpuProfile.MODERN_GPU, GpuProfile.SAMSUNG_XCLIPSE)) {
            assertEquals(0, GeckoRuntimeManager.computeGlMsaaLevel(modernGpu, GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING))
            assertEquals(0, GeckoRuntimeManager.computeGlMsaaLevel(modernGpu, GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING))
            assertEquals(
                GeckoRuntimeManager.DEFAULT_GL_MSAA_LEVEL,
                GeckoRuntimeManager.computeGlMsaaLevel(modernGpu, GeckoRuntimeManager.BALANCED_TUNING),
            )
            assertEquals(
                GeckoRuntimeManager.DEFAULT_GL_MSAA_LEVEL,
                GeckoRuntimeManager.computeGlMsaaLevel(modernGpu, GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING),
            )
        }
    }

    @Test
    fun buildRuntimeSettingsAppliesHardwareKnobsAcrossAllTiersAndGpuProfiles() {
        val context = RuntimeEnvironment.getApplication()
        val manager = GeckoRuntimeManager(context)
        val prefs = CorsacPreferences(context)
        val configFile = File(tempFolder.root, "corsac-geckoview-config.yaml").apply {
            writeText("prefs:\n")
        }

        val modern = manager.buildRuntimeSettings(
            prefs = prefs,
            configFile = configFile,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            gpuProfile = GpuProfile.MODERN_GPU,
        )
        assertTrue(modern.lowMemoryDetection)
        assertTrue(modern.fetchPriorityEnabled)
        assertTrue(modern.parallelMarkingEnabled)
        assertEquals(GeckoRuntimeManager.DEFAULT_GL_MSAA_LEVEL, modern.glMsaaLevel)

        val balanced = manager.buildRuntimeSettings(
            prefs = prefs,
            configFile = configFile,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
            gpuProfile = GpuProfile.MODERN_GPU,
        )
        assertTrue(balanced.lowMemoryDetection)
        assertTrue(balanced.fetchPriorityEnabled)
        assertFalse(balanced.parallelMarkingEnabled)
        assertEquals(GeckoRuntimeManager.DEFAULT_GL_MSAA_LEVEL, balanced.glMsaaLevel)

        val legacyLowRam = manager.buildRuntimeSettings(
            prefs = prefs,
            configFile = configFile,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.LEGACY_MALI_MIDGARD,
        )
        assertTrue(legacyLowRam.lowMemoryDetection)
        assertTrue(legacyLowRam.fetchPriorityEnabled)
        assertFalse(legacyLowRam.parallelMarkingEnabled)
        assertEquals(0, legacyLowRam.glMsaaLevel)

        val ultraLowRam = manager.buildRuntimeSettings(
            prefs = prefs,
            configFile = configFile,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.LEGACY_ADRENO_3XX,
        )
        assertTrue(ultraLowRam.lowMemoryDetection)
        assertTrue(ultraLowRam.fetchPriorityEnabled)
        assertFalse(ultraLowRam.parallelMarkingEnabled)
        assertEquals(0, ultraLowRam.glMsaaLevel)

        val swgl = manager.buildRuntimeSettings(
            prefs = prefs,
            configFile = configFile,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            gpuProfile = GpuProfile.SWGL_FALLBACK_GPU,
        )
        assertEquals(0, swgl.glMsaaLevel)
    }
}
