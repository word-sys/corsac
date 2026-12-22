// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Browser
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.BrowserActivity.Companion.ExternalLinkTarget
import io.github.word_sys.corsac.ui.home.HomeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class ExternalIntentTest {
    @Test
    fun parsesHttpHttpsAndHtmlContentOrFileIntents() {
        val http = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com/path?a=1"))
        val https = Intent(Intent.ACTION_VIEW, Uri.parse("HTTPS://example.org/docs"))
        val fileHtml = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("file:///sdcard/Download/page.html"),
            "text/html",
        )
        val contentXhtml = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("content://io.example.provider/doc/1"),
            "application/xhtml+xml; charset=utf-8",
        )

        val parsedHttp = BrowserActivity.parseExternalViewIntent(http, activeTab = null)
        val parsedHttps = BrowserActivity.parseExternalViewIntent(https, activeTab = null)
        val parsedFile = BrowserActivity.parseExternalViewIntent(fileHtml, activeTab = null)
        val parsedContent = BrowserActivity.parseExternalViewIntent(contentXhtml, activeTab = null)

        assertNotNull(parsedHttp)
        assertEquals("http://example.com/path?a=1", parsedHttp?.url)
        assertEquals(ExternalLinkTarget.NEW_TAB, parsedHttp?.target)

        assertNotNull(parsedHttps)
        assertEquals("HTTPS://example.org/docs", parsedHttps?.url)
        assertEquals(ExternalLinkTarget.NEW_TAB, parsedHttps?.target)

        assertNotNull(parsedFile)
        assertEquals("file:///sdcard/Download/page.html", parsedFile?.url)

        assertNotNull(parsedContent)
        assertEquals("content://io.example.provider/doc/1", parsedContent?.url)
    }

    @Test
    fun rejectsUnsupportedSchemesMalformedHostsNonHtmlLocalAndHistoryRelaunch() {
        val mainIntent = Intent(Intent.ACTION_MAIN, Uri.parse("https://example.com/"))
        val jsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("javascript:alert(1)"))
        val dataIntent = Intent(Intent.ACTION_VIEW, Uri.parse("data:text/html,<h1>Hi</h1>"))
        val missingHost = Intent(Intent.ACTION_VIEW, Uri.parse("https:///only-path"))
        val newlineUrl = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/\r\nbad"))
        val nonHtmlFile = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("file:///sdcard/Download/photo.png"),
            "image/png",
        )
        val historyIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertNull(BrowserActivity.parseExternalViewIntent(null, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(mainIntent, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(jsIntent, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(dataIntent, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(missingHost, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(newlineUrl, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(nonHtmlFile, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(historyIntent, activeTab = null))
    }

    @Test
    fun opensInNewTabWhenActiveNormalTabHasRealPage() {
        val activeTab = TabModel(id = "t1", url = "https://example.com/", isPrivate = false)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.iana.org/domains/reserved"))

        val parsed = BrowserActivity.parseExternalViewIntent(intent, activeTab = activeTab)

        assertNotNull(parsed)
        assertEquals("https://www.iana.org/domains/reserved", parsed?.url)
        assertEquals(ExternalLinkTarget.NEW_TAB, parsed?.target)
    }

    @Test
    fun reusesActiveTabWhenOnAboutHomeOrSameUrlOrExplicitActiveExtra() {
        val homeTab = TabModel(id = "h1", url = HomeView.URL_ABOUT_HOME, isPrivate = false)
        val newTabHome = TabModel(id = "h2", url = HomeView.URL_ABOUT_NEWTAB, isPrivate = false)
        val pageTab = TabModel(id = "p1", url = "https://example.com/", isPrivate = false)

        val toNewUrl = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.iana.org/"))
        val toSameUrl = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
        val explicitActive = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.iana.org/"))
            .putExtra(BrowserActivity.EXTRA_OPEN_IN_ACTIVE_TAB, true)

        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalViewIntent(toNewUrl, activeTab = homeTab)?.target,
        )
        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalViewIntent(toNewUrl, activeTab = newTabHome)?.target,
        )
        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalViewIntent(toSameUrl, activeTab = pageTab)?.target,
        )
        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalViewIntent(explicitActive, activeTab = pageTab)?.target,
        )
    }

    @Test
    fun alwaysOpensNormalNewTabWhenActiveTabIsPrivateOrCreateNewTabExtraSet() {
        val privateHome = TabModel(id = "pr1", url = HomeView.URL_ABOUT_HOME, isPrivate = true)
        val normalHome = TabModel(id = "n1", url = HomeView.URL_ABOUT_HOME, isPrivate = false)
        val normalPage = TabModel(id = "n2", url = "https://example.com/", isPrivate = false)

        val explicitActive = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
            .putExtra(BrowserActivity.EXTRA_OPEN_IN_ACTIVE_TAB, true)
        val forceNewTab = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/"))
            .putExtra(Browser.EXTRA_CREATE_NEW_TAB, true)
            .putExtra(BrowserActivity.EXTRA_OPEN_IN_ACTIVE_TAB, true)

        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalViewIntent(explicitActive, activeTab = privateHome)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalViewIntent(forceNewTab, activeTab = normalHome)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalViewIntent(forceNewTab, activeTab = normalPage)?.target,
        )
    }
}
