// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.diagnostics

import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.settings.EngineDiagnosticsDialog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class LocalCrashInspectorTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        LocalCrashInspector.clear(context)
    }

    @After
    fun tearDown() {
        LocalCrashInspector.clear(context)
    }

    @Test
    fun ringBufferCapsAtFiveMostRecentEntriesAndPersistsAcrossReads() {
        for (i in 1..7) {
            LocalCrashInspector.recordJvmException(
                context = context,
                threadName = "main",
                throwable = IllegalStateException("failure-$i"),
                nowMs = 1_700_000_000_000L + i * 1_000L,
            )
        }

        val entries = LocalCrashInspector.readJvmCrashEntries(context)
        assertEquals(LocalCrashInspector.MAX_RING_ENTRIES, entries.size)
        assertTrue(entries[0].summary.contains("failure-7"))
        assertTrue(entries[1].summary.contains("failure-6"))
        assertTrue(entries[2].summary.contains("failure-5"))
        assertTrue(entries[3].summary.contains("failure-4"))
        assertTrue(entries[4].summary.contains("failure-3"))
        assertTrue(entries.none { it.summary.contains("failure-1") })
        assertTrue(entries.none { it.summary.contains("failure-2") })

        // API 23 branch must safely return empty historical exit reasons without crashing.
        assertTrue(LocalCrashInspector.readHistoricalExitReasons(context).isEmpty())
    }

    @Test
    fun sanitizesUrlsTokensEmailsAndCookiesFromMessagesAndDescriptions() {
        val raw = "Failed fetching https://secret.example.com/path?a=1&b=2 " +
            "from file:///data/user/0/app/file " +
            "Bearer eyJhbGciOiJIUzI1NiJ9.abc.def " +
            "cookie=session_xyz123; api_key:mySuperSecret " +
            "token=\"quoted_secret\" user=alice@example.org " +
            "digest=0123456789abcdef0123456789abcdef"

        val sanitized = LocalCrashInspector.sanitizeText(raw)
        assertFalse(sanitized.contains("secret.example.com"))
        assertFalse(sanitized.contains("/data/user/0/app/file"))
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("session_xyz123"))
        assertFalse(sanitized.contains("mySuperSecret"))
        assertFalse(sanitized.contains("quoted_secret"))
        assertFalse(sanitized.contains("alice@example.org"))
        assertFalse(sanitized.contains("0123456789abcdef0123456789abcdef"))
        assertTrue(sanitized.contains("<url>"))
        assertTrue(sanitized.contains("Bearer <redacted>"))
        assertTrue(sanitized.contains("cookie=<redacted>"))
        assertTrue(sanitized.contains("api_key:<redacted>"))
        assertTrue(sanitized.contains("token=<redacted>"))
        assertTrue(sanitized.contains("<email>"))
        assertTrue(sanitized.contains("<token>"))

        val longInput = "x".repeat(500)
        assertEquals(LocalCrashInspector.MAX_SUMMARY_LENGTH, LocalCrashInspector.sanitizeText(longInput).length)
    }

    @Test
    fun mapsApi30ExitReasonsAndFiltersNormalExits() {
        assertEquals("OOM/LMK", LocalCrashInspector.mapExitReasonCode(LocalCrashInspector.REASON_LOW_MEMORY))
        assertEquals("CRASH", LocalCrashInspector.mapExitReasonCode(LocalCrashInspector.REASON_CRASH))
        assertEquals("NATIVE_CRASH", LocalCrashInspector.mapExitReasonCode(LocalCrashInspector.REASON_CRASH_NATIVE))
        assertEquals("ANR", LocalCrashInspector.mapExitReasonCode(LocalCrashInspector.REASON_ANR))
        assertEquals(
            "EXCESSIVE_RESOURCE",
            LocalCrashInspector.mapExitReasonCode(LocalCrashInspector.REASON_EXCESSIVE_RESOURCE_USAGE),
        )
        assertNull(LocalCrashInspector.mapExitReasonCode(ApplicationExitInfo.REASON_EXIT_SELF))
        assertNull(LocalCrashInspector.mapExitReasonCode(ApplicationExitInfo.REASON_USER_REQUESTED))

        val oomEntry = LocalCrashInspector.buildExitReasonEntry(
            timestampMs = 1_700_000_000_000L,
            reasonCode = LocalCrashInspector.REASON_LOW_MEMORY,
            processName = "io.github.word_sys.corsac:tab1",
            description = "lmkd killed while loading https://private.example.org/doc",
            pssKb = 512L * 1024L,
        )
        assertNotNull(oomEntry)
        assertEquals("OOM/LMK", oomEntry!!.kind)
        assertEquals(LocalCrashInspector.SOURCE_EXIT_INFO, oomEntry.source)
        assertTrue(oomEntry.summary.contains("512 MiB PSS"))
        assertTrue(oomEntry.summary.contains("<url>"))
        assertFalse(oomEntry.summary.contains("private.example.org"))

        assertNull(
            LocalCrashInspector.buildExitReasonEntry(
                timestampMs = 1_700_000_000_000L,
                reasonCode = ApplicationExitInfo.REASON_USER_REQUESTED,
                processName = "io.github.word_sys.corsac",
                description = "user swiped away",
                pssKb = 100_000L,
            ),
        )
    }

    @Test
    @Config(sdk = [30], application = Application::class)
    fun api30BranchReadsHistoricalExitReasonsSafely() {
        val exitReasons = LocalCrashInspector.readHistoricalExitReasons(context)
        assertTrue(exitReasons.isEmpty())

        LocalCrashInspector.recordJvmException(
            context = context,
            threadName = "worker",
            throwable = RuntimeException("boom at https://example.com/page"),
            nowMs = 1_700_000_123_000L,
        )
        val combined = LocalCrashInspector.collectRecentEvents(context)
        assertEquals(1, combined.size)
        assertTrue(combined[0].summary.contains("<url>"))
        assertFalse(combined[0].summary.contains("example.com"))
    }

    @Test
    fun engineDiagnosticsIncludesCrashLogRowAndFormatsCopyableReport() {
        val prefs = CorsacPreferences(context)
        val emptySnapshot = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            totalMemBytes = 8L * 1024L * 1024L * 1024L,
            isLowRamDevice = false,
            recentCrashEvents = emptyList(),
        )
        val emptyRow = emptySnapshot.rows.firstOrNull { it.label == "Local Crash & OOM Log" }
        assertNotNull(emptyRow)
        assertEquals("None recorded", emptyRow!!.value)
        assertTrue(emptyRow.highlight)

        val entries = listOf(
            LocalCrashInspector.CrashEntry(
                timestampMs = 1_700_000_000_000L,
                source = LocalCrashInspector.SOURCE_EXIT_INFO,
                kind = "OOM/LMK",
                summary = "corsac:tab0 · 400 MiB PSS · killed",
            ),
        )
        val populatedSnapshot = EngineDiagnosticsDialog.buildSnapshot(
            prefs = prefs,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
            totalMemBytes = 8L * 1024L * 1024L * 1024L,
            isLowRamDevice = false,
            recentCrashEvents = entries,
        )
        val row = populatedSnapshot.rows.firstOrNull { it.label == "Local Crash & OOM Log" }
        assertNotNull(row)
        assertFalse(row!!.highlight)
        assertTrue(row.value.contains("[OOM/LMK]"))
        assertTrue(row.value.contains("UTC"))

        val engineBuildIndex = populatedSnapshot.rows.indexOfFirst { it.label == "Engine Build" }
        val crashLogIndex = populatedSnapshot.rows.indexOfFirst { it.label == "Local Crash & OOM Log" }
        assertEquals(engineBuildIndex - 1, crashLogIndex)

        val report = EngineDiagnosticsDialog.formatClipboardReport(populatedSnapshot)
        assertTrue(report.startsWith(populatedSnapshot.buildStamp))
        assertTrue(report.contains("Local Crash & OOM Log: [OOM/LMK]"))
        assertTrue(report.contains("Engine Build:"))
    }
}
