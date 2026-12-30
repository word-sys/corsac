// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import io.github.word_sys.corsac.engine.CorsacSession

data class TabModel(
    val id: String,
    val url: String = "",
    val title: String = "",
    val isPrivate: Boolean = false,
    val isDesktopMode: Boolean = false,
    val parentTabId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = createdAt,
    val thumbnailPath: String? = null,
    val isSuspended: Boolean = false,
    val serializedState: String? = null,
    val containerId: String? = null,
    val isPinned: Boolean = false,
) {
    fun effectiveContextId(): String? = when {
        isPrivate -> CorsacSession.PRIVATE_CONTEXT_ID
        !containerId.isNullOrBlank() -> TabContainer.contextIdFor(containerId)
        else -> null
    }
}
