// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.tabs.TabManager
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

class CorsacSessionTabDelegate(
    private val tabId: String,
    private val tabManagerProvider: () -> TabManager,
) : WebExtension.SessionTabDelegate {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCloseTab(
        source: WebExtension?,
        session: GeckoSession,
    ): GeckoResult<AllowOrDeny> {
        runOnMain {
            tabManagerProvider().closeTab(tabId)
        }
        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
    }

    override fun onUpdateTab(
        source: WebExtension,
        session: GeckoSession,
        details: WebExtension.UpdateTabDetails,
    ): GeckoResult<AllowOrDeny> {
        if (details.active == true) {
            runOnMain {
                tabManagerProvider().selectTab(tabId)
            }
        }
        val targetUrl = details.url?.trim()?.takeIf { it.isNotEmpty() }
        if (targetUrl != null) {
            runOnMain {
                if (session.isOpen) {
                    session.loadUri(targetUrl)
                }
            }
        }
        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
