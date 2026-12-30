// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import java.util.Locale
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequestError

class SessionNavigationDelegate(
    private val tabId: String,
    private val updateState: ((TabState) -> TabState) -> Unit,
    private val isPrivate: Boolean = false,
    private val listenerProvider: () -> Listener? = { null },
) : GeckoSession.NavigationDelegate {

    interface Listener {
        fun onExternalUri(uri: String): Boolean = false
        fun onInternalAboutUri(uri: String): Boolean = false
        fun onExtensionInstallUrl(url: String): Boolean = false
        fun onNewSession(openerTabId: String, uri: String): GeckoResult<GeckoSession>? = null
        fun onLocationChanged(url: String, hasUserGesture: Boolean) {}
        fun onResolveAllowJavascript(url: String): Boolean? = null
        fun onApplySitePreferences(session: GeckoSession, url: String) {}
    }

    override fun onLocationChange(
        session: GeckoSession,
        url: String?,
        perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
        hasUserGesture: Boolean,
    ) {
        if (!url.isNullOrEmpty() && !url.startsWith(ERROR_PAGE_URI)) {
            val isDataUri = url.startsWith("data:", ignoreCase = true)
            if (!isDataUri) {
                listenerProvider()?.onResolveAllowJavascript(url)?.let { allowed ->
                    session.settings.allowJavascript = allowed
                }
                listenerProvider()?.onApplySitePreferences(session, url)
            }
            updateState { state ->
                if (isDataUri && state.isReaderActive) {
                    state
                } else {
                    state.copy(url = url, isHttpsOnlyBlocked = false)
                }
            }
            listenerProvider()?.onLocationChanged(url, hasUserGesture)
        }
    }

    override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
        updateState { it.copy(canGoBack = canGoBack) }
    }

    override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
        updateState { it.copy(canGoForward = canGoForward) }
    }

    override fun onLoadRequest(
        session: GeckoSession,
        request: GeckoSession.NavigationDelegate.LoadRequest,
    ): GeckoResult<AllowOrDeny> {
        val scheme = Uri.parse(request.uri).scheme?.lowercase(Locale.ROOT)
        if (scheme == "about" || isAboutAddonsUri(request.uri)) {
            val handled = listenerProvider()?.onInternalAboutUri(request.uri) == true
            return GeckoResult.fromValue(if (handled) AllowOrDeny.DENY else AllowOrDeny.ALLOW)
        }
        if (ExtensionInstaller.isAmoXpiUrl(request.uri)) {
            val handled = listenerProvider()?.onExtensionInstallUrl(request.uri) == true
            if (handled) {
                return GeckoResult.fromValue(AllowOrDeny.DENY)
            }
        }
        if (scheme == null || scheme in IN_BROWSER_SCHEMES) {
            if (request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                listenerProvider()?.onResolveAllowJavascript(request.uri)?.let { allowed ->
                    session.settings.allowJavascript = allowed
                }
                listenerProvider()?.onApplySitePreferences(session, request.uri)
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW)
        }
        val handled = listenerProvider()?.onExternalUri(request.uri) == true
        return GeckoResult.fromValue(if (handled) AllowOrDeny.DENY else AllowOrDeny.ALLOW)
    }

    override fun onNewSession(
        session: GeckoSession,
        uri: String,
    ): GeckoResult<GeckoSession>? {
        return listenerProvider()?.onNewSession(tabId, uri)
    }

    override fun onLoadError(
        session: GeckoSession,
        uri: String?,
        error: WebRequestError,
    ): GeckoResult<String> {
        val (title, message, codeLabel) = describeError(error)
        val kind = classifyErrorKind(error)
        val categoryLabel = describeCategoryName(error.category)
        val builder = Uri.Builder()
            .scheme("resource")
            .authority("android")
            .appendPath("assets")
            .appendPath("error.html")
            .appendQueryParameter("title", title)
            .appendQueryParameter("msg", message)
            .appendQueryParameter("uri", uri.orEmpty())
            .appendQueryParameter("code", codeLabel)
            .appendQueryParameter("category", categoryLabel)
            .appendQueryParameter("kind", kind)
        when (AppCompatDelegate.getDefaultNightMode()) {
            AppCompatDelegate.MODE_NIGHT_YES -> builder.appendQueryParameter("theme", "dark")
            AppCompatDelegate.MODE_NIGHT_NO -> builder.appendQueryParameter("theme", "light")
            else -> Unit
        }
        val isHttpsOnlyError = error.code == WebRequestError.ERROR_HTTPS_ONLY
        updateState { it.copy(isHttpsOnlyBlocked = isHttpsOnlyError) }
        if (isHttpsOnlyError) {
            builder.appendQueryParameter("httpsOnly", "1")
            if (isPrivate) {
                builder.appendQueryParameter("private", "1")
            }
        }
        return GeckoResult.fromValue(builder.build().toString())
    }

    private fun classifyErrorKind(error: WebRequestError): String = when {
        error.category == WebRequestError.ERROR_CATEGORY_SECURITY ||
            error.category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING ||
            error.code == WebRequestError.ERROR_SECURITY_BAD_CERT ||
            error.code == WebRequestError.ERROR_BAD_HSTS_CERT ||
            error.code == WebRequestError.ERROR_SECURITY_SSL -> "security"
        error.code == WebRequestError.ERROR_OFFLINE -> "offline"
        else -> "network"
    }

    private fun describeCategoryName(category: Int): String = when (category) {
        WebRequestError.ERROR_CATEGORY_SECURITY -> "Security"
        WebRequestError.ERROR_CATEGORY_NETWORK -> "Network"
        WebRequestError.ERROR_CATEGORY_PROXY -> "Proxy"
        WebRequestError.ERROR_CATEGORY_URI -> "Address"
        WebRequestError.ERROR_CATEGORY_CONTENT -> "Content"
        WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "Safe Browsing"
        else -> "Unknown"
    }

    private fun describeError(error: WebRequestError): Triple<String, String, String> =
        when (error.code) {
            WebRequestError.ERROR_OFFLINE -> Triple(
                "No internet connection",
                "Check your Wi-Fi or mobile data connection and try again.",
                "ERROR_OFFLINE",
            )
            WebRequestError.ERROR_UNKNOWN_HOST -> Triple(
                "Server not found",
                "We could not find a server at this address. Check the spelling or your DNS connection.",
                "ERROR_UNKNOWN_HOST",
            )
            WebRequestError.ERROR_CONNECTION_REFUSED -> Triple(
                "Unable to connect",
                "The server refused the connection. The site may be temporarily unavailable.",
                "ERROR_CONNECTION_REFUSED",
            )
            WebRequestError.ERROR_NET_TIMEOUT -> Triple(
                "Connection timed out",
                "The server took too long to respond.",
                "ERROR_NET_TIMEOUT",
            )
            WebRequestError.ERROR_NET_RESET -> Triple(
                "Connection reset",
                "The connection to the server was reset while the page was loading.",
                "ERROR_NET_RESET",
            )
            WebRequestError.ERROR_NET_INTERRUPT -> Triple(
                "Connection interrupted",
                "The network connection was interrupted while loading this page.",
                "ERROR_NET_INTERRUPT",
            )
            WebRequestError.ERROR_REDIRECT_LOOP -> Triple(
                "Too many redirects",
                "This page redirected too many times and could not finish loading.",
                "ERROR_REDIRECT_LOOP",
            )
            WebRequestError.ERROR_PORT_BLOCKED -> Triple(
                "Port restricted",
                "This address uses a network port that is blocked for security reasons.",
                "ERROR_PORT_BLOCKED",
            )
            WebRequestError.ERROR_HTTPS_ONLY -> Triple(
                "Secure site not available",
                "A secure HTTPS version of this site could not be reached.",
                "ERROR_HTTPS_ONLY",
            )
            WebRequestError.ERROR_SECURITY_BAD_CERT -> Triple(
                "Certificate not trusted",
                "The site's security certificate is invalid, expired, or not trusted.",
                "ERROR_SECURITY_BAD_CERT",
            )
            WebRequestError.ERROR_BAD_HSTS_CERT -> Triple(
                "Strict security error",
                "This site requires a valid certificate and cannot be loaded securely.",
                "ERROR_BAD_HSTS_CERT",
            )
            WebRequestError.ERROR_SECURITY_SSL -> Triple(
                "Secure connection failed",
                "A secure TLS connection could not be established with this server.",
                "ERROR_SECURITY_SSL",
            )
            WebRequestError.ERROR_MALFORMED_URI -> Triple(
                "Invalid address",
                "The address format is not valid. Check the URL and try again.",
                "ERROR_MALFORMED_URI",
            )
            WebRequestError.ERROR_UNKNOWN_PROTOCOL -> Triple(
                "Unsupported address",
                "Corsac does not know how to open this type of link.",
                "ERROR_UNKNOWN_PROTOCOL",
            )
            WebRequestError.ERROR_FILE_NOT_FOUND -> Triple(
                "File not found",
                "The requested local file could not be found.",
                "ERROR_FILE_NOT_FOUND",
            )
            WebRequestError.ERROR_FILE_ACCESS_DENIED -> Triple(
                "Access denied",
                "Corsac does not have permission to open this file.",
                "ERROR_FILE_ACCESS_DENIED",
            )
            WebRequestError.ERROR_UNKNOWN_PROXY_HOST -> Triple(
                "Proxy server not found",
                "The configured proxy server address could not be resolved.",
                "ERROR_UNKNOWN_PROXY_HOST",
            )
            WebRequestError.ERROR_PROXY_CONNECTION_REFUSED -> Triple(
                "Proxy refused connection",
                "The configured proxy server refused the connection.",
                "ERROR_PROXY_CONNECTION_REFUSED",
            )
            WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI,
            WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI,
            WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI,
            WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI,
            WebRequestError.ERROR_HARMFULADDON_URI,
            -> Triple(
                "Dangerous site blocked",
                "This page was blocked because it may be deceptive or harmful.",
                "ERROR_SAFEBROWSING_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CORRUPTED_CONTENT,
            WebRequestError.ERROR_INVALID_CONTENT_ENCODING,
            WebRequestError.ERROR_UNSAFE_CONTENT_TYPE,
            -> Triple(
                "Content error",
                "The page could not be displayed because its content is corrupted or unsupported.",
                "ERROR_CONTENT_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CONTENT_CRASHED -> Triple(
                "Tab crashed",
                "This page encountered an error and stopped responding.",
                "ERROR_CONTENT_CRASHED",
            )
            else -> describeCategory(error)
        }

    private fun describeCategory(error: WebRequestError): Triple<String, String, String> =
        when (error.category) {
            WebRequestError.ERROR_CATEGORY_SECURITY -> Triple(
                "Security error",
                "A secure connection could not be verified for this site.",
                "ERROR_SECURITY_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CATEGORY_NETWORK -> Triple(
                "Network error",
                "A network problem prevented this page from loading.",
                "ERROR_NETWORK_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CATEGORY_PROXY -> Triple(
                "Proxy error",
                "The proxy server could not complete this request.",
                "ERROR_PROXY_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CATEGORY_URI -> Triple(
                "Address error",
                "The requested address could not be loaded.",
                "ERROR_URI_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CATEGORY_CONTENT -> Triple(
                "Content error",
                "The server returned content that could not be displayed.",
                "ERROR_CONTENT_0x${error.code.toString(16)}",
            )
            WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> Triple(
                "Site blocked",
                "This page was blocked for your safety.",
                "ERROR_SAFEBROWSING_0x${error.code.toString(16)}",
            )
            else -> Triple(
                "Page failed to load",
                "An unexpected error occurred while loading this page.",
                "ERROR_0x${error.code.toString(16)}",
            )
        }

    companion object {
        const val ERROR_PAGE_URI = "resource://android/assets/error.html"
        const val ABOUT_ADDONS_URI = "about:addons"

        fun isAboutAddonsUri(uri: String?): Boolean {
            if (uri.isNullOrBlank()) return false
            val base = uri.trim()
                .substringBefore('#')
                .substringBefore('?')
                .trimEnd('/')
                .lowercase(Locale.ROOT)
            return base == ABOUT_ADDONS_URI
        }

        private val IN_BROWSER_SCHEMES = setOf(
            "http",
            "https",
            "data",
            "blob",
            "javascript",
            "view-source",
            "moz-extension",
            "resource",
            "file",
            "ftp",
        )
    }
}
