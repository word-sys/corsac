// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.content.Context
import android.os.Looper
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.SessionPool
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class GpuCompatibilityDetectorTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearGpuCache()
    }

    @After
    fun tearDown() {
        clearGpuCache()
    }

    private fun clearGpuCache() {
        context.getSharedPreferences(GPU_CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        GpuCompatibilityDetector.resetCacheForTesting()
    }

    @Test
    fun classifiesAllMajorAndroidGpuFamiliesCorrectly() {
        assertEquals(
            GpuProfile.LEGACY_ADRENO_3XX,
            GpuCompatibilityDetector.classifyRenderer(
                "Qualcomm",
                "Adreno (TM) 306",
                "OpenGL ES 3.0 V@145.0 AU@ (GIT@I750f7f2fa6)",
            ),
        )
        assertEquals(
            GpuProfile.LEGACY_ADRENO_3XX,
            GpuCompatibilityDetector.classifyRenderer(
                "Qualcomm",
                "Adreno (TM) 308",
                "OpenGL ES 3.0 V@331.0",
            ),
        )
        assertEquals(
            GpuProfile.LEGACY_MALI_MIDGARD,
            GpuCompatibilityDetector.classifyRenderer(
                "ARM",
                "Mali-T760",
                "OpenGL ES 3.1 v1.r12p1",
            ),
        )
        assertEquals(
            GpuProfile.SWGL_FALLBACK_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "ARM",
                "Mali-400 MP",
                "OpenGL ES 2.0",
            ),
        )
        assertEquals(
            GpuProfile.SWGL_FALLBACK_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "Imagination Technologies",
                "PowerVR Rogue G6110",
                "OpenGL ES 3.0",
            ),
        )
        assertEquals(
            GpuProfile.SWGL_FALLBACK_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "Imagination Technologies",
                "PowerVR Rogue G6430",
                "OpenGL ES 3.2 build 1.10@3573678",
            ),
        )
        assertEquals(
            GpuProfile.SWGL_FALLBACK_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "Vivante Corporation",
                "Vivante GC7000UL",
                "OpenGL ES 3.0",
            ),
        )
        assertEquals(
            GpuProfile.SAMSUNG_XCLIPSE,
            GpuCompatibilityDetector.classifyRenderer(
                "Samsung Electronics Co., Ltd.",
                "Samsung Xclipse 920",
                "OpenGL ES 3.2 v1.r1",
            ),
        )
        assertEquals(
            GpuProfile.MODERN_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "ARM",
                "Mali-G76",
                "OpenGL ES 3.2 v1.r32p1",
            ),
        )
        assertEquals(
            GpuProfile.MODERN_GPU,
            GpuCompatibilityDetector.classifyRenderer(
                "Qualcomm",
                "Adreno (TM) 650",
                "OpenGL ES 3.2 V@0502.0",
            ),
        )
        assertEquals(
            GpuProfile.MODERN_GPU,
            GpuCompatibilityDetector.classifyRenderer("", "", ""),
        )
    }

    @Test
    fun runtimeConfigYamlEmitsSafeMatrixForEveryGpuProfile() {
        val adreno3xxYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.LEGACY_ADRENO_3XX,
        )
        assertTrue(adreno3xxYaml.contains("  gfx.webrender.program-binary-disk: false\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.webrender.use-optimized-shaders: false\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.webrender.precache-shaders: false\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.webrender.max-partial-present-rects: 0\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.webrender.allow-partial-present-buffer-age: false\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.canvas.accelerated: false\n"))
        assertTrue(adreno3xxYaml.contains("  gfx.canvas.accelerated.async-present: false\n"))
        assertFalse(adreno3xxYaml.contains("  gfx.webrender.software: true\n"))
        assertFalse(adreno3xxYaml.contains("  gfx.webrender.all: true\n"))

        val maliMidgardYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.LEGACY_MALI_MIDGARD,
        )
        assertTrue(maliMidgardYaml.contains("  gfx.webrender.use-optimized-shaders: false\n"))
        assertTrue(maliMidgardYaml.contains("  gfx.webrender.max-partial-present-rects: 0\n"))
        assertTrue(maliMidgardYaml.contains("  gfx.webrender.allow-partial-present-buffer-age: false\n"))
        assertTrue(maliMidgardYaml.contains("  gfx.canvas.accelerated: true\n"))
        assertTrue(maliMidgardYaml.contains("  gfx.canvas.accelerated.async-present: false\n"))
        assertFalse(maliMidgardYaml.contains("  gfx.webrender.program-binary-disk: false\n"))
        assertFalse(maliMidgardYaml.contains("  gfx.webrender.software: true\n"))

        val swglYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.SWGL_FALLBACK_GPU,
        )
        assertTrue(swglYaml.contains("  gfx.webrender.software: true\n"))
        assertTrue(swglYaml.contains("  gfx.webrender.program-binary-disk: false\n"))
        assertTrue(swglYaml.contains("  gfx.canvas.accelerated: false\n"))
        assertTrue(swglYaml.contains("  gfx.canvas.accelerated.async-present: false\n"))

        val xclipseYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            gpuProfile = GpuProfile.SAMSUNG_XCLIPSE,
        )
        assertTrue(xclipseYaml.contains("  gfx.webrender.use-optimized-shaders: true\n"))
        assertTrue(xclipseYaml.contains("  gfx.webrender.precache-shaders: false\n"))
        assertTrue(xclipseYaml.contains("  gfx.webrender.max-partial-present-rects: 1\n"))
        assertTrue(xclipseYaml.contains("  gfx.webrender.allow-partial-present-buffer-age: true\n"))
        assertTrue(xclipseYaml.contains("  gfx.canvas.accelerated: true\n"))
        assertTrue(xclipseYaml.contains("  gfx.canvas.accelerated.async-present: true\n"))
        assertFalse(xclipseYaml.contains("  gfx.webrender.program-binary-disk: false\n"))

        val modernYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            gpuProfile = GpuProfile.MODERN_GPU,
        )
        assertTrue(modernYaml.contains("  gfx.webrender.use-optimized-shaders: true\n"))
        assertTrue(modernYaml.contains("  gfx.webrender.precache-shaders: true\n"))
        assertTrue(modernYaml.contains("  gfx.webrender.max-partial-present-rects: 1\n"))
        assertTrue(modernYaml.contains("  gfx.webrender.allow-partial-present-buffer-age: true\n"))
        assertTrue(modernYaml.contains("  gfx.canvas.accelerated: true\n"))
        assertTrue(modernYaml.contains("  gfx.canvas.accelerated.async-present: true\n"))
        assertFalse(modernYaml.contains("  gfx.webrender.all: true\n"))
        assertFalse(modernYaml.contains("  gfx.webrender.software: true\n"))
    }

    @Test
    fun manualGraphicsCompatibilityModesOverrideAutoPolicy() {
        val forcedSoftwareYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            gpuProfile = GpuProfile.MODERN_GPU,
            graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_SOFTWARE,
        )
        assertTrue(forcedSoftwareYaml.contains("  gfx.webrender.software: true\n"))
        assertTrue(forcedSoftwareYaml.contains("  gfx.webrender.program-binary-disk: false\n"))
        assertTrue(forcedSoftwareYaml.contains("  gfx.canvas.accelerated: false\n"))
        assertTrue(forcedSoftwareYaml.contains("  gfx.canvas.accelerated.async-present: false\n"))
        assertTrue(forcedSoftwareYaml.contains("  gfx.webrender.use-optimized-shaders: false\n"))
        assertFalse(forcedSoftwareYaml.contains("  gfx.webrender.all: true\n"))

        val forcedHardwareSwglYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.SWGL_FALLBACK_GPU,
            graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_HARDWARE,
        )
        assertTrue(forcedHardwareSwglYaml.contains("  gfx.webrender.all: true\n"))
        assertTrue(forcedHardwareSwglYaml.contains("  gfx.webrender.software: false\n"))

        val forcedHardwareAdrenoYaml = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            gpuProfile = GpuProfile.LEGACY_ADRENO_3XX,
            graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_HARDWARE,
        )
        assertTrue(forcedHardwareAdrenoYaml.contains("  gfx.webrender.all: true\n"))
        assertTrue(forcedHardwareAdrenoYaml.contains("  gfx.webrender.software: false\n"))
        assertTrue(forcedHardwareAdrenoYaml.contains("  gfx.webrender.program-binary-disk: false\n"))
        assertTrue(forcedHardwareAdrenoYaml.contains("  gfx.webrender.max-partial-present-rects: 0\n"))
    }

    @Test
    fun cachesProbeResultByBuildFingerprintAndInvalidatesOnChange() {
        var probeCalls = 0
        var ranOffMainThread = false

        val first = GpuCompatibilityDetector.detectOrLoad(context, "fp-v1") {
            probeCalls++
            ranOffMainThread = Looper.myLooper() != Looper.getMainLooper()
            Triple("Qualcomm", "Adreno (TM) 306", "OpenGL ES 3.0 V@145.0")
        }
        assertTrue(ranOffMainThread)
        assertEquals(1, probeCalls)
        assertTrue(first.probed)
        assertEquals(GpuProfile.LEGACY_ADRENO_3XX, first.profile)

        val second = GpuCompatibilityDetector.detectOrLoad(context, "fp-v1") {
            probeCalls++
            Triple("ARM", "Mali-G76", "OpenGL ES 3.2")
        }
        assertEquals(1, probeCalls)
        assertEquals(GpuProfile.LEGACY_ADRENO_3XX, second.profile)

        // Reset in-memory cache and verify SharedPreferences hit without re-probing.
        GpuCompatibilityDetector.resetCacheForTesting()
        val third = GpuCompatibilityDetector.detectOrLoad(context, "fp-v1") {
            probeCalls++
            Triple("ARM", "Mali-G76", "OpenGL ES 3.2")
        }
        assertEquals(1, probeCalls)
        assertTrue(third.probed)
        assertEquals(GpuProfile.LEGACY_ADRENO_3XX, third.profile)

        // Changing fingerprint invalidates cache and triggers a fresh probe.
        val fourth = GpuCompatibilityDetector.detectOrLoad(context, "fp-v2") {
            probeCalls++
            Triple("ARM", "Mali-G76", "OpenGL ES 3.2 v1.r32p1")
        }
        assertEquals(2, probeCalls)
        assertTrue(fourth.probed)
        assertEquals(GpuProfile.MODERN_GPU, fourth.profile)
        assertEquals("Mali-G76", fourth.renderer)

        // Failed probe must never be cached.
        var failProbeCalls = 0
        val failed1 = GpuCompatibilityDetector.detectOrLoad(context, "fp-fail") {
            failProbeCalls++
            null
        }
        assertFalse(failed1.probed)
        assertEquals(GpuProfile.MODERN_GPU, failed1.profile)
        val failed2 = GpuCompatibilityDetector.detectOrLoad(context, "fp-fail") {
            failProbeCalls++
            Triple("ARM", "Mali-T760", "OpenGL ES 3.1")
        }
        assertEquals(2, failProbeCalls)
        assertTrue(failed2.probed)
        assertEquals(GpuProfile.LEGACY_MALI_MIDGARD, failed2.profile)
    }

    @Test
    fun ultraLowRamThresholdDistinguishes2Gb3GbAnd6GbTiers() {
        val twoGib = 2L * 1024L * 1024L * 1024L
        assertEquals(
            GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(25, twoGib, false, "armeabi-v7a"),
        )
        assertEquals(2, SessionPool.computeMaxWarmSessions(twoGib, false, activeExtensionCount = 0))
        assertEquals(1, SessionPool.computeMaxWarmSessions(twoGib, false, activeExtensionCount = 1))

        val threeGib = 3L * 1024L * 1024L * 1024L
        assertEquals(
            GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(23, threeGib, false, "armeabi-v7a"),
        )
        assertEquals(3, SessionPool.computeMaxWarmSessions(threeGib, false, activeExtensionCount = 0))
        assertEquals(2, SessionPool.computeMaxWarmSessions(threeGib, false, activeExtensionCount = 1))

        val sixGib = 6L * 1024L * 1024L * 1024L
        assertEquals(
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            GeckoRuntimeManager.computeEngineTuningProfile(31, sixGib, false, "arm64-v8a"),
        )
        assertEquals(5, SessionPool.computeMaxWarmSessions(sixGib, false, activeExtensionCount = 0))
        assertEquals(4, SessionPool.computeMaxWarmSessions(sixGib, false, activeExtensionCount = 2))
    }

    companion object {
        private const val GPU_CACHE_PREFS = "corsac_gpu_compat_cache"
    }
}
