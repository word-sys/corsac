// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import java.net.IDN
import java.util.Locale

object IdnUrlGuard {
    enum class Reason {
        NONE,
        MIXED_SCRIPTS,
        WHOLE_SCRIPT_CONFUSABLE,
        SUSPICIOUS_CHARACTER,
        INVALID_PUNYCODE,
    }

    data class IdnInspection(
        val originalHost: String,
        val asciiHost: String,
        val unicodeHost: String,
        val isSuspicious: Boolean,
        val reason: Reason,
    )

    private enum class ScriptBucket {
        COMMON,
        LATIN,
        CYRILLIC,
        GREEK,
        CJK,
        ARABIC,
        HEBREW,
        DEVANAGARI,
        OTHER,
    }

    private val DANGEROUS_EXTENSIONS = setOf(
        "apk",
        "apks",
        "xapk",
        "dex",
        "sh",
        "jar",
    )

    private val DANGEROUS_MIME_TYPES = setOf(
        "application/vnd.android.package-archive",
        "application/x-sh",
        "text/x-shellscript",
        "application/x-shellscript",
        "application/java-archive",
        "application/x-java-archive",
        "application/vnd.android.dex",
        "application/x-dex",
    )

    // Latin-lookalike Cyrillic letters (lowercase + uppercase).
    private val CYRILLIC_CONFUSABLES = setOf(
        0x0430, 0x0410, // а А
        0x0441, 0x0421, // с С
        0x0501, 0x0500, // ԁ Ԁ
        0x0435, 0x0415, // е Е
        0x04BB, 0x04BA, // һ Һ
        0x0456, 0x0406, // і І
        0x0458, 0x0408, // ј Ј
        0x04CF, 0x04C0, // ӏ Ӏ
        0x043E, 0x041E, // о О
        0x0440, 0x0420, // р Р
        0x051B, 0x051A, // ԛ Ԛ
        0x0455, 0x0405, // ѕ Ѕ
        0x0475, 0x0474, // ѵ Ѵ
        0x051D, 0x051C, // ԝ Ԝ
        0x0445, 0x0425, // х Х
        0x0443, 0x0423, // у У
    )

    // Latin-lookalike Greek letters (lowercase + uppercase).
    private val GREEK_CONFUSABLES = setOf(
        0x03B1, 0x0391, // α Α
        0x03B2, 0x0392, // β Β
        0x03B5, 0x0395, // ε Ε
        0x03B9, 0x0399, // ι Ι
        0x03BA, 0x039A, // κ Κ
        0x03BD, 0x039D, // ν Ν
        0x03BF, 0x039F, // ο Ο
        0x03C1, 0x03A1, // ρ Ρ
        0x03C4, 0x03A4, // τ Τ
        0x03C5, 0x03A5, // υ Υ
        0x03C7, 0x03A7, // χ Χ
    )

    private val LATIN_CJK_PAIR = setOf(ScriptBucket.LATIN, ScriptBucket.CJK)

    fun inspectUrl(url: String?): IdnInspection? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        val host = extractHost(trimmed.substring(schemeEnd + 3)) ?: return null
        return inspectHost(host)
    }

    fun inspectHost(rawHost: String?): IdnInspection {
        val original = rawHost?.trim().orEmpty()
        val normalized = original.trimEnd('.')
        if (normalized.isEmpty()) {
            return IdnInspection(original, normalized, normalized, false, Reason.NONE)
        }
        if (isIpLiteral(normalized)) {
            return IdnInspection(original, normalized, normalized, false, Reason.NONE)
        }

        val lower = normalized.lowercase(Locale.ROOT)
        val hasNonAscii = lower.any { it.code > 0x7F }
        val hasPunycode = lower.split('.').any { it.startsWith("xn--") }
        if (!hasNonAscii && !hasPunycode) {
            return IdnInspection(original, lower, lower, false, Reason.NONE)
        }

        val asciiHost = runCatching {
            IDN.toASCII(normalized, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT)
        }.getOrElse {
            return IdnInspection(original, lower, lower, true, Reason.INVALID_PUNYCODE)
        }

        val unicodeHost = runCatching {
            IDN.toUnicode(asciiHost, IDN.ALLOW_UNASSIGNED)
        }.getOrElse {
            return IdnInspection(original, asciiHost, asciiHost, true, Reason.INVALID_PUNYCODE)
        }

        val labels = unicodeHost.split('.')
        for (label in labels) {
            if (label.isEmpty()) continue
            if (label.startsWith("xn--")) {
                return IdnInspection(original, asciiHost, unicodeHost, true, Reason.INVALID_PUNYCODE)
            }
            val reason = inspectLabel(label)
            if (reason != Reason.NONE) {
                return IdnInspection(original, asciiHost, unicodeHost, true, reason)
            }
        }
        return IdnInspection(original, asciiHost, unicodeHost, false, Reason.NONE)
    }

    fun isDangerousDownload(filename: String?, mimeType: String?): Boolean {
        val normalizedMime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
        if (!normalizedMime.isNullOrEmpty() && normalizedMime in DANGEROUS_MIME_TYPES) {
            return true
        }
        val cleanedName = filename?.trim()?.trimEnd('.') ?: return false
        val lastDot = cleanedName.lastIndexOf('.')
        if (lastDot < 0 || lastDot == cleanedName.lastIndex) return false
        val ext = cleanedName.substring(lastDot + 1).lowercase(Locale.ROOT)
        return ext in DANGEROUS_EXTENSIONS
    }

    private fun inspectLabel(label: String): Reason {
        val scripts = HashSet<ScriptBucket>(4)
        var letterCount = 0
        var cyrillicConfusableCount = 0
        var greekConfusableCount = 0
        var index = 0
        while (index < label.length) {
            val cp = label.codePointAt(index)
            index += Character.charCount(cp)
            if (isSuspiciousInvisibleOrBidi(cp)) {
                return Reason.SUSPICIOUS_CHARACTER
            }
            val bucket = classifyScript(cp)
            if (bucket != ScriptBucket.COMMON) {
                scripts.add(bucket)
            }
            when (bucket) {
                ScriptBucket.CYRILLIC -> {
                    if (Character.isLetter(cp)) {
                        letterCount++
                        if (cp in CYRILLIC_CONFUSABLES) cyrillicConfusableCount++
                    }
                }
                ScriptBucket.GREEK -> {
                    if (Character.isLetter(cp)) {
                        letterCount++
                        if (cp in GREEK_CONFUSABLES) greekConfusableCount++
                    }
                }
                else -> Unit
            }
        }

        if (scripts.size > 1 && scripts != LATIN_CJK_PAIR) {
            return Reason.MIXED_SCRIPTS
        }
        if (scripts.size == 1 && letterCount > 0) {
            when (scripts.first()) {
                ScriptBucket.CYRILLIC -> if (cyrillicConfusableCount == letterCount) {
                    return Reason.WHOLE_SCRIPT_CONFUSABLE
                }
                ScriptBucket.GREEK -> if (greekConfusableCount == letterCount) {
                    return Reason.WHOLE_SCRIPT_CONFUSABLE
                }
                else -> Unit
            }
        }
        return Reason.NONE
    }

    // Explicit code-point ranges keep API 23 compatibility (Character.UnicodeScript is API 24+).
    private fun classifyScript(cp: Int): ScriptBucket = when (cp) {
        in 0x0000..0x0040,
        in 0x005B..0x0060,
        in 0x007B..0x007F,
        in 0x00A0..0x00BF,
        in 0x2000..0x206F,
        in 0x3000..0x303F,
        -> ScriptBucket.COMMON

        in 0x0041..0x005A,
        in 0x0061..0x007A,
        in 0x00C0..0x024F,
        in 0x0250..0x02AF,
        in 0x1D00..0x1D7F,
        in 0x1D80..0x1DBF,
        in 0x1E00..0x1EFF,
        in 0x2C60..0x2C7F,
        in 0xA720..0xA7FF,
        in 0xAB30..0xAB6F,
        -> ScriptBucket.LATIN

        in 0x0370..0x03FF,
        in 0x1F00..0x1FFF,
        -> ScriptBucket.GREEK

        in 0x0400..0x04FF,
        in 0x0500..0x052F,
        in 0x2DE0..0x2DFF,
        in 0xA640..0xA69F,
        -> ScriptBucket.CYRILLIC

        in 0x0590..0x05FF -> ScriptBucket.HEBREW

        in 0x0600..0x06FF,
        in 0x0750..0x077F,
        in 0x08A0..0x08FF,
        -> ScriptBucket.ARABIC

        in 0x0900..0x097F -> ScriptBucket.DEVANAGARI

        in 0x3040..0x30FF,
        in 0x31F0..0x31FF,
        in 0x3400..0x4DBF,
        in 0x4E00..0x9FFF,
        in 0xAC00..0xD7AF,
        in 0xF900..0xFAFF,
        in 0x20000..0x2A6DF,
        -> ScriptBucket.CJK

        else -> ScriptBucket.OTHER
    }

    private fun isSuspiciousInvisibleOrBidi(cp: Int): Boolean =
        cp == 0x00AD ||
            cp in 0x200B..0x200F ||
            cp in 0x202A..0x202E ||
            cp in 0x2060..0x206F ||
            cp == 0xFEFF

    private fun extractHost(afterScheme: String): String? {
        val endIndex = afterScheme.indexOfAny(charArrayOf('/', '?', '#'))
        val authority = if (endIndex >= 0) afterScheme.substring(0, endIndex) else afterScheme
        if (authority.isEmpty()) return null
        val atIndex = authority.lastIndexOf('@')
        val hostPort = if (atIndex >= 0) authority.substring(atIndex + 1) else authority
        if (hostPort.isEmpty()) return null
        return if (hostPort.startsWith('[')) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket > 1) hostPort.substring(1, closeBracket) else null
        } else {
            val colonIndex = hostPort.indexOf(':')
            if (colonIndex >= 0) hostPort.substring(0, colonIndex) else hostPort
        }
    }

    private fun isIpLiteral(host: String): Boolean {
        if (host.contains(':')) return true
        return host.all { it.isDigit() || it == '.' }
    }
}
