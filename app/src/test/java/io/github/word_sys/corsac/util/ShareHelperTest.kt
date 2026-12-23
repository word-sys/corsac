// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ShareHelperTest {

    @Test
    fun isShareableUrl_acceptsWebSchemes() {
        assertTrue(ShareHelper.isShareableUrl("https://example.com"))
        assertTrue(ShareHelper.isShareableUrl("  http://example.com/path?a=1  "))
        assertTrue(ShareHelper.isShareableUrl("ftp://files.example.com/pub"))
    }

    @Test
    fun isShareableUrl_rejectsInternalAndBlankUrls() {
        assertFalse(ShareHelper.isShareableUrl(null))
        assertFalse(ShareHelper.isShareableUrl(""))
        assertFalse(ShareHelper.isShareableUrl("   "))
        assertFalse(ShareHelper.isShareableUrl("about:home"))
        assertFalse(ShareHelper.isShareableUrl("about:blank"))
        assertFalse(ShareHelper.isShareableUrl("about:addons"))
        assertFalse(ShareHelper.isShareableUrl("ABOUT:CONFIG"))
        assertFalse(ShareHelper.isShareableUrl("data:text/html,<h1>Hi</h1>"))
        assertFalse(ShareHelper.isShareableUrl("moz-extension://abc/popup.html"))
        assertFalse(ShareHelper.isShareableUrl("resource://android/assets/error.html"))
        assertFalse(ShareHelper.isShareableUrl("file:///sdcard/index.html"))
    }

    @Test
    fun buildShareIntent_setsTypeUrlAndOptionalSubject() {
        val withTitle = ShareHelper.buildShareIntent("  Example Domain  ", "  https://example.com  ")
        assertEquals(Intent.ACTION_SEND, withTitle.action)
        assertEquals("text/plain", withTitle.type)
        assertEquals("https://example.com", withTitle.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Example Domain", withTitle.getStringExtra(Intent.EXTRA_SUBJECT))

        val withoutTitle = ShareHelper.buildShareIntent("   ", "https://example.com")
        assertEquals("https://example.com", withoutTitle.getStringExtra(Intent.EXTRA_TEXT))
        assertNull(withoutTitle.getStringExtra(Intent.EXTRA_SUBJECT))
    }
}
