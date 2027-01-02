// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.word_sys.corsac.storage.UrlHostNormalizer

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["parentId", "isFolder", "position"]),
        Index(value = ["url"]),
        Index(value = ["host"]),
    ],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val parentId: Long = ROOT_FOLDER_ID,
    val isFolder: Boolean = false,
    val title: String,
    val url: String? = null,
    val position: Int = 0,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "", collate = ColumnInfo.NOCASE)
    val host: String = UrlHostNormalizer.extractHost(url),
) {
    companion object {
        const val ROOT_FOLDER_ID = 1L
        const val ROOT_PARENT_ID = 0L
        const val ROOT_FOLDER_TITLE = "Bookmarks"
    }
}
