// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.home

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemTopSiteBinding
import io.github.word_sys.corsac.storage.TopSite
import java.util.Locale
import kotlin.math.abs

class TopSitesAdapter(
    private val onSiteClick: (TopSite) -> Unit,
    private val onSiteLongClick: (TopSite) -> Unit,
    private val faviconProvider: ((String) -> Bitmap?)? = null,
) : ListAdapter<TopSite, TopSitesAdapter.ViewHolder>(DIFF_CALLBACK) {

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

        fun bind(site: TopSite) {
            val label = site.title.ifBlank { Uri.parse(site.url).host ?: site.url }
            binding.topSiteTitle.text = label

            val density = binding.root.resources.displayMetrics.density
            val tileColor = tileColorFor(site.url, label)
            binding.topSiteTile.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                setColor(tileColor)
            }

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

            binding.root.setOnClickListener { onSiteClick(site) }
            binding.root.setOnLongClickListener {
                onSiteLongClick(site)
                true
            }
        }
    }

    private fun tileColorFor(url: String, label: String): Int {
        val key = (Uri.parse(url).host ?: label).lowercase(Locale.ROOT)
        val index = abs(key.hashCode()) % TILE_PALETTE.size
        return TILE_PALETTE[index]
    }

    companion object {
        const val COLUMN_COUNT = 4

        private val TILE_PALETTE = intArrayOf(
            Color.rgb(0xC6, 0x28, 0x28),
            Color.rgb(0xD9, 0x77, 0x24),
            Color.rgb(0x2E, 0x7D, 0x32),
            Color.rgb(0x00, 0x83, 0x8F),
            Color.rgb(0x15, 0x65, 0xC0),
            Color.rgb(0x6A, 0x1B, 0x9A),
            Color.rgb(0x5D, 0x40, 0x37),
            Color.rgb(0x45, 0x5A, 0x64),
        )

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<TopSite>() {
            override fun areItemsTheSame(oldItem: TopSite, newItem: TopSite): Boolean =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TopSite, newItem: TopSite): Boolean =
                oldItem == newItem
        }

        fun createGridLayoutManager(context: Context): GridLayoutManager =
            GridLayoutManager(context, COLUMN_COUNT)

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
            AlertDialog.Builder(activity)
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
