// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import java.lang.ref.WeakReference
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

open class CorsacSession(
    val tabId: String,
    val isPrivate: Boolean = false,
    val contextId: String? = if (isPrivate) PRIVATE_CONTEXT_ID else null,
    desktopMode: Boolean = false,
    useTrackingProtection: Boolean = true,
) {
    interface MediaSessionListener {
        fun onMediaActivated(tabId: String, isPrivate: Boolean, mediaSession: MediaSession) {}
        fun onMediaDeactivated(tabId: String, isPrivate: Boolean, mediaSession: MediaSession) {}
        fun onMediaMetadata(
            tabId: String,
            isPrivate: Boolean,
            mediaSession: MediaSession,
            metadata: MediaSession.Metadata,
        ) {}
        fun onMediaFeatures(tabId: String, isPrivate: Boolean, features: Long) {}
        fun onMediaPlay(tabId: String, isPrivate: Boolean, mediaSession: MediaSession) {}
        fun onMediaPause(tabId: String, isPrivate: Boolean, mediaSession: MediaSession) {}
        fun onMediaStop(tabId: String, isPrivate: Boolean, mediaSession: MediaSession) {}
        fun onMediaPositionState(
            tabId: String,
            isPrivate: Boolean,
            state: MediaSession.PositionState,
        ) {}
    }
    private val settings = GeckoSessionSettings.Builder()
        .usePrivateMode(isPrivate)
        .contextId(contextId)
        .userAgentMode(
            if (desktopMode) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            },
        )
        .viewportMode(
            if (desktopMode) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            },
        )
        .useTrackingProtection(useTrackingProtection)
        .build()

    val session: GeckoSession = GeckoSession(settings)

    var state: TabState = TabState(
        tabId = tabId,
        isDesktopMode = desktopMode,
        isPrivate = isPrivate,
    )
        private set

    var historySnapshot: SessionHistorySnapshot = SessionHistorySnapshot()
        private set

    var onStateChanged: ((TabState) -> Unit)? = null

    var navigationListener: SessionNavigationDelegate.Listener? = null

    var contentListener: SessionContentDelegate.Listener? = null

    var mediaSessionListener: MediaSessionListener? = null

    private var promptActivityRef: WeakReference<Activity?> = WeakReference(null)

    val promptDelegate: SessionPromptDelegate = SessionPromptDelegate { promptActivityRef.get() }

    open val isOpen: Boolean
        get() = session.isOpen

    var lastAppliedClearColor: Int? = null
        private set

    open fun setClearColor(color: Int) {
        if (lastAppliedClearColor == color) return
        lastAppliedClearColor = color
        runCatching {
            session.compositorController.setClearColor(color)
        }
    }

    init {
        attachSessionDelegates()
    }

    private fun attachSessionDelegates() {
        if (session.progressDelegate == null) {
            session.progressDelegate = SessionProgressDelegate(::updateState)
        }
        if (session.navigationDelegate == null) {
            session.navigationDelegate =
                SessionNavigationDelegate(tabId, ::updateState, isPrivate = isPrivate) { navigationListener }
        }
        if (session.contentDelegate == null) {
            session.contentDelegate = SessionContentDelegate(::updateState) { contentListener }
        }
        if (session.promptDelegate == null) {
            session.promptDelegate = promptDelegate
        }
        if (session.mediaSessionDelegate == null) {
            session.mediaSessionDelegate = object : MediaSession.Delegate {
                override fun onActivated(geckoSession: GeckoSession, mediaSession: MediaSession) {
                    mediaSessionListener?.onMediaActivated(tabId, isPrivate, mediaSession)
                }

                override fun onDeactivated(geckoSession: GeckoSession, mediaSession: MediaSession) {
                    mediaSessionListener?.onMediaDeactivated(tabId, isPrivate, mediaSession)
                }

                override fun onMetadata(
                    geckoSession: GeckoSession,
                    mediaSession: MediaSession,
                    meta: MediaSession.Metadata,
                ) {
                    mediaSessionListener?.onMediaMetadata(tabId, isPrivate, mediaSession, meta)
                }

                override fun onFeatures(
                    geckoSession: GeckoSession,
                    mediaSession: MediaSession,
                    features: Long,
                ) {
                    mediaSessionListener?.onMediaFeatures(tabId, isPrivate, features)
                }

                override fun onPlay(geckoSession: GeckoSession, mediaSession: MediaSession) {
                    mediaSessionListener?.onMediaPlay(tabId, isPrivate, mediaSession)
                }

                override fun onPause(geckoSession: GeckoSession, mediaSession: MediaSession) {
                    mediaSessionListener?.onMediaPause(tabId, isPrivate, mediaSession)
                }

                override fun onStop(geckoSession: GeckoSession, mediaSession: MediaSession) {
                    mediaSessionListener?.onMediaStop(tabId, isPrivate, mediaSession)
                }

                override fun onPositionState(
                    geckoSession: GeckoSession,
                    mediaSession: MediaSession,
                    state: MediaSession.PositionState,
                ) {
                    mediaSessionListener?.onMediaPositionState(tabId, isPrivate, state)
                }
            }
        }
    }

    fun setPromptActivity(activity: Activity?) {
        promptActivityRef = WeakReference(activity)
    }

    fun updateState(transform: (TabState) -> TabState) {
        val next = transform(state)
        state = next
        onStateChanged?.invoke(next)
    }

    fun updateHistorySnapshot(snapshot: SessionHistorySnapshot) {
        historySnapshot = snapshot
    }

    open fun open(runtime: GeckoRuntime) {
        attachSessionDelegates()
        if (!session.isOpen) {
            session.open(runtime)
        }
    }

    open fun close() {
        detachActivityDelegates()
        historySnapshot = SessionHistorySnapshot()
        session.progressDelegate = null
        session.navigationDelegate = null
        session.contentDelegate = null
        session.promptDelegate = null
        session.historyDelegate = null
        session.scrollDelegate = null
        session.permissionDelegate = null
        session.selectionActionDelegate = null
        session.printDelegate = null
        session.mediaSessionDelegate = null
        mediaSessionListener = null
        if (session.isOpen) {
            session.close()
        }
    }

    open fun setActive(active: Boolean) {
        if (session.isOpen) {
            session.setActive(active)
        }
    }

    open fun setPriorityHint(highPriority: Boolean) {
        val hint = if (highPriority) {
            GeckoSession.PRIORITY_HIGH
        } else {
            GeckoSession.PRIORITY_DEFAULT
        }
        if (session.isOpen) {
            session.setPriorityHint(hint)
        }
    }

    fun setExtensionTabDelegate(
        extension: WebExtension,
        delegate: WebExtension.SessionTabDelegate?,
    ) {
        session.webExtensionController.setTabDelegate(extension, delegate)
    }

    fun setExtensionActionDelegate(
        extension: WebExtension,
        delegate: WebExtension.ActionDelegate?,
    ) {
        session.webExtensionController.setActionDelegate(extension, delegate)
    }

    fun setExtensionMessageDelegate(
        extension: WebExtension,
        delegate: WebExtension.MessageDelegate?,
        nativeApp: String,
    ) {
        session.webExtensionController.setMessageDelegate(extension, delegate, nativeApp)
    }

    fun setExtensionTabActive(
        controller: WebExtensionController?,
        active: Boolean,
    ) {
        if (controller != null && session.isOpen) {
            controller.setTabActive(session, active)
        }
    }

    open fun detachActivityDelegates() {
        onStateChanged = null
        navigationListener = null
        contentListener = null
        session.historyDelegate = null
        session.scrollDelegate = null
        setPromptActivity(null)
        promptDelegate.filePickerLauncher = null
        session.permissionDelegate = null
        session.selectionActionDelegate = null
        session.printDelegate = null
    }

    open fun loadUrl(url: String) {
        session.loadUri(url)
    }

    open fun reload(bypassCache: Boolean = false) {
        val flags = if (bypassCache) {
            GeckoSession.LOAD_FLAGS_BYPASS_CACHE
        } else {
            GeckoSession.LOAD_FLAGS_NONE
        }
        session.reload(flags)
    }

    fun stop() {
        session.stop()
    }

    fun goBack() {
        session.goBack()
    }

    fun goForward() {
        session.goForward()
    }

    open fun gotoHistoryIndex(index: Int): Boolean {
        if (!historySnapshot.isValidTargetIndex(index) || !isOpen) {
            return false
        }
        session.gotoHistoryIndex(index)
        return true
    }

    open fun setDesktopMode(enabled: Boolean) {
        val targetUa = if (enabled) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        val targetViewport = if (enabled) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        val changed = session.settings.userAgentMode != targetUa ||
            session.settings.viewportMode != targetViewport ||
            state.isDesktopMode != enabled
        if (!changed) return
        session.settings.userAgentMode = targetUa
        session.settings.viewportMode = targetViewport
        updateState { it.copy(isDesktopMode = enabled) }
    }

    open fun setUserAgentOverride(userAgent: String?) {
        if (session.settings.userAgentOverride == userAgent) return
        session.settings.userAgentOverride = userAgent
    }

    fun userAgentOverride(): String? = session.settings.userAgentOverride

    open fun restoreState(serializedState: String): Boolean {
        val parsed = GeckoSession.SessionState.fromString(serializedState) ?: return false
        session.restoreState(parsed)
        updateState { it.copy(lastSessionState = serializedState) }
        return true
    }

    fun restoreState(sessionState: GeckoSession.SessionState) {
        session.restoreState(sessionState)
        updateState { it.copy(lastSessionState = sessionState.toString()) }
    }

    fun recover(runtime: GeckoRuntime): Boolean {
        open(runtime)
        updateState { it.copy(isCrashed = false, isSuspended = false) }
        val saved = state.lastSessionState
        if (!saved.isNullOrEmpty() && restoreState(saved)) {
            return true
        }
        if (state.url.isNotBlank()) {
            loadUrl(state.url)
            return true
        }
        return false
    }

    companion object {
        const val PRIVATE_CONTEXT_ID = "corsac-private"
    }
}

data class SessionHistoryEntry(
    val index: Int,
    val url: String,
    val title: String,
)

data class SessionHistorySnapshot(
    val entries: List<SessionHistoryEntry> = emptyList(),
    val currentIndex: Int = -1,
) {
    fun backEntries(): List<SessionHistoryEntry> =
        if (currentIndex <= 0) {
            emptyList()
        } else {
            entries.filter { it.index in 0 until currentIndex }
                .sortedByDescending { it.index }
        }

    fun forwardEntries(): List<SessionHistoryEntry> =
        if (currentIndex < 0) {
            emptyList()
        } else {
            entries.filter { it.index > currentIndex }
                .sortedBy { it.index }
        }

    fun isValidTargetIndex(index: Int): Boolean =
        index != currentIndex &&
            index in entries.indices &&
            entries.any { it.index == index }
}
