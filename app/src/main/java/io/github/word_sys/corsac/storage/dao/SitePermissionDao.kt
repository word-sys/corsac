// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity

@Dao
interface SitePermissionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SitePermissionEntity)

    @Query(
        "SELECT * FROM site_permissions " +
            "WHERE origin = :origin AND permissionType = :permissionType LIMIT 1",
    )
    suspend fun find(origin: String, permissionType: String): SitePermissionEntity?

    @Query(
        "SELECT * FROM site_permissions " +
            "WHERE origin = :origin ORDER BY permissionType ASC",
    )
    suspend fun listForOrigin(origin: String): List<SitePermissionEntity>

    @Query("SELECT * FROM site_permissions ORDER BY origin ASC, permissionType ASC")
    suspend fun listAll(): List<SitePermissionEntity>

    @Query(
        "DELETE FROM site_permissions " +
            "WHERE origin = :origin AND permissionType = :permissionType",
    )
    suspend fun delete(origin: String, permissionType: String): Int

    @Query("DELETE FROM site_permissions WHERE origin = :origin")
    suspend fun deleteOrigin(origin: String): Int

    @Query(
        "DELETE FROM site_permissions " +
            "WHERE origin = :host " +
            "OR origin LIKE :schemePattern ESCAPE '\\' " +
            "OR origin LIKE :schemePortPattern ESCAPE '\\'",
    )
    suspend fun deleteForHost(
        host: String,
        schemePattern: String,
        schemePortPattern: String,
    ): Int

    @Query("DELETE FROM site_permissions")
    suspend fun clearAll(): Int
}
