// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Activity
import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class ExternalAppIntentHandlerTest {

    @Test
    fun parsesSupportedDirectSchemes() {
        val urls = listOf(
            "mailto:user@example.com",
            "tel:+15551234567",
            "sms:+15551234567",
            "geo:37.7749,-122.4194",
            "market://details?id=org.example.app",
        )
        for (url in urls) {
            val parsed = ExternalAppIntentHandler.parseExternalIntent(url)
            assertNotNull("Expected parsed intent for $url", parsed)
            assertEquals(Intent.ACTION_VIEW, parsed!!.intent.action)
            assertEquals(setOf(Intent.CATEGORY_BROWSABLE), parsed.intent.categories)
            assertNull(parsed.intent.selector)
            assertNull(parsed.intent.component)
            assertEquals(url, parsed.intent.dataString)
        }
    }

    @Test
    fun ignoresWebAndBlockedSchemes() {
        val urls = listOf(
            "https://example.com",
            "http://example.com",
            "file:///sdcard/secret.txt",
            "content://com.example.provider/item/1",
            "javascript:alert(1)",
        )
        for (url in urls) {
            assertNull("Expected null for $url", ExternalAppIntentHandler.parseExternalIntent(url))
        }
    }

    @Test
    fun stripsSelectorComponentAndEnforcesBrowsableCategory() {
        val uri = "intent://example.com/path#Intent;" +
            "scheme=https;" +
            "component=com.evil.app/.MainActivity;" +
            "category=android.intent.category.DEFAULT;" +
            "SEL;component=com.evil.other/.Target;scheme=custom;end;" +
            "end"
        val parsed = ExternalAppIntentHandler.parseExternalIntent(uri)
        assertNotNull(parsed)
        assertNull(parsed!!.intent.selector)
        assertNull(parsed.intent.component)
        assertEquals(setOf(Intent.CATEGORY_BROWSABLE), parsed.intent.categories)
        assertEquals("https://example.com/path", parsed.intent.dataString)
    }

    @Test
    fun rejectsIntentUriWithFileOrContentPayload() {
        val fileIntent = "intent:///sdcard/test.html#Intent;scheme=file;end"
        val contentIntent = "intent://com.example.provider/item#Intent;scheme=content;end"
        assertNull(ExternalAppIntentHandler.parseExternalIntent(fileIntent))
        assertNull(ExternalAppIntentHandler.parseExternalIntent(contentIntent))
    }

    @Test
    fun extractsSafeBrowserFallbackUrlAndDropsUnsafeFallbacks() {
        val safeUri = "intent://open#Intent;scheme=customapp;" +
            "S.browser_fallback_url=https%3A%2F%2Fexample.com%2Ffallback;end"
        val parsedSafe = ExternalAppIntentHandler.parseExternalIntent(safeUri)
        assertNotNull(parsedSafe)
        assertEquals("https://example.com/fallback", parsedSafe!!.fallbackUrl)
        assertNull(parsedSafe.intent.getStringExtra(ExternalAppIntentHandler.EXTRA_BROWSER_FALLBACK_URL))

        val fileFallback = "intent://open#Intent;scheme=customapp;" +
            "S.browser_fallback_url=file%3A%2F%2F%2Fetc%2Fpasswd;end"
        val parsedFileFallback = ExternalAppIntentHandler.parseExternalIntent(fileFallback)
        assertNotNull(parsedFileFallback)
        assertNull(parsedFileFallback!!.fallbackUrl)

        val jsFallback = "intent://open#Intent;scheme=customapp;" +
            "S.browser_fallback_url=javascript%3Aalert(1);end"
        val parsedJsFallback = ExternalAppIntentHandler.parseExternalIntent(jsFallback)
        assertNotNull(parsedJsFallback)
        assertNull(parsedJsFallback!!.fallbackUrl)
    }

    @Test
    fun invokesFallbackWhenNoResolvingActivityExists() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var fallbackLoaded: String? = null
        val uri = "intent://open#Intent;scheme=nonexistentapp;" +
            "S.browser_fallback_url=https%3A%2F%2Fexample.com%2Fhelp;end"

        val handled = ExternalAppIntentHandler.handleUri(activity, uri) { fallbackLoaded = it }

        assertTrue(handled)
        assertEquals("https://example.com/help", fallbackLoaded)
    }

    @Test
    fun returnsNullForMalformedIntentUri() {
        val malformed = "intent://open#Intent;SEL;end"
        assertNull(ExternalAppIntentHandler.parseExternalIntent("intent://bad\u0000uri#Intent;scheme=https;end"))
        // Should either safely parse with selector stripped or return null without throwing.
        val result = ExternalAppIntentHandler.parseExternalIntent(malformed)
        if (result != null) {
            assertNull(result.intent.selector)
        }
    }
}
