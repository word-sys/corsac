// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import io.github.word_sys.corsac.extensions.ExtensionInstaller
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebResponse

class SessionContentDelegate(
    private val updateState: ((TabState) -> TabState) -> Unit,
    private val listenerProvider: () -> Listener? = { null },
) : GeckoSession.ContentDelegate {

    interface Listener {
        fun onTitleChanged(title: String) {}
        fun onFocusRequest() {}
        fun onCloseRequest() {}
        fun onFullScreen(fullScreen: Boolean) {}
        fun onContextMenu(
            screenX: Int,
            screenY: Int,
            element: GeckoSession.ContentDelegate.ContextElement,
        ) {}
        fun onExternalResponse(response: WebResponse) {}
        fun onXpiInstallResponse(url: String): Boolean = false
        fun onFirstContentfulPaint() {}
        fun onShowDynamicToolbar() {}
        fun onHideDynamicToolbar() {}
        fun onCrash() {}
        fun onKill() {}
    }

    override fun onTitleChange(session: GeckoSession, title: String?) {
        val nextTitle = title.orEmpty()
        updateState { it.copy(title = nextTitle) }
        listenerProvider()?.onTitleChanged(nextTitle)
    }

    override fun onFocusRequest(session: GeckoSession) {
        listenerProvider()?.onFocusRequest()
    }

    override fun onCloseRequest(session: GeckoSession) {
        listenerProvider()?.onCloseRequest()
    }

    override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
        listenerProvider()?.onFullScreen(fullScreen)
    }

    override fun onContextMenu(
        session: GeckoSession,
        screenX: Int,
        screenY: Int,
        element: GeckoSession.ContentDelegate.ContextElement,
    ) {
        listenerProvider()?.onContextMenu(screenX, screenY, element)
    }

    override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
        val listener = listenerProvider()
        val contentType = response.headers.entries
            .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
            ?.value
        if (ExtensionInstaller.isExtensionInstallResponse(response.uri, contentType)) {
            runCatching { response.body?.close() }
            listener?.onXpiInstallResponse(response.uri)
            return
        }
        if (listener != null) {
            listener.onExternalResponse(response)
        } else {
            runCatching { response.body?.close() }
        }
    }

    override fun onFirstContentfulPaint(session: GeckoSession) {
        listenerProvider()?.onFirstContentfulPaint()
    }

    override fun onShowDynamicToolbar(session: GeckoSession) {
        listenerProvider()?.onShowDynamicToolbar()
    }

    override fun onHideDynamicToolbar(session: GeckoSession) {
        listenerProvider()?.onHideDynamicToolbar()
    }

    override fun onCrash(session: GeckoSession) {
        updateState { it.copy(isLoading = false, isCrashed = true, isSuspended = false) }
        listenerProvider()?.onCrash()
    }

    override fun onKill(session: GeckoSession) {
        updateState { it.copy(isLoading = false, isSuspended = true, isCrashed = false) }
        listenerProvider()?.onKill()
    }

    enum class ProcessTerminationReason {
        CRASHED,
        KILLED,
    }

    companion object {
        fun shouldAutoReloadOnSelect(state: TabState): Boolean =
            state.isSuspended && !state.isCrashed

        fun shouldShowCrashOverlayOnSelect(state: TabState): Boolean =
            state.isCrashed
    }
}
