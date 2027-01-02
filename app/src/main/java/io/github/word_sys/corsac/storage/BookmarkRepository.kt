// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.dao.BookmarkDao
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BookmarkRepository(
    private val dao: BookmarkDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun ensureRootFolder(): BookmarkEntity = withContext(ioDispatcher) {
        dao.getById(BookmarkEntity.ROOT_FOLDER_ID)?.let { return@withContext it }
        val now = clock()
        val root = BookmarkEntity(
            id = BookmarkEntity.ROOT_FOLDER_ID,
            parentId = BookmarkEntity.ROOT_PARENT_ID,
            isFolder = true,
            title = BookmarkEntity.ROOT_FOLDER_TITLE,
            url = null,
            position = 0,
            createdAt = now,
            updatedAt = now,
        )
        dao.insertIgnore(root)
        dao.getById(BookmarkEntity.ROOT_FOLDER_ID) ?: root
    }

    suspend fun getById(id: Long): BookmarkEntity? = withContext(ioDispatcher) {
        dao.getById(id)
    }

    suspend fun findByUrl(url: String): BookmarkEntity? = withContext(ioDispatcher) {
        dao.findByUrl(url)
    }

    suspend fun isBookmarked(url: String): Boolean = withContext(ioDispatcher) {
        if (url.isBlank()) false else dao.isBookmarked(url)
    }

    suspend fun listChildren(parentId: Long = BookmarkEntity.ROOT_FOLDER_ID): List<BookmarkEntity> =
        withContext(ioDispatcher) {
            dao.listChildren(parentId)
        }

    suspend fun listAllFolders(): List<BookmarkEntity> = withContext(ioDispatcher) {
        ensureRootFolder()
        dao.listAllFolders()
    }

    suspend fun listAll(): List<BookmarkEntity> = withContext(ioDispatcher) {
        ensureRootFolder()
        dao.listAll()
    }

    suspend fun getBreadcrumbPath(folderId: Long): List<BookmarkEntity> = withContext(ioDispatcher) {
        ensureRootFolder()
        val chain = ArrayDeque<BookmarkEntity>()
        val visited = HashSet<Long>()
        var currentId = folderId
        while (currentId != BookmarkEntity.ROOT_PARENT_ID && visited.add(currentId)) {
            val node = dao.getById(currentId) ?: break
            chain.addFirst(node)
            if (node.id == BookmarkEntity.ROOT_FOLDER_ID) break
            currentId = node.parentId
        }
        if (chain.isEmpty()) {
            dao.getById(BookmarkEntity.ROOT_FOLDER_ID)?.let { chain.addFirst(it) }
        }
        chain.toList()
    }

    suspend fun createFolder(
        title: String,
        parentId: Long = BookmarkEntity.ROOT_FOLDER_ID,
    ): BookmarkEntity = withContext(ioDispatcher) {
        val cleanTitle = title.trim().ifEmpty { "Folder" }
        val resolvedParentId = resolveValidParentId(parentId)
        val now = clock()
        val position = dao.nextPosition(resolvedParentId)
        val entity = BookmarkEntity(
            parentId = resolvedParentId,
            isFolder = true,
            title = cleanTitle,
            url = null,
            position = position,
            createdAt = now,
            updatedAt = now,
        )
        val id = dao.insert(entity)
        entity.copy(id = id)
    }

    suspend fun addBookmark(
        title: String,
        url: String,
        parentId: Long = BookmarkEntity.ROOT_FOLDER_ID,
    ): BookmarkEntity = withContext(ioDispatcher) {
        val cleanUrl = url.trim()
        require(cleanUrl.isNotEmpty()) { "Bookmark URL must not be blank" }
        val cleanTitle = title.trim().ifEmpty { cleanUrl }
        val resolvedParentId = resolveValidParentId(parentId)
        val now = clock()
        val position = dao.nextPosition(resolvedParentId)
        val entity = BookmarkEntity(
            parentId = resolvedParentId,
            isFolder = false,
            title = cleanTitle,
            url = cleanUrl,
            position = position,
            createdAt = now,
            updatedAt = now,
        )
        val id = dao.insert(entity)
        entity.copy(id = id)
    }

    suspend fun bookmarkTabsToNewFolder(
        folderTitle: String,
        tabs: List<Pair<String, String>>,
    ): Pair<BookmarkEntity, Int>? = withContext(ioDispatcher) {
        val validTabs = tabs.mapNotNull { (title, url) ->
            val cleanUrl = url.trim()
            if (cleanUrl.isEmpty()) null else title.trim().ifEmpty { cleanUrl } to cleanUrl
        }
        if (validTabs.isEmpty()) return@withContext null
        ensureRootFolder()
        val now = clock()
        val cleanFolderTitle = folderTitle.trim().ifEmpty { "Open Tabs" }
        val folderPosition = dao.nextPosition(BookmarkEntity.ROOT_FOLDER_ID)
        val folderEntity = BookmarkEntity(
            parentId = BookmarkEntity.ROOT_FOLDER_ID,
            isFolder = true,
            title = cleanFolderTitle,
            url = null,
            position = folderPosition,
            createdAt = now,
            updatedAt = now,
        )
        val folderId = dao.insert(folderEntity)
        val createdFolder = folderEntity.copy(id = folderId)
        var position = dao.nextPosition(folderId)
        for ((title, url) in validTabs) {
            dao.insert(
                BookmarkEntity(
                    parentId = folderId,
                    isFolder = false,
                    title = title,
                    url = url,
                    position = position++,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        createdFolder to validTabs.size
    }

    suspend fun editBookmark(
        id: Long,
        title: String,
        url: String? = null,
        parentId: Long? = null,
    ): BookmarkEntity? = withContext(ioDispatcher) {
        val existing = dao.getById(id) ?: return@withContext null
        val isRoot = existing.id == BookmarkEntity.ROOT_FOLDER_ID
        val nextTitle = title.trim().ifEmpty { existing.title }
        val nextUrl = if (existing.isFolder) {
            null
        } else {
            url?.trim()?.takeIf { it.isNotEmpty() } ?: existing.url
        }
        val nextParentId = when {
            isRoot -> existing.parentId
            parentId == null || parentId == existing.parentId -> existing.parentId
            canMoveTo(existing, parentId) -> parentId
            else -> existing.parentId
        }
        val nextPosition = if (nextParentId != existing.parentId) {
            dao.nextPosition(nextParentId)
        } else {
            existing.position
        }
        val updated = existing.copy(
            title = nextTitle,
            url = nextUrl,
            host = UrlHostNormalizer.extractHost(nextUrl),
            parentId = nextParentId,
            position = nextPosition,
            updatedAt = clock(),
        )
        dao.update(updated)
        updated
    }

    suspend fun moveBookmark(id: Long, newParentId: Long): Boolean = withContext(ioDispatcher) {
        val existing = dao.getById(id) ?: return@withContext false
        if (!canMoveTo(existing, newParentId)) return@withContext false
        if (existing.parentId == newParentId) return@withContext true
        val newPosition = dao.nextPosition(newParentId)
        dao.move(id = id, newParentId = newParentId, newPosition = newPosition, updatedAt = clock())
        true
    }

    suspend fun deleteRecursively(id: Long): Int = withContext(ioDispatcher) {
        if (id == BookmarkEntity.ROOT_FOLDER_ID) return@withContext 0
        val existing = dao.getById(id) ?: return@withContext 0
        val toDelete = ArrayList<Long>()
        val visited = HashSet<Long>()
        val queue = ArrayDeque<Long>()
        queue.addLast(existing.id)
        while (queue.isNotEmpty()) {
            val currentId = queue.removeFirst()
            if (!visited.add(currentId)) continue
            toDelete.add(currentId)
            val children = dao.listChildIds(currentId)
            for (childId in children) {
                if (childId != BookmarkEntity.ROOT_FOLDER_ID && !visited.contains(childId)) {
                    queue.addLast(childId)
                }
            }
        }
        for (chunk in toDelete.chunked(DELETE_CHUNK_SIZE)) {
            dao.deleteByIds(chunk)
        }
        toDelete.size
    }

    suspend fun deleteByUrl(url: String): Boolean = withContext(ioDispatcher) {
        if (url.isBlank()) false else dao.deleteByUrl(url) > 0
    }

    suspend fun search(query: String, limit: Int = 20): List<BookmarkEntity> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isEmpty() || limit <= 0) return@withContext emptyList()
            val escaped = trimmed
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            dao.search("%$escaped%", limit)
        }

    suspend fun searchDomainPrefix(prefix: String, limit: Int = 8): List<BookmarkEntity> =
        withContext(ioDispatcher) {
            if (limit <= 0) return@withContext emptyList()
            val normalized = HistoryRepository.normalizeDomainPrefix(prefix)
                ?: return@withContext emptyList()
            if (normalized.contains('/') || (normalized.contains(':') && !normalized.startsWith('['))) {
                val hostExact = UrlHostNormalizer.extractHost("http://$normalized")
                if (hostExact.isEmpty()) return@withContext emptyList()
                val escaped = HistoryRepository.escapeLike(normalized)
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

    private suspend fun resolveValidParentId(parentId: Long): Long {
        ensureRootFolder()
        val candidate = dao.getById(parentId)
        return if (candidate != null && candidate.isFolder) {
            candidate.id
        } else {
            BookmarkEntity.ROOT_FOLDER_ID
        }
    }

    private suspend fun canMoveTo(item: BookmarkEntity, targetParentId: Long): Boolean {
        if (item.id == BookmarkEntity.ROOT_FOLDER_ID) return false
        if (item.id == targetParentId) return false
        val target = dao.getById(targetParentId) ?: return false
        if (!target.isFolder) return false
        if (!item.isFolder) return true
        // Prevent creating a folder cycle by walking up from targetParentId.
        val visited = HashSet<Long>()
        var currentId = target.id
        while (currentId != BookmarkEntity.ROOT_PARENT_ID && visited.add(currentId)) {
            if (currentId == item.id) return false
            val node = dao.getById(currentId) ?: break
            currentId = node.parentId
        }
        return true
    }

    companion object {
        private const val DELETE_CHUNK_SIZE = 500
    }
}
