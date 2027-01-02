// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.word_sys.corsac.storage.UrlHostNormalizer

@Entity(
    tableName = "history",
    indices = [
        Index(value = ["url"], unique = true),
        Index(value = ["host"]),
        Index(value = ["lastVisitedAt"]),
        Index(value = ["frecencyScore"]),
    ],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val url: String,
    val title: String,
    val visitCount: Int = 1,
    val lastVisitedAt: Long,
    val frecencyScore: Double = 0.0,
    @ColumnInfo(defaultValue = "", collate = ColumnInfo.NOCASE)
    val host: String = UrlHostNormalizer.extractHost(url),
)
