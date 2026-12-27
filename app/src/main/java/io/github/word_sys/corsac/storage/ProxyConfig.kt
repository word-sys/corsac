// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import java.util.LinkedHashSet
import java.util.Locale

data class ProxyConfig(
    val mode: String = MODE_SYSTEM,
    val host: String = "",
    val port: Int = 0,
    val noProxyFor: String = "",
) {
    val isActive: Boolean
        get() = effectiveEndpoint() != null

    fun effectiveEndpoint(): Pair<String, Int>? = when (mode) {
        MODE_ORBOT -> ORBOT_HOST to ORBOT_PORT
        MODE_SOCKS5, MODE_HTTP -> {
            val validHost = normalizeHost(host)
            if (validHost != null && port in MIN_PORT..MAX_PORT) validHost to port else null
        }
        else -> null
    }

    fun effectiveBypassList(): String {
        val cleaned = formatBypassList(noProxyFor)
        return if (mode == MODE_ORBOT && cleaned.isEmpty()) DEFAULT_ORBOT_BYPASS else cleaned
    }

    fun displayBadge(): String? = when (mode) {
        MODE_ORBOT -> "Orbot SOCKS5 ($ORBOT_HOST:$ORBOT_PORT)"
        MODE_SOCKS5 -> effectiveEndpoint()?.let { (h, p) -> "SOCKS5 ($h:$p)" }
        MODE_HTTP -> effectiveEndpoint()?.let { (h, p) -> "HTTP(S) ($h:$p)" }
        else -> null
    }

    companion object {
        const val MODE_SYSTEM = "system"
        const val MODE_ORBOT = "orbot"
        const val MODE_SOCKS5 = "socks5"
        const val MODE_HTTP = "http"

        const val ORBOT_HOST = "127.0.0.1"
        const val ORBOT_PORT = 9050
        const val DEFAULT_ORBOT_BYPASS = "localhost, 127.0.0.1"
        const val MIN_PORT = 1
        const val MAX_PORT = 65535

        val DIRECT = ProxyConfig()

        fun normalizeMode(raw: String?): String = when (raw) {
            MODE_ORBOT -> MODE_ORBOT
            MODE_SOCKS5 -> MODE_SOCKS5
            MODE_HTTP -> MODE_HTTP
            else -> MODE_SYSTEM
        }

        fun normalizeHost(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            if (trimmed.contains("://") || trimmed.contains('/')) return null
            for (ch in trimmed) {
                if (ch.isWhitespace() || ch == '"' || ch == '\'' || ch == '\\' || ch.code < 0x20 || ch.code == 0x7F) {
                    return null
                }
            }
            return trimmed.lowercase(Locale.ROOT)
        }

        fun parsePort(raw: String?): Int? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val parsed = trimmed.toIntOrNull() ?: return null
            return parsed.takeIf { it in MIN_PORT..MAX_PORT }
        }

        fun formatBypassList(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val seen = LinkedHashSet<String>()
            for (token in raw.split(',', ';', ' ', '\t', '\r', '\n')) {
                val cleaned = token.trim()
                    .replace("\"", "")
                    .replace("'", "")
                    .replace("\\", "")
                    .lowercase(Locale.ROOT)
                if (cleaned.isNotEmpty() && cleaned.none { it.code < 0x20 || it.code == 0x7F }) {
                    seen.add(cleaned)
                }
            }
            return seen.joinToString(", ")
        }
    }
}
