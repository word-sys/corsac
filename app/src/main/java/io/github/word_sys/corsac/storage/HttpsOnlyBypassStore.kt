// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import java.net.URI
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory tracker for session-scoped HTTPS-Only HTTP bypass exceptions.
 * Normal and private sets stay strictly isolated and never touch disk.
 */
class HttpsOnlyBypassStore {
    private val normalHosts: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val privateHosts: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    fun recordBypass(urlOrHost: String?, isPrivate: Boolean): String? {
        val host = normalizeHost(urlOrHost) ?: return null
        targetSet(isPrivate).add(host)
        return host
    }

    fun isBypassed(urlOrHost: String?, isPrivate: Boolean): Boolean {
        val host = normalizeHost(urlOrHost) ?: return false
        return targetSet(isPrivate).contains(host)
    }

    fun removeBypass(urlOrHost: String?, isPrivate: Boolean): Boolean {
        val host = normalizeHost(urlOrHost) ?: return false
        return targetSet(isPrivate).remove(host)
    }

    fun clearPrivate() {
        privateHosts.clear()
    }

    fun clearHost(urlOrHost: String?) {
        val host = normalizeHost(urlOrHost) ?: return
        normalHosts.remove(host)
        privateHosts.remove(host)
    }

    fun clearAll() {
        normalHosts.clear()
        privateHosts.clear()
    }

    fun snapshot(isPrivate: Boolean): Set<String> =
        targetSet(isPrivate).toSet()

    private fun targetSet(isPrivate: Boolean): MutableSet<String> =
        if (isPrivate) privateHosts else normalHosts

    companion object {
        private val BARE_HOST_REGEX =
            Regex("^(?:\\[[0-9a-fA-F:]+]|[a-zA-Z0-9.-]+)(?::[0-9]{1,5})?$")

        fun isHttpsOnlyActive(httpsOnlyMode: String, isPrivate: Boolean): Boolean =
            when (httpsOnlyMode) {
                CorsacPreferences.HTTPS_ONLY_ALWAYS -> true
                CorsacPreferences.HTTPS_ONLY_PRIVATE -> isPrivate
                else -> false
            }

        fun isHttpUrl(url: String?): Boolean {
            val trimmed = url?.trim().orEmpty()
            if (!trimmed.startsWith("http://", ignoreCase = true)) return false
            return normalizeHost(trimmed) != null
        }

        fun normalizeHost(urlOrHost: String?): String? {
            val trimmed = urlOrHost?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null

            val rawHost = if (trimmed.contains("://")) {
                val parsed = runCatching { URI(trimmed) }.getOrNull() ?: return null
                val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
                if (scheme != "http" && scheme != "https") return null
                parsed.host ?: return null
            } else {
                if (trimmed.contains('/')) return null
                if (!BARE_HOST_REGEX.matches(trimmed)) return null
                if (trimmed.startsWith("[")) {
                    trimmed.substringBefore(']') + "]"
                } else {
                    trimmed.substringBefore(':')
                }
            }

            val normalized = rawHost.trim().lowercase(Locale.ROOT)
                .removePrefix("[")
                .removeSuffix("]")
                .trimEnd('.')
            return normalized.takeIf { it.isNotEmpty() }
        }
    }
}
