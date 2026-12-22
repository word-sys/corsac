// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.entity

import androidx.room.Entity

@Entity(
    tableName = "site_permissions",
    primaryKeys = ["origin", "permissionType"],
)
data class SitePermissionEntity(
    val origin: String,
    val permissionType: String,
    val allowed: Boolean,
    val updatedAt: Long,
)
