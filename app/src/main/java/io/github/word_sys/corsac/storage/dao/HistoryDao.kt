// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.word_sys.corsac.storage.entity.HistoryEntity

@Dao
interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HistoryEntity): Long

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): HistoryEntity?

    @Query("SELECT url FROM history WHERE url IN (:urls)")
    suspend fun findVisitedUrls(urls: List<String>): List<String>

    @Query("SELECT * FROM history ORDER BY lastVisitedAt DESC LIMIT :limit")
    suspend fun listRecent(limit: Int): List<HistoryEntity>

    @Query(
        "SELECT * FROM history " +
            "WHERE lastVisitedAt >= :startMs AND lastVisitedAt <= :endMs " +
            "ORDER BY lastVisitedAt DESC",
    )
    suspend fun listByDateRange(startMs: Long, endMs: Long): List<HistoryEntity>

    @Query(
        "SELECT * FROM history " +
            "WHERE title LIKE :pattern ESCAPE '\\' OR url LIKE :pattern ESCAPE '\\' " +
            "ORDER BY frecencyScore DESC, lastVisitedAt DESC LIMIT :limit",
    )
    suspend fun search(pattern: String, limit: Int): List<HistoryEntity>

    @Query(
        "SELECT * FROM history " +
            "WHERE (host >= :hostStart AND host < :hostEnd) " +
            "OR (host >= :wwwStart AND host < :wwwEnd) " +
            "ORDER BY frecencyScore DESC, lastVisitedAt DESC LIMIT :limit",
    )
    suspend fun searchHostPrefix(
        hostStart: String,
        hostEnd: String,
        wwwStart: String,
        wwwEnd: String,
        limit: Int,
    ): List<HistoryEntity>

    @Query(
        "SELECT * FROM history " +
            "WHERE host IN (:hostExact, :wwwHostExact) " +
            "AND (url LIKE :httpPattern ESCAPE '\\' " +
            "OR url LIKE :httpsPattern ESCAPE '\\' " +
            "OR url LIKE :httpWwwPattern ESCAPE '\\' " +
            "OR url LIKE :httpsWwwPattern ESCAPE '\\') " +
            "ORDER BY frecencyScore DESC, lastVisitedAt DESC LIMIT :limit",
    )
    suspend fun searchHostAndPathPrefix(
        hostExact: String,
        wwwHostExact: String,
        httpPattern: String,
        httpsPattern: String,
        httpWwwPattern: String,
        httpsWwwPattern: String,
        limit: Int,
    ): List<HistoryEntity>

    @Query("UPDATE history SET title = :title WHERE url = :url")
    suspend fun updateTitle(url: String, title: String)

    @Query("DELETE FROM history WHERE url = :url")
    suspend fun deleteUrl(url: String): Int

    @Query("DELETE FROM history WHERE lastVisitedAt >= :sinceMs")
    suspend fun deleteRange(sinceMs: Long): Int

    @Query("DELETE FROM history")
    suspend fun clearAll(): Int
}
