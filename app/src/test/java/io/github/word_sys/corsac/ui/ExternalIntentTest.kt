// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Browser
import android.text.SpannableString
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
        val apkFile = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("file:///sdcard/Download/app.apk"),
            "application/vnd.android.package-archive",
        )
        val zipFile = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("file:///sdcard/Download/archive.zip"),
            "application/zip",
        )
        val octetFile = Intent(Intent.ACTION_VIEW).setDataAndType(
            Uri.parse("file:///sdcard/Download/blob.bin"),
            "application/octet-stream",
        )
        val pngFile = Intent(Intent.ACTION_VIEW).setDataAndType(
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
        assertNull(BrowserActivity.parseExternalViewIntent(apkFile, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(zipFile, activeTab = null))
        assertNull(BrowserActivity.parseExternalViewIntent(octetFile, activeTab = null))
        assertNotNull(BrowserActivity.parseExternalViewIntent(pngFile, activeTab = null))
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

    @Test
    fun sendIntentExtractsEmbeddedUrlAndTrimsUnbalancedPunctuation() {
        val trailingPunct = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Check this: https://example.com/article?id=1.")
        }
        val wikiBalanced = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Read (https://en.wikipedia.org/wiki/Corsac_(fox))!")
        }
        val bareDomain = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "example.org/docs")
        }
        val spannable = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, SpannableString("See https://example.net/guide;"))
        }

        assertEquals(
            "https://example.com/article?id=1",
            BrowserActivity.parseExternalIntent(trailingPunct, activeTab = null)?.url,
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Corsac_(fox)",
            BrowserActivity.parseExternalIntent(wikiBalanced, activeTab = null)?.url,
        )
        assertEquals(
            "https://example.org/docs",
            BrowserActivity.parseExternalIntent(bareDomain, activeTab = null)?.url,
        )
        assertEquals(
            "https://example.net/guide",
            BrowserActivity.parseExternalIntent(spannable, activeTab = null)?.url,
        )
    }

    @Test
    fun sendIntentClassifiesPlainTextAndNeutralizesNonHttpSchemes() {
        val plainDefault = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "corsac fox habitat")
        }
        val customTemplate = "https://search.example/?q=%s"
        val fileAttempt = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "file:///etc/passwd")
        }
        val aboutAttempt = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "about:config")
        }
        val jsAttempt = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "javascript:alert(1)")
        }

        assertEquals(
            "https://duckduckgo.com/?q=corsac+fox+habitat",
            BrowserActivity.parseExternalIntent(plainDefault, activeTab = null)?.url,
        )
        assertEquals(
            "https://search.example/?q=corsac+fox+habitat",
            BrowserActivity.parseExternalIntent(
                plainDefault,
                activeTab = null,
                searchTemplate = customTemplate,
            )?.url,
        )
        assertEquals(
            "https://search.example/?q=file%3A%2F%2F%2Fetc%2Fpasswd",
            BrowserActivity.parseExternalIntent(
                fileAttempt,
                activeTab = null,
                searchTemplate = customTemplate,
            )?.url,
        )
        assertEquals(
            "https://search.example/?q=about%3Aconfig",
            BrowserActivity.parseExternalIntent(
                aboutAttempt,
                activeTab = null,
                searchTemplate = customTemplate,
            )?.url,
        )
        assertEquals(
            "https://search.example/?q=javascript%3Aalert%281%29",
            BrowserActivity.parseExternalIntent(
                jsAttempt,
                activeTab = null,
                searchTemplate = customTemplate,
            )?.url,
        )
    }

    @Test
    fun sendIntentRejectsBlankNonTextMimeAndHistoryRelaunch() {
        val blank = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "   \n\t  ")
        }
        val imageMime = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_TEXT, "https://example.com/")
        }
        val history = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://example.com/")
            addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        }

        assertNull(BrowserActivity.parseExternalIntent(blank, activeTab = null))
        assertNull(BrowserActivity.parseExternalIntent(imageMime, activeTab = null))
        assertNull(BrowserActivity.parseExternalIntent(history, activeTab = null))
    }

    @Test
    fun processTextIntentClassifiesQueriesUrlsAndRejectsInvalidInputs() {
        val query = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, SpannableString("corsac\nfox\tbrowser"))
        }
        val bareDomain = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "example.com/test")
        }
        val explicitHttps = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "https://example.org/docs")
        }
        val aboutAttempt = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "about:config")
        }
        val fileAttempt = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "file:///sdcard/a.html")
        }
        val blank = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "   ")
        }
        val imageMime = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "corsac")
        }
        val history = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "corsac")
            addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        }

        assertEquals(
            "https://duckduckgo.com/?q=corsac+fox+browser",
            BrowserActivity.parseExternalIntent(query, activeTab = null)?.url,
        )
        assertEquals(
            "https://example.com/test",
            BrowserActivity.parseExternalIntent(bareDomain, activeTab = null)?.url,
        )
        assertEquals(
            "https://example.org/docs",
            BrowserActivity.parseExternalIntent(explicitHttps, activeTab = null)?.url,
        )
        assertEquals(
            "https://duckduckgo.com/?q=about%3Aconfig",
            BrowserActivity.parseExternalIntent(aboutAttempt, activeTab = null)?.url,
        )
        assertEquals(
            "https://duckduckgo.com/?q=file%3A%2F%2F%2Fsdcard%2Fa.html",
            BrowserActivity.parseExternalIntent(fileAttempt, activeTab = null)?.url,
        )
        assertNull(BrowserActivity.parseExternalIntent(blank, activeTab = null))
        assertNull(BrowserActivity.parseExternalIntent(imageMime, activeTab = null))
        assertNull(BrowserActivity.parseExternalIntent(history, activeTab = null))
    }

    @Test
    fun sendAndProcessTextRespectActiveTabTargetRules() {
        val homeTab = TabModel(id = "h1", url = HomeView.URL_ABOUT_HOME, isPrivate = false)
        val normalPage = TabModel(id = "n1", url = "https://example.com/", isPrivate = false)
        val privateHome = TabModel(id = "p1", url = HomeView.URL_ABOUT_HOME, isPrivate = true)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://example.org/")
        }
        val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, "corsac browser")
        }

        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalIntent(sendIntent, activeTab = homeTab)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalIntent(sendIntent, activeTab = normalPage)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalIntent(sendIntent, activeTab = privateHome)?.target,
        )
        assertEquals(
            ExternalLinkTarget.ACTIVE_TAB,
            BrowserActivity.parseExternalIntent(processIntent, activeTab = homeTab)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalIntent(processIntent, activeTab = normalPage)?.target,
        )
        assertEquals(
            ExternalLinkTarget.NEW_TAB,
            BrowserActivity.parseExternalIntent(processIntent, activeTab = privateHome)?.target,
        )
    }
}
