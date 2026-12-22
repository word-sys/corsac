// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.Locale

object FilenameSanitizer {
    const val MAX_FILENAME_LENGTH = 120
    const val DEFAULT_FILENAME = "download"

    private val RFC5987_REGEX = Regex(
        """filename\*\s*=\s*([^';\s]+)'[^']*'(?:"([^"]*)"|([^;\s]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val QUOTED_FILENAME_REGEX = Regex(
        """filename\s*=\s*"((?:\\.|[^"\\])*)"""",
        RegexOption.IGNORE_CASE,
    )
    private val UNQUOTED_FILENAME_REGEX = Regex(
        """filename\s*=\s*([^;\s"]+)""",
        RegexOption.IGNORE_CASE,
    )
    private val WINDOWS_RESERVED_CHARS = setOf('<', '>', ':', '"', '/', '\\', '|', '?', '*')
    private val BIDI_CONTROL_CHARS = setOf(
        '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069', '\uFEFF',
    )
    private val WINDOWS_DEVICE_NAMES = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )
    private val FALLBACK_EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "text/plain" to "txt",
        "text/html" to "html",
        "application/xhtml+xml" to "xhtml",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "application/zip" to "zip",
        "application/json" to "json",
        "application/x-xpinstall" to "xpi",
    )

    fun resolveFilename(
        url: String?,
        contentDisposition: String?,
        mimeType: String?,
    ): String {
        val fromHeader = parseContentDisposition(contentDisposition)
        val fromUrl = if (fromHeader == null) extractUrlFilename(url) else null
        val raw = fromHeader ?: fromUrl ?: DEFAULT_FILENAME
        return sanitize(raw, mimeType)
    }

    fun parseContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null

        RFC5987_REGEX.find(header)?.let { match ->
            val charsetName = match.groupValues[1].trim()
            val encodedValue = match.groupValues[2].ifEmpty { match.groupValues[3] }.trim()
            if (encodedValue.isNotEmpty()) {
                val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
                val decoded = percentDecodeBytes(encodedValue, charset)
                if (decoded.isNotBlank()) return decoded
            }
        }

        QUOTED_FILENAME_REGEX.find(header)?.let { match ->
            val raw = match.groupValues[1]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .trim()
            if (raw.isNotEmpty()) return raw
        }

        UNQUOTED_FILENAME_REGEX.find(header)?.let { match ->
            val raw = match.groupValues[1].trim()
            if (raw.isNotEmpty()) return raw
        }

        return null
    }

    fun sanitize(rawName: String, mimeType: String? = null): String {
        val normalizedSeparators = rawName.replace('\\', '/')
        var name = normalizedSeparators.substringAfterLast('/')
        name = name.replace("../", "")

        val cleanedBuilder = StringBuilder(name.length)
        for (ch in name) {
            val code = ch.code
            if (code in 0x00..0x1F || code == 0x7F) continue
            if (ch in BIDI_CONTROL_CHARS) continue
            if (ch in WINDOWS_RESERVED_CHARS) {
                cleanedBuilder.append('_')
            } else {
                cleanedBuilder.append(ch)
            }
        }
        var cleaned = cleanedBuilder.toString().trim()
        cleaned = cleaned.trimStart('.').trim().trimEnd('.').trim()

        if (cleaned.isEmpty()) {
            cleaned = DEFAULT_FILENAME
        }

        val (baseBeforeGuard, extBeforeGuard) = splitExtension(cleaned)
        if (baseBeforeGuard.uppercase(Locale.ROOT) in WINDOWS_DEVICE_NAMES) {
            cleaned = if (extBeforeGuard.isNotEmpty()) {
                "${baseBeforeGuard}_.$extBeforeGuard"
            } else {
                "${baseBeforeGuard}_"
            }
        }

        var (base, ext) = splitExtension(cleaned)
        if (ext.isEmpty()) {
            val inferred = inferExtension(mimeType)
            if (inferred != null) {
                ext = inferred
            }
        }

        return assembleWithMaxLength(base, ext, MAX_FILENAME_LENGTH)
    }

    fun uniqueFile(directory: File, filename: String): File {
        val sanitized = sanitize(filename)
        var candidate = File(directory, sanitized)
        if (!candidate.exists()) return candidate

        val (base, ext) = splitExtension(sanitized)
        var index = 1
        while (index < 10_000) {
            val suffix = " ($index)"
            val extPart = if (ext.isNotEmpty()) ".$ext" else ""
            val maxBaseLen = (MAX_FILENAME_LENGTH - suffix.length - extPart.length).coerceAtLeast(1)
            val truncatedBase = base.take(maxBaseLen).trimEnd('.').ifEmpty { DEFAULT_FILENAME.take(maxBaseLen) }
            candidate = File(directory, "$truncatedBase$suffix$extPart")
            if (!candidate.exists()) return candidate
            index += 1
        }
        return File(directory, "${System.currentTimeMillis()}_${sanitized.takeLast(64)}")
    }

    private fun extractUrlFilename(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("data:") || lower.startsWith("blob:")) return null
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val path = parsed.encodedPath ?: return null
        val lastSegment = path.trimEnd('/').substringAfterLast('/')
        if (lastSegment.isEmpty()) return null
        val decoded = percentDecodeBytes(lastSegment, Charsets.UTF_8).trim()
        return decoded.takeIf { it.isNotEmpty() && it != "." && it != ".." }
    }

    private fun inferExtension(mimeType: String?): String? {
        val normalized = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }
            ?: return null
        val mapped = runCatching {
            MimeTypeMap.getSingleton()?.getExtensionFromMimeType(normalized)
        }.getOrNull()
        return mapped?.takeIf { it.isNotBlank() } ?: FALLBACK_EXTENSIONS[normalized]
    }

    private fun splitExtension(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.lastIndex) return name to ""
        val ext = name.substring(dot + 1)
        if (ext.length > 16 || ext.contains(' ')) return name to ""
        return name.substring(0, dot) to ext
    }

    private fun assembleWithMaxLength(base: String, ext: String, maxLen: Int): String {
        val safeBase = base.ifEmpty { DEFAULT_FILENAME }
        if (ext.isEmpty()) {
            return safeBase.take(maxLen).trimEnd('.').ifEmpty { DEFAULT_FILENAME.take(maxLen) }
        }
        val extPart = ".$ext"
        if (safeBase.length + extPart.length <= maxLen) {
            return "$safeBase$extPart"
        }
        val maxBaseLen = (maxLen - extPart.length).coerceAtLeast(1)
        val trimmedBase = safeBase.take(maxBaseLen).trimEnd('.').ifEmpty { DEFAULT_FILENAME.take(maxBaseLen) }
        return "$trimmedBase$extPart".take(maxLen)
    }

    private fun percentDecodeBytes(input: String, charset: Charset): String {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = Character.digit(input[i + 1], 16)
                val lo = Character.digit(input[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) + lo)
                    i += 3
                    continue
                }
            }
            val bytes = ch.toString().toByteArray(charset)
            out.write(bytes, 0, bytes.size)
            i += 1
        }
        return String(out.toByteArray(), charset)
    }
}
