// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import java.util.Locale

object UrlTrackingSanitizer {
    data class SanitizeResult(
        val url: String,
        val removedCount: Int,
    )

    private val TRACKING_PREFIXES = arrayOf("utm_", "mtm_", "pk_")

    private val GLOBAL_TRACKING_PARAMS: Set<String> = setOf(
        "fbclid",
        "gclid",
        "dclid",
        "gbraid",
        "wbraid",
        "gclsrc",
        "msclkid",
        "yclid",
        "mc_eid",
        "mc_cid",
        "oly_enc_id",
        "oly_anon_id",
        "_hsenc",
        "_hsmi",
        "mkt_tok",
        "igshid",
        "igsh",
        "twclid",
        "ttclid",
        "vero_id",
        "s_cid",
        "wickedid",
        "rb_clickid",
        "ref_src",
        "ref_url",
        "spm",
        "_openstat",
        "srsltid",
    )

    private val SI_PARAM_DOMAINS = arrayOf(
        "youtube.com",
        "youtu.be",
        "spotify.com",
    )

    fun sanitize(rawUrl: String): String = sanitizeWithResult(rawUrl).url

    fun hasTrackingParams(rawUrl: String): Boolean = sanitizeWithResult(rawUrl).removedCount > 0

    fun sanitizeWithResult(rawUrl: String): SanitizeResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return SanitizeResult(trimmed, 0)

        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return SanitizeResult(trimmed, 0)
        val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return SanitizeResult(trimmed, 0)

        val hashIdx = trimmed.indexOf('#')
        val withoutFragment = if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
        val fragment = if (hashIdx >= 0) trimmed.substring(hashIdx) else ""

        val queryIdx = withoutFragment.indexOf('?')
        if (queryIdx < 0) return SanitizeResult(trimmed, 0)

        val base = withoutFragment.substring(0, queryIdx)
        val query = withoutFragment.substring(queryIdx + 1)
        if (query.isEmpty()) return SanitizeResult(trimmed, 0)

        val host = extractHost(trimmed, schemeEnd + 3)
        val stripSi = shouldStripSiForHost(host)

        val parts = query.split('&')
        val kept = ArrayList<String>(parts.size)
        var removed = 0

        for (part in parts) {
            if (part.isEmpty()) {
                kept.add(part)
                continue
            }
            val eqIdx = part.indexOf('=')
            val key = (if (eqIdx >= 0) part.substring(0, eqIdx) else part).lowercase(Locale.ROOT)
            if (isTrackingParam(key, stripSi)) {
                removed += 1
            } else {
                kept.add(part)
            }
        }

        if (removed == 0) return SanitizeResult(trimmed, 0)
        val cleaned = if (kept.isEmpty()) {
            "$base$fragment"
        } else {
            "$base?${kept.joinToString("&")}$fragment"
        }
        return SanitizeResult(cleaned, removed)
    }

    private fun isTrackingParam(key: String, stripSi: Boolean): Boolean {
        if (key in GLOBAL_TRACKING_PARAMS) return true
        if (stripSi && key == "si") return true
        for (prefix in TRACKING_PREFIXES) {
            if (key.startsWith(prefix)) return true
        }
        return false
    }

    private fun extractHost(url: String, authorityStart: Int): String {
        var end = url.length
        for (i in authorityStart until url.length) {
            val ch = url[i]
            if (ch == '/' || ch == '?' || ch == '#') {
                end = i
                break
            }
        }
        var authority = url.substring(authorityStart, end)
        val atIdx = authority.lastIndexOf('@')
        if (atIdx >= 0) authority = authority.substring(atIdx + 1)
        val colonIdx = if (authority.startsWith("[")) {
            val closeBracket = authority.indexOf(']')
            if (closeBracket >= 0) authority.indexOf(':', closeBracket) else -1
        } else {
            authority.indexOf(':')
        }
        if (colonIdx >= 0) authority = authority.substring(0, colonIdx)
        return authority.lowercase(Locale.ROOT)
    }

    private fun shouldStripSiForHost(host: String): Boolean {
        if (host.isEmpty()) return false
        for (domain in SI_PARAM_DOMAINS) {
            if (host == domain || host.endsWith(".$domain")) return true
        }
        return false
    }
}
