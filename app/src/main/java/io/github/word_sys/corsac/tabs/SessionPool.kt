// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.ActivityManager
import android.content.Context
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.util.LeakWatch
import org.mozilla.geckoview.GeckoRuntime

class SessionPool(
    private val tabStore: TabStore,
    maxWarmSessions: Int = DEFAULT_LOW_RAM_MAX_SESSIONS,
    private val sessionFactory: (TabModel) -> CorsacSession = { tab ->
        CorsacSession(
            tabId = tab.id,
            isPrivate = tab.isPrivate,
            contextId = tab.effectiveContextId(),
            desktopMode = tab.isDesktopMode,
        )
    },
    private val sessionOpener: (CorsacSession, GeckoRuntime?) -> Unit = { session, runtime ->
        session.open(requireNotNull(runtime) { "GeckoRuntime is required to open a session" })
    },
) {
    constructor(
        context: Context,
        tabStore: TabStore,
    ) : this(
        tabStore = tabStore,
        maxWarmSessions = defaultMaxWarmSessions(context),
    )

    private val lock = Any()
    private val sessions = LinkedHashMap<String, CorsacSession>(16, 0.75f, true)
    private val pendingOpenTabIds = HashSet<String>()

    @Volatile
    var maxWarmSessions: Int = maxWarmSessions.coerceAtLeast(1)
        set(value) {
            field = value.coerceAtLeast(1)
        }

    var onSessionCreated: ((CorsacSession) -> Unit)? = null
    var onSessionClosing: ((CorsacSession) -> Unit)? = null
    var lazyStateLoader: ((String) -> String?)? = null
    var asyncStateLoader: ((tabId: String, onLoaded: (String?) -> Unit) -> Unit)? = null
    var hasUnloadedStateCheck: ((String) -> Boolean)? = null

    fun acquire(
        tab: TabModel,
        runtime: GeckoRuntime? = null,
        activeTabId: String? = tabStore.activeTabId(),
    ): CorsacSession {
        val existing = synchronized(lock) {
            val found = sessions[tab.id]
            if (found != null && found.isOpen) {
                pendingOpenTabIds.remove(tab.id)
                found
            } else if (found != null && pendingOpenTabIds.contains(tab.id)) {
                found
            } else {
                pendingOpenTabIds.remove(tab.id)
                found?.detachActivityDelegates()
                sessions.remove(tab.id)
                null
            }
        }
        if (existing != null) {
            if (existing.state.isDesktopMode != tab.isDesktopMode) {
                existing.setDesktopMode(tab.isDesktopMode)
            }
            if (tab.isSuspended) {
                tabStore.update(tab.id) { it.copy(isSuspended = false) }
            }
            return existing
        }

        val session = sessionFactory(tab)
        sessionOpener(session, runtime)
        synchronized(lock) {
            sessions[tab.id] = session
        }
        onSessionCreated?.invoke(session)
        if (tab.isSuspended || !tab.serializedState.isNullOrEmpty()) {
            val inlineState = tab.serializedState?.takeIf { it.isNotEmpty() }
            if (inlineState != null) {
                val restored = session.restoreState(inlineState)
                if (!restored && tab.url.isNotBlank()) {
                    session.loadUrl(tab.url)
                }
            } else if (hasUnloadedStateCheck?.invoke(tab.id) == false) {
                if (tab.url.isNotBlank()) {
                    session.loadUrl(tab.url)
                }
            } else if (asyncStateLoader != null) {
                asyncStateLoader?.invoke(tab.id) { loaded ->
                    val current = synchronized(lock) { sessions[tab.id] }
                    if (current !== session || !session.isOpen) return@invoke
                    val restored = if (!loaded.isNullOrEmpty()) {
                        tabStore.updateSerializedStateSilently(tab.id, loaded)
                        session.restoreState(loaded)
                    } else {
                        false
                    }
                    if (!restored && tab.url.isNotBlank()) {
                        session.loadUrl(tab.url)
                    }
                }
            } else {
                val loaded = lazyStateLoader?.invoke(tab.id)?.also { state ->
                    tabStore.updateSerializedStateSilently(tab.id, state)
                }
                val restored = loaded?.let { session.restoreState(it) } == true
                if (!restored && tab.url.isNotBlank()) {
                    session.loadUrl(tab.url)
                }
            }
        }
        if (tab.isSuspended) {
            tabStore.update(tab.id) { it.copy(isSuspended = false) }
        }

        val protectedId = activeTabId ?: tab.id
        evictToCapacity(maxWarmSessions, protectedTabId = protectedId, alsoProtectTabId = tab.id)
        return session
    }

    // GeckoView.onNewSession requires an unopened session; Gecko opens it with the new window id.
    fun registerUnopened(
        tab: TabModel,
        protectedTabId: String? = tabStore.activeTabId(),
    ): CorsacSession {
        val session = sessionFactory(tab)
        synchronized(lock) {
            sessions[tab.id] = session
            pendingOpenTabIds.add(tab.id)
        }
        onSessionCreated?.invoke(session)
        evictToCapacity(
            maxWarmSessions,
            protectedTabId = protectedTabId ?: tab.id,
            alsoProtectTabId = tab.id,
        )
        return session
    }

    fun get(tabId: String): CorsacSession? = synchronized(lock) {
        sessions.entries.firstOrNull { it.key == tabId }?.value
    }

    fun contains(tabId: String): Boolean = synchronized(lock) {
        sessions.containsKey(tabId)
    }

    fun size(): Int = synchronized(lock) { sessions.size }

    fun warmTabIds(): List<String> = synchronized(lock) { sessions.keys.toList() }

    fun warmSessions(): List<CorsacSession> = synchronized(lock) { sessions.values.toList() }

    fun evictToCapacity(
        targetCapacity: Int,
        protectedTabId: String? = tabStore.activeTabId(),
        additionalProtectedTabIds: Set<String> = emptySet(),
    ): List<String> = evictToCapacity(
        targetCapacity = targetCapacity,
        protectedTabId = protectedTabId,
        alsoProtectTabId = null,
        additionalProtectedTabIds = additionalProtectedTabIds,
    )

    fun evictAllExcept(
        protectedTabId: String? = tabStore.activeTabId(),
        additionalProtectedTabIds: Set<String> = emptySet(),
    ): List<String> {
        var evicted: MutableList<Pair<String, CorsacSession>>? = null
        synchronized(lock) {
            if (sessions.isEmpty()) return emptyList()
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == protectedTabId || entry.key in additionalProtectedTabIds) continue
                if (evicted == null) {
                    evicted = mutableListOf()
                }
                evicted.add(entry.key to entry.value)
                iterator.remove()
            }
        }
        val toEvict = evicted ?: return emptyList()
        toEvict.forEach { (id, session) -> suspendAndClose(id, session) }
        return toEvict.map { it.first }
    }

    fun evictIdleSessions(
        maxIdleMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        protectedTabId: String? = tabStore.activeTabId(),
        additionalProtectedTabIds: Set<String> = emptySet(),
    ): List<String> {
        if (maxIdleMs <= 0L) return emptyList()
        var evicted: MutableList<Pair<String, CorsacSession>>? = null
        synchronized(lock) {
            if (sessions.isEmpty()) return emptyList()
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == protectedTabId || entry.key in additionalProtectedTabIds) continue
                val tab = tabStore.getTab(entry.key) ?: continue
                if (tab.isPinned) continue
                if (nowMs - tab.lastAccessedAt >= maxIdleMs) {
                    if (evicted == null) {
                        evicted = mutableListOf()
                    }
                    evicted.add(entry.key to entry.value)
                    iterator.remove()
                }
            }
        }
        val toEvict = evicted ?: return emptyList()
        toEvict.forEach { (id, session) -> suspendAndClose(id, session) }
        return toEvict.map { it.first }
    }

    fun evictBackgroundSessions(
        protectedTabId: String? = tabStore.activeTabId(),
        additionalProtectedTabIds: Set<String> = emptySet(),
        preservePinned: Boolean = true,
    ): List<String> {
        var evicted: MutableList<Pair<String, CorsacSession>>? = null
        synchronized(lock) {
            if (sessions.isEmpty()) return emptyList()
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == protectedTabId || entry.key in additionalProtectedTabIds) continue
                if (preservePinned && tabStore.getTab(entry.key)?.isPinned == true) continue
                if (evicted == null) {
                    evicted = mutableListOf()
                }
                evicted.add(entry.key to entry.value)
                iterator.remove()
            }
        }
        val toEvict = evicted ?: return emptyList()
        toEvict.forEach { (id, session) -> suspendAndClose(id, session) }
        return toEvict.map { it.first }
    }

    fun countEvictableBackgroundSessions(
        protectedTabId: String? = tabStore.activeTabId(),
        additionalProtectedTabIds: Set<String> = emptySet(),
        preservePinned: Boolean = true,
    ): Int = synchronized(lock) {
        var count = 0
        for (key in sessions.keys) {
            if (key == protectedTabId || key in additionalProtectedTabIds) continue
            if (preservePinned && tabStore.getTab(key)?.isPinned == true) continue
            count++
        }
        count
    }

    fun release(tabId: String, closeSession: Boolean = true): CorsacSession? {
        val removed = synchronized(lock) {
            pendingOpenTabIds.remove(tabId)
            sessions.remove(tabId)
        }
        if (closeSession && removed != null) {
            onSessionClosing?.invoke(removed)
            removed.detachActivityDelegates()
            removed.setActive(false)
            removed.close()
            LeakWatch.watch("CorsacSession:$tabId", removed)
        }
        return removed
    }

    fun closeAll() {
        val toClose = synchronized(lock) {
            val values = sessions.values.toList()
            sessions.clear()
            pendingOpenTabIds.clear()
            values
        }
        toClose.forEach {
            onSessionClosing?.invoke(it)
            it.detachActivityDelegates()
            it.setActive(false)
            it.close()
            LeakWatch.watch("CorsacSession:${it.tabId}", it)
        }
    }

    fun updateMaxWarmSessions(
        newCap: Int,
        protectedTabId: String? = tabStore.activeTabId(),
    ): List<String> {
        val clamped = newCap.coerceAtLeast(1)
        maxWarmSessions = clamped
        if (size() <= clamped) return emptyList()
        return evictToCapacity(
            targetCapacity = clamped,
            protectedTabId = protectedTabId,
            alsoProtectTabId = null,
        )
    }

    private fun evictToCapacity(
        targetCapacity: Int,
        protectedTabId: String?,
        alsoProtectTabId: String?,
        additionalProtectedTabIds: Set<String> = emptySet(),
    ): List<String> {
        val cap = targetCapacity.coerceAtLeast(1)
        var evicted: MutableList<Pair<String, CorsacSession>>? = null
        synchronized(lock) {
            if (sessions.size <= cap) return emptyList()
            val iterator = sessions.entries.iterator()
            while (sessions.size > cap && iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == protectedTabId ||
                    entry.key == alsoProtectTabId ||
                    entry.key in additionalProtectedTabIds
                ) {
                    continue
                }
                if (evicted == null) {
                    evicted = mutableListOf()
                }
                evicted.add(entry.key to entry.value)
                iterator.remove()
            }
        }
        val toEvict = evicted ?: return emptyList()
        toEvict.forEach { (id, session) -> suspendAndClose(id, session) }
        return toEvict.map { it.first }
    }

    private fun suspendAndClose(tabId: String, session: CorsacSession) {
        synchronized(lock) {
            pendingOpenTabIds.remove(tabId)
        }
        val serialized = session.state.lastSessionState ?: tabStore.getTab(tabId)?.serializedState
        tabStore.update(tabId) {
            it.copy(
                isSuspended = true,
                serializedState = serialized ?: it.serializedState,
            )
        }
        onSessionClosing?.invoke(session)
        session.setActive(false)
        session.detachActivityDelegates()
        session.close()
        LeakWatch.watch("CorsacSession:$tabId", session)
    }

    companion object {
        const val DEFAULT_ULTRA_LOW_RAM_MAX_SESSIONS = 2
        const val MIN_ULTRA_LOW_RAM_WARM_SESSIONS = 1
        const val DEFAULT_LOW_RAM_MAX_SESSIONS = 3
        const val DEFAULT_HIGH_RAM_MAX_SESSIONS = 5
        const val MIN_CALIBRATED_WARM_SESSIONS = 2
        // 2.2 GiB catches 2 GB devices such as Galaxy Tab A 9.7 SM-P550 (~1.85 GiB reported totalMem).
        const val ULTRA_LOW_RAM_THRESHOLD_BYTES = 2_362_232_012L
        // 3.2 GiB catches 3 GB devices such as Galaxy Note 4 (~2.76 GiB reported totalMem).
        const val LOW_RAM_THRESHOLD_BYTES = 3_435_973_836L

        fun computeMaxWarmSessions(
            totalMemBytes: Long,
            isLowRamDevice: Boolean,
            activeExtensionCount: Int = 0,
        ): Int {
            val extCount = activeExtensionCount.coerceAtLeast(0)
            val isUltraLowRam = totalMemBytes in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES
            if (isUltraLowRam) {
                return if (extCount >= 1) MIN_ULTRA_LOW_RAM_WARM_SESSIONS else DEFAULT_ULTRA_LOW_RAM_MAX_SESSIONS
            }
            val isLowRam = isLowRamDevice || totalMemBytes <= LOW_RAM_THRESHOLD_BYTES
            return if (isLowRam) {
                if (extCount >= 1) MIN_CALIBRATED_WARM_SESSIONS else DEFAULT_LOW_RAM_MAX_SESSIONS
            } else {
                when {
                    extCount >= 4 -> 3
                    extCount >= 2 -> 4
                    else -> DEFAULT_HIGH_RAM_MAX_SESSIONS
                }.coerceAtLeast(MIN_CALIBRATED_WARM_SESSIONS)
            }
        }

        fun defaultMaxWarmSessions(
            context: Context,
            activeExtensionCount: Int = 0,
        ): Int {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return computeMaxWarmSessions(
                    totalMemBytes = 0L,
                    isLowRamDevice = true,
                    activeExtensionCount = activeExtensionCount,
                )
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            return computeMaxWarmSessions(
                totalMemBytes = memInfo.totalMem,
                isLowRamDevice = am.isLowRamDevice,
                activeExtensionCount = activeExtensionCount,
            )
        }
    }
}
