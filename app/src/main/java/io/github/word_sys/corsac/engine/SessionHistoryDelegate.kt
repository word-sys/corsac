// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import io.github.word_sys.corsac.storage.HistoryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

class SessionHistoryDelegate(
    private val isPrivate: Boolean,
    private val historyRepository: HistoryRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val onHistorySnapshotChanged: ((SessionHistorySnapshot) -> Unit)? = null,
) : GeckoSession.HistoryDelegate {

    override fun onVisited(
        session: GeckoSession,
        url: String,
        lastVisitedURL: String?,
        flags: Int,
    ): GeckoResult<Boolean> {
        if (isPrivate) return GeckoResult.fromValue(false)
        if ((flags and GeckoSession.HistoryDelegate.VISIT_TOP_LEVEL) == 0) {
            return GeckoResult.fromValue(false)
        }
        if ((flags and IGNORED_VISIT_FLAGS) != 0) {
            return GeckoResult.fromValue(false)
        }
        if (!HistoryRepository.isRecordableUrl(url)) {
            return GeckoResult.fromValue(false)
        }
        val result = GeckoResult<Boolean>()
        scope.launch {
            val recorded = runCatching {
                historyRepository.recordVisit(url) != null
            }.getOrDefault(false)
            result.complete(recorded)
        }
        return result
    }

    override fun getVisited(
        session: GeckoSession,
        urls: Array<String>,
    ): GeckoResult<BooleanArray> {
        if (isPrivate || urls.isEmpty()) {
            return GeckoResult.fromValue(BooleanArray(urls.size))
        }
        val result = GeckoResult<BooleanArray>()
        val snapshot = urls.toList()
        scope.launch {
            val visited = runCatching {
                historyRepository.getVisited(snapshot)
            }.getOrDefault(BooleanArray(snapshot.size))
            result.complete(visited)
        }
        return result
    }

    override fun onHistoryStateChange(
        session: GeckoSession,
        historyList: GeckoSession.HistoryDelegate.HistoryList,
    ) {
        if (onHistorySnapshotChanged != null) {
            val entries = ArrayList<SessionHistoryEntry>(historyList.size)
            for (i in 0 until historyList.size) {
                val item = runCatching { historyList[i] }.getOrNull() ?: continue
                val uri = runCatching { item.uri }.getOrNull().orEmpty()
                if (uri.isBlank()) continue
                val title = runCatching { item.title }.getOrNull().orEmpty().ifBlank { uri }
                entries.add(SessionHistoryEntry(index = i, url = uri, title = title))
            }
            val rawCurrent = runCatching { historyList.currentIndex }.getOrDefault(-1)
            val validCurrent = if (rawCurrent in 0 until historyList.size && entries.any { it.index == rawCurrent }) {
                rawCurrent
            } else {
                -1
            }
            onHistorySnapshotChanged.invoke(
                SessionHistorySnapshot(entries = entries, currentIndex = validCurrent),
            )
        }
        if (isPrivate || historyList.isEmpty()) return
        val index = historyList.currentIndex
        if (index !in historyList.indices) return
        // GeckoView annotates HistoryItem.getUri()/getTitle() @NonNull but can return null at runtime.
        val current = runCatching { historyList[index] }.getOrNull() ?: return
        val uri = runCatching { current.uri }.getOrNull()
        val title = runCatching { current.title }.getOrNull()
        if (uri.isNullOrBlank() || title.isNullOrBlank() || !HistoryRepository.isRecordableUrl(uri)) return
        scope.launch {
            runCatching {
                historyRepository.updateTitle(uri, title)
            }
        }
    }

    companion object {
        private const val IGNORED_VISIT_FLAGS =
            GeckoSession.HistoryDelegate.VISIT_REDIRECT_SOURCE or
                GeckoSession.HistoryDelegate.VISIT_REDIRECT_SOURCE_PERMANENT or
                GeckoSession.HistoryDelegate.VISIT_UNRECOVERABLE_ERROR
    }
}
