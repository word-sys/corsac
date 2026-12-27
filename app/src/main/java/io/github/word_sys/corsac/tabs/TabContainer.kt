// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import io.github.word_sys.corsac.R

data class TabContainer(
    val id: String,
    val name: String,
    val colorIndex: Int,
    val isDisposable: Boolean = false,
    val isBuiltIn: Boolean = false,
) {
    val geckoContextId: String
        get() = contextIdFor(id)

    val colorResId: Int
        get() = colorResForIndex(colorIndex)

    companion object {
        const val CONTEXT_ID_PREFIX = "container:"
        const val ID_PERSONAL = "personal"
        const val ID_WORK = "work"
        const val ID_SOCIAL = "social"
        const val ID_SHOPPING = "shopping"
        const val ID_DISPOSABLE = "disposable"
        const val MAX_NAME_LENGTH = 24

        val COLOR_RES_IDS: IntArray = intArrayOf(
            R.color.top_site_tile_0,
            R.color.top_site_tile_1,
            R.color.top_site_tile_2,
            R.color.top_site_tile_3,
            R.color.top_site_tile_4,
            R.color.top_site_tile_5,
            R.color.top_site_tile_6,
            R.color.top_site_tile_7,
        )

        fun contextIdFor(containerId: String): String = "$CONTEXT_ID_PREFIX$containerId"

        fun colorResForIndex(index: Int): Int {
            val size = COLOR_RES_IDS.size
            val normalized = ((index % size) + size) % size
            return COLOR_RES_IDS[normalized]
        }

        val DEFAULT_CONTAINERS: List<TabContainer> = listOf(
            TabContainer(
                id = ID_PERSONAL,
                name = "Personal",
                colorIndex = 4,
                isDisposable = false,
                isBuiltIn = true,
            ),
            TabContainer(
                id = ID_WORK,
                name = "Work",
                colorIndex = 1,
                isDisposable = false,
                isBuiltIn = true,
            ),
            TabContainer(
                id = ID_SOCIAL,
                name = "Social",
                colorIndex = 5,
                isDisposable = false,
                isBuiltIn = true,
            ),
            TabContainer(
                id = ID_SHOPPING,
                name = "Shopping",
                colorIndex = 2,
                isDisposable = false,
                isBuiltIn = true,
            ),
            TabContainer(
                id = ID_DISPOSABLE,
                name = "Disposable",
                colorIndex = 0,
                isDisposable = true,
                isBuiltIn = true,
            ),
        )
    }
}
