// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.history

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemAwesomeSectionHeaderBinding
import io.github.word_sys.corsac.databinding.ItemHistoryBinding
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.util.UrlClassifier
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ThemeController

sealed class HistoryRow {
    data class Header(val title: String) : HistoryRow()
    data class Entry(val entity: HistoryEntity) : HistoryRow()
}

class HistoryAdapter(
    private val onEntryClick: (HistoryEntity) -> Unit,
    private val onEntryLongClick: (HistoryEntity) -> Unit,
    private val onDeleteClick: (HistoryEntity) -> Unit,
) : ListAdapter<HistoryRow, RecyclerView.ViewHolder>(DiffCallback) {

    private var cachedTokens: ResolvedThemeTokens? = null
    private var deleteIconTint: ColorStateList? = null

    private fun ensureThemeTints(ctx: Context) {
        val tokens = ThemeController.activeTokens(ctx)
        if (tokens != cachedTokens || deleteIconTint == null) {
            cachedTokens = tokens
            deleteIconTint = ColorStateList.valueOf(tokens.textSecondary)
        }
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HistoryRow.Header -> VIEW_TYPE_HEADER
        is HistoryRow.Entry -> VIEW_TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> HeaderViewHolder(
                ItemAwesomeSectionHeaderBinding.inflate(inflater, parent, false),
            )
            else -> EntryViewHolder(
                ItemHistoryBinding.inflate(inflater, parent, false),
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is HistoryRow.Header -> (holder as HeaderViewHolder).bind(row)
            is HistoryRow.Entry -> (holder as EntryViewHolder).bind(row.entity)
        }
    }

    private class HeaderViewHolder(
        private val binding: ItemAwesomeSectionHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: HistoryRow.Header) {
            binding.sectionHeaderTitle.text = row.title
        }
    }

    private inner class EntryViewHolder(
        private val binding: ItemHistoryBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(entity: HistoryEntity) {
            val ctx = binding.root.context
            ensureThemeTints(ctx)
            val displayUrl = UrlClassifier.formatDisplayUrl(entity.url).ifBlank { entity.url }
            binding.historyItemTitle.text = entity.title.ifBlank { displayUrl }
            binding.historyItemUrl.text = displayUrl
            ImageViewCompat.setImageTintList(
                binding.historyBtnDelete,
                deleteIconTint,
            )
            binding.root.setOnClickListener { onEntryClick(entity) }
            binding.root.setOnLongClickListener {
                onEntryLongClick(entity)
                true
            }
            binding.historyBtnDelete.setOnClickListener { onDeleteClick(entity) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<HistoryRow>() {
        override fun areItemsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean =
            when {
                oldItem is HistoryRow.Header && newItem is HistoryRow.Header ->
                    oldItem.title == newItem.title
                oldItem is HistoryRow.Entry && newItem is HistoryRow.Entry ->
                    oldItem.entity.id == newItem.entity.id
                else -> false
            }

        override fun areContentsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean =
            oldItem == newItem
    }

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_ENTRY = 1
    }
}
