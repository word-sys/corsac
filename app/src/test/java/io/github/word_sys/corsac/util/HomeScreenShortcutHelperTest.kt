// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import io.github.word_sys.corsac.ui.BrowserActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class HomeScreenShortcutHelperTest {

    @Test
    fun isPinableUrl_acceptsHttpAndHttpsWithHostOnly() {
        assertTrue(HomeScreenShortcutHelper.isPinableUrl("https://example.com"))
        assertTrue(HomeScreenShortcutHelper.isPinableUrl("  http://example.com/news  "))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("https://"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("about:home"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("about:blank"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("data:text/html,<h1>Hi</h1>"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("file:///index.html"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl("moz-extension://id/page.html"))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl(""))
        assertFalse(HomeScreenShortcutHelper.isPinableUrl(null))
    }

    @Test
    fun defaultLabel_prefersTitleFallsBackToDisplayUrlAndCapsLength() {
        assertEquals("My Page", HomeScreenShortcutHelper.defaultLabel("  My Page  ", "https://example.com/a"))
        assertEquals("example.com/a", HomeScreenShortcutHelper.defaultLabel("   ", "https://example.com/a"))
        val longTitle = "A".repeat(120)
        assertEquals(64, HomeScreenShortcutHelper.defaultLabel(longTitle, "https://example.com").length)
    }

    @Test
    fun buildShortcutId_isDeterministicAndPrefixed() {
        val first = HomeScreenShortcutHelper.buildShortcutId("https://example.com")
        val second = HomeScreenShortcutHelper.buildShortcutId("  https://example.com  ")
        assertEquals(first, second)
        assertTrue(first.startsWith("corsac-shortcut-"))
        assertEquals("corsac-shortcut-".length + 16, first.length)
    }

    @Test
    fun buildLaunchIntent_targetsBrowserActivityWithActionView() {
        val context = RuntimeEnvironment.getApplication()
        val intent = HomeScreenShortcutHelper.buildLaunchIntent(context, "  https://example.com/docs  ")
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://example.com/docs", intent.dataString)
        assertEquals(BrowserActivity::class.java.name, intent.component?.className)
    }

    @Test
    fun buildShortcutInfo_populatesLabelIntentAndIcon() {
        val context = RuntimeEnvironment.getApplication()
        val icon = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val info = HomeScreenShortcutHelper.buildShortcutInfo(
            context = context,
            label = "Example",
            url = "https://example.com",
            iconBitmap = icon,
        )
        assertEquals("Example", info.shortLabel.toString())
        assertEquals(Intent.ACTION_VIEW, info.intent.action)
        assertEquals("https://example.com", info.intent.dataString)
        assertNotNull(info.icon)
    }
}
