// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.app.Application
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class FilenameSanitizerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesRfc5987Utf8FilenameAndPrefersItOverFallbackFilename() {
        val header = "attachment; filename=\"fallback.pdf\"; " +
            "filename*=UTF-8''%E2%82%AC%20rates+2026%20r%C3%A9sum%C3%A9.pdf"
        val resolved = FilenameSanitizer.resolveFilename(
            url = "https://example.com/file?id=1",
            contentDisposition = header,
            mimeType = "application/pdf",
        )
        assertEquals("€ rates+2026 résumé.pdf", resolved)
    }

    @Test
    fun parsesQuotedAndUnquotedContentDispositionFilename() {
        val quoted = "attachment; filename=\"report \\\"final\\\".txt\""
        val unquoted = "attachment; filename=notes_v2.json"

        assertEquals(
            "report _final_.txt",
            FilenameSanitizer.resolveFilename(null, quoted, "text/plain"),
        )
        assertEquals(
            "notes_v2.json",
            FilenameSanitizer.resolveFilename(null, unquoted, "application/json"),
        )
    }

    @Test
    fun fallsBackToUrlLastPathSegmentAndInfersExtensionFromMimeType() {
        val withExt = FilenameSanitizer.resolveFilename(
            url = "https://example.com/assets/archive%20one.zip?token=abc",
            contentDisposition = null,
            mimeType = "application/octet-stream",
        )
        val withoutExt = FilenameSanitizer.resolveFilename(
            url = "https://example.com/export/invoice?id=42",
            contentDisposition = null,
            mimeType = "application/pdf",
        )

        assertEquals("archive one.zip", withExt)
        assertEquals("invoice.pdf", withoutExt)
    }

    @Test
    fun stripsPathTraversalLeadingDotsControlCharsAndWindowsReservedChars() {
        val dirty = "../../..\\.hidden\u0000\u001F\u202E<file:name>?*.txt."
        val sanitized = FilenameSanitizer.sanitize(dirty, mimeType = "text/plain")

        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains('/'))
        assertFalse(sanitized.contains('\\'))
        assertFalse(sanitized.contains('\u0000'))
        assertFalse(sanitized.contains('\u202E'))
        assertFalse(sanitized.startsWith('.'))
        assertTrue(sanitized.endsWith(".txt"))
        assertEquals("hidden_file_name___.txt", sanitized)
    }

    @Test
    fun enforces120CharLimitWhilePreservingExtension() {
        val longBase = "a".repeat(180)
        val sanitized = FilenameSanitizer.sanitize("$longBase.pdf", mimeType = "application/pdf")

        assertEquals(FilenameSanitizer.MAX_FILENAME_LENGTH, sanitized.length)
        assertTrue(sanitized.endsWith(".pdf"))
    }

    @Test
    fun handlesDataBlobBlankUrlsAndWindowsDeviceNamesSafely() {
        assertEquals(
            "download.png",
            FilenameSanitizer.resolveFilename("data:image/png;base64,AAAA", null, "image/png"),
        )
        assertEquals(
            "download.zip",
            FilenameSanitizer.resolveFilename("blob:https://example.com/1234", null, "application/zip"),
        )
        assertEquals(
            "download",
            FilenameSanitizer.resolveFilename("", null, "application/octet-stream"),
        )
        assertEquals(
            "CON_.txt",
            FilenameSanitizer.sanitize("CON.txt", mimeType = "text/plain"),
        )
        assertEquals(
            "nul_",
            FilenameSanitizer.sanitize("nul", mimeType = null),
        )
    }

    @Test
    fun uniqueFileAppendsNumberedSuffixOnCollision() {
        val dir = tempFolder.newFolder("downloads")
        File(dir, "report.pdf").writeText("one")
        val first = FilenameSanitizer.uniqueFile(dir, "report.pdf")
        assertEquals("report (1).pdf", first.name)

        first.writeText("two")
        val second = FilenameSanitizer.uniqueFile(dir, "report.pdf")
        assertEquals("report (2).pdf", second.name)
    }
}
