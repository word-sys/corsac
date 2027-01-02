// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.util.CorsacExecutors
import java.util.Collections
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoView

class TabManager(
    val tabStore: TabStore,
    val sessionPool: SessionPool,
    val serializer: SessionStateSerializer,
    val thumbnailManager: TabThumbnailManager,
    private val runtimeProvider: () -> GeckoRuntime,
    private val undoTimeoutMs: Long = UNDO_TIMEOUT_MS,
    private val scheduleUndoExpiry: (Long, () -> Unit) -> () -> Unit = defaultUndoScheduler(),
    private val persistDebounceMs: Long = 0L,
    private val schedulePersist: (Long, () -> Unit) -> () -> Unit = defaultUndoScheduler(),
    private val runIo: (() -> Unit) -> Unit = defaultIoRunner(),
    private val onPrivateTabCountChanged: (Int) -> Unit = {},
    private val clearPrivateContext: () -> Unit = {},
    private val clearSessionContext: (String) -> Unit = {},
    private val isDisposableContainer: (String?) -> Boolean = { it == TabContainer.ID_DISPOSABLE },
) {
    var onPrivateContextCleared: (() -> Unit)? = null
    var onPrivateTabCountListener: ((Int) -> Unit)? = null

    private constructor(
        context: Context,
        runtimeProvider: () -> GeckoRuntime,
        store: TabStore,
        isDisposableContainer: (String?) -> Boolean,
    ) : this(
        tabStore = store,
        sessionPool = SessionPool(context.applicationContext, store),
        serializer = SessionStateSerializer(context.applicationContext),
        thumbnailManager = TabThumbnailManager(context.applicationContext),
        runtimeProvider = runtimeProvider,
        persistDebounceMs = DEFAULT_PERSIST_DEBOUNCE_MS,
        onPrivateTabCountChanged = { count ->
            PrivateBrowsingNotification.update(context.applicationContext, count)
        },
        clearPrivateContext = {
            try {
                runtimeProvider().storageController
                    .clearDataForSessionContext(CorsacSession.PRIVATE_CONTEXT_ID)
            } catch (_: Throwable) {
            }
        },
        clearSessionContext = { contextId ->
            try {
                runtimeProvider().storageController
                    .clearDataForSessionContext(contextId)
            } catch (_: Throwable) {
            }
        },
        isDisposableContainer = isDisposableContainer,
    )

    constructor(
        context: Context,
        runtimeProvider: () -> GeckoRuntime,
    ) : this(
        context = context,
        runtimeProvider = runtimeProvider,
        store = TabStore(),
        isDisposableContainer = { it == TabContainer.ID_DISPOSABLE },
    )

    constructor(
        context: Context,
        runtimeProvider: () -> GeckoRuntime,
        isDisposableContainer: (String?) -> Boolean,
    ) : this(
        context = context,
        runtimeProvider = runtimeProvider,
        store = TabStore(),
        isDisposableContainer = isDisposableContainer,
    )

    data class ClosedTabEntry(
        val tab: TabModel,
        val originalIndex: Int,
    )

    data class ClosedTabsBatch(
        val entries: List<ClosedTabEntry>,
        val previousActiveTabId: String?,
        val isPrivate: Boolean,
    ) {
        val count: Int
            get() = entries.size
    }

    data class RecentlyClosedTab(
        val id: String,
        val url: String,
        val title: String,
        val isDesktopMode: Boolean = false,
        val containerId: String? = null,
        val isPinned: Boolean = false,
        val serializedState: String? = null,
        val closedAt: Long = System.currentTimeMillis(),
    )

    data class NewSessionTab(
        val tab: TabModel,
        val session: CorsacSession,
    )

    private val undoLock = Any()
    private val persistLock = Any()
    private var cancelPendingPersist: (() -> Unit)? = null
    private val recentlyClosedLock = Any()
    private val recentlyClosed = ArrayDeque<RecentlyClosedTab>(MAX_RECENTLY_CLOSED_TABS)
    private var pendingUndo: ClosedTabsBatch? = null
    private var cancelPendingExpiry: (() -> Unit)? = null
    private var restoredFromDisk = false
    @Volatile
    private var privateContextUsed = false
    @Volatile
    private var deferDisposableCleanup = false
    private var lastNotifiedPrivateCount: Int = -1
    private val usedDisposableContainerIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    var onSessionCreated: ((CorsacSession) -> Unit)?
        get() = sessionPool.onSessionCreated
        set(value) {
            sessionPool.onSessionCreated = value
        }

    var onSessionClosing: ((CorsacSession) -> Unit)?
        get() = sessionPool.onSessionClosing
        set(value) {
            sessionPool.onSessionClosing = value
        }

    fun warmSessions(): List<CorsacSession> = sessionPool.warmSessions()

    fun deactivateWarmSessions(keepAliveTabIds: Set<String> = emptySet()) {
        sessionPool.warmSessions().forEach { session ->
            if (session.tabId in keepAliveTabIds) {
                session.setPriorityHint(true)
            } else {
                session.setActive(false)
                session.setPriorityHint(false)
            }
        }
    }

    fun syncTabPriorityHints(activeTabId: String?) {
        sessionPool.warmSessions().forEach { session ->
            session.setPriorityHint(activeTabId != null && session.tabId == activeTabId)
        }
    }

    fun sleepIdleTabs(
        maxIdleMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        keepAliveTabIds: Set<String> = emptySet(),
    ): List<String> {
        val evicted = sessionPool.evictIdleSessions(
            maxIdleMs = maxIdleMs,
            nowMs = nowMs,
            protectedTabId = tabStore.activeTabId(),
            additionalProtectedTabIds = keepAliveTabIds,
        )
        if (evicted.isNotEmpty()) {
            persistAsync()
        }
        return evicted
    }

    fun sleepBackgroundTabs(
        keepAliveTabIds: Set<String> = emptySet(),
    ): List<String> {
        val evicted = sessionPool.evictBackgroundSessions(
            protectedTabId = tabStore.activeTabId(),
            additionalProtectedTabIds = keepAliveTabIds,
            preservePinned = true,
        )
        if (evicted.isNotEmpty()) {
            persistAsync()
        }
        return evicted
    }

    fun countSleepableBackgroundTabs(
        keepAliveTabIds: Set<String> = emptySet(),
    ): Int = sessionPool.countEvictableBackgroundSessions(
        protectedTabId = tabStore.activeTabId(),
        additionalProtectedTabIds = keepAliveTabIds,
        preservePinned = true,
    )

    private val privateStateListener = TabStore.Listener { snapshot ->
        syncPrivateBrowsingState(snapshot)
    }

    init {
        tabStore.addListener(privateStateListener)
        if (sessionPool.lazyStateLoader == null) {
            sessionPool.lazyStateLoader = { tabId -> serializer.loadTabState(tabId) }
        }
        if (sessionPool.hasUnloadedStateCheck == null) {
            sessionPool.hasUnloadedStateCheck = { tabId -> serializer.hasUnloadedTabState(tabId) }
        }
        if (sessionPool.asyncStateLoader == null) {
            sessionPool.asyncStateLoader = { tabId, onLoaded ->
                serializer.loadTabStateAsync(tabId, onLoaded = onLoaded)
            }
        }
    }

    fun restoreOrCreateInitialTab(
        initialUrl: String?,
        defaultUrl: String,
        restoreSavedTabs: Boolean = true,
        deferPersistOnCreate: Boolean = false,
        replaceActiveTab: Boolean = false,
    ): TabModel {
        if (!restoredFromDisk) {
            restoredFromDisk = true
            if (restoreSavedTabs) {
                val restored = serializer.load()
                if (restored.tabs.isNotEmpty()) {
                    tabStore.addAll(restored.tabs, restored.activeTabId)
                }
            }
        }
        if (!initialUrl.isNullOrBlank()) {
            if (replaceActiveTab) {
                val active = tabStore.activeTab()
                if (active != null && !active.isPrivate) {
                    sessionPool.release(active.id, closeSession = true)
                    val updated = tabStore.update(active.id) { current ->
                        current.copy(
                            url = initialUrl,
                            title = "",
                            isSuspended = false,
                            serializedState = null,
                        )
                    } ?: active.copy(
                        url = initialUrl,
                        title = "",
                        isSuspended = false,
                        serializedState = null,
                    )
                    if (!deferPersistOnCreate) {
                        persistAsync()
                    }
                    return updated
                }
            }
            return createTab(
                url = initialUrl,
                isPrivate = false,
                select = true,
                persist = !deferPersistOnCreate,
            )
        }
        tabStore.activeTab()?.let { return it }
        return createTab(
            url = defaultUrl,
            isPrivate = false,
            select = true,
            persist = !deferPersistOnCreate,
        )
    }

    fun loadSavedSnapshotFromDisk(): SessionStateSerializer.RestoredSession = serializer.load()

    fun restoreSavedSnapshot(restored: SessionStateSerializer.RestoredSession): TabModel? {
        if (restored.tabs.isEmpty()) return null
        val existingTabs = tabStore.allTabs()
        if (existingTabs.size == 1 &&
            !existingTabs[0].isPrivate &&
            existingTabs[0].serializedState.isNullOrEmpty() &&
            (existingTabs[0].url.equals("about:home", ignoreCase = true) ||
                existingTabs[0].url.equals("about:newtab", ignoreCase = true))
        ) {
            sessionPool.release(existingTabs[0].id, closeSession = true)
            tabStore.remove(existingTabs[0].id)
        }
        tabStore.addAll(restored.tabs, restored.activeTabId)
        persistAsync()
        return tabStore.activeTab()
    }

    fun pruneOrphanThumbnails() {
        val tabs = tabStore.snapshot().tabs
        if (tabs.isEmpty()) return
        thumbnailManager.pruneOrphans(tabs.mapTo(HashSet(tabs.size)) { it.id })
    }

    fun createTab(
        url: String = "",
        isPrivate: Boolean = false,
        parentTabId: String? = null,
        select: Boolean = true,
        desktopMode: Boolean = false,
        containerId: String? = null,
        persist: Boolean = true,
    ): TabModel {
        val effectiveContainerId = if (isPrivate) null else containerId?.takeIf { it.isNotBlank() }
        val tab = TabModel(
            id = UUID.randomUUID().toString(),
            url = url,
            isPrivate = isPrivate,
            isDesktopMode = desktopMode,
            parentTabId = parentTabId,
            isSuspended = false,
            containerId = effectiveContainerId,
        )
        val insertIndex = parentTabId
            ?.let { tabStore.indexOf(it) }
            ?.takeIf { it >= 0 }
            ?.plus(1)
        tabStore.add(tab, index = insertIndex, select = select)
        if (!isPrivate && effectiveContainerId != null && isDisposableContainer(effectiveContainerId)) {
            usedDisposableContainerIds.add(effectiveContainerId)
        } else if (!isPrivate && persist) {
            persistAsync()
        }
        return tab
    }

    fun openBackgroundTab(
        url: String,
        parentTabId: String? = tabStore.activeTabId(),
        containerIdOverride: String? = null,
        useContainerOverride: Boolean = false,
    ): TabModel {
        val parent = parentTabId?.let { tabStore.getTab(it) }
        val isPrivate = parent?.isPrivate == true
        val desktopMode = parent?.isDesktopMode == true
        val containerId = when {
            isPrivate -> null
            useContainerOverride -> containerIdOverride?.takeIf { it.isNotBlank() }
            else -> parent?.containerId
        }
        return createTab(
            url = url,
            isPrivate = isPrivate,
            parentTabId = parent?.id,
            select = false,
            desktopMode = desktopMode,
            containerId = containerId,
        )
    }

    fun openChildTabForNewSession(openerTabId: String, uri: String): NewSessionTab {
        val opener = tabStore.getTab(openerTabId)
        val isPrivate = opener?.isPrivate == true
        val desktopMode = opener?.isDesktopMode == true
        val containerId = if (isPrivate) null else opener?.containerId
        val parentId = opener?.id ?: openerTabId
        val childTab = TabModel(
            id = UUID.randomUUID().toString(),
            url = uri,
            isPrivate = isPrivate,
            isDesktopMode = desktopMode,
            parentTabId = parentId,
            isSuspended = false,
            containerId = containerId,
        )
        val insertIndex = tabStore.indexOf(parentId).takeIf { it >= 0 }?.plus(1)
        tabStore.add(childTab, index = insertIndex, select = false)
        val childSession = sessionPool.registerUnopened(childTab, protectedTabId = parentId)
        if (isPrivate) {
            privateContextUsed = true
        } else if (containerId != null && isDisposableContainer(containerId)) {
            usedDisposableContainerIds.add(containerId)
        } else {
            persistAsync()
        }
        return NewSessionTab(tab = childTab, session = childSession)
    }

    fun openTabForExtension(
        url: String,
        isPrivate: Boolean,
        index: Int? = null,
    ): NewSessionTab {
        val currentSize = tabStore.snapshot().tabs.size
        val clampedIndex = index?.coerceIn(0, currentSize)
        val tab = TabModel(
            id = UUID.randomUUID().toString(),
            url = url,
            isPrivate = isPrivate,
            isDesktopMode = false,
            parentTabId = null,
            isSuspended = false,
        )
        // Must stay unselected until WebExtensionController opens the returned session.
        tabStore.add(tab, index = clampedIndex, select = false)
        val session = sessionPool.registerUnopened(tab, protectedTabId = tabStore.activeTabId())
        if (isPrivate) {
            privateContextUsed = true
        } else {
            persistAsync()
        }
        return NewSessionTab(tab = tab, session = session)
    }

    fun selectTab(tabId: String): TabModel? {
        val selected = tabStore.selectTab(tabId) ?: return null
        persistAsync()
        return selected
    }

    fun setDesktopMode(
        tabId: String,
        enabled: Boolean,
        reloadIfWarm: Boolean = true,
    ): TabModel? {
        val current = tabStore.getTab(tabId) ?: return null
        val updated = tabStore.update(tabId) { it.copy(isDesktopMode = enabled) }
            ?: current.copy(isDesktopMode = enabled)
        val session = sessionPool.get(tabId)
        if (session != null) {
            if (session.userAgentOverride() != null) {
                session.setUserAgentOverride(null)
            }
            session.setDesktopMode(enabled)
            if (reloadIfWarm) {
                val effectiveUrl = session.state.url.ifBlank { updated.url }.trim()
                val isWebReloadable = effectiveUrl.isNotEmpty() &&
                    !effectiveUrl.equals("about:home", ignoreCase = true) &&
                    !effectiveUrl.equals("about:newtab", ignoreCase = true) &&
                    !effectiveUrl.equals("about:blank", ignoreCase = true)
                if (isWebReloadable) {
                    session.reload(bypassCache = true)
                }
            }
        }
        if (!updated.isPrivate) {
            persistAsync()
        }
        return updated
    }

    fun toggleDesktopMode(tabId: String, reloadIfWarm: Boolean = true): TabModel? {
        val current = tabStore.getTab(tabId) ?: return null
        return setDesktopMode(tabId, !current.isDesktopMode, reloadIfWarm = reloadIfWarm)
    }

    fun getOrCreateSession(tab: TabModel): CorsacSession {
        if (tab.isPrivate) {
            privateContextUsed = true
        } else if (!tab.containerId.isNullOrBlank() && isDisposableContainer(tab.containerId)) {
            usedDisposableContainerIds.add(tab.containerId)
        }
        val hadWarmSession = sessionPool.contains(tab.id)
        val session = sessionPool.acquire(tab, runtimeProvider(), tabStore.activeTabId())
        // SessionPool.acquire only auto-loads suspended/restored tabs; load fresh tab URLs here.
        if (!hadWarmSession &&
            !tab.isSuspended &&
            tab.serializedState.isNullOrEmpty() &&
            tab.url.isNotBlank() &&
            session.state.url.isBlank()
        ) {
            session.loadUrl(tab.url)
        }
        return session
    }

    fun syncSessionState(tabId: String, state: TabState) {
        val existing = tabStore.getTab(tabId) ?: return
        val nextUrl = state.url.ifBlank { existing.url }
        val nextTitle = state.title.ifBlank { existing.title }
        val nextSerialized = state.lastSessionState ?: existing.serializedState
        val uiChanged = nextUrl != existing.url ||
            nextTitle != existing.title ||
            state.isDesktopMode != existing.isDesktopMode ||
            state.isSuspended != existing.isSuspended
        if (uiChanged) {
            tabStore.update(tabId) { current ->
                current.copy(
                    url = nextUrl,
                    title = nextTitle,
                    isDesktopMode = state.isDesktopMode,
                    isSuspended = state.isSuspended,
                    serializedState = nextSerialized,
                )
            }
        } else if (nextSerialized != existing.serializedState) {
            tabStore.updateSerializedStateSilently(tabId, nextSerialized)
        }
    }

    fun closeTab(tabId: String): ClosedTabsBatch? {
        commitPendingUndo()
        val snapshot = tabStore.snapshot()
        val index = snapshot.tabs.indexOfFirst { it.id == tabId }
        if (index < 0) return null

        val enrichedTab = enrichFromWarmSession(snapshot.tabs[index])
        val batch = ClosedTabsBatch(
            entries = listOf(ClosedTabEntry(enrichedTab, index)),
            previousActiveTabId = snapshot.activeTabId,
            isPrivate = enrichedTab.isPrivate,
        )
        deferDisposableCleanup = true
        try {
            sessionPool.release(tabId, closeSession = true)
            tabStore.remove(tabId) ?: return null
            recordRecentlyClosed(listOf(enrichedTab))
            storePendingUndo(batch)
        } finally {
            deferDisposableCleanup = false
        }
        persistAsync()
        return batch
    }

    fun closeAllTabs(isPrivate: Boolean, includePinned: Boolean = false): ClosedTabsBatch? {
        commitPendingUndo()
        val snapshot = tabStore.snapshot()
        val entries = mutableListOf<ClosedTabEntry>()
        snapshot.tabs.forEachIndexed { index, tab ->
            if (tab.isPrivate == isPrivate && (includePinned || !tab.isPinned)) {
                entries.add(ClosedTabEntry(enrichFromWarmSession(tab), index))
            }
        }
        if (entries.isEmpty()) return null

        val batch = ClosedTabsBatch(
            entries = entries,
            previousActiveTabId = snapshot.activeTabId,
            isPrivate = isPrivate,
        )
        deferDisposableCleanup = true
        try {
            entries.forEach { entry ->
                sessionPool.release(entry.tab.id, closeSession = true)
            }
            tabStore.removeAll(isPrivate, includePinned = includePinned)
            recordRecentlyClosed(entries.map { it.tab })
            storePendingUndo(batch)
        } finally {
            deferDisposableCleanup = false
        }
        persistAsync()
        return batch
    }

    fun undoClose(): TabModel? {
        val batch = synchronized(undoLock) {
            cancelPendingExpiry?.invoke()
            cancelPendingExpiry = null
            val current = pendingUndo ?: return null
            pendingUndo = null
            current
        }

        val restoredIds = batch.entries.mapTo(HashSet(batch.entries.size)) { it.tab.id }
        synchronized(recentlyClosedLock) {
            recentlyClosed.removeAll { it.id in restoredIds }
        }
        batch.entries.sortedBy { it.originalIndex }.forEach { entry ->
            tabStore.add(entry.tab, index = entry.originalIndex, select = false)
        }
        val targetId = batch.previousActiveTabId
            ?.takeIf { id -> batch.entries.any { it.tab.id == id } }
            ?: batch.entries.last().tab.id
        val restored = tabStore.selectTab(targetId)
        persistAsync()
        return restored
    }

    fun recentlyClosedTabs(): List<RecentlyClosedTab> = synchronized(recentlyClosedLock) {
        recentlyClosed.toList()
    }

    fun hasRecentlyClosedTabs(): Boolean = synchronized(recentlyClosedLock) {
        recentlyClosed.isNotEmpty()
    }

    fun reopenRecentlyClosedTab(entryId: String? = null): TabModel? {
        val entry = synchronized(recentlyClosedLock) {
            if (recentlyClosed.isEmpty()) return null
            if (entryId == null) {
                recentlyClosed.removeFirst()
            } else {
                val match = recentlyClosed.firstOrNull { it.id == entryId } ?: return null
                recentlyClosed.remove(match)
                match
            }
        }
        synchronized(undoLock) {
            val current = pendingUndo
            if (current != null && current.entries.any { it.tab.id == entry.id }) {
                val remaining = current.entries.filterNot { it.tab.id == entry.id }
                if (remaining.isEmpty()) {
                    cancelPendingExpiry?.invoke()
                    cancelPendingExpiry = null
                    pendingUndo = null
                } else {
                    pendingUndo = current.copy(entries = remaining)
                }
            }
        }
        val restored = TabModel(
            id = UUID.randomUUID().toString(),
            url = entry.url,
            title = entry.title,
            isPrivate = false,
            isDesktopMode = entry.isDesktopMode,
            isSuspended = !entry.serializedState.isNullOrBlank(),
            serializedState = entry.serializedState,
            containerId = entry.containerId,
            isPinned = entry.isPinned,
        )
        tabStore.add(restored, select = true)
        persistAsync()
        return restored
    }

    fun clearRecentlyClosedTabs() {
        synchronized(recentlyClosedLock) {
            recentlyClosed.clear()
        }
    }

    fun setTabPinned(tabId: String, pinned: Boolean): TabModel? {
        val current = tabStore.getTab(tabId) ?: return null
        if (current.isPrivate) return null
        val updated = tabStore.update(tabId) { it.copy(isPinned = pinned) } ?: current
        persistAsync()
        return updated
    }

    fun toggleTabPinned(tabId: String): TabModel? {
        val current = tabStore.getTab(tabId) ?: return null
        if (current.isPrivate) return null
        return setTabPinned(tabId, !current.isPinned)
    }

    fun restorePinnedTabsFromBackup(
        entries: List<BackupRepository.PinnedTabBackup>,
        resolveContainerId: (containerId: String?, containerName: String?) -> String? = { id, _ -> id },
    ): Int {
        if (entries.isEmpty()) return 0
        var restoredCount = 0
        val existingByUrl = tabStore.normalTabs().associateBy { it.url.trim() }.toMutableMap()
        for (entry in entries) {
            val cleanUrl = entry.url.trim()
            if (!isRestorableHttpUrl(cleanUrl)) continue
            val existing = existingByUrl[cleanUrl]
            if (existing != null) {
                if (!existing.isPinned) {
                    val updated = tabStore.update(existing.id) { it.copy(isPinned = true) }
                    if (updated != null) {
                        existingByUrl[cleanUrl] = updated
                        restoredCount++
                    }
                }
                continue
            }
            val resolvedContainer = resolveContainerId(entry.containerId, entry.containerName)
                ?.takeIf { it.isNotBlank() && !isDisposableContainer(it) }
            val newTab = TabModel(
                id = UUID.randomUUID().toString(),
                url = cleanUrl,
                title = entry.title.trim(),
                isPrivate = false,
                isDesktopMode = entry.isDesktopMode,
                isSuspended = true,
                containerId = resolvedContainer,
                isPinned = true,
            )
            tabStore.add(newTab, select = false)
            existingByUrl[cleanUrl] = newTab
            restoredCount++
        }
        if (restoredCount > 0) {
            persistAsync()
        }
        return restoredCount
    }

    private fun isRestorableHttpUrl(url: String): Boolean {
        if (url.isEmpty() || url.contains('\u0000') || url.contains('\r') || url.contains('\n')) {
            return false
        }
        val lower = url.lowercase(Locale.ROOT)
        val rest = when {
            lower.startsWith("https://") -> url.substring(8)
            lower.startsWith("http://") -> url.substring(7)
            else -> return false
        }
        val hostPart = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        return hostPart.isNotBlank()
    }

    fun pendingUndoBatch(): ClosedTabsBatch? = synchronized(undoLock) { pendingUndo }

    fun commitPendingUndo() {
        val batch = synchronized(undoLock) {
            cancelPendingExpiry?.invoke()
            cancelPendingExpiry = null
            val current = pendingUndo ?: return
            pendingUndo = null
            current
        }
        batch.entries.forEach { entry ->
            if (tabStore.getTab(entry.tab.id) == null) {
                thumbnailManager.remove(entry.tab.id)
                val tabId = entry.tab.id
                runIo { serializer.deleteTabState(tabId) }
            }
        }
        clearPrivateContextIfSafe()
        clearUnusedDisposableContextsIfSafe()
    }

    fun closeAllTabsInContainer(
        containerId: String,
        includePinned: Boolean = false,
    ): ClosedTabsBatch? {
        commitPendingUndo()
        val snapshot = tabStore.snapshot()
        val entries = mutableListOf<ClosedTabEntry>()
        snapshot.tabs.forEachIndexed { index, tab ->
            if (!tab.isPrivate && tab.containerId == containerId && (includePinned || !tab.isPinned)) {
                entries.add(ClosedTabEntry(enrichFromWarmSession(tab), index))
            }
        }
        if (entries.isEmpty()) return null

        val batch = ClosedTabsBatch(
            entries = entries,
            previousActiveTabId = snapshot.activeTabId,
            isPrivate = false,
        )
        deferDisposableCleanup = true
        try {
            entries.forEach { entry ->
                sessionPool.release(entry.tab.id, closeSession = true)
                tabStore.remove(entry.tab.id)
            }
            recordRecentlyClosed(entries.map { it.tab })
            storePendingUndo(batch)
        } finally {
            deferDisposableCleanup = false
        }
        persistAsync()
        return batch
    }

    fun clearContainerData(containerId: String): Int {
        commitPendingUndo()
        val matching = tabStore.normalTabs().filter { it.containerId == containerId }
        matching.forEach { tab ->
            sessionPool.release(tab.id, closeSession = true)
            thumbnailManager.remove(tab.id)
            tabStore.remove(tab.id)
            val tabId = tab.id
            runIo { serializer.deleteTabState(tabId) }
        }
        usedDisposableContainerIds.remove(containerId)
        clearSessionContext(TabContainer.contextIdFor(containerId))
        persistAsync()
        return matching.size
    }

    fun closePrivateTabsImmediately(): Int {
        synchronized(undoLock) {
            if (pendingUndo?.isPrivate == true) {
                cancelPendingExpiry?.invoke()
                cancelPendingExpiry = null
                pendingUndo = null
            }
        }
        val privateTabs = tabStore.privateTabs()
        if (privateTabs.isEmpty()) {
            lastNotifiedPrivateCount = 0
            onPrivateTabCountChanged(0)
            onPrivateTabCountListener?.invoke(0)
            clearPrivateContextIfSafe()
            return 0
        }
        privateTabs.forEach { tab ->
            sessionPool.release(tab.id, closeSession = true)
            thumbnailManager.remove(tab.id)
        }
        tabStore.removeAll(isPrivate = true)
        clearPrivateContextIfSafe()
        lastNotifiedPrivateCount = 0
        onPrivateTabCountChanged(0)
        onPrivateTabCountListener?.invoke(0)
        persistAsync()
        return privateTabs.size
    }

    private fun syncPrivateBrowsingState(snapshot: TabStore.Snapshot) {
        val privateCount = snapshot.tabs.count { it.isPrivate }
        if (privateCount != lastNotifiedPrivateCount) {
            lastNotifiedPrivateCount = privateCount
            onPrivateTabCountChanged(privateCount)
            onPrivateTabCountListener?.invoke(privateCount)
        }
        if (privateCount == 0) {
            clearPrivateContextIfSafe()
        }
        clearUnusedDisposableContextsIfSafe()
    }

    private fun clearUnusedDisposableContextsIfSafe() {
        if (deferDisposableCleanup) return
        val candidates = synchronized(usedDisposableContainerIds) {
            if (usedDisposableContainerIds.isEmpty()) return
            usedDisposableContainerIds.toList()
        }
        val openTabs = tabStore.allTabs()
        val pendingEntries = pendingUndoBatch()?.entries.orEmpty()
        for (cid in candidates) {
            val hasOpen = openTabs.any { !it.isPrivate && it.containerId == cid }
            val hasPendingUndo = pendingEntries.any { !it.tab.isPrivate && it.tab.containerId == cid }
            if (!hasOpen && !hasPendingUndo && usedDisposableContainerIds.remove(cid)) {
                clearSessionContext(TabContainer.contextIdFor(cid))
            }
        }
    }

    private fun clearPrivateContextIfSafe() {
        if (!privateContextUsed) return
        if (tabStore.privateTabs().isNotEmpty()) return
        if (pendingUndoBatch()?.isPrivate == true) return
        privateContextUsed = false
        clearPrivateContext()
        onPrivateContextCleared?.invoke()
    }

    fun hasOpenParentForActiveTab(): Boolean {
        val active = tabStore.activeTab() ?: return false
        val parentId = active.parentTabId ?: return false
        return tabStore.getTab(parentId) != null
    }

    fun closeChildTabToParent(): ClosedTabsBatch? {
        val active = tabStore.activeTab() ?: return null
        val parentId = active.parentTabId ?: return null
        if (tabStore.getTab(parentId) == null) return null
        return closeTab(active.id)
    }

    fun captureThumbnail(tabId: String, geckoView: GeckoView) {
        val tab = tabStore.getTab(tabId) ?: return
        val skipDisk = tab.isPrivate || isDisposableContainer(tab.containerId)
        thumbnailManager.capture(
            tabId = tab.id,
            isPrivate = skipDisk,
            geckoView = geckoView,
            title = tab.title,
            url = tab.url,
        ) { path ->
            if (path != null) {
                tabStore.update(tab.id) { it.copy(thumbnailPath = path) }
            }
        }
    }

    fun loadThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit) {
        val skipDisk = tab.isPrivate || isDisposableContainer(tab.containerId)
        thumbnailManager.loadThumbnail(tab.id, skipDisk, onResult)
    }

    fun persistAsync(immediate: Boolean = false) {
        if (persistDebounceMs <= 0L || immediate) {
            synchronized(persistLock) {
                cancelPendingPersist?.invoke()
                cancelPendingPersist = null
            }
            val snapshot = tabStore.snapshot()
            runIo {
                serializer.save(snapshot.tabs, snapshot.activeTabId, isDisposableContainer)
            }
            return
        }
        synchronized(persistLock) {
            cancelPendingPersist?.invoke()
            cancelPendingPersist = schedulePersist(persistDebounceMs) {
                synchronized(persistLock) {
                    cancelPendingPersist = null
                }
                val snapshot = tabStore.snapshot()
                runIo {
                    serializer.save(snapshot.tabs, snapshot.activeTabId, isDisposableContainer)
                }
            }
        }
    }

    fun flushPersistAsync() {
        persistAsync(immediate = true)
    }

    fun persistNow() {
        synchronized(persistLock) {
            cancelPendingPersist?.invoke()
            cancelPendingPersist = null
        }
        val snapshot = tabStore.snapshot()
        serializer.save(snapshot.tabs, snapshot.activeTabId, isDisposableContainer)
    }

    suspend fun clearSessionFiles() {
        val done = CompletableDeferred<Unit>()
        runIo {
            try {
                serializer.clearAll()
                thumbnailManager.pruneOrphans(emptySet())
                done.complete(Unit)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
            }
        }
        done.await()
    }

    private fun enrichFromWarmSession(tab: TabModel): TabModel {
        val sessionState = sessionPool.get(tab.id)?.state
        if (sessionState == null) {
            val lazyState = if (tab.serializedState.isNullOrBlank() &&
                !tab.isPrivate &&
                !isDisposableContainer(tab.containerId) &&
                serializer.hasUnloadedTabState(tab.id)
            ) {
                serializer.loadTabState(tab.id)
            } else {
                tab.serializedState
            }
            return tab.copy(
                serializedState = lazyState,
                isSuspended = true,
            )
        }
        return tab.copy(
            url = sessionState.url.ifBlank { tab.url },
            title = sessionState.title.ifBlank { tab.title },
            isDesktopMode = sessionState.isDesktopMode,
            serializedState = sessionState.lastSessionState ?: tab.serializedState,
            isSuspended = true,
        )
    }

    private fun recordRecentlyClosed(tabs: List<TabModel>) {
        if (tabs.isEmpty()) return
        val now = System.currentTimeMillis()
        val eligible = tabs.filter { tab ->
            if (tab.isPrivate || isDisposableContainer(tab.containerId)) return@filter false
            val trimmed = tab.url.trim()
            trimmed.isNotEmpty() &&
                !trimmed.equals("about:home", ignoreCase = true) &&
                !trimmed.equals("about:newtab", ignoreCase = true) &&
                !trimmed.equals("about:blank", ignoreCase = true)
        }
        if (eligible.isEmpty()) return
        synchronized(recentlyClosedLock) {
            for (tab in eligible) {
                recentlyClosed.removeAll { it.id == tab.id }
                recentlyClosed.addFirst(
                    RecentlyClosedTab(
                        id = tab.id,
                        url = tab.url,
                        title = tab.title,
                        isDesktopMode = tab.isDesktopMode,
                        containerId = tab.containerId,
                        isPinned = tab.isPinned,
                        serializedState = tab.serializedState,
                        closedAt = now,
                    ),
                )
                while (recentlyClosed.size > MAX_RECENTLY_CLOSED_TABS) {
                    recentlyClosed.removeLast()
                }
            }
        }
    }

    private fun storePendingUndo(batch: ClosedTabsBatch) {
        synchronized(undoLock) {
            pendingUndo = batch
            cancelPendingExpiry = scheduleUndoExpiry(undoTimeoutMs) {
                commitPendingUndo()
            }
        }
    }

    companion object {
        const val UNDO_TIMEOUT_MS = 6_000L
        const val DEFAULT_PERSIST_DEBOUNCE_MS = 250L
        const val MAX_RECENTLY_CLOSED_TABS = 10

        private fun defaultUndoScheduler(): (Long, () -> Unit) -> () -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { delayMs, onExpire ->
                val runnable = Runnable { onExpire() }
                handler.postDelayed(runnable, delayMs)
                val cancel: () -> Unit = { handler.removeCallbacks(runnable) }
                cancel
            }
        }

        private fun defaultIoRunner(): (() -> Unit) -> Unit = { task ->
            CorsacExecutors.serialIo.execute(task)
        }
    }
}
