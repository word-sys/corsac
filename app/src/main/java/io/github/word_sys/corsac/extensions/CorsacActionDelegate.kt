// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArraySet
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.Image
import org.mozilla.geckoview.WebExtension

class CorsacActionDelegate(
    private val iconSizePx: Int = DEFAULT_ICON_SIZE_PX,
) : WebExtension.ActionDelegate {

    fun interface Listener {
        fun onActionsUpdated(session: GeckoSession?, actions: List<ExtensionActionState>)
    }

    fun interface PopupHandler {
        fun onPopupRequested(
            extension: WebExtension,
            action: WebExtension.Action,
            isToggle: Boolean,
        ): GeckoResult<GeckoSession>?
    }

    private var popupHandler: PopupHandler? = null

    var onPopupRequested: (
        (extension: WebExtension, action: WebExtension.Action, isToggle: Boolean) -> GeckoResult<GeckoSession>?
    )? = null

    fun setPopupHandler(handler: PopupHandler) {
        popupHandler = handler
    }

    fun clearPopupHandler(handler: PopupHandler) {
        if (popupHandler === handler) {
            popupHandler = null
        }
    }

    private data class ActionKey(
        val extensionId: String,
        val type: ExtensionActionType,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Listener>()
    private val lock = Any()
    private val defaultActions = LinkedHashMap<ActionKey, WebExtension.Action>()
    private val sessionActions = WeakHashMap<GeckoSession, LinkedHashMap<ActionKey, WebExtension.Action>>()
    private val extensionsById = LinkedHashMap<String, WebExtension>()
    private val iconCache = object : LruCache<Image, Bitmap>(MAX_ICON_CACHE_BYTES) {
        override fun sizeOf(key: Image, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val pendingIcons: MutableSet<Image> = Collections.newSetFromMap(WeakHashMap())
    private var activeSession: GeckoSession? = null

    override fun onBrowserAction(
        extension: WebExtension,
        session: GeckoSession?,
        action: WebExtension.Action,
    ) {
        recordAction(extension, session, ExtensionActionType.BROWSER_ACTION, action)
    }

    override fun onPageAction(
        extension: WebExtension,
        session: GeckoSession?,
        action: WebExtension.Action,
    ) {
        recordAction(extension, session, ExtensionActionType.PAGE_ACTION, action)
    }

    override fun onTogglePopup(
        extension: WebExtension,
        action: WebExtension.Action,
    ): GeckoResult<GeckoSession>? =
        popupHandler?.onPopupRequested(extension, action, true)
            ?: onPopupRequested?.invoke(extension, action, true)

    override fun onOpenPopup(
        extension: WebExtension,
        action: WebExtension.Action,
    ): GeckoResult<GeckoSession>? =
        popupHandler?.onPopupRequested(extension, action, false)
            ?: onPopupRequested?.invoke(extension, action, false)

    fun attachToExtension(extension: WebExtension) {
        synchronized(lock) {
            extensionsById[extension.id] = extension
        }
        extension.setActionDelegate(this)
    }

    fun removeExtension(extensionId: String) {
        val shouldNotify: Boolean
        val currentActive: GeckoSession?
        synchronized(lock) {
            extensionsById.remove(extensionId)
            val removedDefault = defaultActions.keys.removeAll { it.extensionId == extensionId }
            var removedSession = false
            for (map in sessionActions.values) {
                if (map.keys.removeAll { it.extensionId == extensionId }) {
                    removedSession = true
                }
            }
            shouldNotify = removedDefault || removedSession
            currentActive = activeSession
        }
        if (shouldNotify) {
            notifyListeners(currentActive)
        }
    }

    fun clearSession(session: GeckoSession) {
        val shouldNotify: Boolean
        synchronized(lock) {
            val removed = sessionActions.remove(session)
            shouldNotify = activeSession === session && !removed.isNullOrEmpty()
        }
        if (shouldNotify) {
            notifyListeners(session)
        }
    }

    fun setActiveSession(session: GeckoSession?) {
        val shouldNotify: Boolean
        synchronized(lock) {
            val previous = activeSession
            if (previous === session) return
            val prevHadActions = previous != null && !sessionActions[previous].isNullOrEmpty()
            val nextHasActions = session != null && !sessionActions[session].isNullOrEmpty()
            activeSession = session
            shouldNotify = defaultActions.isNotEmpty() || prevHadActions || nextHasActions
        }
        if (shouldNotify) {
            notifyListeners(session)
        }
    }

    fun trimIconCache() {
        synchronized(lock) {
            iconCache.evictAll()
        }
    }

    fun addListener(listener: Listener, notifyImmediately: Boolean = true) {
        listeners.add(listener)
        if (notifyImmediately) {
            val session = synchronized(lock) { activeSession }
            val actions = actionsForSession(session)
            runOnMain {
                if (listeners.contains(listener)) {
                    listener.onActionsUpdated(session, actions)
                }
            }
        }
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun actionsForSession(session: GeckoSession?): List<ExtensionActionState> {
        synchronized(lock) {
            val perSession = if (session != null) sessionActions[session] else null
            if (defaultActions.isEmpty() && (perSession == null || perSession.isEmpty())) {
                return emptyList()
            }
            val keys = LinkedHashSet<ActionKey>()
            keys.addAll(defaultActions.keys)
            if (perSession != null) {
                keys.addAll(perSession.keys)
            }
            val result = ArrayList<ExtensionActionState>(keys.size)
            for (key in keys) {
                val extension = extensionsById[key.extensionId] ?: continue
                val defaultAction = defaultActions[key]
                val overrideAction = perSession?.get(key)
                val merged = when {
                    overrideAction != null && defaultAction != null ->
                        overrideAction.withDefault(defaultAction)
                    overrideAction != null -> overrideAction
                    defaultAction != null -> defaultAction
                    else -> continue
                }
                val iconBitmap = merged.icon?.let { iconCache.get(it) }
                val state = ExtensionActionState.fromGeckoAction(
                    extension = extension,
                    type = key.type,
                    action = merged,
                    iconBitmap = iconBitmap,
                )
                if (key.type == ExtensionActionType.PAGE_ACTION && !state.enabled) {
                    continue
                }
                result.add(state)
            }
            return result.sortedWith(
                compareBy<ExtensionActionState>(
                    { it.extensionName.lowercase(Locale.ROOT) },
                    { it.type.ordinal },
                    { it.extensionId },
                ),
            )
        }
    }

    private fun recordAction(
        extension: WebExtension,
        session: GeckoSession?,
        type: ExtensionActionType,
        action: WebExtension.Action,
    ) {
        val key = ActionKey(extension.id, type)
        val merged: WebExtension.Action
        val shouldNotify: Boolean
        val currentActive: GeckoSession?
        synchronized(lock) {
            extensionsById[extension.id] = extension
            if (session == null) {
                defaultActions[key] = action
                merged = action
                shouldNotify = true
            } else {
                val map = sessionActions.getOrPut(session) { LinkedHashMap() }
                map[key] = action
                val defaultAction = defaultActions[key]
                merged = if (defaultAction != null) action.withDefault(defaultAction) else action
                shouldNotify = session === activeSession
            }
            currentActive = activeSession
        }

        val icon = merged.icon
        if (icon != null) {
            ensureIconLoaded(icon, session)
        }
        if (shouldNotify) {
            notifyListeners(currentActive)
        }
    }

    private fun ensureIconLoaded(icon: Image, targetSession: GeckoSession?) {
        val shouldFetch = synchronized(lock) {
            if (iconCache.get(icon) != null || !pendingIcons.add(icon)) {
                false
            } else {
                true
            }
        }
        if (!shouldFetch) return
        try {
            icon.getBitmap(iconSizePx).accept(
                { bitmap ->
                    val shouldNotify: Boolean
                    val currentActive: GeckoSession?
                    synchronized(lock) {
                        pendingIcons.remove(icon)
                        if (bitmap != null) {
                            iconCache.put(icon, bitmap)
                        }
                        currentActive = activeSession
                        shouldNotify = bitmap != null &&
                            (targetSession == null || targetSession === currentActive)
                    }
                    if (shouldNotify) {
                        notifyListeners(currentActive)
                    }
                },
                {
                    synchronized(lock) {
                        pendingIcons.remove(icon)
                    }
                },
            )
        } catch (_: Throwable) {
            synchronized(lock) {
                pendingIcons.remove(icon)
            }
        }
    }

    private fun notifyListeners(session: GeckoSession?) {
        val actions = actionsForSession(session)
        runOnMain {
            for (listener in listeners) {
                listener.onActionsUpdated(session, actions)
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        const val DEFAULT_ICON_SIZE_PX = 72
        const val MAX_ICON_CACHE_BYTES = 256 * 1024
    }
}
