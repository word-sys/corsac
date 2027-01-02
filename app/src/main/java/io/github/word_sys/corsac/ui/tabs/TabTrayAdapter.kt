// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.tabs

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemTabCardBinding
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.util.UrlClassifier
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import java.util.Locale

class TabTrayAdapter(
    private val onSelectTab: (TabModel) -> Unit,
    private val onCloseTab: (TabModel) -> Unit,
    private val loadThumbnail: (TabModel, (Bitmap?) -> Unit) -> Unit,
    private val resolveContainer: (String?) -> TabContainer? = { null },
    private val onTogglePinTab: ((TabModel) -> Unit)? = null,
) : ListAdapter<TabModel, TabTrayAdapter.TabViewHolder>(DIFF_CALLBACK) {

    private var activeTabId: String? = null
    private var showingPrivate: Boolean = false
    private var uiSurfaceStyle: UiSurfaceStyle? = null
    private var themeTokens: ResolvedThemeTokens? = null

    fun setThemeTokens(next: ResolvedThemeTokens) {
        if (themeTokens == next && uiSurfaceStyle == next.surfaceStyle) return
        themeTokens = next
        uiSurfaceStyle = next.surfaceStyle
        if (itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    fun setSurfaceStyle(style: UiSurfaceStyle) {
        if (uiSurfaceStyle == style) return
        uiSurfaceStyle = style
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TabViewHolder {
        val binding = ItemTabCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return TabViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TabViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: TabViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_ACTIVE || it == PAYLOAD_PIN }) {
            val tab = getItem(position)
            if (PAYLOAD_ACTIVE in payloads) {
                holder.bindActiveState(tab)
            }
            if (PAYLOAD_PIN in payloads) {
                holder.bindPinState(tab)
            }
            return
        }
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: TabViewHolder) {
        holder.clear()
        super.onViewRecycled(holder)
    }

    inner class TabViewHolder(
        private val binding: ItemTabCardBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private var boundTabId: String? = null

        fun bindActiveState(tab: TabModel) {
            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density
            val isActive = tab.id == activeTabId
            val tokens = themeTokens ?: ThemeController.activeTokens(ctx)
            val headerBg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_surface) else tokens.surfaceElevated
            val previewBg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_bg) else tokens.surface
            val dividerColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else tokens.divider
            val accentColor = if (showingPrivate) tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent) else tokens.accent
            val primaryText = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textPrimary
            val style = uiSurfaceStyle ?: tokens.surfaceStyle
            val activeStrokePx = (2f * density).toInt().coerceAtLeast(1)
            val borderStrokePx = if (isActive) activeStrokePx else style.strokeWidthPx(density)
            binding.tabCardRoot.background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = headerBg,
                strokeColor = if (isActive) accentColor else dividerColor,
                shapeStyle = style.shapeStyle,
                slot = ShapeSlot.MEDIUM,
                strokeWidthPx = borderStrokePx,
            )
            binding.tabCardRoot.clipToOutline = style.shapeStyle != UiShapeStyle.SHARP

            val initialFill = if (isActive) accentColor else previewBg
            val initialStroke = if (isActive) accentColor else dividerColor
            val initialTextColor = if (isActive) {
                if (showingPrivate) CustomThemeSpec.bestOnColor(accentColor) else tokens.onAccent
            } else {
                primaryText
            }
            binding.tabCardInitial.background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = initialFill,
                strokeColor = initialStroke,
                shapeStyle = style.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = if (isActive) (1f * density).toInt().coerceAtLeast(1) else style.strokeWidthPx(density),
            )
            binding.tabCardInitial.setTextColor(initialTextColor)
        }

        fun bindPinState(tab: TabModel) {
            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density
            val tokens = themeTokens ?: ThemeController.activeTokens(ctx)
            val accentColor = if (showingPrivate) tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent) else tokens.accent
            val secondaryText = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textSecondary
            val style = uiSurfaceStyle ?: tokens.surfaceStyle
            if (!showingPrivate && !tab.isPrivate) {
                binding.tabCardPin.visibility = View.VISIBLE
                binding.tabCardPin.contentDescription = ctx.getString(
                    if (tab.isPinned) R.string.cd_unpin_tab else R.string.cd_pin_tab,
                )
                ImageViewCompat.setImageTintList(
                    binding.tabCardPin,
                    ColorStateList.valueOf(if (tab.isPinned) accentColor else secondaryText),
                )
                binding.tabCardPin.alpha = if (tab.isPinned) 1f else 0.55f
                binding.tabCardPin.setOnClickListener { onTogglePinTab?.invoke(tab) }
                if (onTogglePinTab != null) {
                    binding.tabCardRoot.setOnLongClickListener {
                        onTogglePinTab.invoke(tab)
                        true
                    }
                } else {
                    binding.tabCardRoot.setOnLongClickListener(null)
                }
                if (tab.isPinned) {
                    binding.tabCardPinBadge.setTextColor(tokens.onAccent)
                    binding.tabCardPinBadge.background = CorsacDrawableFactory.surface(
                        context = ctx,
                        fillColor = accentColor,
                        strokeColor = accentColor,
                        shapeStyle = style.shapeStyle,
                        slot = ShapeSlot.SMALL,
                        strokeWidthPx = (1f * density).toInt().coerceAtLeast(1),
                    )
                    binding.tabCardPinBadge.visibility = View.VISIBLE
                } else {
                    binding.tabCardPinBadge.visibility = View.GONE
                }
            } else {
                binding.tabCardPin.visibility = View.GONE
                binding.tabCardPin.setOnClickListener(null)
                binding.tabCardPinBadge.visibility = View.GONE
                binding.tabCardRoot.setOnLongClickListener(null)
            }
        }

        fun bind(tab: TabModel) {
            boundTabId = tab.id
            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density

            val tokens = themeTokens ?: ThemeController.activeTokens(ctx)
            val headerBg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_surface) else tokens.surfaceElevated
            val previewBg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_bg) else tokens.surface
            val dividerColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else tokens.divider
            val primaryText = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textPrimary
            val secondaryText = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textSecondary

            val style = uiSurfaceStyle ?: tokens.surfaceStyle
            bindActiveState(tab)
            binding.tabCardHeader.setBackgroundColor(headerBg)
            binding.tabCardHeaderDivider.setBackgroundColor(dividerColor)
            binding.tabCardPreview.setBackgroundColor(previewBg)
            binding.tabCardTitle.setTextColor(primaryText)

            val primaryTint = ColorStateList.valueOf(primaryText)
            val mutedTint = ColorStateList.valueOf(secondaryText)
            ImageViewCompat.setImageTintList(binding.tabCardClose, primaryTint)
            ImageViewCompat.setImageTintList(binding.tabCardSuspended, mutedTint)
            ImageViewCompat.setImageTintList(binding.tabCardPlaceholder, mutedTint)

            val displayTitle = resolveDisplayTitle(tab, ctx.getString(R.string.tab_untitled))
            binding.tabCardTitle.text = displayTitle
            binding.tabCardInitial.text = extractInitial(displayTitle, tab.url)
            binding.tabCardSuspended.visibility = if (tab.isSuspended) View.VISIBLE else View.GONE
            bindPinState(tab)
            if (tab.isSuspended) {
                binding.tabCardSleepBadge.setTextColor(primaryText)
                binding.tabCardSleepBadge.background = CorsacDrawableFactory.surface(
                    context = ctx,
                    fillColor = previewBg,
                    strokeColor = dividerColor,
                    shapeStyle = style.shapeStyle,
                    slot = ShapeSlot.SMALL,
                    strokeWidthPx = (1f * density).toInt().coerceAtLeast(1),
                )
                binding.tabCardSleepBadge.visibility = View.VISIBLE
            } else {
                binding.tabCardSleepBadge.visibility = View.GONE
            }

            val container = if (tab.isPrivate) null else resolveContainer(tab.containerId)
            if (container != null) {
                val containerColor = ContextCompat.getColor(ctx, container.colorResId)
                binding.tabCardContainerBar.setBackgroundColor(containerColor)
                binding.tabCardContainerBar.visibility = View.VISIBLE
                binding.tabCardContainerBadge.text = container.name.uppercase(Locale.ROOT)
                binding.tabCardContainerBadge.background = CorsacDrawableFactory.surface(
                    context = ctx,
                    fillColor = containerColor,
                    strokeColor = Color.TRANSPARENT,
                    shapeStyle = style.shapeStyle,
                    slot = ShapeSlot.SMALL,
                    strokeWidthPx = 0,
                )
                binding.tabCardContainerBadge.setTextColor(ContextCompat.getColor(ctx, R.color.chrome_tile_text))
                binding.tabCardContainerBadge.visibility = View.VISIBLE
            } else {
                binding.tabCardContainerBar.visibility = View.GONE
                binding.tabCardContainerBadge.visibility = View.GONE
            }

            binding.tabCardThumbnail.setImageDrawable(null)
            binding.tabCardThumbnail.visibility = View.GONE
            binding.tabCardPlaceholder.visibility = View.VISIBLE
            binding.tabCardPlaceholder.setImageResource(
                if (showingPrivate) R.drawable.ic_private_mask else R.drawable.ic_tab_suspended,
            )
            binding.tabCardPlaceholder.alpha = if (tab.isSuspended) 0.65f else 0.25f

            if (!tab.isSuspended && !tab.isPrivate) {
                val requestedId = tab.id
                loadThumbnail(tab) { bitmap ->
                    if (boundTabId != requestedId) return@loadThumbnail
                    if (bitmap != null && !bitmap.isRecycled) {
                        binding.tabCardThumbnail.setImageBitmap(bitmap)
                        binding.tabCardThumbnail.visibility = View.VISIBLE
                        binding.tabCardPlaceholder.visibility = View.GONE
                    }
                }
            }

            binding.tabCardRoot.setOnClickListener { onSelectTab(tab) }
            binding.tabCardClose.setOnClickListener { onCloseTab(tab) }
        }

        fun clear() {
            boundTabId = null
            binding.tabCardThumbnail.setImageDrawable(null)
            binding.tabCardThumbnail.visibility = View.GONE
            binding.tabCardPlaceholder.visibility = View.VISIBLE
        }
    }

    private fun resolveDisplayTitle(tab: TabModel, fallback: String): String {
        val trimmedTitle = tab.title.trim()
        if (trimmedTitle.isNotEmpty()) return trimmedTitle
        val formattedUrl = UrlClassifier.formatDisplayUrl(tab.url)
        if (formattedUrl.isNotEmpty()) return formattedUrl
        return fallback
    }

    private fun extractInitial(displayTitle: String, url: String): String {
        val formattedHost = UrlClassifier.formatDisplayUrl(url)
        val source = if (formattedHost.isNotEmpty()) formattedHost else displayTitle
        val ch = source.firstOrNull { it.isLetterOrDigit() }
        return ch?.uppercaseChar()?.toString() ?: "•"
    }

    companion object {
        internal const val PAYLOAD_ACTIVE = "payload_active"
        internal const val PAYLOAD_PIN = "payload_pin"

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TabModel>() {
            override fun areItemsTheSame(oldItem: TabModel, newItem: TabModel): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TabModel, newItem: TabModel): Boolean =
                oldItem == newItem

            override fun getChangePayload(oldItem: TabModel, newItem: TabModel): Any? =
                if (oldItem.isPinned != newItem.isPinned &&
                    oldItem.copy(isPinned = newItem.isPinned) == newItem
                ) {
                    PAYLOAD_PIN
                } else {
                    null
                }
        }
    }
}
