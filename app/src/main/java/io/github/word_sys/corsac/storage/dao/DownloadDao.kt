// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC, id DESC")
    suspend fun listAll(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE systemDownloadId = :systemDownloadId LIMIT 1")
    suspend fun findBySystemDownloadId(systemDownloadId: Long): DownloadEntity?

    @Query(
        "UPDATE downloads SET status = :status, contentUri = :contentUri, " +
            "totalBytes = :totalBytes, downloadedBytes = :downloadedBytes " +
            "WHERE systemDownloadId = :systemDownloadId",
    )
    suspend fun updateBySystemDownloadId(
        systemDownloadId: Long,
        status: String,
        contentUri: String?,
        totalBytes: Long,
        downloadedBytes: Long,
    ): Int

    @Query(
        "UPDATE downloads SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, " +
            "status = :status WHERE id = :id",
    )
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
    ): Int

    @Query(
        "UPDATE downloads SET status = :status, contentUri = :contentUri, " +
            "downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, filename = :filename " +
            "WHERE id = :id",
    )
    suspend fun updateFinalState(
        id: Long,
        status: String,
        contentUri: String?,
        downloadedBytes: Long,
        totalBytes: Long,
        filename: String,
    ): Int

    @Query("UPDATE downloads SET status = :status WHERE id = :id")
    suspend fun updateStatus(
        id: Long,
        status: String,
    ): Int

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM downloads WHERE status = :status")
    suspend fun deleteByStatus(status: String): Int

    @Query("DELETE FROM downloads")
    suspend fun clearAll(): Int
}
