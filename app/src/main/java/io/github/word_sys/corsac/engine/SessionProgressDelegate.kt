// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import org.mozilla.geckoview.GeckoSession

class SessionProgressDelegate(
    private val updateState: ((TabState) -> TabState) -> Unit,
) : GeckoSession.ProgressDelegate {

    override fun onPageStart(session: GeckoSession, url: String) {
        val isDataUri = url.startsWith("data:", ignoreCase = true)
        updateState { state ->
            if (isDataUri && state.isReaderActive) {
                state.copy(isLoading = true, progress = 0)
            } else {
                state.copy(url = url, isLoading = true, progress = 0)
            }
        }
    }

    override fun onPageStop(session: GeckoSession, success: Boolean) {
        updateState {
            it.copy(
                isLoading = false,
                progress = if (success) 100 else it.progress,
            )
        }
    }

    override fun onProgressChange(session: GeckoSession, progress: Int) {
        updateState { it.copy(progress = progress.coerceIn(0, 100)) }
    }

    override fun onSecurityChange(
        session: GeckoSession,
        securityInfo: GeckoSession.ProgressDelegate.SecurityInformation,
    ) {
        updateState { state ->
            if (shouldPreserveSecurityInReader(state, securityInfo.host)) {
                state
            } else {
                state.copy(
                    isSecure = securityInfo.isSecure,
                    securityInfo = securityInfo,
                )
            }
        }
    }

    override fun onSessionStateChange(
        session: GeckoSession,
        sessionState: GeckoSession.SessionState,
    ) {
        updateState { it.copy(lastSessionState = sessionState.toString()) }
    }

    companion object {
        internal fun shouldPreserveSecurityInReader(
            state: TabState,
            host: String?,
        ): Boolean = state.isReaderActive && host.isNullOrBlank()
    }
}
