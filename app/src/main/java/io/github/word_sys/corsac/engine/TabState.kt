// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import org.mozilla.geckoview.GeckoSession

data class TabState(
    val tabId: String,
    val url: String = "",
    val title: String = "",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val securityInfo: GeckoSession.ProgressDelegate.SecurityInformation? = null,
    val isReaderable: Boolean = false,
    val isReaderActive: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isPrivate: Boolean = false,
    val lastSessionState: String? = null,
    val isSuspended: Boolean = false,
    val isCrashed: Boolean = false,
    val isHttpsOnlyBlocked: Boolean = false,
)
