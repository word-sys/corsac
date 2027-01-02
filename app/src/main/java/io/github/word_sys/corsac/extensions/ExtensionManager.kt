// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.tabs.TabManager
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

class ExtensionManager(
    private val runtimeProvider: () -> GeckoRuntime,
) {
    sealed class ActionOutcome {
        data class Success(
            val extension: WebExtension? = null,
            val updated: Boolean = true,
        ) : ActionOutcome()

        data class Failure(val error: Throwable) : ActionOutcome()
    }

    fun interface Listener {
        fun onExtensionsChanged(extensions: List<WebExtension>)
    }

    var onAttachDelegates: ((WebExtension) -> Unit)? = null
    var onExtensionRemoved: ((String) -> Unit)? = null
    var onOptionsPageOpened: ((extension: WebExtension, openAsTab: Boolean) -> Unit)? = null
    var onExtensionProcessRecovered: ((attempt: Int) -> Unit)? = null
    var onExtensionProcessDisabledPermanently: (() -> Unit)? = null
    internal var clockForTesting: () -> Long = { System.currentTimeMillis() }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val extensionMap = LinkedHashMap<String, WebExtension>()
    private val _extensions = MutableStateFlow<List<WebExtension>>(emptyList())
    val extensions: StateFlow<List<WebExtension>> = _extensions.asStateFlow()

    @Volatile
    private var initialized = false
    private var boundController: WebExtensionController? = null
    private var extensionProcessRecoveryAttempts: Int = 0
    private var extensionProcessWindowStartMs: Long = 0L
    private var promptActivityRef: WeakReference<Activity>? = null
    private var tabDelegate: WebExtension.TabDelegate? = null
    private var tabManagerProvider: (() -> TabManager)? = null
    private var warmSessionsProvider: (() -> List<CorsacSession>)? = null
    @Volatile
    private var activeTabSession: GeckoSession? = null
    @Volatile
    private var enabledExtensionsCache: List<WebExtension> = emptyList()
    @Volatile
    private var activeUserExtensionCountCache: Int = 0
    private val metadataIconLock = Any()
    private val metadataIconCache = object : LruCache<String, Bitmap>(MAX_METADATA_ICON_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val pendingMetadataIcons = HashMap<String, MutableList<(Bitmap?) -> Unit>>()

    val promptDelegate = CorsacExtensionPromptDelegate {
        promptActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    }
    val actionDelegate = CorsacActionDelegate()

    val controller: WebExtensionController
        get() {
            boundController?.let { return it }
            ensureInitialized()
            return boundController ?: runtimeProvider().webExtensionController
        }

    private val addonManagerDelegate = object : WebExtensionController.AddonManagerDelegate {
        override fun onInstalled(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onEnabled(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onDisabled(extension: WebExtension) {
            detachSessionDelegates(extension)
            actionDelegate.removeExtension(extension.id)
            upsertExtension(extension)
        }

        override fun onOptionalPermissionsChanged(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onReady(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onUninstalled(extension: WebExtension) {
            removeExtension(extension.id)
        }
    }

    private val extensionProcessDelegate = object : WebExtensionController.ExtensionProcessDelegate {
        override fun onDisabledProcessSpawning() {
            handleDisabledExtensionProcessSpawning {
                boundController?.enableExtensionProcessSpawning()
            }
        }
    }

    internal fun handleDisabledExtensionProcessSpawning(enableAction: () -> Unit): Boolean {
        val attempt: Int?
        synchronized(lock) {
            val now = clockForTesting()
            if (extensionProcessRecoveryAttempts == 0 ||
                (now - extensionProcessWindowStartMs) >= EXTENSION_PROCESS_RECOVERY_WINDOW_MS
            ) {
                extensionProcessRecoveryAttempts = 0
                extensionProcessWindowStartMs = now
            }
            if (extensionProcessRecoveryAttempts < MAX_EXTENSION_PROCESS_RECOVERIES_IN_WINDOW) {
                extensionProcessRecoveryAttempts++
                attempt = extensionProcessRecoveryAttempts
            } else {
                attempt = null
            }
        }
        return if (attempt != null) {
            enableAction()
            onExtensionProcessRecovered?.invoke(attempt)
            true
        } else {
            onExtensionProcessDisabledPermanently?.invoke()
            false
        }
    }

    fun recoverExtensionProcess() {
        synchronized(lock) {
            extensionProcessRecoveryAttempts = 0
            extensionProcessWindowStartMs = 0L
        }
        boundController?.enableExtensionProcessSpawning()
    }

    fun initialize() {
        ensureInitialized()
    }

    fun ensureInitialized(runtime: GeckoRuntime = runtimeProvider()) {
        val webExtController: WebExtensionController?
        synchronized(lock) {
            if (initialized && boundController != null) {
                return
            }
            webExtController = runtime.webExtensionController
            boundController = webExtController
            initialized = true
        }
        val controllerToBind = webExtController ?: return
        runOnMain {
            controllerToBind.setAddonManagerDelegate(addonManagerDelegate)
            controllerToBind.setPromptDelegate(promptDelegate)
            controllerToBind.setExtensionProcessDelegate(extensionProcessDelegate)
            refresh()
        }
    }

    fun attachPromptActivity(activity: Activity) {
        promptActivityRef = WeakReference(activity)
    }

    fun detachPromptActivity(activity: Activity) {
        if (promptActivityRef?.get() === activity) {
            promptActivityRef = null
        }
    }

    fun currentExtensions(): List<WebExtension> = _extensions.value

    fun userExtensions(): List<WebExtension> = currentExtensions().filter { !it.isBuiltIn }

    fun activeUserExtensionCount(): Int = activeUserExtensionCountCache

    fun getCachedExtensionIcon(extension: WebExtension, sizePx: Int): Bitmap? {
        val key = metadataIconKey(extension, sizePx)
        return synchronized(metadataIconLock) { metadataIconCache.get(key) }
    }

    fun loadExtensionIcon(
        extension: WebExtension,
        sizePx: Int,
        onLoaded: (Bitmap?) -> Unit,
    ) {
        val key = metadataIconKey(extension, sizePx)
        val cached = synchronized(metadataIconLock) { metadataIconCache.get(key) }
        if (cached != null) {
            onLoaded(cached)
            return
        }
        val image = extension.metaData.icon
        @Suppress("SENSELESS_COMPARISON")
        if (image == null) {
            onLoaded(null)
            return
        }
        val shouldStart = synchronized(metadataIconLock) {
            val existingWaiters = pendingMetadataIcons[key]
            if (existingWaiters != null) {
                existingWaiters.add(onLoaded)
                false
            } else {
                pendingMetadataIcons[key] = mutableListOf(onLoaded)
                true
            }
        }
        if (!shouldStart) return
        try {
            image.getBitmap(sizePx).accept(
                { bitmap ->
                    val waiters = synchronized(metadataIconLock) {
                        if (bitmap != null) {
                            metadataIconCache.put(key, bitmap)
                        }
                        pendingMetadataIcons.remove(key)
                    }.orEmpty()
                    runOnMain {
                        for (waiter in waiters) {
                            waiter(bitmap)
                        }
                    }
                },
                {
                    val waiters = synchronized(metadataIconLock) {
                        pendingMetadataIcons.remove(key)
                    }.orEmpty()
                    runOnMain {
                        for (waiter in waiters) {
                            waiter(null)
                        }
                    }
                },
            )
        } catch (_: Throwable) {
            val waiters = synchronized(metadataIconLock) {
                pendingMetadataIcons.remove(key)
            }.orEmpty()
            runOnMain {
                for (waiter in waiters) {
                    waiter(null)
                }
            }
        }
    }

    fun trimIconCaches() {
        synchronized(metadataIconLock) {
            metadataIconCache.evictAll()
        }
        actionDelegate.trimIconCache()
    }

    fun findById(id: String): WebExtension? = synchronized(lock) { extensionMap[id] }

    fun addListener(listener: Listener, notifyImmediately: Boolean = true) {
        listeners.add(listener)
        if (notifyImmediately) {
            val snapshot = currentExtensions()
            runOnMain {
                if (listeners.contains(listener)) {
                    listener.onExtensionsChanged(snapshot)
                }
            }
        }
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun enable(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.enable(extension, WebExtensionController.EnableSource.USER).accept(
                { updated ->
                    val resolved = updated ?: extension
                    upsertExtension(resolved)
                    attachDelegates(resolved)
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Enable failed")),
                    )
                },
            )
        }
    }

    fun disable(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.disable(extension, WebExtensionController.EnableSource.USER).accept(
                { updated ->
                    val resolved = updated ?: extension
                    detachSessionDelegates(resolved)
                    actionDelegate.removeExtension(resolved.id)
                    upsertExtension(resolved)
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Disable failed")),
                    )
                },
            )
        }
    }

    fun update(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.update(extension).accept(
                { updated ->
                    if (updated == null) {
                        onComplete?.invoke(ActionOutcome.Success(extension, updated = false))
                    } else {
                        upsertExtension(updated)
                        attachDelegates(updated)
                        onComplete?.invoke(ActionOutcome.Success(updated, updated = true))
                    }
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Update failed")),
                    )
                },
            )
        }
    }

    fun setAllowedInPrivateBrowsing(
        extension: WebExtension,
        allowed: Boolean,
        onComplete: ((ActionOutcome) -> Unit)? = null,
    ) {
        val targetController = controller
        runOnMain {
            targetController.setAllowedInPrivateBrowsing(extension, allowed).accept(
                { updated ->
                    val resolved = updated ?: extension
                    upsertExtension(resolved)
                    if (resolved.metaData.enabled) {
                        attachDelegates(resolved)
                    }
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(
                            error ?: IllegalStateException("Private browsing toggle failed"),
                        ),
                    )
                },
            )
        }
    }

    fun uninstall(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.uninstall(extension).accept(
                {
                    removeExtension(extension.id)
                    onComplete?.invoke(ActionOutcome.Success(null))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Uninstall failed")),
                    )
                },
            )
        }
    }

    fun hasOptionsPage(extension: WebExtension): Boolean =
        !extension.metaData.optionsPageUrl.isNullOrBlank()

    fun openOptionsPage(
        extension: WebExtension,
        onDismissHost: (() -> Unit)? = null,
    ): Boolean {
        val optionsUrl = extension.metaData.optionsPageUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return false
        val manager = tabManagerProvider?.invoke() ?: return false
        val openAsTab = extension.metaData.openOptionsPageInTab
        runOnMain {
            if (!openAsTab) {
                val existing = manager.tabStore.normalTabs().firstOrNull { it.url == optionsUrl }
                if (existing != null) {
                    manager.selectTab(existing.id)
                } else {
                    manager.createTab(
                        url = optionsUrl,
                        isPrivate = false,
                        select = true,
                        desktopMode = false,
                    )
                }
            } else {
                manager.createTab(
                    url = optionsUrl,
                    isPrivate = false,
                    select = true,
                    desktopMode = false,
                )
            }
            onDismissHost?.invoke()
            onOptionsPageOpened?.invoke(extension, openAsTab)
        }
        return true
    }

    fun setTabDelegate(delegate: WebExtension.TabDelegate) {
        tabDelegate = delegate
        val snapshot = currentExtensions()
        if (snapshot.isEmpty()) return
        runOnMain {
            for (ext in snapshot) {
                if (ext.metaData.enabled) {
                    ext.setTabDelegate(delegate)
                }
            }
        }
    }

    fun setTabManagerProvider(
        provider: () -> TabManager,
        warmSessionsProvider: (() -> List<CorsacSession>)? = null,
    ) {
        tabManagerProvider = provider
        this.warmSessionsProvider = warmSessionsProvider
    }

    fun reattachAllDelegates() {
        val snapshot = currentExtensions()
        runOnMain {
            snapshot.forEach(::attachDelegates)
            reassertActiveTabSession()
        }
    }

    private fun currentWarmSessions(): List<CorsacSession> {
        warmSessionsProvider?.let { return it() }
        return tabManagerProvider?.invoke()?.warmSessions().orEmpty()
    }

    private fun reassertActiveTabSession() {
        runOnMain {
            val active = activeTabSession ?: return@runOnMain
            val activeController = boundController
            if (activeController != null && active.isOpen) {
                activeController.setTabActive(active, true)
            }
            actionDelegate.setActiveSession(active)
        }
    }

    fun bindSessionDelegates(session: CorsacSession) {
        val managerProvider = tabManagerProvider ?: return
        val enabled = enabledExtensionsCache
        if (enabled.isEmpty()) return
        runOnMain {
            val sessionTabDelegate = CorsacSessionTabDelegate(session.tabId, managerProvider)
            for (ext in enabled) {
                session.setExtensionTabDelegate(ext, sessionTabDelegate)
                session.setExtensionActionDelegate(ext, actionDelegate)
            }
        }
    }

    fun setActiveTabSession(session: CorsacSession?) {
        runOnMain {
            val previous = activeTabSession
            val next = session?.session
            if (previous === next) return@runOnMain
            val activeController = boundController ?: if (session != null) controller else null
            if (previous != null && activeController != null && previous.isOpen) {
                activeController.setTabActive(previous, false)
            }
            activeTabSession = next
            if (next != null && activeController != null && next.isOpen) {
                activeController.setTabActive(next, true)
            }
            actionDelegate.setActiveSession(next)
        }
    }

    fun onSessionClosing(session: CorsacSession) {
        val extensions = currentExtensions()
        if (extensions.isEmpty() && activeTabSession !== session.session) {
            actionDelegate.clearSession(session.session)
            return
        }
        runOnMain {
            val activeController = boundController
            if (activeTabSession === session.session) {
                if (activeController != null && session.isOpen) {
                    activeController.setTabActive(session.session, false)
                }
                activeTabSession = null
                actionDelegate.setActiveSession(null)
            }
            for (ext in extensions) {
                session.setExtensionTabDelegate(ext, null)
                session.setExtensionActionDelegate(ext, null)
            }
            actionDelegate.clearSession(session.session)
        }
    }

    fun attachDelegates(extension: WebExtension) {
        if (!extension.metaData.enabled) return
        val callback = onAttachDelegates
        val activeTabDelegate = tabDelegate
        val managerProvider = tabManagerProvider
        runOnMain {
            actionDelegate.attachToExtension(extension)
            activeTabDelegate?.let { extension.setTabDelegate(it) }
            if (managerProvider != null) {
                for (session in currentWarmSessions()) {
                    val delegate = CorsacSessionTabDelegate(session.tabId, managerProvider)
                    session.setExtensionTabDelegate(extension, delegate)
                    session.setExtensionActionDelegate(extension, actionDelegate)
                }
            }
            callback?.invoke(extension)
        }
    }

    private fun detachSessionDelegates(extension: WebExtension) {
        if (tabManagerProvider == null && warmSessionsProvider == null) return
        runOnMain {
            for (session in currentWarmSessions()) {
                session.setExtensionTabDelegate(extension, null)
                session.setExtensionActionDelegate(extension, null)
            }
        }
    }

    fun refresh(onComplete: ((List<WebExtension>) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.list().accept(
                { list ->
                    val wasEmpty = _extensions.value.isEmpty()
                    val snapshot = synchronized(lock) {
                        extensionMap.clear()
                        list?.forEach { ext ->
                            extensionMap[ext.id] = ext
                        }
                        sortedSnapshotLocked().also(::updateDerivedCachesLocked)
                    }
                    if (snapshot.isNotEmpty()) {
                        snapshot.forEach(::attachDelegates)
                    }
                    if (snapshot.isNotEmpty() || activeTabSession != null) {
                        reassertActiveTabSession()
                    }
                    if (!wasEmpty || snapshot.isNotEmpty()) {
                        publish(snapshot)
                    }
                    onComplete?.invoke(snapshot)
                },
                {
                    onComplete?.invoke(currentExtensions())
                },
            )
        }
    }

    fun upsertExtension(extension: WebExtension) {
        val snapshot = synchronized(lock) {
            extensionMap[extension.id] = extension
            sortedSnapshotLocked().also(::updateDerivedCachesLocked)
        }
        attachDelegates(extension)
        if (extension.metaData.enabled) {
            reassertActiveTabSession()
        }
        publish(snapshot)
    }

    fun removeExtension(extensionId: String) {
        val snapshot = synchronized(lock) {
            if (extensionMap.remove(extensionId) == null) {
                return
            }
            sortedSnapshotLocked().also(::updateDerivedCachesLocked)
        }
        evictMetadataIconsFor(extensionId)
        onExtensionRemoved?.invoke(extensionId)
        actionDelegate.removeExtension(extensionId)
        publish(snapshot)
    }

    private fun updateDerivedCachesLocked(snapshot: List<WebExtension>) {
        enabledExtensionsCache = snapshot.filter { it.metaData.enabled }
        activeUserExtensionCountCache = snapshot.count { !it.isBuiltIn && it.metaData.enabled }
    }

    private fun metadataIconKey(extension: WebExtension, sizePx: Int): String =
        "${extension.id}@${extension.metaData.version.orEmpty()}@$sizePx"

    private fun evictMetadataIconsFor(extensionId: String) {
        val prefix = "$extensionId@"
        synchronized(metadataIconLock) {
            for (key in metadataIconCache.snapshot().keys) {
                if (key.startsWith(prefix)) {
                    metadataIconCache.remove(key)
                }
            }
        }
    }

    private fun sortedSnapshotLocked(): List<WebExtension> =
        extensionMap.values.sortedWith(
            compareBy<WebExtension>(
                { (it.metaData.name ?: it.id).lowercase(Locale.ROOT) },
                { it.id },
            ),
        )

    private fun publish(snapshot: List<WebExtension>) {
        _extensions.value = snapshot
        runOnMain {
            for (listener in listeners) {
                listener.onExtensionsChanged(snapshot)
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
        const val MAX_METADATA_ICON_CACHE_BYTES = 512 * 1024
        internal const val MAX_EXTENSION_PROCESS_RECOVERIES_IN_WINDOW = 3
        internal const val EXTENSION_PROCESS_RECOVERY_WINDOW_MS = 60_000L
    }
}
