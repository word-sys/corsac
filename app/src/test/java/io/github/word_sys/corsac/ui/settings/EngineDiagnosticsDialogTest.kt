// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Application
import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.engine.GpuCompatibilityDetector
import io.github.word_sys.corsac.engine.GpuInfo
import io.github.word_sys.corsac.engine.GpuProfile
import io.github.word_sys.corsac.storage.CorsacPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class EngineDiagnosticsDialogTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences("corsac_gpu_compat_cache", Context.MODE_PRIVATE).edit().clear().commit()
        GpuCompatibilityDetector.resetCacheForTesting()
    }

    @Test
    fun buildSnapshotReportsModernSpectreFreeAndHardenedConfigs() {
        val prefs = CorsacPreferences(context)
        prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_MAX_SPEED

        val modern = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            totalMemBytes = 8L * 1024 * 1024 * 1024,
            isLowRamDevice = false,
            sdkInt = 31,
            versionName = "0.4.0-esr153",
            targetAbi = "arm64-v8a",
            esrTag = "FIREFOX_153_9_0esr_RELEASE",
            esrCommit = "ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1",
        )
        assertEquals("Maximum speed", modern.modeLabel)
        assertEquals("Modern High-RAM", modern.profileLabel)
        assertTrue(modern.rows.any { it.label == "JavaScript & Spectre JIT" && it.value.contains("Spectre-free") })
        assertTrue(modern.rows.any { it.label == "WebRender & Visuals" && it.value.contains("Buffer age: On") })

        prefs.hardenedJsNoJitEnabled = true
        prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_LOW_MEMORY
        val hardenedLegacy = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
            totalMemBytes = 3L * 1024 * 1024 * 1024,
            isLowRamDevice = false,
            sdkInt = 23,
            versionName = "0.4.0-esr153",
            targetAbi = "armeabi-v7a",
            esrTag = "FIREFOX_153_9_0esr_RELEASE",
            esrCommit = "ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1",
        )
        assertEquals("Low memory", hardenedLegacy.modeLabel)
        assertEquals("Legacy Low-RAM", hardenedLegacy.profileLabel)
        assertTrue(
            hardenedLegacy.rows.any {
                it.label == "JavaScript & Spectre JIT" && it.value.contains("JIT & Wasm off") && it.value.contains("mitigations kept on")
            },
        )
    }

    @Test
    fun buildSnapshotReportsBalancedProfile() {
        val prefs = CorsacPreferences(context)
        prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_BALANCED
        val balanced = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
            totalMemBytes = 6L * 1024 * 1024 * 1024,
            isLowRamDevice = false,
            sdkInt = 30,
            versionName = "0.4.0-esr153",
            targetAbi = "arm64-v8a",
            esrTag = "FIREFOX_153_9_0esr_RELEASE",
            esrCommit = "ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1",
        )
        assertEquals("Balanced", balanced.modeLabel)
        assertEquals("Balanced", balanced.profileLabel)
        assertTrue(balanced.rows.any { it.label == "Canvas2D & Stylo" && it.value.contains("128 MiB") })
    }

    @Test
    fun buildSnapshotReportsUltraLowRamAdreno306AndManualSoftwareMode() {
        val prefs = CorsacPreferences(context)
        prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_AUTO
        prefs.graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_AUTO
        val adreno306 = GpuInfo(
            vendor = "Qualcomm",
            renderer = "Adreno (TM) 306",
            version = "OpenGL ES 3.0 V@145.0",
            profile = GpuProfile.LEGACY_ADRENO_3XX,
            probed = true,
        )

        val autoSnapshot = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            totalMemBytes = 1_982_521_344L,
            isLowRamDevice = false,
            sdkInt = 25,
            versionName = "0.5.0-esr153",
            targetAbi = "armeabi-v7a",
            esrTag = "FIREFOX_153_9_0esr_RELEASE",
            esrCommit = "ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1",
            gpuInfo = adreno306,
            hasHardwareAv1Decoder = false,
        )
        assertEquals("Ultra-Low 2 GB", autoSnapshot.profileLabel)
        assertTrue(autoSnapshot.rows.any { it.label == "Device Memory Class" && it.value.contains("Ultra-Low 2 GB") })
        assertTrue(
            autoSnapshot.rows.any {
                it.label == "GPU & GLES Driver" &&
                    it.value.contains("Qualcomm") &&
                    it.value.contains("Adreno (TM) 306") &&
                    it.value.contains("OpenGL ES 3.0 V@145.0")
            },
        )
        assertTrue(
            autoSnapshot.rows.any {
                it.label == "Graphics Mode & GPU Class" &&
                    it.value.contains("Auto -> Hardware WebRender") &&
                    it.value.contains("Legacy Adreno 3xx")
            },
        )
        assertTrue(
            autoSnapshot.rows.any {
                it.label == "Canvas2D & Stylo" &&
                    it.value.contains("Safe fallback (CPU)") &&
                    it.value.contains("32 MiB")
            },
        )
        assertTrue(
            autoSnapshot.rows.any { it.label == "Hardware AV1 Decoder" && it.value.contains("Unavailable") },
        )

        prefs.graphicsCompatibilityMode = CorsacPreferences.GRAPHICS_MODE_SOFTWARE
        val swSnapshot = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
            totalMemBytes = 1_982_521_344L,
            isLowRamDevice = false,
            sdkInt = 25,
            versionName = "0.5.0-esr153",
            targetAbi = "armeabi-v7a",
            esrTag = "FIREFOX_153_9_0esr_RELEASE",
            esrCommit = "ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1",
            gpuInfo = adreno306,
            hasHardwareAv1Decoder = true,
        )
        assertTrue(
            swSnapshot.rows.any {
                it.label == "Graphics Mode & GPU Class" &&
                    it.value.contains("Software WebRender Safe Mode -> Software WebRender")
            },
        )
        assertTrue(
            swSnapshot.rows.any {
                it.label == "Hardware AV1 Decoder" && it.value.contains("Hardware decoder available")
            },
        )
    }

    @Test
    fun showDialogRendersGpuAndRamDiagnosticsRows() {
        val controller = Robolectric.buildActivity(AdvancedSettingsFragmentTest.TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        val fingerprint = Build.FINGERPRINT.orEmpty()
        GpuCompatibilityDetector.detectOrLoad(activity, fingerprint) {
            Triple("Qualcomm", "Adreno (TM) 306", "OpenGL ES 3.0 V@145.0")
        }

        val dialog = EngineDiagnosticsDialog.show(activity)
        assertNotNull(dialog)
        assertTrue(dialog!!.isShowing)

        val rowsContainer = dialog.findViewById<LinearLayout>(R.id.engine_diagnostics_rows)
        assertNotNull(rowsContainer)
        val texts = mutableListOf<String>()
        collectTexts(rowsContainer!!, texts)

        assertTrue(texts.contains("GPU & GLES Driver"))
        assertTrue(texts.contains("Graphics Mode & GPU Class"))
        assertTrue(texts.contains("Hardware AV1 Decoder"))
        assertTrue(texts.contains("Device Memory Class"))
        if (fingerprint.isNotEmpty()) {
            assertTrue(texts.any { it.contains("Adreno (TM) 306") })
        }

        dialog.dismiss()
        controller.pause().stop().destroy()
    }

    private fun collectTexts(view: View, out: MutableList<String>) {
        when (view) {
            is TextView -> out.add(view.text.toString())
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    collectTexts(view.getChildAt(i), out)
                }
            }
        }
    }
}
