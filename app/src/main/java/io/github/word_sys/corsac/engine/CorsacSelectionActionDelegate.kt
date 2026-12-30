// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import android.content.Context
import android.view.MenuItem
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.SearchEngine
import org.mozilla.geckoview.BasicSelectionActionDelegate
import org.mozilla.geckoview.GeckoSession

open class CorsacSelectionActionDelegate(
    activity: Activity,
    private val searchEngineProvider: () -> SearchEngine,
    private val onSearchSelectedText: (query: String, searchUrl: String, isPrivate: Boolean) -> Unit,
) : BasicSelectionActionDelegate(activity, true) {

    protected open fun currentSelectionText(): String? = mSelection?.text

    protected open fun isSelectionCollapsed(): Boolean =
        ((mSelection?.flags ?: 0) and GeckoSession.SelectionActionDelegate.FLAG_IS_COLLAPSED) != 0

    protected open fun currentSession(): GeckoSession? = mSession

    override fun getAllActions(): Array<String> =
        if (mUseFloatingToolbar) FLOATING_ACTIONS else FIXED_ACTIONS

    override fun isActionAvailable(id: String): Boolean =
        if (id == ACTION_SEARCH_WEB) {
            isSearchSelectionAvailable(currentSelectionText(), isSelectionCollapsed())
        } else {
            super.isActionAvailable(id)
        }

    override fun isActionAvailable(): Boolean =
        isActionAvailable(ACTION_SEARCH_WEB) || super.isActionAvailable()

    override fun prepareAction(id: String, item: MenuItem) {
        if (id == ACTION_SEARCH_WEB) {
            item.title = formatSearchActionLabel(mActivity, searchEngineProvider())
        } else {
            super.prepareAction(id, item)
        }
    }

    override fun performAction(id: String, item: MenuItem): Boolean {
        if (id != ACTION_SEARCH_WEB) {
            return super.performAction(id, item)
        }
        if (isSelectionCollapsed()) return false
        val query = normalizeSelectedQuery(currentSelectionText()) ?: return false
        val engine = searchEngineProvider()
        val searchUrl = engine.buildSearchUrl(query)
        val isPrivate = isPrivateSession(currentSession())
        onSearchSelectedText(query, searchUrl, isPrivate)
        clearSelection()
        return true
    }

    fun clearActiveActionMode() {
        mActionMode?.finish()
    }

    companion object {
        const val ACTION_SEARCH_WEB = "io.github.word_sys.corsac.action.SEARCH_WEB"
        const val MAX_SEARCH_QUERY_LENGTH = 512

        private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
        private val FLOATING_ACTIONS = arrayOf(
            GeckoSession.SelectionActionDelegate.ACTION_CUT,
            GeckoSession.SelectionActionDelegate.ACTION_COPY,
            ACTION_SEARCH_WEB,
            GeckoSession.SelectionActionDelegate.ACTION_PASTE,
            GeckoSession.SelectionActionDelegate.ACTION_SELECT_ALL,
            GeckoSession.SelectionActionDelegate.ACTION_PASTE_AS_PLAIN_TEXT,
            ACTION_PROCESS_TEXT,
        )
        private val FIXED_ACTIONS = arrayOf(
            GeckoSession.SelectionActionDelegate.ACTION_SELECT_ALL,
            GeckoSession.SelectionActionDelegate.ACTION_CUT,
            GeckoSession.SelectionActionDelegate.ACTION_COPY,
            ACTION_SEARCH_WEB,
            GeckoSession.SelectionActionDelegate.ACTION_PASTE,
        )

        fun normalizeSelectedQuery(rawText: String?): String? {
            if (rawText.isNullOrBlank()) return null
            val collapsed = WHITESPACE_COLLAPSE_REGEX.replace(rawText.trim(), " ")
            if (collapsed.isEmpty()) return null
            return if (collapsed.length > MAX_SEARCH_QUERY_LENGTH) {
                collapsed.substring(0, MAX_SEARCH_QUERY_LENGTH).trim()
            } else {
                collapsed
            }
        }

        fun isSearchSelectionAvailable(
            rawText: String?,
            isCollapsed: Boolean = false,
        ): Boolean = !isCollapsed && normalizeSelectedQuery(rawText) != null

        fun formatSearchActionLabel(context: Context, engine: SearchEngine): String =
            context.getString(R.string.selection_action_search_with, engine.name)

        fun isPrivateSession(session: GeckoSession?): Boolean =
            session?.settings?.usePrivateMode == true
    }
}
