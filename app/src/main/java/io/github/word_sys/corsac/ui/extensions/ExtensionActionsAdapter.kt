// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemExtensionActionBinding
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.ui.settings.ThemeController

class ExtensionActionsAdapter(
    private val onActionClick: (ExtensionActionState) -> Unit,
    private val onActionLongClick: ((ExtensionActionState) -> Unit)? = null,
) : ListAdapter<ExtensionActionState, ExtensionActionsAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemExtensionActionBinding.inflate(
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
        private val binding: ItemExtensionActionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(state: ExtensionActionState) {
            bindItem(binding, state)
            binding.root.setOnClickListener {
                if (state.enabled) {
                    onActionClick(state)
                }
            }
            binding.root.setOnLongClickListener {
                if (onActionLongClick != null) {
                    onActionLongClick.invoke(state)
                    true
                } else {
                    false
                }
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<ExtensionActionState>() {
        override fun areItemsTheSame(
            oldItem: ExtensionActionState,
            newItem: ExtensionActionState,
        ): Boolean = oldItem.extensionId == newItem.extensionId && oldItem.type == newItem.type

        override fun areContentsTheSame(
            oldItem: ExtensionActionState,
            newItem: ExtensionActionState,
        ): Boolean = oldItem.title == newItem.title &&
            oldItem.badgeText == newItem.badgeText &&
            oldItem.badgeBackgroundColor == newItem.badgeBackgroundColor &&
            oldItem.badgeTextColor == newItem.badgeTextColor &&
            oldItem.enabled == newItem.enabled &&
            bitmapsEqual(oldItem.iconBitmap, newItem.iconBitmap)

        private fun bitmapsEqual(first: Bitmap?, second: Bitmap?): Boolean {
            if (first === second) return true
            if (first == null || second == null) return false
            return first.sameAs(second)
        }
    }

    companion object {
        fun bindItem(binding: ItemExtensionActionBinding, state: ExtensionActionState) {
            val ctx = binding.root.context
            binding.extActionTitle.text = state.title.ifBlank { state.extensionName }
            binding.root.isEnabled = state.enabled
            binding.root.alpha = if (state.enabled) 1f else 0.45f

            if (state.iconBitmap != null) {
                ImageViewCompat.setImageTintList(binding.extActionIcon, null)
                binding.extActionIcon.setImageBitmap(state.iconBitmap)
            } else {
                binding.extActionIcon.setImageResource(R.drawable.ic_file_generic)
                val primaryColor = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
                ImageViewCompat.setImageTintList(
                    binding.extActionIcon,
                    ColorStateList.valueOf(primaryColor),
                )
            }

            val badge = state.badgeText?.trim().orEmpty()
            if (badge.isNotEmpty()) {
                binding.extActionBadge.visibility = View.VISIBLE
                binding.extActionBadge.text = badge.take(4)
                binding.extActionBadge.setBackgroundColor(
                    state.badgeBackgroundColor ?: ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent),
                )
                binding.extActionBadge.setTextColor(
                    state.badgeTextColor ?: ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeOnAccent, R.color.chrome_on_accent),
                )
            } else {
                binding.extActionBadge.visibility = View.GONE
            }
        }

        fun populateMenuStrip(
            container: LinearLayout,
            actions: List<ExtensionActionState>,
            onActionClick: (ExtensionActionState) -> Unit,
            onActionLongClick: ((ExtensionActionState) -> Unit)? = null,
        ) {
            container.removeAllViews()
            if (actions.isEmpty()) {
                container.visibility = View.GONE
                return
            }
            val ctx = container.context
            val inflater = LayoutInflater.from(ctx)
            for (action in actions) {
                val itemBinding = ItemExtensionActionBinding.inflate(inflater, container, false)
                bindItem(itemBinding, action)
                itemBinding.root.setOnClickListener {
                    if (action.enabled) {
                        onActionClick(action)
                    }
                }
                itemBinding.root.setOnLongClickListener {
                    if (onActionLongClick != null) {
                        onActionLongClick(action)
                        true
                    } else {
                        false
                    }
                }
                container.addView(itemBinding.root)
            }
            val divider = View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ctx.resources.getDimensionPixelSize(R.dimen.chrome_hairline),
                )
                setBackgroundColor(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider))
            }
            container.addView(divider)
            container.visibility = View.VISIBLE
        }
    }
}
