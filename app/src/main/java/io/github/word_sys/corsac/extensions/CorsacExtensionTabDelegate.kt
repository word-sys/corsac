// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.tabs.TabManager
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

class CorsacExtensionTabDelegate(
    private val tabManagerProvider: () -> TabManager,
    private val onActiveTabOpened: (() -> Unit)? = null,
) : WebExtension.TabDelegate {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onNewTab(
        source: WebExtension,
        createDetails: WebExtension.CreateTabDetails,
    ): GeckoResult<GeckoSession> {
        val tabManager = tabManagerProvider()
        val targetUrl = createDetails.url?.takeIf { it.isNotBlank() } ?: "about:blank"
        val shouldActivate = createDetails.active != false
        val isPrivate = createDetails.cookieStoreId?.contains("private", ignoreCase = true) == true
        val created = tabManager.openTabForExtension(
            url = targetUrl,
            isPrivate = isPrivate,
            index = createDetails.index,
        )
        if (shouldActivate) {
            mainHandler.post {
                if (tabManager.tabStore.getTab(created.tab.id) != null) {
                    tabManager.selectTab(created.tab.id)
                    onActiveTabOpened?.invoke()
                }
            }
        }
        return GeckoResult.fromValue(created.session.session)
    }

    override fun onOpenOptionsPage(source: WebExtension) {
        val optionsUrl = source.metaData.optionsPageUrl?.takeIf { it.isNotBlank() } ?: return
        val tabManager = tabManagerProvider()
        mainHandler.post {
            tabManager.createTab(url = optionsUrl, isPrivate = false, select = true)
            onActiveTabOpened?.invoke()
        }
    }
}
