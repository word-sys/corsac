// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.bookmarks

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemBookmarkBinding
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.util.UrlClassifier
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ThemeController

class BookmarksAdapter(
    private val onItemClick: (BookmarkEntity) -> Unit,
    private val onItemLongClick: (BookmarkEntity, View) -> Unit,
    private val onMoreClick: (BookmarkEntity, View) -> Unit,
) : ListAdapter<BookmarkEntity, BookmarksAdapter.BookmarkViewHolder>(DiffCallback) {

    private var cachedTokens: ResolvedThemeTokens? = null
    private var folderIconTint: ColorStateList? = null
    private var bookmarkIconTint: ColorStateList? = null

    private fun ensureThemeTints(ctx: Context) {
        val tokens = ThemeController.activeTokens(ctx)
        if (tokens != cachedTokens || folderIconTint == null || bookmarkIconTint == null) {
            cachedTokens = tokens
            folderIconTint = ColorStateList.valueOf(tokens.accent)
            bookmarkIconTint = ColorStateList.valueOf(tokens.textPrimary)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BookmarkViewHolder {
        val binding = ItemBookmarkBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return BookmarkViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BookmarkViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class BookmarkViewHolder(
        private val binding: ItemBookmarkBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BookmarkEntity) {
            val ctx = binding.root.context
            ensureThemeTints(ctx)
            binding.bookmarkTitle.text = item.title
            if (item.isFolder) {
                binding.bookmarkIcon.setImageResource(R.drawable.ic_folder)
                ImageViewCompat.setImageTintList(
                    binding.bookmarkIcon,
                    folderIconTint,
                )
                binding.bookmarkUrl.visibility = View.GONE
            } else {
                binding.bookmarkIcon.setImageResource(R.drawable.ic_star_outline)
                ImageViewCompat.setImageTintList(
                    binding.bookmarkIcon,
                    bookmarkIconTint,
                )
                val displayUrl = UrlClassifier.formatDisplayUrl(item.url.orEmpty())
                binding.bookmarkUrl.text = displayUrl.ifBlank { item.url.orEmpty() }
                binding.bookmarkUrl.visibility = View.VISIBLE
            }
            binding.root.setOnClickListener { onItemClick(item) }
            binding.root.setOnLongClickListener {
                onItemLongClick(item, binding.bookmarkBtnMore)
                true
            }
            binding.bookmarkBtnMore.setOnClickListener { view ->
                onMoreClick(item, view)
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<BookmarkEntity>() {
        override fun areItemsTheSame(oldItem: BookmarkEntity, newItem: BookmarkEntity): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: BookmarkEntity, newItem: BookmarkEntity): Boolean =
            oldItem == newItem
    }
}
