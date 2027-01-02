// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import java.util.Locale

object UrlHostNormalizer {
    private val AUTHORITY_TERMINATORS = charArrayOf('/', '?', '#')

    fun extractHost(url: String?): String {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        val schemeIdx = trimmed.indexOf("://")
        if (schemeIdx < 0) return ""
        val afterScheme = trimmed.substring(schemeIdx + 3)
        val endIdx = afterScheme.indexOfAny(AUTHORITY_TERMINATORS)
        val authority = if (endIdx >= 0) afterScheme.substring(0, endIdx) else afterScheme
        if (authority.isEmpty()) return ""
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return ""
        val host = if (hostPort.startsWith('[')) {
            val closeIdx = hostPort.indexOf(']')
            if (closeIdx < 0) return ""
            hostPort.substring(0, closeIdx + 1)
        } else {
            hostPort.substringBefore(':')
        }
        return host.lowercase(Locale.ROOT)
    }

    fun nextPrefixUpperBound(prefix: String): String {
        for (i in prefix.lastIndex downTo 0) {
            val ch = prefix[i]
            if (ch < '\uFFFF') {
                return prefix.substring(0, i) + (ch.code + 1).toChar()
            }
        }
        return "$prefix\uFFFF"
    }
}
