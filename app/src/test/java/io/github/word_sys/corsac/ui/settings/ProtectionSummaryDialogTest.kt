// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.PrivacyProfile
import io.github.word_sys.corsac.storage.ProxyConfig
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
@Config(sdk = [23])
class ProtectionSummaryDialogTest {
    private lateinit var context: Context
    private lateinit var prefs: CorsacPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        prefs = CorsacPreferences(context)
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun defaultSnapshotReportsStandardProfileAndBaselineValues() {
        val snapshot = ProtectionSummaryDialog.buildSnapshot(
            prefs = prefs,
            versionName = "0.2.1-esr153",
            targetAbi = "arm64-v8a",
        )
        assertEquals("Standard", snapshot.profileLabel)
        assertTrue(snapshot.buildStamp.contains("Zero GMS · Zero Telemetry · Zero Firebase"))
        assertTrue(snapshot.buildStamp.contains("0.2.1-esr153"))
        assertTrue(snapshot.buildStamp.contains("arm64-v8a"))
        assertEquals(16, snapshot.rows.size)

        val byLabel = snapshot.rows.associateBy { it.label }
        assertEquals("Off", byLabel.getValue("Cookie Banner Handling").value)
        assertFalse(byLabel.getValue("Cookie Banner Handling").hardened)
        assertEquals("Off (System DNS)", byLabel.getValue("DNS-over-HTTPS").value)
        assertFalse(byLabel.getValue("DNS-over-HTTPS").hardened)
        assertEquals("Direct / System", byLabel.getValue("Proxy").value)
        assertFalse(byLabel.getValue("Proxy").hardened)
        assertEquals("Allow by default", byLabel.getValue("Default JavaScript").value)
        assertFalse(byLabel.getValue("Default JavaScript").hardened)
        assertEquals("Standard (JIT enabled)", byLabel.getValue("Hardened JS (No JIT/Wasm)").value)
        assertFalse(byLabel.getValue("Hardened JS (No JIT/Wasm)").hardened)
    }

    @Test
    fun hardenedSnapshotReflectsLiveSecuritySettings() {
        PrivacyProfile.apply(PrivacyProfile.HARDENED, prefs)
        prefs.dohMode = CorsacPreferences.DOH_MODE_ONLY
        prefs.dohProvider = CorsacPreferences.DOH_PROVIDER_QUAD9
        prefs.proxyMode = ProxyConfig.MODE_ORBOT
        prefs.resistFingerprintingEnabled = true
        prefs.defaultJavascriptEnabled = false
        prefs.hardenedJsNoJitEnabled = true
        prefs.privateAutoCloseMode = CorsacPreferences.PRIVATE_AUTO_CLOSE_SCREEN_OFF
        prefs.lockPrivateAndBackupEnabled = true

        val snapshot = ProtectionSummaryDialog.buildSnapshot(prefs)
        assertEquals("Hardened", snapshot.profileLabel)

        val byLabel = snapshot.rows.associateBy { it.label }
        assertEquals("Reject only", byLabel.getValue("Cookie Banner Handling").value)
        assertTrue(byLabel.getValue("Cookie Banner Handling").hardened)
        assertEquals("Max — Strict (Quad9)", byLabel.getValue("DNS-over-HTTPS").value)
        assertTrue(byLabel.getValue("DNS-over-HTTPS").hardened)
        assertTrue(byLabel.getValue("Proxy").hardened)
        assertTrue(byLabel.getValue("Proxy").value.contains("9050"))
        assertTrue(byLabel.getValue("Fingerprinting").value.contains("RFP On"))
        assertEquals("Block by default (allowlist)", byLabel.getValue("Default JavaScript").value)
        assertTrue(byLabel.getValue("Default JavaScript").hardened)
        assertEquals("Enabled (JIT & Wasm off)", byLabel.getValue("Hardened JS (No JIT/Wasm)").value)
        assertTrue(byLabel.getValue("Hardened JS (No JIT/Wasm)").hardened)
        assertTrue(byLabel.getValue("Private Guards").value.contains("Auto-close Screen off"))
        assertTrue(byLabel.getValue("Private Guards").value.contains("Lock On"))
    }
}
