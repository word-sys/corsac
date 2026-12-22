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
            selectTabWhenOpened(tabManager, created.tab.id, created.session.session)
        }
        return GeckoResult.fromValue(created.session.session)
    }

    private fun selectTabWhenOpened(
        tabManager: TabManager,
        tabId: String,
        session: GeckoSession,
        attemptsLeft: Int = MAX_OPEN_POLL_ATTEMPTS,
    ) {
        val delayMs = if (attemptsLeft == MAX_OPEN_POLL_ATTEMPTS) 0L else OPEN_POLL_INTERVAL_MS
        val task = Runnable {
            if (tabManager.tabStore.getTab(tabId) == null) {
                return@Runnable
            }
            if (!session.isOpen && attemptsLeft > 0) {
                selectTabWhenOpened(tabManager, tabId, session, attemptsLeft - 1)
                return@Runnable
            }
            tabManager.selectTab(tabId)
            onActiveTabOpened?.invoke()
        }
        if (delayMs == 0L) {
            mainHandler.post(task)
        } else {
            mainHandler.postDelayed(task, delayMs)
        }
    }

    override fun onOpenOptionsPage(source: WebExtension) {
        val optionsUrl = source.metaData.optionsPageUrl?.takeIf { it.isNotBlank() } ?: return
        val tabManager = tabManagerProvider()
        mainHandler.post {
            tabManager.createTab(url = optionsUrl, isPrivate = false, select = true)
            onActiveTabOpened?.invoke()
        }
    }

    companion object {
        private const val MAX_OPEN_POLL_ATTEMPTS = 20
        private const val OPEN_POLL_INTERVAL_MS = 16L
    }
}
