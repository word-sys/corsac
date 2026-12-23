// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    version = 1,
    exportSchema = false,
)
abstract class CorsacDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun sitePermissionDao(): SitePermissionDao

    companion object {
        const val DATABASE_NAME = "corsac.db"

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
                .addCallback(seedRootFolderCallback())
                .build()

        private fun seedRootFolderCallback(): Callback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                val now = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO bookmarks " +
                        "(id, parentId, isFolder, title, url, position, createdAt, updatedAt) " +
                        "VALUES (?, ?, 1, ?, NULL, 0, ?, ?)",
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
