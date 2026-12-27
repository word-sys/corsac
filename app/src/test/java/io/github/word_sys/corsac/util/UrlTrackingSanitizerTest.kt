// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class UrlTrackingSanitizerTest {

    @Test
    fun stripsCommonTrackingParamsWhilePreservingFunctionalOnesAndEncoding() {
        val raw = "https://example.com/article?id=42&utm_source=news&utm_medium=email&fbclid=ABC123" +
            "&tag=a%20b&tag=c%2Fd&gclid=xyz&flag&srsltid=999&pk_campaign=spring&mtm_kwd=fox#section-2"
        val result = UrlTrackingSanitizer.sanitizeWithResult(raw)
        assertEquals(7, result.removedCount)
        assertEquals("https://example.com/article?id=42&tag=a%20b&tag=c%2Fd&flag#section-2", result.url)
        assertTrue(UrlTrackingSanitizer.hasTrackingParams(raw))
        assertFalse(UrlTrackingSanitizer.hasTrackingParams(result.url))
    }

    @Test
    fun removesQueryDelimiterAndKeepsFragmentWhenAllParamsStripped() {
        val raw = "https://example.org/post?utm_campaign=launch&igshid=12345#top"
        assertEquals("https://example.org/post#top", UrlTrackingSanitizer.sanitize(raw))
    }

    @Test
    fun stripsSiOnlyOnKnownShareTrackingDomains() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ",
            UrlTrackingSanitizer.sanitize("https://youtu.be/dQw4w9WgXcQ?si=track123"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            UrlTrackingSanitizer.sanitize("https://www.youtube.com/watch?v=abc&si=track123"),
        )
        assertEquals(
            "https://open.spotify.com/track/1234",
            UrlTrackingSanitizer.sanitize("https://open.spotify.com/track/1234?si=track123"),
        )
        assertEquals(
            "https://example.org/search?si=42",
            UrlTrackingSanitizer.sanitize("https://example.org/search?si=42"),
        )
    }

    @Test
    fun leavesNonHttpSchemesAndBlankUrlsUntouched() {
        val unchanged = listOf(
            "",
            "   ",
            "about:home",
            "file:///sdcard/doc.pdf?utm_source=x",
            "data:text/html,<h1>Hi</h1>",
            "mailto:user@example.com?subject=hi",
            "ftp://files.example.com/pub?utm_source=x",
        )
        unchanged.forEach { url ->
            val result = UrlTrackingSanitizer.sanitizeWithResult(url)
            assertEquals(url.trim(), result.url)
            assertEquals(0, result.removedCount)
        }
    }

    @Test
    fun shareHelperRespectsStripTrackingFlag() {
        val raw = "https://example.com/story?id=7&utm_source=feed&fbclid=xyz"
        val cleanIntent = ShareHelper.buildShareIntent("Story", raw, stripTracking = true)
        assertEquals("https://example.com/story?id=7", cleanIntent.getStringExtra(Intent.EXTRA_TEXT))

        val rawIntent = ShareHelper.buildShareIntent("Story", raw, stripTracking = false)
        assertEquals(raw, rawIntent.getStringExtra(Intent.EXTRA_TEXT))
    }
}
