// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class StorageRepositoriesTest {

    private lateinit var db: CorsacDatabase
    private lateinit var bookmarkRepo: BookmarkRepository
    private lateinit var historyRepo: HistoryRepository
    private var nowMs: Long = BASE_TIME_MS

    @Before
    fun setUp() {
        nowMs = BASE_TIME_MS
        db = CorsacDatabase.createInMemory(RuntimeEnvironment.getApplication())
        bookmarkRepo = BookmarkRepository(db.bookmarkDao(), clock = { nowMs })
        historyRepo = HistoryRepository(db.historyDao(), clock = { nowMs })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun nestedBookmarkFolderCrudAndCyclePrevention() = runBlocking {
        val root = bookmarkRepo.ensureRootFolder()
        assertEquals(BookmarkEntity.ROOT_FOLDER_ID, root.id)
        assertTrue(root.isFolder)

        val work = bookmarkRepo.createFolder("Work", root.id)
        val docs = bookmarkRepo.createFolder("Docs", work.id)
        val specs = bookmarkRepo.createFolder("Specs", docs.id)

        val breadcrumb = bookmarkRepo.getBreadcrumbPath(specs.id).map { it.title }
        assertEquals(listOf(BookmarkEntity.ROOT_FOLDER_TITLE, "Work", "Docs", "Specs"), breadcrumb)

        val bm = bookmarkRepo.addBookmark(
            title = "100% specs_v2",
            url = "https://example.com/specs",
            parentId = specs.id,
        )
        assertTrue(bookmarkRepo.isBookmarked("https://example.com/specs"))
        assertEquals(1, bookmarkRepo.search("100%").size)
        assertEquals(1, bookmarkRepo.search("specs_v2").size)
        assertTrue(bookmarkRepo.search("specsXv2").isEmpty())

        val edited = bookmarkRepo.editBookmark(
            id = bm.id,
            title = "Specs Final",
            url = "https://example.com/specs-final",
            parentId = work.id,
        )
        assertNotNull(edited)
        assertEquals("Specs Final", edited!!.title)
        assertEquals("https://example.com/specs-final", edited.url)
        assertEquals(work.id, edited.parentId)

        assertTrue(bookmarkRepo.moveBookmark(bm.id, docs.id))
        assertEquals(docs.id, bookmarkRepo.getById(bm.id)!!.parentId)

        // Prevent moving a folder into its own descendant or moving the root folder.
        assertFalse(bookmarkRepo.moveBookmark(work.id, specs.id))
        assertFalse(bookmarkRepo.moveBookmark(work.id, work.id))
        assertFalse(bookmarkRepo.moveBookmark(BookmarkEntity.ROOT_FOLDER_ID, work.id))
        assertEquals(root.id, bookmarkRepo.getById(work.id)!!.parentId)
    }

    @Test
    fun recursiveFolderDeletionRemovesSubtreeAndProtectsRoot() = runBlocking {
        val root = bookmarkRepo.ensureRootFolder()
        val keepFolder = bookmarkRepo.createFolder("Keep", root.id)
        val keepItem = bookmarkRepo.addBookmark("Keep Site", "https://keep.example/", keepFolder.id)

        val branch = bookmarkRepo.createFolder("Branch", root.id)
        val nested = bookmarkRepo.createFolder("Nested", branch.id)
        val leaf1 = bookmarkRepo.addBookmark("Leaf 1", "https://leaf1.example/", branch.id)
        val leaf2 = bookmarkRepo.addBookmark("Leaf 2", "https://leaf2.example/", nested.id)

        val deletedCount = bookmarkRepo.deleteRecursively(branch.id)
        assertEquals(4, deletedCount)
        assertNull(bookmarkRepo.getById(branch.id))
        assertNull(bookmarkRepo.getById(nested.id))
        assertNull(bookmarkRepo.getById(leaf1.id))
        assertNull(bookmarkRepo.getById(leaf2.id))

        assertNotNull(bookmarkRepo.getById(keepFolder.id))
        assertNotNull(bookmarkRepo.getById(keepItem.id))
        assertEquals(0, bookmarkRepo.deleteRecursively(BookmarkEntity.ROOT_FOLDER_ID))
        assertNotNull(bookmarkRepo.getById(BookmarkEntity.ROOT_FOLDER_ID))
    }

    @Test
    fun historyFrecencyRankingOrdersRecentAndFrequentHigher() = runBlocking {
        val oldUrl = "https://corsac-test.example/old"
        val recentSingleUrl = "https://corsac-test.example/recent-single"
        val recentFrequentUrl = "https://corsac-test.example/recent-frequent"

        val dayMs = 24L * 60L * 60L * 1000L
        historyRepo.recordVisit(oldUrl, "Old Article", visitedAt = nowMs - 21L * dayMs)
        historyRepo.recordVisit(recentSingleUrl, "Recent Single", visitedAt = nowMs - 1_000L)
        repeat(5) { idx ->
            historyRepo.recordVisit(
                recentFrequentUrl,
                "Recent Frequent",
                visitedAt = nowMs - (5 - idx) * 500L,
            )
        }

        val ranked = historyRepo.search("corsac-test.example", limit = 10)
        assertEquals(
            listOf(recentFrequentUrl, recentSingleUrl, oldUrl),
            ranked.map { it.url },
        )
        assertTrue(ranked[0].frecencyScore > ranked[1].frecencyScore)
        assertTrue(ranked[1].frecencyScore > ranked[2].frecencyScore)
        assertEquals(5, ranked[0].visitCount)
    }

    @Test
    fun historyGetVisitedMatchesStoredUrlsAndIgnoresInternalSchemes() = runBlocking {
        assertNull(historyRepo.recordVisit("about:home", "Home"))
        assertNull(historyRepo.recordVisit("javascript:alert(1)", "JS"))
        assertNull(historyRepo.recordVisit("data:text/html,hi", "Data"))
        assertNull(historyRepo.recordVisit("moz-extension://abc/page.html", "Ext"))
        assertNull(historyRepo.recordVisit("blob:https://example.com/123", "Blob"))

        val visited1 = "https://example.org/alpha"
        val visited2 = "https://example.org/beta"
        val unvisited = "https://example.org/gamma"
        historyRepo.recordVisit(visited1, "Alpha")
        historyRepo.recordVisit(visited2, "Beta")

        val results = historyRepo.getVisited(
            listOf(visited1, unvisited, "about:home", visited2, "data:text/plain,x"),
        )
        assertArrayEquals(booleanArrayOf(true, false, false, true, false), results)
    }

    @Test
    fun historyDeleteUrlAndDateRangeWorkAccurately() = runBlocking {
        val hourMs = 60L * 60L * 1000L
        val oldUrl = "https://history.example/old"
        val midUrl = "https://history.example/mid"
        val newUrl = "https://history.example/new"

        historyRepo.recordVisit(oldUrl, "Old", visitedAt = nowMs - 48L * hourMs)
        historyRepo.recordVisit(midUrl, "Mid", visitedAt = nowMs - 2L * hourMs)
        historyRepo.recordVisit(newUrl, "New", visitedAt = nowMs - 5_000L)

        val removedRange = historyRepo.deleteRange(nowMs - hourMs)
        assertEquals(1, removedRange)
        assertEquals(listOf(midUrl, oldUrl), historyRepo.listRecent(10).map { it.url })

        assertTrue(historyRepo.deleteUrl(midUrl))
        assertFalse(historyRepo.deleteUrl(midUrl))
        assertEquals(listOf(oldUrl), historyRepo.listRecent(10).map { it.url })
    }

    @Test
    fun downloadDaoCrudAndStatusCleanup() = runBlocking {
        val dao = db.downloadDao()
        val runningId = dao.insert(
            DownloadEntity(
                systemDownloadId = 42L,
                url = "https://example.com/file.zip",
                filename = "file.zip",
                mimeType = "application/zip",
                status = DownloadEntity.STATUS_RUNNING,
                createdAt = nowMs,
            ),
        )
        val failedId = dao.insert(
            DownloadEntity(
                systemDownloadId = 43L,
                url = "https://example.com/broken.bin",
                filename = "broken.bin",
                status = DownloadEntity.STATUS_FAILED,
                createdAt = nowMs + 1_000L,
            ),
        )

        val found = dao.findBySystemDownloadId(42L)
        assertNotNull(found)
        assertEquals(runningId, found!!.id)

        val updatedRows = dao.updateBySystemDownloadId(
            systemDownloadId = 42L,
            status = DownloadEntity.STATUS_COMPLETED,
            contentUri = "content://io.github.word_sys.corsac.fileprovider/downloads/file.zip",
            totalBytes = 2048L,
            downloadedBytes = 2048L,
        )
        assertEquals(1, updatedRows)
        val completed = dao.getById(runningId)
        assertEquals(DownloadEntity.STATUS_COMPLETED, completed!!.status)
        assertEquals(2048L, completed.totalBytes)

        assertEquals(1, dao.deleteByStatus(DownloadEntity.STATUS_COMPLETED))
        val remaining = dao.listAll()
        assertEquals(1, remaining.size)
        assertEquals(failedId, remaining[0].id)
    }

    companion object {
        private const val BASE_TIME_MS = 1_760_000_000_000L
    }
}
