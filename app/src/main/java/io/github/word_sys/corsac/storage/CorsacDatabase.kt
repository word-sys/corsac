// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.word_sys.corsac.storage.dao.BookmarkDao
import io.github.word_sys.corsac.storage.dao.DownloadDao
import io.github.word_sys.corsac.storage.dao.HistoryDao
import io.github.word_sys.corsac.storage.dao.SitePermissionDao
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        SitePermissionEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class CorsacDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun sitePermissionDao(): SitePermissionDao

    companion object {
        const val DATABASE_NAME = "corsac.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN host TEXT NOT NULL DEFAULT '' COLLATE NOCASE")
                db.execSQL("ALTER TABLE history ADD COLUMN host TEXT NOT NULL DEFAULT '' COLLATE NOCASE")
                backfillHostColumn(
                    db = db,
                    selectSql = "SELECT id, url FROM bookmarks WHERE url IS NOT NULL",
                    updateSql = "UPDATE bookmarks SET host = ? WHERE id = ?",
                )
                backfillHostColumn(
                    db = db,
                    selectSql = "SELECT id, url FROM history",
                    updateSql = "UPDATE history SET host = ? WHERE id = ?",
                )
                db.execSQL("DROP INDEX IF EXISTS index_bookmarks_parentId")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_bookmarks_parentId_isFolder_position " +
                        "ON bookmarks (parentId, isFolder, position)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_host ON bookmarks (host)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_history_host ON history (host)")
            }
        }

        private fun backfillHostColumn(
            db: SupportSQLiteDatabase,
            selectSql: String,
            updateSql: String,
        ) {
            val updates = ArrayList<Pair<Long, String>>()
            db.query(selectSql).use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow("id")
                val urlIdx = cursor.getColumnIndexOrThrow("url")
                while (cursor.moveToNext()) {
                    val host = UrlHostNormalizer.extractHost(cursor.getString(urlIdx))
                    if (host.isNotEmpty()) {
                        updates.add(cursor.getLong(idIdx) to host)
                    }
                }
            }
            for ((id, host) in updates) {
                db.execSQL(updateSql, arrayOf<Any>(host, id))
            }
        }

        @Volatile
        private var instance: CorsacDatabase? = null

        fun getInstance(context: Context): CorsacDatabase {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CorsacDatabase::class.java,
                    DATABASE_NAME,
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(seedRootFolderCallback())
                    .build()
                    .also { instance = it }
            }
        }

        fun createInMemory(context: Context): CorsacDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                CorsacDatabase::class.java,
            )
                .addMigrations(MIGRATION_1_2)
                .addCallback(seedRootFolderCallback())
                .build()

        private fun seedRootFolderCallback(): Callback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO bookmarks " +
                        "(id, parentId, isFolder, title, url, position, createdAt, updatedAt, host) " +
                        "VALUES (?, ?, 1, ?, NULL, 0, ?, ?, '')",
                    arrayOf<Any>(
                        BookmarkEntity.ROOT_FOLDER_ID,
                        BookmarkEntity.ROOT_PARENT_ID,
                        BookmarkEntity.ROOT_FOLDER_TITLE,
                        now,
                        now,
                    ),
                )
            }
        }
    }
}
