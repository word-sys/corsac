// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

object LocalCrashInspector {
    data class CrashEntry(
        val timestampMs: Long,
        val source: String,
        val kind: String,
        val summary: String,
    )

    const val PREFS_NAME = "corsac_local_crash_ring"
    const val KEY_ENTRIES = "entries"
    const val MAX_RING_ENTRIES = 5
    const val MAX_SUMMARY_LENGTH = 240
    const val SOURCE_JVM = "jvm"
    const val SOURCE_EXIT_INFO = "exit_info"

    // Numeric constants match android.app.ApplicationExitInfo (API 30+).
    const val REASON_LOW_MEMORY = 3
    const val REASON_CRASH = 4
    const val REASON_CRASH_NATIVE = 5
    const val REASON_ANR = 6
    const val REASON_EXCESSIVE_RESOURCE_USAGE = 9

    private val handlerInstalled = AtomicBoolean(false)

    private val URL_REGEX = Regex(
        pattern = """\b(?:https?|ftp|file|content|wss?)://\S+|\bdata:\S+""",
        option = RegexOption.IGNORE_CASE,
    )
    private val BEARER_REGEX = Regex(
        pattern = """\bBearer\s+[A-Za-z0-9._~+/=-]+""",
        option = RegexOption.IGNORE_CASE,
    )
    private val SECRET_KV_REGEX = Regex(
        pattern = """\b(authorization|token|access_token|refresh_token|id_token|secret|password|passwd|cookie|set-cookie|api[_-]?key|session[_-]?id)(\s*[:=]\s*)("[^"]*"|'[^']*'|[^\s,;&]+)""",
        option = RegexOption.IGNORE_CASE,
    )
    private val EMAIL_REGEX = Regex(
        pattern = """[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""",
    )
    private val HEX_TOKEN_REGEX = Regex(
        pattern = """\b[0-9a-fA-F]{24,}\b""",
    )
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun sanitizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var cleaned = URL_REGEX.replace(raw, "<url>")
        cleaned = BEARER_REGEX.replace(cleaned, "Bearer <redacted>")
        cleaned = SECRET_KV_REGEX.replace(cleaned) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}<redacted>"
        }
        cleaned = EMAIL_REGEX.replace(cleaned, "<email>")
        cleaned = HEX_TOKEN_REGEX.replace(cleaned, "<token>")
        cleaned = WHITESPACE_REGEX.replace(cleaned, " ").trim()
        return if (cleaned.length <= MAX_SUMMARY_LENGTH) {
            cleaned
        } else {
            cleaned.take(MAX_SUMMARY_LENGTH - 3) + "..."
        }
    }

    fun installUncaughtExceptionHandler(context: Context) {
        if (!handlerInstalled.compareAndSet(false, true)) return
        val appContext = context.applicationContext ?: context
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                runCatching {
                    recordJvmException(
                        context = appContext,
                        threadName = thread.name,
                        throwable = throwable,
                    )
                }
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun recordJvmException(
        context: Context,
        threadName: String?,
        throwable: Throwable,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val typeName = throwable.javaClass.simpleName.ifBlank { throwable.javaClass.name }
        val sanitizedMessage = sanitizeText(throwable.message)
        val sanitizedThread = sanitizeText(threadName).ifBlank { "unknown" }
        val detail = if (sanitizedMessage.isNotEmpty()) {
            "$typeName on $sanitizedThread: $sanitizedMessage"
        } else {
            "$typeName on $sanitizedThread"
        }
        val entry = CrashEntry(
            timestampMs = nowMs,
            source = SOURCE_JVM,
            kind = "JVM_CRASH",
            summary = sanitizeText(detail),
        )
        val updated = (listOf(entry) + readJvmCrashEntries(context))
            .sortedByDescending { it.timestampMs }
            .take(MAX_RING_ENTRIES)
        writeJvmCrashEntries(context, updated)
    }

    fun readJvmCrashEntries(context: Context): List<CrashEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val timestampMs = obj.optLong("timestampMs", 0L)
                    val source = obj.optString("source", SOURCE_JVM).ifBlank { SOURCE_JVM }
                    val kind = obj.optString("kind", "JVM_CRASH").ifBlank { "JVM_CRASH" }
                    val summary = sanitizeText(obj.optString("summary", ""))
                    if (summary.isNotEmpty()) {
                        add(CrashEntry(timestampMs, source, kind, summary))
                    }
                }
            }.sortedByDescending { it.timestampMs }.take(MAX_RING_ENTRIES)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ENTRIES)
            .apply()
    }

    fun mapExitReasonCode(reason: Int): String? = when (reason) {
        REASON_LOW_MEMORY -> "OOM/LMK"
        REASON_CRASH -> "CRASH"
        REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        REASON_ANR -> "ANR"
        REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE"
        else -> null
    }

    fun buildExitReasonEntry(
        timestampMs: Long,
        reasonCode: Int,
        processName: String?,
        description: String?,
        pssKb: Long = 0L,
    ): CrashEntry? {
        val kind = mapExitReasonCode(reasonCode) ?: return null
        val sanitizedProcess = sanitizeText(processName)
        val sanitizedDescription = sanitizeText(description)
        val parts = ArrayList<String>(3)
        if (sanitizedProcess.isNotEmpty()) {
            parts.add(sanitizedProcess)
        }
        if (pssKb > 0L) {
            parts.add("${pssKb / 1024L} MiB PSS")
        }
        if (sanitizedDescription.isNotEmpty()) {
            parts.add(sanitizedDescription)
        }
        val summary = if (parts.isEmpty()) kind else sanitizeText(parts.joinToString(" · "))
        return CrashEntry(
            timestampMs = timestampMs,
            source = SOURCE_EXIT_INFO,
            kind = kind,
            summary = summary,
        )
    }

    fun readHistoricalExitReasons(
        context: Context,
        maxResults: Int = MAX_RING_ENTRIES,
    ): List<CrashEntry> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || maxResults <= 0) {
            return emptyList()
        }
        return readHistoricalExitReasonsApi30(context, maxResults)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun readHistoricalExitReasonsApi30(
        context: Context,
        maxResults: Int,
    ): List<CrashEntry> = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return emptyList()
        val queryLimit = (maxResults * 2).coerceAtLeast(maxResults)
        am.getHistoricalProcessExitReasons(context.packageName, 0, queryLimit)
            .mapNotNull { info ->
                buildExitReasonEntry(
                    timestampMs = info.timestamp,
                    reasonCode = info.reason,
                    processName = info.processName,
                    description = info.description,
                    pssKb = info.pss,
                )
            }
            .sortedByDescending { it.timestampMs }
            .take(maxResults)
    }.getOrDefault(emptyList())

    fun collectRecentEvents(
        context: Context,
        maxResults: Int = MAX_RING_ENTRIES,
    ): List<CrashEntry> {
        if (maxResults <= 0) return emptyList()
        val combined = ArrayList<CrashEntry>(maxResults * 2)
        combined.addAll(readHistoricalExitReasons(context, maxResults))
        combined.addAll(readJvmCrashEntries(context))
        return combined.sortedByDescending { it.timestampMs }.take(maxResults)
    }

    fun formatSummary(entries: List<CrashEntry>): String {
        if (entries.isEmpty()) return "None recorded"
        return entries.joinToString(separator = "\n") { entry ->
            "[${entry.kind}] ${entry.summary} (${formatUtcTimestamp(entry.timestampMs)})"
        }
    }

    private fun writeJvmCrashEntries(context: Context, entries: List<CrashEntry>) {
        val array = JSONArray()
        for (entry in entries.take(MAX_RING_ENTRIES)) {
            val obj = JSONObject()
                .put("timestampMs", entry.timestampMs)
                .put("source", entry.source)
                .put("kind", entry.kind)
                .put("summary", entry.summary)
            array.put(obj)
        }
        // commit() synchronously so JVM crashes persist before process termination.
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, array.toString())
            .commit()
    }

    private fun formatUtcTimestamp(timestampMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        formatter.timeZone = TimeZone.getTimeZone("UTC")
        return formatter.format(Date(timestampMs))
    }
}
