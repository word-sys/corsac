// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import java.net.URLEncoder
import java.util.Locale

object UrlClassifier {
    const val DEFAULT_SEARCH_TEMPLATE = "https://duckduckgo.com/?q=%s"

    private val EXPLICIT_DIRECT_SCHEMES = listOf("about:", "resource:", "file:", "moz-extension:")
    private val IPV6_AUTHORITY_REGEX = Regex("^\\[[0-9a-fA-F:.]+](?::([0-9]{1,5}))?$")
    private val HOST_LABEL_REGEX = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$")
    private val TLD_REGEX = Regex("^(?:[a-zA-Z]{2,63}|xn--[a-zA-Z0-9-]{2,})$")

    sealed class Classification {
        data class Url(val url: String) : Classification()
        data class Search(val query: String, val url: String) : Classification()
    }

    fun classify(
        rawInput: String,
        searchTemplate: String = DEFAULT_SEARCH_TEMPLATE,
    ): Classification {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            return Classification.Search("", buildSearchUrl("", searchTemplate))
        }

        val lower = input.lowercase(Locale.ROOT)
        if (lower.startsWith("data:") || lower.startsWith("view-source:")) {
            return Classification.Url(input)
        }

        val hasWhitespace = input.any { it.isWhitespace() }
        if (!hasWhitespace) {
            if (EXPLICIT_DIRECT_SCHEMES.any { lower.startsWith(it) }) {
                return Classification.Url(input)
            }
            if ((lower.startsWith("http://") && input.length > 7) ||
                (lower.startsWith("https://") && input.length > 8)
            ) {
                return Classification.Url(input)
            }
        } else {
            return Classification.Search(input, buildSearchUrl(input, searchTemplate))
        }

        val authority = input
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')

        val ipv6Match = IPV6_AUTHORITY_REGEX.matchEntire(authority)
        if (ipv6Match != null) {
            val portStr = ipv6Match.groupValues[1]
            if (portStr.isEmpty() || parseValidPort(portStr) != null) {
                return Classification.Url("http://$input")
            }
            return Classification.Search(input, buildSearchUrl(input, searchTemplate))
        }

        val colonIndex = authority.indexOf(':')
        val hostPart: String
        val port: Int?
        if (colonIndex >= 0) {
            if (authority.indexOf(':', colonIndex + 1) >= 0) {
                return Classification.Search(input, buildSearchUrl(input, searchTemplate))
            }
            hostPart = authority.substring(0, colonIndex)
            port = parseValidPort(authority.substring(colonIndex + 1))
                ?: return Classification.Search(input, buildSearchUrl(input, searchTemplate))
        } else {
            hostPart = authority
            port = null
        }

        if (hostPart.equals("localhost", ignoreCase = true)) {
            return Classification.Url("http://$input")
        }

        if (isValidIpv4(hostPart)) {
            return Classification.Url("http://$input")
        }

        if (port != null && isValidHostname(hostPart)) {
            val scheme = if (port == 443) "https" else "http"
            return Classification.Url("$scheme://$input")
        }

        if (isBareDomain(hostPart)) {
            return Classification.Url("https://$input")
        }

        return Classification.Search(input, buildSearchUrl(input, searchTemplate))
    }

    fun buildSearchUrl(
        query: String,
        searchTemplate: String = DEFAULT_SEARCH_TEMPLATE,
    ): String {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return searchTemplate.replace("%s", encoded)
    }

    fun formatDisplayUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty() ||
            trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("about:newtab", ignoreCase = true)
        ) {
            return ""
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        val withoutScheme = when {
            lower.startsWith("https://") -> trimmed.substring(8)
            lower.startsWith("http://") -> trimmed.substring(7)
            else -> return trimmed
        }
        return withoutScheme.trimEnd('/')
    }

    private fun parseValidPort(portStr: String): Int? {
        if (portStr.isEmpty() || portStr.any { !it.isDigit() }) return null
        val port = portStr.toIntOrNull() ?: return null
        return if (port in 1..65535) port else null
    }

    private fun isValidIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || part.any { !it.isDigit() }) {
                false
            } else {
                val value = part.toIntOrNull() ?: return@all false
                value in 0..255
            }
        }
    }

    private fun isValidHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        return host.split('.').all { HOST_LABEL_REGEX.matches(it) }
    }

    private fun isBareDomain(host: String): Boolean {
        if (!host.contains('.') || host.startsWith('.') || host.endsWith('.')) return false
        if (!isValidHostname(host)) return false
        val tld = host.substringAfterLast('.')
        return TLD_REGEX.matches(tld)
    }
}
