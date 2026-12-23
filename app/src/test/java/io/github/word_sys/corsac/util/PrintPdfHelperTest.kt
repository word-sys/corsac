// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintPdfHelperTest {

    @Test
    fun isExportableUrl_allowsWebAndData_blocksInternalHome() {
        assertTrue(PrintPdfHelper.isExportableUrl("https://example.com/article"))
        assertTrue(PrintPdfHelper.isExportableUrl("http://example.com"))
        assertTrue(PrintPdfHelper.isExportableUrl("data:text/html,<h1>Reader</h1>"))
        assertFalse(PrintPdfHelper.isExportableUrl(null))
        assertFalse(PrintPdfHelper.isExportableUrl(""))
        assertFalse(PrintPdfHelper.isExportableUrl("   "))
        assertFalse(PrintPdfHelper.isExportableUrl("about:home"))
        assertFalse(PrintPdfHelper.isExportableUrl("about:newtab"))
        assertFalse(PrintPdfHelper.isExportableUrl("about:blank"))
    }

    @Test
    fun suggestPdfFilename_sanitizesAndAddsPdfSuffixOnce() {
        assertEquals(
            "My_Report_2026.pdf",
            PrintPdfHelper.suggestPdfFilename("My / Report: 2026?", "https://example.com"),
        )
        assertEquals(
            "doc.pdf",
            PrintPdfHelper.suggestPdfFilename("doc.pdf", "https://example.com"),
        )
        assertEquals(
            "example.com_docs.pdf",
            PrintPdfHelper.suggestPdfFilename("   ", "https://example.com/docs"),
        )
        assertEquals(
            "corsac-page.pdf",
            PrintPdfHelper.suggestPdfFilename("///", ""),
        )
        val longName = PrintPdfHelper.suggestPdfFilename("A".repeat(120), "https://example.com")
        assertTrue(longName.endsWith(".pdf"))
        assertTrue(longName.length <= 68)
    }

    @Test
    fun buildPrintJobName_usesCorsacAppNameWithoutForbiddenBranding() {
        val job = PrintPdfHelper.buildPrintJobName("Corsac", "Article Title", "https://example.com")
        assertEquals("Corsac - Article_Title", job)
        assertFalse(job.contains("Firefox", ignoreCase = true))
    }

    @Test
    fun copyStreamSafely_copiesBytesAndClosesBothStreams() {
        val payload = "hello pdf stream".toByteArray(Charsets.UTF_8)
        var inputClosed = false
        var outputClosed = false
        val input = object : ByteArrayInputStream(payload) {
            override fun close() {
                inputClosed = true
                super.close()
            }
        }
        val output = object : ByteArrayOutputStream() {
            override fun close() {
                outputClosed = true
                super.close()
            }
        }

        val count = PrintPdfHelper.copyStreamSafely(input, output)
        assertEquals(payload.size.toLong(), count)
        assertArrayEquals(payload, output.toByteArray())
        assertTrue(inputClosed)
        assertTrue(outputClosed)
    }

    @Test
    fun copyStreamSafely_closesBothStreamsOnWriteFailure() {
        var inputClosed = false
        var outputClosed = false
        val input = object : InputStream() {
            private var emitted = false
            override fun read(): Int = if (!emitted) {
                emitted = true
                'x'.code
            } else {
                -1
            }

            override fun close() {
                inputClosed = true
            }
        }
        val output = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("disk full")
            }

            override fun close() {
                outputClosed = true
            }
        }

        var threw = false
        try {
            PrintPdfHelper.copyStreamSafely(input, output)
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue(inputClosed)
        assertTrue(outputClosed)
    }
}
