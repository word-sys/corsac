// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class CorsacDatabaseV2MigrationAndIndexTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migration1To2PreservesAllRowsBackfillsHostAndValidatesSchema() = runBlocking {
        val dbFile = tempFolder.newFile("corsac-v1.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { v1 ->
            v1.execSQL(
                "CREATE TABLE IF NOT EXISTS `bookmarks` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`parentId` INTEGER NOT NULL, " +
                    "`isFolder` INTEGER NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`url` TEXT, " +
                    "`position` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL)",
            )
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_parentId` ON `bookmarks` (`parentId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_url` ON `bookmarks` (`url`)")
            v1.execSQL(
                "CREATE TABLE IF NOT EXISTS `history` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`url` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`visitCount` INTEGER NOT NULL, " +
                    "`lastVisitedAt` INTEGER NOT NULL, " +
                    "`frecencyScore` REAL NOT NULL)",
            )
            v1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_history_url` ON `history` (`url`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_history_lastVisitedAt` ON `history` (`lastVisitedAt`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_history_frecencyScore` ON `history` (`frecencyScore`)")
            v1.execSQL(
                "CREATE TABLE IF NOT EXISTS `downloads` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`systemDownloadId` INTEGER NOT NULL, " +
                    "`url` TEXT NOT NULL, " +
                    "`filename` TEXT NOT NULL, " +
                    "`mimeType` TEXT, " +
                    "`contentUri` TEXT, " +
                    "`totalBytes` INTEGER NOT NULL, " +
                    "`downloadedBytes` INTEGER NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)",
            )
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_systemDownloadId` ON `downloads` (`systemDownloadId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_createdAt` ON `downloads` (`createdAt`)")
            v1.execSQL(
                "CREATE TABLE IF NOT EXISTS `site_permissions` (" +
                    "`origin` TEXT NOT NULL, " +
                    "`permissionType` TEXT NOT NULL, " +
                    "`allowed` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`origin`, `permissionType`))",
            )
            v1.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            v1.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) " +
                    "VALUES(42, '3988c39b7050f7a4d2d80e5710dc6055')",
            )

            v1.execSQL(
                "INSERT INTO bookmarks (id, parentId, isFolder, title, url, position, createdAt, updatedAt) " +
                    "VALUES (1, 0, 1, 'Bookmarks', NULL, 0, 100, 100)",
            )
            v1.execSQL(
                "INSERT INTO bookmarks (id, parentId, isFolder, title, url, position, createdAt, updatedAt) " +
                    "VALUES (2, 1, 1, 'Dev', NULL, 0, 101, 101)",
            )
            v1.execSQL(
                "INSERT INTO bookmarks (id, parentId, isFolder, title, url, position, createdAt, updatedAt) " +
                    "VALUES (3, 2, 0, 'GitHub', 'https://GitHub.com/word-sys/corsac', 0, 102, 102)",
            )
            v1.execSQL(
                "INSERT INTO bookmarks (id, parentId, isFolder, title, url, position, createdAt, updatedAt) " +
                    "VALUES (4, 2, 0, 'GitLab', 'https://www.GitLab.com:8443/explore', 1, 103, 103)",
            )
            v1.execSQL(
                "INSERT INTO history (id, url, title, visitCount, lastVisitedAt, frecencyScore) " +
                    "VALUES (1, 'https://GitHub.com/word-sys/corsac', 'Corsac', 5, 200, 300.0)",
            )
            v1.execSQL(
                "INSERT INTO history (id, url, title, visitCount, lastVisitedAt, frecencyScore) " +
                    "VALUES (2, 'https://www.GitLab.com:8443/explore', 'GitLab', 2, 201, 150.0)",
            )
            v1.execSQL(
                "INSERT INTO history (id, url, title, visitCount, lastVisitedAt, frecencyScore) " +
                    "VALUES (3, 'https://Example.com/Foo', 'Upper Foo', 1, 202, 100.0)",
            )
            v1.execSQL(
                "INSERT INTO history (id, url, title, visitCount, lastVisitedAt, frecencyScore) " +
                    "VALUES (4, 'https://Example.com/foo', 'Lower foo', 3, 203, 250.0)",
            )
            v1.execSQL(
                "INSERT INTO downloads (id, systemDownloadId, url, filename, mimeType, contentUri, totalBytes, downloadedBytes, status, createdAt) " +
                    "VALUES (1, -1, 'https://example.com/a.bin', 'a.bin', 'application/octet-stream', 'content://a', 10, 10, 'COMPLETED', 300)",
            )
            v1.execSQL(
                "INSERT INTO site_permissions (origin, permissionType, allowed, updatedAt) " +
                    "VALUES ('https://example.com', 'LOCATION', 1, 400)",
            )
            v1.version = 1
        }

        val context = RuntimeEnvironment.getApplication()
        val db = Room.databaseBuilder(context, CorsacDatabase::class.java, dbFile.absolutePath)
            .addMigrations(CorsacDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val allBookmarks = db.bookmarkDao().listAll()
            assertEquals(4, allBookmarks.size)
            assertEquals("", db.bookmarkDao().getById(1L)?.host)
            assertEquals("", db.bookmarkDao().getById(2L)?.host)
            assertEquals("github.com", db.bookmarkDao().getById(3L)?.host)
            assertEquals("www.gitlab.com", db.bookmarkDao().getById(4L)?.host)

            val allHistory = db.historyDao().listRecent(10)
            assertEquals(4, allHistory.size)
            assertEquals("github.com", db.historyDao().findByUrl("https://GitHub.com/word-sys/corsac")?.host)
            assertEquals("www.gitlab.com", db.historyDao().findByUrl("https://www.GitLab.com:8443/explore")?.host)
            assertEquals("example.com", db.historyDao().findByUrl("https://Example.com/Foo")?.host)
            assertEquals("example.com", db.historyDao().findByUrl("https://Example.com/foo")?.host)

            assertEquals(1, db.downloadDao().listAll().size)
            assertNotNull(db.sitePermissionDao().find("https://example.com", "LOCATION"))

            val bookmarkRepo = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined)
            val historyRepo = HistoryRepository(db.historyDao(), Dispatchers.Unconfined)

            val gitBookmarks = bookmarkRepo.searchDomainPrefix("git", limit = 8)
            assertEquals(2, gitBookmarks.size)

            val gitHistory = historyRepo.searchDomainPrefix("git", limit = 8)
            assertEquals(2, gitHistory.size)

            val pathHistory = historyRepo.searchDomainPrefix("example.com/foo", limit = 8)
            assertEquals(2, pathHistory.size)
            assertTrue(pathHistory.any { it.url == "https://Example.com/Foo" })
            assertTrue(pathHistory.any { it.url == "https://Example.com/foo" })
        } finally {
            db.close()
        }
    }

    @Test
    fun explainQueryPlanUsesIndexesAndAvoidsFullTableScans() {
        val db = CorsacDatabase.createInMemory(RuntimeEnvironment.getApplication())
        try {
            val sqlite = db.openHelper.writableDatabase

            val historyPrefixPlan = explainQueryPlan(
                sqlite,
                "EXPLAIN QUERY PLAN SELECT * FROM history " +
                    "WHERE (host >= 'git' AND host < 'giu') " +
                    "OR (host >= 'www.git' AND host < 'www.giu') " +
                    "ORDER BY frecencyScore DESC, lastVisitedAt DESC LIMIT 8",
            )
            assertTrue("historyPrefixPlan=$historyPrefixPlan", historyPrefixPlan.contains("USING INDEX index_history_host"))
            assertFalse("historyPrefixPlan=$historyPrefixPlan", historyPrefixPlan.contains("SCAN history"))

            val historyHostPathPlan = explainQueryPlan(
                sqlite,
                "EXPLAIN QUERY PLAN SELECT * FROM history " +
                    "WHERE host IN ('example.com', 'www.example.com') " +
                    "AND (url LIKE 'http://example.com/foo%' ESCAPE '\\' " +
                    "OR url LIKE 'https://example.com/foo%' ESCAPE '\\' " +
                    "OR url LIKE 'http://www.example.com/foo%' ESCAPE '\\' " +
                    "OR url LIKE 'https://www.example.com/foo%' ESCAPE '\\') " +
                    "ORDER BY frecencyScore DESC, lastVisitedAt DESC LIMIT 8",
            )
            assertTrue("historyHostPathPlan=$historyHostPathPlan", historyHostPathPlan.contains("USING INDEX index_history_host"))
            assertFalse("historyHostPathPlan=$historyHostPathPlan", historyHostPathPlan.contains("SCAN history"))

            val bookmarkPrefixPlan = explainQueryPlan(
                sqlite,
                "EXPLAIN QUERY PLAN SELECT * FROM bookmarks " +
                    "WHERE isFolder = 0 AND url IS NOT NULL " +
                    "AND ((host >= 'git' AND host < 'giu') " +
                    "OR (host >= 'www.git' AND host < 'www.giu')) " +
                    "ORDER BY updatedAt DESC LIMIT 8",
            )
            assertTrue("bookmarkPrefixPlan=$bookmarkPrefixPlan", bookmarkPrefixPlan.contains("USING INDEX index_bookmarks_host"))
            assertFalse("bookmarkPrefixPlan=$bookmarkPrefixPlan", bookmarkPrefixPlan.contains("SCAN bookmarks"))

            val bookmarkChildrenPlan = explainQueryPlan(
                sqlite,
                "EXPLAIN QUERY PLAN SELECT * FROM bookmarks WHERE parentId = 1 " +
                    "ORDER BY isFolder DESC, position ASC, createdAt ASC, id ASC",
            )
            assertTrue(
                "bookmarkChildrenPlan=$bookmarkChildrenPlan",
                bookmarkChildrenPlan.contains("USING INDEX index_bookmarks_parentId_isFolder_position"),
            )
            assertFalse("bookmarkChildrenPlan=$bookmarkChildrenPlan", bookmarkChildrenPlan.contains("SCAN bookmarks"))
        } finally {
            db.close()
        }
    }

    @Test
    fun urlHostNormalizerEditBookmarkAndEdgePrefixesWorkCleanly() = runBlocking {
        assertEquals("github.com", UrlHostNormalizer.extractHost("https://GitHub.com/word-sys/corsac"))
        assertEquals("www.gitlab.com", UrlHostNormalizer.extractHost("https://user:pass@www.GitLab.com:8443/explore?a=1#b"))
        assertEquals("[::1]", UrlHostNormalizer.extractHost("http://[::1]:8080/path"))
        assertEquals("", UrlHostNormalizer.extractHost("about:home"))
        assertEquals("", UrlHostNormalizer.extractHost(null))
        assertEquals("", UrlHostNormalizer.extractHost("   "))
        assertEquals("{", UrlHostNormalizer.nextPrefixUpperBound("z"))

        val db = CorsacDatabase.createInMemory(RuntimeEnvironment.getApplication())
        try {
            val bookmarkRepo = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined)
            val created = bookmarkRepo.addBookmark(
                title = "Initial",
                url = "https://Zeta.example/start",
                parentId = BookmarkEntity.ROOT_FOLDER_ID,
            )
            assertEquals("zeta.example", created.host)
            assertEquals(1, bookmarkRepo.searchDomainPrefix("z").size)

            val edited = bookmarkRepo.editBookmark(
                id = created.id,
                title = "Edited",
                url = "https://GitHub.com/word-sys/corsac",
            )
            assertEquals("github.com", edited?.host)
            assertEquals(0, bookmarkRepo.searchDomainPrefix("z").size)
            assertEquals(1, bookmarkRepo.searchDomainPrefix("GITHUB").size)
            assertEquals(1, bookmarkRepo.searchDomainPrefix("github.com/word").size)
            assertEquals(0, bookmarkRepo.searchDomainPrefix("a%b").size)
            assertEquals(0, bookmarkRepo.searchDomainPrefix("a_b").size)
        } finally {
            db.close()
        }
    }

    private fun explainQueryPlan(
        db: androidx.sqlite.db.SupportSQLiteDatabase,
        sql: String,
    ): String {
        val lines = ArrayList<String>()
        db.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                val detail = cursor.getString(cursor.columnCount - 1)
                if (detail != null) {
                    lines.add(detail)
                }
            }
        }
        return lines.joinToString(" | ")
    }
}
