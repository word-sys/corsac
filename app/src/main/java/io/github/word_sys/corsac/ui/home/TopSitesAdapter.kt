// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.home

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemTopSiteBinding
import io.github.word_sys.corsac.storage.TopSite
import io.github.word_sys.corsac.util.UrlClassifier
import java.util.Locale
import kotlin.math.abs
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController

class TopSitesAdapter(
    private val onSiteClick: (TopSite) -> Unit,
    private val onSiteLongClick: (TopSite) -> Unit,
    private val faviconProvider: ((String) -> Bitmap?)? = null,
    private val onSiteTouchDown: ((TopSite) -> Unit)? = null,
) : ListAdapter<TopSite, TopSitesAdapter.ViewHolder>(DIFF_CALLBACK) {

    private var explicitTokens: ResolvedThemeTokens? = null
    private var cachedTokens: ResolvedThemeTokens? = null
    private var cachedHairlinePx: Int = 0
    private var cachedTileColors: IntArray? = null

    fun setThemeTokens(tokens: ResolvedThemeTokens) {
        if (explicitTokens != tokens) {
            explicitTokens = tokens
            cachedTokens = tokens
            if (itemCount > 0) {
                notifyItemRangeChanged(0, itemCount)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTopSiteBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemTopSiteBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        @SuppressLint("ClickableViewAccessibility")
        fun bind(site: TopSite) {
            val context = binding.root.context
            val label = site.title.ifBlank { Uri.parse(site.url).host ?: site.url }
            binding.topSiteTitle.text = label
            binding.topSiteUrl.text = UrlClassifier.formatDisplayUrl(site.url)

            val tokens = explicitTokens ?: ThemeController.activeTokens(context)
            val tileColors = if (cachedTokens != tokens || cachedHairlinePx <= 0 || cachedTileColors == null) {
                cachedTokens = tokens
                cachedHairlinePx = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline)
                IntArray(TILE_COLOR_RES_IDS.size) { index ->
                    ContextCompat.getColor(context, TILE_COLOR_RES_IDS[index])
                }.also { cachedTileColors = it }
            } else {
                cachedTileColors!!
            }
            val tileColor = tileColors[tileColorIndexFor(site.url, label)]
            val strokePx = if (tokens.showBorders) cachedHairlinePx else 0
            binding.topSiteTile.background = CorsacDrawableFactory.surface(
                context = context,
                fillColor = tileColor,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )

            val favicon = faviconProvider?.invoke(site.url)
            if (favicon != null) {
                binding.topSiteFavicon.setImageBitmap(favicon)
                binding.topSiteFavicon.visibility = View.VISIBLE
                binding.topSiteMonogram.visibility = View.GONE
            } else {
                binding.topSiteFavicon.visibility = View.GONE
                binding.topSiteMonogram.visibility = View.VISIBLE
                binding.topSiteMonogram.text = label.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            }

            binding.root.setOnTouchListener(
                if (onSiteTouchDown != null) {
                    View.OnTouchListener { _, event ->
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            onSiteTouchDown.invoke(site)
                        }
                        false
                    }
                } else {
                    null
                },
            )
            binding.root.setOnClickListener { onSiteClick(site) }
            binding.root.setOnLongClickListener {
                onSiteLongClick(site)
                true
            }
        }
    }

    private fun tileColorIndexFor(url: String, label: String): Int {
        val key = (Uri.parse(url).host ?: label).lowercase(Locale.ROOT)
        return abs(key.hashCode()) % TILE_COLOR_RES_IDS.size
    }

    companion object {
        private val TILE_COLOR_RES_IDS = intArrayOf(
            R.color.top_site_tile_0,
            R.color.top_site_tile_1,
            R.color.top_site_tile_2,
            R.color.top_site_tile_3,
            R.color.top_site_tile_4,
            R.color.top_site_tile_5,
            R.color.top_site_tile_6,
            R.color.top_site_tile_7,
        )

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TopSite>() {
            override fun areItemsTheSame(oldItem: TopSite, newItem: TopSite): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TopSite, newItem: TopSite): Boolean =
                oldItem == newItem
        }

        fun createListLayoutManager(context: Context): LinearLayoutManager =
            LinearLayoutManager(context)

        fun showItemActionsDialog(
            activity: Activity,
            site: TopSite,
            onTogglePin: (TopSite) -> Unit,
            onRemove: (TopSite) -> Unit,
        ) {
            if (activity.isFinishing || activity.isDestroyed) return
            val pinLabel = activity.getString(
                if (site.isPinned) R.string.top_site_unpin else R.string.top_site_pin,
            )
            val removeLabel = activity.getString(R.string.top_site_remove)
            AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(site.title.ifBlank { site.url })
                .setItems(arrayOf(pinLabel, removeLabel)) { _, which ->
                    if (which == 0) {
                        onTogglePin(site)
                    } else {
                        onRemove(site)
                    }
                }
                .show()
        }
    }
}
