// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class EngineDiagnosticsDialogTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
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
}
