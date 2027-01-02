// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.tabs

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemTabStripBinding
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.util.UrlClassifier

class TabStripAdapter(
    private val onSelectTab: (TabModel) -> Unit,
    private val onCloseTab: (TabModel) -> Unit,
    private val resolveContainer: (String?) -> TabContainer? = { null },
) : ListAdapter<TabModel, TabStripAdapter.StripViewHolder>(DIFF_CALLBACK) {

    private var activeTabId: String? = null
    private var showingPrivate: Boolean = false
    private var themeTokens: ResolvedThemeTokens? = null

    fun setThemeTokens(next: ResolvedThemeTokens) {
        if (themeTokens == next) return
        themeTokens = next
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    fun setActiveTabId(tabId: String?) {
        val oldId = activeTabId
        if (oldId == tabId) return
        activeTabId = tabId
        val items = currentList
        if (oldId != null) {
            val oldIndex = items.indexOfFirst { it.id == oldId }
            if (oldIndex >= 0) {
                notifyItemChanged(oldIndex, PAYLOAD_ACTIVE)
            }
        }
        if (tabId != null) {
            val newIndex = items.indexOfFirst { it.id == tabId }
            if (newIndex >= 0) {
                notifyItemChanged(newIndex, PAYLOAD_ACTIVE)
            }
        }
    }

    fun setPrivacyMode(isPrivate: Boolean) {
        if (showingPrivate == isPrivate) return
        showingPrivate = isPrivate
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StripViewHolder {
        val binding = ItemTabStripBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return StripViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StripViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: StripViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_ACTIVE }) {
            holder.bindActiveState(getItem(position))
            return
        }
        holder.bind(getItem(position))
    }

    inner class StripViewHolder(
        private val binding: ItemTabStripBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bindActiveState(tab: TabModel) {
            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density
            val isActive = tab.id == activeTabId
            val tokens = themeTokens ?: ThemeController.activeTokens(ctx)
            val surfaceElevated = if (showingPrivate) {
                ContextCompat.getColor(ctx, R.color.private_chrome_surface)
            } else {
                tokens.surfaceElevated
            }
            val surfaceNormal = if (showingPrivate) {
                ContextCompat.getColor(ctx, R.color.private_chrome_bg)
            } else {
                tokens.surface
            }
            val dividerColor = if (showingPrivate) {
                ContextCompat.getColor(ctx, R.color.private_chrome_divider)
            } else {
                tokens.divider
            }
            val accentColor = if (showingPrivate) {
                tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent)
            } else {
                tokens.accent
            }
            val primaryText = if (showingPrivate) {
                ContextCompat.getColor(ctx, R.color.private_chrome_text)
            } else {
                tokens.textPrimary
            }
            val secondaryText = if (showingPrivate) {
                ContextCompat.getColor(ctx, R.color.private_chrome_text)
            } else {
                tokens.textSecondary
            }

            val style = tokens.surfaceStyle
            val activeStrokePx = (2f * density).toInt().coerceAtLeast(1)
            val strokePx = if (isActive) activeStrokePx else style.strokeWidthPx(density)
            binding.tabStripItemRoot.background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = if (isActive) surfaceElevated else surfaceNormal,
                strokeColor = if (isActive) accentColor else dividerColor,
                shapeStyle = style.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
            binding.tabStripItemRoot.clipToOutline = style.shapeStyle != UiShapeStyle.SHARP
            binding.tabStripTitle.setTextColor(if (isActive) primaryText else secondaryText)
            binding.tabStripTitle.setTypeface(
                null,
                if (isActive) Typeface.BOLD else Typeface.NORMAL,
            )
            ImageViewCompat.setImageTintList(
                binding.tabStripClose,
                ColorStateList.valueOf(if (isActive) primaryText else secondaryText),
            )
            binding.tabStripClose.alpha = if (isActive) 1f else 0.72f
        }

        fun bind(tab: TabModel) {
            val ctx = binding.root.context
            val tokens = themeTokens ?: ThemeController.activeTokens(ctx)
            val accentColor = if (showingPrivate) {
                tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent)
            } else {
                tokens.accent
            }
            bindActiveState(tab)

            val displayTitle = tab.title.trim().ifEmpty {
                UrlClassifier.formatDisplayUrl(tab.url).ifEmpty {
                    ctx.getString(R.string.tab_untitled)
                }
            }
            binding.tabStripTitle.text = displayTitle

            if (!showingPrivate && !tab.isPrivate && tab.isPinned) {
                binding.tabStripPinIcon.visibility = View.VISIBLE
                ImageViewCompat.setImageTintList(
                    binding.tabStripPinIcon,
                    ColorStateList.valueOf(accentColor),
                )
            } else {
                binding.tabStripPinIcon.visibility = View.GONE
            }

            val container = if (showingPrivate || tab.isPrivate) null else resolveContainer(tab.containerId)
            if (container != null) {
                binding.tabStripContainerDot.setBackgroundColor(
                    ContextCompat.getColor(ctx, container.colorResId),
                )
                binding.tabStripContainerDot.visibility = View.VISIBLE
            } else {
                binding.tabStripContainerDot.visibility = View.GONE
            }

            binding.tabStripItemRoot.setOnClickListener { onSelectTab(tab) }
            binding.tabStripClose.setOnClickListener { onCloseTab(tab) }
        }
    }

    companion object {
        internal const val PAYLOAD_ACTIVE = "payload_active"

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TabModel>() {
            override fun areItemsTheSame(oldItem: TabModel, newItem: TabModel): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TabModel, newItem: TabModel): Boolean =
                oldItem == newItem
        }
    }
}
