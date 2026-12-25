// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SessionNavigationDelegateTest {
    @Test
    fun onLoadErrorMarksHttpsOnlyBlockedAndSetsExpectedQueryParams() {
        var normalState = TabState(tabId = "1", url = "http://router.lan/")
        val normalDelegate = SessionNavigationDelegate(
            tabId = "1",
            updateState = { transform -> normalState = transform(normalState) },
            isPrivate = false,
        )
        val session = GeckoSession()
        val httpsOnlyError = WebRequestError(
            WebRequestError.ERROR_HTTPS_ONLY,
            WebRequestError.ERROR_CATEGORY_SECURITY,
        )

        val normalErrorUrl = normalDelegate.onLoadError(session, "http://router.lan/", httpsOnlyError).poll(1000)
        assertTrue(normalState.isHttpsOnlyBlocked)
        val normalUri = Uri.parse(normalErrorUrl)
        assertEquals("1", normalUri.getQueryParameter("httpsOnly"))
        assertEquals(null, normalUri.getQueryParameter("private"))

        var privateState = TabState(tabId = "2", url = "http://secret.lan/", isPrivate = true)
        val privateDelegate = SessionNavigationDelegate(
            tabId = "2",
            updateState = { transform -> privateState = transform(privateState) },
            isPrivate = true,
        )

        val privateErrorUrl = privateDelegate.onLoadError(session, "http://secret.lan/", httpsOnlyError).poll(1000)
        assertTrue(privateState.isHttpsOnlyBlocked)
        val privateUri = Uri.parse(privateErrorUrl)
        assertEquals("1", privateUri.getQueryParameter("httpsOnly"))
        assertEquals("1", privateUri.getQueryParameter("private"))
    }

    @Test
    fun onLocationChangeClearsBlockedFlagAndIgnoresErrorPageUri() {
        var state = TabState(tabId = "1", url = "http://router.lan/", isHttpsOnlyBlocked = true)
        val delegate = SessionNavigationDelegate(
            tabId = "1",
            updateState = { transform -> state = transform(state) },
        )
        val session = GeckoSession()

        delegate.onLocationChange(
            session,
            "${SessionNavigationDelegate.ERROR_PAGE_URI}?httpsOnly=1",
            emptyList(),
            false,
        )
        assertTrue(state.isHttpsOnlyBlocked)

        delegate.onLocationChange(session, "http://router.lan/dashboard", emptyList(), false)
        assertFalse(state.isHttpsOnlyBlocked)
        assertEquals("http://router.lan/dashboard", state.url)
    }

    @Test
    fun nonHttpsOnlyErrorClearsHttpsOnlyBlockedFlag() {
        var state = TabState(tabId = "1", url = "http://router.lan/", isHttpsOnlyBlocked = true)
        val delegate = SessionNavigationDelegate(
            tabId = "1",
            updateState = { transform -> state = transform(state) },
        )
        val session = GeckoSession()
        val offlineError = WebRequestError(
            WebRequestError.ERROR_OFFLINE,
            WebRequestError.ERROR_CATEGORY_NETWORK,
        )

        val errorUrl = delegate.onLoadError(session, "http://router.lan/", offlineError).poll(1000)
        assertFalse(state.isHttpsOnlyBlocked)
        assertEquals(null, Uri.parse(errorUrl).getQueryParameter("httpsOnly"))
    }

    @Test
    fun onLocationChangeAppliesPerOriginJavascriptRuleToSessionSettings() {
        var state = TabState(tabId = "1", url = "https://example.com/")
        val delegate = SessionNavigationDelegate(
            tabId = "1",
            updateState = { transform -> state = transform(state) },
            listenerProvider = {
                object : SessionNavigationDelegate.Listener {
                    override fun onResolveAllowJavascript(url: String): Boolean =
                        !url.startsWith("https://nojs.example")
                }
            },
        )
        val session = GeckoSession()

        delegate.onLocationChange(session, "https://nojs.example/page", emptyList(), false)
        assertFalse(session.settings.allowJavascript)

        delegate.onLocationChange(session, "https://js.example/page", emptyList(), false)
        assertTrue(session.settings.allowJavascript)
    }
}
