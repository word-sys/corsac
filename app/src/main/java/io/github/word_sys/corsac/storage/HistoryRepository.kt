// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.dao.HistoryDao
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class HistoryRepository(
    private val dao: HistoryDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun recordVisit(
        url: String,
        title: String = "",
        visitedAt: Long = clock(),
    ): HistoryEntity? = withContext(ioDispatcher) {
        val cleanUrl = url.trim()
        if (!isRecordableUrl(cleanUrl)) return@withContext null
        val existing = dao.findByUrl(cleanUrl)
        val nextCount = (existing?.visitCount ?: 0) + 1
        val nextTitle = title.trim().ifEmpty { existing?.title ?: cleanUrl }
        val nextLastVisited = maxOf(existing?.lastVisitedAt ?: 0L, visitedAt)
        val frecency = computeFrecency(nextCount, nextLastVisited, maxOf(clock(), nextLastVisited))
        val entity = HistoryEntity(
            id = existing?.id ?: 0L,
            url = cleanUrl,
            title = nextTitle,
            visitCount = nextCount,
            lastVisitedAt = nextLastVisited,
            frecencyScore = frecency,
        )
        val id = dao.upsert(entity)
        if (entity.id == 0L) entity.copy(id = id) else entity
    }

    suspend fun updateTitle(url: String, title: String) = withContext(ioDispatcher) {
        val cleanUrl = url.trim()
        val cleanTitle = title.trim()
        if (!isRecordableUrl(cleanUrl) || cleanTitle.isEmpty()) return@withContext
        dao.updateTitle(cleanUrl, cleanTitle)
    }

    suspend fun getVisited(urls: List<String>): BooleanArray = withContext(ioDispatcher) {
        if (urls.isEmpty()) return@withContext BooleanArray(0)
        val visitedSet = HashSet<String>()
        val queryUrls = urls.filter { isRecordableUrl(it) }.distinct()
        for (chunk in queryUrls.chunked(SQLITE_BIND_CHUNK_SIZE)) {
            visitedSet.addAll(dao.findVisitedUrls(chunk))
        }
        BooleanArray(urls.size) { index -> visitedSet.contains(urls[index]) }
    }

    suspend fun search(query: String, limit: Int = 20): List<HistoryEntity> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isEmpty() || limit <= 0) return@withContext emptyList()
            val escaped = trimmed
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            dao.search("%$escaped%", limit)
        }

    suspend fun searchDomainPrefix(prefix: String, limit: Int = 8): List<HistoryEntity> =
        withContext(ioDispatcher) {
            if (limit <= 0) return@withContext emptyList()
            val normalized = normalizeDomainPrefix(prefix) ?: return@withContext emptyList()
            if (normalized.contains('/') || (normalized.contains(':') && !normalized.startsWith('['))) {
                val hostExact = UrlHostNormalizer.extractHost("http://$normalized")
                if (hostExact.isEmpty()) return@withContext emptyList()
                val escaped = escapeLike(normalized)
                dao.searchHostAndPathPrefix(
                    hostExact = hostExact,
                    wwwHostExact = "www.$hostExact",
                    httpPattern = "http://$escaped%",
                    httpsPattern = "https://$escaped%",
                    httpWwwPattern = "http://www.$escaped%",
                    httpsWwwPattern = "https://www.$escaped%",
                    limit = limit,
                )
            } else {
                val wwwPrefix = "www.$normalized"
                dao.searchHostPrefix(
                    hostStart = normalized,
                    hostEnd = UrlHostNormalizer.nextPrefixUpperBound(normalized),
                    wwwStart = wwwPrefix,
                    wwwEnd = UrlHostNormalizer.nextPrefixUpperBound(wwwPrefix),
                    limit = limit,
                )
            }
        }

    suspend fun listRecent(limit: Int = 200): List<HistoryEntity> = withContext(ioDispatcher) {
        if (limit <= 0) emptyList() else dao.listRecent(limit)
    }

    suspend fun listByDateRange(startMs: Long, endMs: Long): List<HistoryEntity> =
        withContext(ioDispatcher) {
            dao.listByDateRange(startMs, endMs)
        }

    suspend fun deleteUrl(url: String): Boolean = withContext(ioDispatcher) {
        if (url.isBlank()) false else dao.deleteUrl(url) > 0
    }

    suspend fun deleteRange(sinceMs: Long): Int = withContext(ioDispatcher) {
        dao.deleteRange(sinceMs)
    }

    suspend fun clearAll(): Int = withContext(ioDispatcher) {
        dao.clearAll()
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
        private const val HALF_LIFE_MS = 7.0 * 24.0 * 60.0 * 60.0 * 1000.0
        private val LN_2 = ln(2.0)
        private val IGNORED_SCHEMES = listOf(
            "about:",
            "resource:",
            "moz-extension:",
            "javascript:",
            "data:",
            "blob:",
        )

        fun isRecordableUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return false
            val lower = trimmed.lowercase(Locale.ROOT)
            return IGNORED_SCHEMES.none { lower.startsWith(it) }
        }

        fun computeFrecency(visitCount: Int, lastVisitedAt: Long, nowMs: Long): Double {
            val ageMs = maxOf(0L, nowMs - lastVisitedAt).toDouble()
            val decay = exp(-LN_2 * (ageMs / HALF_LIFE_MS))
            val frequencyWeight = 1.0 + ln(maxOf(1, visitCount).toDouble() + 1.0)
            return decay * frequencyWeight * 100.0
        }

        internal fun escapeLike(value: String): String = value
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

        internal fun normalizeDomainPrefix(prefix: String): String? {
            var value = prefix.trim().lowercase(Locale.ROOT)
            if (value.isEmpty() || value.any { it.isWhitespace() }) return null
            value = when {
                value.startsWith("https://") -> value.removePrefix("https://")
                value.startsWith("http://") -> value.removePrefix("http://")
                else -> value
            }
            if (value.startsWith("www.")) {
                value = value.removePrefix("www.")
            }
            if (value.isEmpty() || value.startsWith("about:") || value.startsWith("data:") || value.startsWith("javascript:")) {
                return null
            }
            return value
        }
    }
}
