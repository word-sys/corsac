// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemExtensionBinding
import java.util.Collections
import java.util.WeakHashMap
import org.mozilla.geckoview.Image
import org.mozilla.geckoview.WebExtension
import io.github.word_sys.corsac.ui.settings.ThemeController

class ExtensionsAdapter(
    private val iconSizePx: Int,
    private val onToggleEnabled: (WebExtension, Boolean) -> Unit,
    private val onTogglePrivate: (WebExtension, Boolean) -> Unit,
    private val onTogglePin: (WebExtension) -> Unit,
    private val onOpenOptions: (WebExtension) -> Unit,
    private val onCheckUpdate: (WebExtension) -> Unit,
    private val onRequestUninstall: (WebExtension) -> Unit,
    private val cachedIconProvider: ((WebExtension, Int) -> Bitmap?)? = null,
    private val iconLoader: ((WebExtension, Int, (Bitmap?) -> Unit) -> Unit)? = null,
) : ListAdapter<ExtensionsAdapter.ExtensionRow, ExtensionsAdapter.ViewHolder>(DiffCallback) {

    data class ExtensionRow(
        val extension: WebExtension,
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val enabled: Boolean,
        val allowedInPrivateBrowsing: Boolean,
        val privateBrowsingToggleable: Boolean,
        val hasOptionsPage: Boolean,
        val isPinned: Boolean,
    )

    private val iconCache = WeakHashMap<Image, Bitmap>()
    private val pendingIcons: MutableSet<Image> = Collections.newSetFromMap(WeakHashMap())
    private var placeholderTint: ColorStateList? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemExtensionBinding.inflate(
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
        private val binding: ItemExtensionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(row: ExtensionRow) {
            val ctx = binding.root.context
            binding.extItemName.text = row.name
            binding.extItemVersion.text = ctx.getString(R.string.ext_prompt_version, row.version)

            if (row.description.isBlank()) {
                binding.extItemDescription.visibility = View.GONE
            } else {
                binding.extItemDescription.visibility = View.VISIBLE
                binding.extItemDescription.text = row.description
            }

            bindIcon(row)

            binding.extItemEnabledSwitch.setOnCheckedChangeListener(null)
            binding.extItemEnabledSwitch.isChecked = row.enabled
            binding.extItemEnabledSwitch.setOnCheckedChangeListener { _, checked ->
                if (checked != row.enabled) {
                    onToggleEnabled(row.extension, checked)
                }
            }

            binding.extItemPrivateCheckbox.setOnCheckedChangeListener(null)
            binding.extItemPrivateCheckbox.isChecked = row.allowedInPrivateBrowsing
            val privateEnabled = row.privateBrowsingToggleable && row.enabled
            binding.extItemPrivateCheckbox.isEnabled = privateEnabled
            binding.extItemPrivateCheckbox.alpha = if (privateEnabled) 1f else 0.4f
            binding.extItemPrivateCheckbox.setOnCheckedChangeListener { _, checked ->
                if (checked != row.allowedInPrivateBrowsing) {
                    onTogglePrivate(row.extension, checked)
                }
            }

            binding.extItemPinRadio.isChecked = row.isPinned
            binding.extItemPinRadio.isEnabled = row.enabled
            binding.extItemPinRadio.alpha = if (row.enabled) 1f else 0.4f
            binding.extItemPinRadio.setOnClickListener {
                onTogglePin(row.extension)
            }

            if (row.hasOptionsPage) {
                binding.extItemBtnOptions.visibility = View.VISIBLE
                binding.extItemBtnOptions.isEnabled = row.enabled
                binding.extItemBtnOptions.alpha = if (row.enabled) 1f else 0.4f
                binding.extItemBtnOptions.setOnClickListener {
                    if (row.enabled) {
                        onOpenOptions(row.extension)
                    }
                }
            } else {
                binding.extItemBtnOptions.visibility = View.GONE
                binding.extItemBtnOptions.setOnClickListener(null)
            }

            binding.extItemBtnUpdate.setOnClickListener {
                onCheckUpdate(row.extension)
            }
            binding.extItemBtnUninstall.setOnClickListener {
                onRequestUninstall(row.extension)
            }
        }

        private fun bindIcon(row: ExtensionRow) {
            val iconView = binding.extItemIcon
            val ctx = iconView.context
            iconView.tag = row.id

            val image = row.extension.metaData.icon
            val cached = cachedIconProvider?.invoke(row.extension, iconSizePx)
                ?: if (iconLoader == null) image?.let { iconCache[it] } else null
            if (cached != null) {
                ImageViewCompat.setImageTintList(iconView, null)
                iconView.setImageBitmap(cached)
                return
            }

            val tint = placeholderTint ?: ColorStateList.valueOf(
                ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary),
            ).also { placeholderTint = it }
            iconView.setImageResource(R.drawable.ic_file_generic)
            ImageViewCompat.setImageTintList(iconView, tint)

            val sharedLoader = iconLoader
            if (sharedLoader != null) {
                sharedLoader(row.extension, iconSizePx) { bitmap ->
                    if (bitmap != null && iconView.tag == row.id) {
                        ImageViewCompat.setImageTintList(iconView, null)
                        iconView.setImageBitmap(bitmap)
                    }
                }
                return
            }

            if (image == null || !pendingIcons.add(image)) return
            try {
                image.getBitmap(iconSizePx).accept(
                    { bitmap ->
                        pendingIcons.remove(image)
                        if (bitmap != null) {
                            iconCache[image] = bitmap
                            if (iconView.tag == row.id) {
                                ImageViewCompat.setImageTintList(iconView, null)
                                iconView.setImageBitmap(bitmap)
                            }
                        }
                    },
                    {
                        pendingIcons.remove(image)
                    },
                )
            } catch (_: Throwable) {
                pendingIcons.remove(image)
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ExtensionRow>() {
        override fun areItemsTheSame(oldItem: ExtensionRow, newItem: ExtensionRow): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: ExtensionRow, newItem: ExtensionRow): Boolean =
            oldItem.name == newItem.name &&
                oldItem.version == newItem.version &&
                oldItem.description == newItem.description &&
                oldItem.enabled == newItem.enabled &&
                oldItem.allowedInPrivateBrowsing == newItem.allowedInPrivateBrowsing &&
                oldItem.privateBrowsingToggleable == newItem.privateBrowsingToggleable &&
                oldItem.hasOptionsPage == newItem.hasOptionsPage &&
                oldItem.isPinned == newItem.isPinned
    }
}
