// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemAwesomeSectionHeaderBinding
import io.github.word_sys.corsac.databinding.ItemAwesomeSuggestionBinding
import io.github.word_sys.corsac.databinding.ItemAwesomeSwitchTabBinding
import io.github.word_sys.corsac.ui.settings.ThemeController

sealed class AwesomeItem {
    abstract val itemId: String

    data class Header(val title: String) : AwesomeItem() {
        override val itemId: String get() = "header:$title"
    }

    data class SwitchToTab(
        val tabId: String,
        val title: String,
        val url: String,
    ) : AwesomeItem() {
        override val itemId: String get() = "tab:$tabId"
    }

    data class BookmarkRow(
        val id: Long,
        val title: String,
        val url: String,
    ) : AwesomeItem() {
        override val itemId: String get() = "bookmark:$id"
    }

    data class HistoryRow(
        val id: Long,
        val title: String,
        val url: String,
    ) : AwesomeItem() {
        override val itemId: String get() = "history:$id"
    }

    data class SearchSuggestion(val query: String) : AwesomeItem() {
        override val itemId: String get() = "search:$query"
    }
}

class AwesomeAdapter(
    private val onNavigateUrl: (String) -> Unit,
    private val onSwitchToTab: (String) -> Unit,
    private val onSearchQuery: (String) -> Unit,
    private val onInsertSuggestion: (String) -> Unit,
    private val onUrlTouchDown: ((String) -> Unit)? = null,
) : ListAdapter<AwesomeItem, RecyclerView.ViewHolder>(DIFF_CALLBACK) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is AwesomeItem.Header -> VIEW_TYPE_HEADER
        is AwesomeItem.SwitchToTab -> VIEW_TYPE_SWITCH_TAB
        is AwesomeItem.BookmarkRow,
        is AwesomeItem.HistoryRow,
        is AwesomeItem.SearchSuggestion,
        -> VIEW_TYPE_SUGGESTION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> HeaderViewHolder(
                ItemAwesomeSectionHeaderBinding.inflate(inflater, parent, false),
            )
            VIEW_TYPE_SWITCH_TAB -> SwitchTabViewHolder(
                ItemAwesomeSwitchTabBinding.inflate(inflater, parent, false),
            )
            else -> SuggestionViewHolder(
                ItemAwesomeSuggestionBinding.inflate(inflater, parent, false),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is AwesomeItem.Header -> (holder as HeaderViewHolder).bind(item)
            is AwesomeItem.SwitchToTab -> (holder as SwitchTabViewHolder).bind(item)
            is AwesomeItem.BookmarkRow -> (holder as SuggestionViewHolder).bindBookmark(item)
            is AwesomeItem.HistoryRow -> (holder as SuggestionViewHolder).bindHistory(item)
            is AwesomeItem.SearchSuggestion -> (holder as SuggestionViewHolder).bindSearch(item)
        }
    }

    private class HeaderViewHolder(
        private val binding: ItemAwesomeSectionHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AwesomeItem.Header) {
            binding.sectionHeaderTitle.text = item.title
        }
    }

    private inner class SwitchTabViewHolder(
        private val binding: ItemAwesomeSwitchTabBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AwesomeItem.SwitchToTab) {
            binding.switchTabTitle.text = item.title.ifBlank { item.url }
            binding.switchTabUrl.text = item.url
            binding.root.setOnClickListener { onSwitchToTab(item.tabId) }
        }
    }

    private inner class SuggestionViewHolder(
        private val binding: ItemAwesomeSuggestionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private val secondaryTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(binding.root.context, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary),
        )
        private val accentTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(binding.root.context, R.attr.corsacChromeAccent, R.color.chrome_accent),
        )

        @SuppressLint("ClickableViewAccessibility")
        fun bindBookmark(item: AwesomeItem.BookmarkRow) {
            binding.suggestionIcon.setImageResource(R.drawable.ic_star_filled)
            ImageViewCompat.setImageTintList(binding.suggestionIcon, accentTint)
            binding.suggestionTitle.text = item.title.ifBlank { item.url }
            binding.suggestionSubtitle.text = item.url
            binding.suggestionSubtitle.visibility = View.VISIBLE
            binding.suggestionInsert.visibility = View.GONE
            binding.root.setOnTouchListener(
                if (onUrlTouchDown != null) {
                    View.OnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            onUrlTouchDown.invoke(item.url)
                        }
                        false
                    }
                } else {
                    null
                },
            )
            binding.root.setOnClickListener { onNavigateUrl(item.url) }
        }

        @SuppressLint("ClickableViewAccessibility")
        fun bindHistory(item: AwesomeItem.HistoryRow) {
            binding.suggestionIcon.setImageResource(R.drawable.ic_reader)
            ImageViewCompat.setImageTintList(binding.suggestionIcon, secondaryTint)
            binding.suggestionTitle.text = item.title.ifBlank { item.url }
            binding.suggestionSubtitle.text = item.url
            binding.suggestionSubtitle.visibility = View.VISIBLE
            binding.suggestionInsert.visibility = View.GONE
            binding.root.setOnTouchListener(
                if (onUrlTouchDown != null) {
                    View.OnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            onUrlTouchDown.invoke(item.url)
                        }
                        false
                    }
                } else {
                    null
                },
            )
            binding.root.setOnClickListener { onNavigateUrl(item.url) }
        }

        @SuppressLint("ClickableViewAccessibility")
        fun bindSearch(item: AwesomeItem.SearchSuggestion) {
            binding.suggestionIcon.setImageResource(R.drawable.ic_search)
            ImageViewCompat.setImageTintList(binding.suggestionIcon, secondaryTint)
            binding.suggestionTitle.text = item.query
            binding.suggestionSubtitle.visibility = View.GONE
            binding.suggestionInsert.visibility = View.VISIBLE
            ImageViewCompat.setImageTintList(binding.suggestionInsert, secondaryTint)
            binding.root.setOnTouchListener(null)
            binding.suggestionInsert.setOnClickListener { onInsertSuggestion(item.query) }
            binding.root.setOnClickListener { onSearchQuery(item.query) }
        }
    }

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_SWITCH_TAB = 1
        private const val VIEW_TYPE_SUGGESTION = 2

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<AwesomeItem>() {
            override fun areItemsTheSame(oldItem: AwesomeItem, newItem: AwesomeItem): Boolean =
                oldItem.itemId == newItem.itemId

            override fun areContentsTheSame(oldItem: AwesomeItem, newItem: AwesomeItem): Boolean =
                oldItem == newItem
        }
    }
}
