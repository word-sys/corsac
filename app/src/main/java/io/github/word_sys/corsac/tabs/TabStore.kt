// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import java.util.concurrent.CopyOnWriteArrayList

class TabStore {
    data class Snapshot(
        val tabs: List<TabModel>,
        val activeTabId: String?,
    ) {
        val activeTab: TabModel?
            get() = tabs.firstOrNull { it.id == activeTabId }
    }

    fun interface Listener {
        fun onTabsChanged(snapshot: Snapshot)
    }

    private val lock = Any()
    private val tabs = mutableListOf<TabModel>()
    private var activeTabId: String? = null
    private val listeners = CopyOnWriteArrayList<Listener>()

    fun snapshot(): Snapshot = synchronized(lock) {
        Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
    }

    fun allTabs(): List<TabModel> = synchronized(lock) { tabs.toList() }

    fun normalTabs(): List<TabModel> = synchronized(lock) { tabs.filterNot { it.isPrivate } }

    fun privateTabs(): List<TabModel> = synchronized(lock) { tabs.filter { it.isPrivate } }

    fun activeTab(): TabModel? = synchronized(lock) {
        tabs.firstOrNull { it.id == activeTabId }
    }

    fun activeTabId(): String? = synchronized(lock) { activeTabId }

    fun getTab(id: String): TabModel? = synchronized(lock) {
        tabs.firstOrNull { it.id == id }
    }

    fun indexOf(id: String): Int = synchronized(lock) {
        tabs.indexOfFirst { it.id == id }
    }

    fun findByParent(parentId: String): List<TabModel> = synchronized(lock) {
        tabs.filter { it.parentTabId == parentId }
    }

    fun add(
        tab: TabModel,
        index: Int? = null,
        select: Boolean = false,
    ): TabModel {
        val nextSnapshot = synchronized(lock) {
            val existingIndex = tabs.indexOfFirst { it.id == tab.id }
            if (existingIndex >= 0) {
                tabs.removeAt(existingIndex)
            }
            val targetIndex = (index ?: tabs.size).coerceIn(0, tabs.size)
            tabs.add(targetIndex, tab)
            if (select || activeTabId == null) {
                activeTabId = tab.id
            }
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return tab
    }

    fun addAll(newTabs: List<TabModel>, activeId: String? = null) {
        val nextSnapshot = synchronized(lock) {
            tabs.clear()
            tabs.addAll(newTabs)
            activeTabId = when {
                activeId != null && tabs.any { it.id == activeId } -> activeId
                else -> tabs.firstOrNull()?.id
            }
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
    }

    fun remove(id: String): TabModel? {
        var removed: TabModel? = null
        val nextSnapshot = synchronized(lock) {
            val index = tabs.indexOfFirst { it.id == id }
            if (index < 0) return null
            val target = tabs.removeAt(index)
            removed = target
            if (activeTabId == id) {
                activeTabId = resolveFallbackActiveId(target, index)
            }
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return removed
    }

    fun removeAll(isPrivate: Boolean, includePinned: Boolean = true): List<TabModel> {
        val removed = mutableListOf<TabModel>()
        val nextSnapshot = synchronized(lock) {
            val iterator = tabs.iterator()
            while (iterator.hasNext()) {
                val tab = iterator.next()
                if (tab.isPrivate == isPrivate && (includePinned || !tab.isPinned)) {
                    removed.add(tab)
                    iterator.remove()
                }
            }
            if (removed.isEmpty()) return emptyList()
            if (activeTabId != null && tabs.none { it.id == activeTabId }) {
                activeTabId = tabs.firstOrNull()?.id
            }
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return removed
    }

    fun update(id: String, transform: (TabModel) -> TabModel): TabModel? {
        var updated: TabModel? = null
        val nextSnapshot = synchronized(lock) {
            val index = tabs.indexOfFirst { it.id == id }
            if (index < 0) return null
            val current = tabs[index]
            val next = transform(current)
            if (next == current) return current
            tabs[index] = next
            updated = next
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return updated
    }

    fun updateSerializedStateSilently(id: String, serializedState: String?): Boolean {
        synchronized(lock) {
            val index = tabs.indexOfFirst { it.id == id }
            if (index < 0) return false
            val current = tabs[index]
            if (current.serializedState == serializedState) return false
            tabs[index] = current.copy(serializedState = serializedState)
            return true
        }
    }

    fun reorder(fromIndex: Int, toIndex: Int): Boolean {
        val nextSnapshot = synchronized(lock) {
            if (fromIndex !in tabs.indices || toIndex !in tabs.indices || fromIndex == toIndex) {
                return false
            }
            val item = tabs.removeAt(fromIndex)
            tabs.add(toIndex, item)
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return true
    }

    fun selectTab(id: String, accessedAt: Long = System.currentTimeMillis()): TabModel? {
        var selected: TabModel? = null
        val nextSnapshot = synchronized(lock) {
            val index = tabs.indexOfFirst { it.id == id }
            if (index < 0) return null
            val next = tabs[index].copy(lastAccessedAt = accessedAt)
            tabs[index] = next
            activeTabId = id
            selected = next
            Snapshot(tabs = tabs.toList(), activeTabId = activeTabId)
        }
        notifyListeners(nextSnapshot)
        return selected
    }

    fun addListener(listener: Listener, notifyImmediately: Boolean = false) {
        listeners.addIfAbsent(listener)
        if (notifyImmediately) {
            listener.onTabsChanged(snapshot())
        }
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun resolveFallbackActiveId(removed: TabModel, removedIndex: Int): String? {
        if (tabs.isEmpty()) return null
        val parent = removed.parentTabId?.let { parentId ->
            tabs.firstOrNull { it.id == parentId }
        }
        if (parent != null) return parent.id

        val samePrivacy = tabs.filter { it.isPrivate == removed.isPrivate }
        if (samePrivacy.isNotEmpty()) {
            val clamped = removedIndex.coerceAtMost(samePrivacy.lastIndex)
            return samePrivacy[clamped].id
        }
        val clamped = removedIndex.coerceAtMost(tabs.lastIndex)
        return tabs[clamped].id
    }

    private fun notifyListeners(snapshot: Snapshot) {
        for (listener in listeners) {
            listener.onTabsChanged(snapshot)
        }
    }
}
