// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.word_sys.corsac.storage.entity.BookmarkEntity

@Dao
interface BookmarkDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: BookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: BookmarkEntity): Long

    @Update
    suspend fun update(entity: BookmarkEntity)

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE isFolder = 0 AND url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE isFolder = 0 AND url = :url)")
    suspend fun isBookmarked(url: String): Boolean

    @Query(
        "SELECT * FROM bookmarks WHERE parentId = :parentId " +
            "ORDER BY isFolder DESC, position ASC, createdAt ASC, id ASC",
    )
    suspend fun listChildren(parentId: Long): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE isFolder = 1 ORDER BY parentId ASC, position ASC, id ASC")
    suspend fun listAllFolders(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks ORDER BY parentId ASC, isFolder DESC, position ASC, id ASC")
    suspend fun listAll(): List<BookmarkEntity>

    @Query("SELECT id FROM bookmarks WHERE parentId = :parentId")
    suspend fun listChildIds(parentId: Long): List<Long>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM bookmarks WHERE parentId = :parentId")
    suspend fun nextPosition(parentId: Long): Int

    @Query(
        "SELECT * FROM bookmarks WHERE isFolder = 0 " +
            "AND (title LIKE :pattern ESCAPE '\\' OR url LIKE :pattern ESCAPE '\\') " +
            "ORDER BY updatedAt DESC LIMIT :limit",
    )
    suspend fun search(pattern: String, limit: Int): List<BookmarkEntity>

    @Query(
        "SELECT * FROM bookmarks WHERE isFolder = 0 AND url IS NOT NULL " +
            "AND ((host >= :hostStart AND host < :hostEnd) " +
            "OR (host >= :wwwStart AND host < :wwwEnd)) " +
            "ORDER BY updatedAt DESC LIMIT :limit",
    )
    suspend fun searchHostPrefix(
        hostStart: String,
        hostEnd: String,
        wwwStart: String,
        wwwEnd: String,
        limit: Int,
    ): List<BookmarkEntity>

    @Query(
        "SELECT * FROM bookmarks WHERE isFolder = 0 AND url IS NOT NULL " +
            "AND host IN (:hostExact, :wwwHostExact) " +
            "AND (url LIKE :httpPattern ESCAPE '\\' " +
            "OR url LIKE :httpsPattern ESCAPE '\\' " +
            "OR url LIKE :httpWwwPattern ESCAPE '\\' " +
            "OR url LIKE :httpsWwwPattern ESCAPE '\\') " +
            "ORDER BY updatedAt DESC LIMIT :limit",
    )
    suspend fun searchHostAndPathPrefix(
        hostExact: String,
        wwwHostExact: String,
        httpPattern: String,
        httpsPattern: String,
        httpWwwPattern: String,
        httpsWwwPattern: String,
        limit: Int,
    ): List<BookmarkEntity>

    @Query(
        "UPDATE bookmarks SET parentId = :newParentId, position = :newPosition, updatedAt = :updatedAt " +
            "WHERE id = :id",
    )
    suspend fun move(id: Long, newParentId: Long, newPosition: Int, updatedAt: Long)

    @Query("DELETE FROM bookmarks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM bookmarks WHERE isFolder = 0 AND url = :url")
    suspend fun deleteByUrl(url: String): Int
}
