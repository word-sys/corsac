// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.PopupTabCounterMenuBinding
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class TabCounterMenuPopup(private val context: Context) {

    data class State(
        val canCloseCurrentTab: Boolean = true,
        val canReopenClosedTab: Boolean = false,
        val recentlyClosedCount: Int = 0,
    )

    interface Callbacks {
        fun onNewTab() {}
        fun onNewPrivateTab() {}
        fun onCloseCurrentTab() {}
        fun onReopenLastClosedTab() {}
        fun onRecentlyClosed() {}
    }

    private var popupWindow: PopupWindow? = null

    val isShowing: Boolean
        get() = popupWindow?.isShowing == true

    internal val popupContentView: View?
        get() = popupWindow?.contentView

    fun show(
        anchor: View,
        toolbarPosition: ToolbarPosition,
        state: State,
        callbacks: Callbacks,
    ) {
        dismiss()

        val binding = PopupTabCounterMenuBinding.inflate(LayoutInflater.from(context))
        val density = context.resources.displayMetrics.density
        val tokens = ThemeController.activeTokens(context)

        binding.tabCounterMenuDivider.setBackgroundColor(tokens.divider)
        binding.tabCounterMenuNewTab.setTextColor(tokens.textPrimary)
        binding.tabCounterMenuNewPrivateTab.setTextColor(tokens.textPrimary)

        binding.tabCounterMenuCloseTab.isEnabled = state.canCloseCurrentTab
        binding.tabCounterMenuCloseTab.alpha = if (state.canCloseCurrentTab) 1f else 0.4f
        binding.tabCounterMenuCloseTab.setTextColor(
            if (state.canCloseCurrentTab) tokens.textPrimary else tokens.textSecondary,
        )

        binding.tabCounterMenuReopenClosed.isEnabled = state.canReopenClosedTab
        binding.tabCounterMenuReopenClosed.alpha = if (state.canReopenClosedTab) 1f else 0.4f
        binding.tabCounterMenuReopenClosed.setTextColor(
            if (state.canReopenClosedTab) tokens.textPrimary else tokens.textSecondary,
        )

        val hasRecentlyClosed = state.recentlyClosedCount > 0
        binding.tabCounterMenuRecentlyClosed.text = if (hasRecentlyClosed) {
            context.getString(R.string.tab_tray_recently_closed_count, state.recentlyClosedCount)
        } else {
            context.getString(R.string.tab_tray_recently_closed)
        }
        binding.tabCounterMenuRecentlyClosed.isEnabled = hasRecentlyClosed
        binding.tabCounterMenuRecentlyClosed.alpha = if (hasRecentlyClosed) 1f else 0.4f
        binding.tabCounterMenuRecentlyClosed.setTextColor(
            if (hasRecentlyClosed) tokens.textPrimary else tokens.textSecondary,
        )

        fun bindAction(view: View, action: () -> Unit) {
            view.setOnClickListener {
                dismiss()
                action()
            }
        }

        bindAction(binding.tabCounterMenuNewTab, callbacks::onNewTab)
        bindAction(binding.tabCounterMenuNewPrivateTab, callbacks::onNewPrivateTab)
        if (state.canCloseCurrentTab) {
            bindAction(binding.tabCounterMenuCloseTab, callbacks::onCloseCurrentTab)
        }
        if (state.canReopenClosedTab) {
            bindAction(binding.tabCounterMenuReopenClosed, callbacks::onReopenLastClosedTab)
        }
        if (hasRecentlyClosed) {
            bindAction(binding.tabCounterMenuRecentlyClosed, callbacks::onRecentlyClosed)
        }

        val widthPx = (MENU_WIDTH_DP * density).toInt()
        val displayMetrics = context.resources.displayMetrics
        val maxHeightPx = (displayMetrics.heightPixels * 0.6f).toInt()

        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST),
        )
        val measuredHeight = binding.root.measuredHeight.coerceAtMost(maxHeightPx)

        val popup = PopupWindow(
            binding.root,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = if (toolbarPosition == ToolbarPosition.TOP) {
                R.style.Animation_Corsac_PopupTop
            } else {
                R.style.Animation_Corsac_PopupBottom
            }
            setOnDismissListener { popupWindow = null }
        }
        ThemeApplier.applyPopupSurface(context, binding.root, popup, tokens)

        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + anchor.width - widthPx)
            .coerceIn(marginPx, displayMetrics.widthPixels - widthPx - marginPx)
        val y = if (toolbarPosition == ToolbarPosition.TOP) {
            (location[1] + anchor.height).coerceAtMost(displayMetrics.heightPixels - measuredHeight - marginPx)
        } else {
            (location[1] - measuredHeight).coerceAtLeast(marginPx)
        }

        popupWindow = popup
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
    }

    fun dismiss() {
        popupWindow?.dismiss()
        popupWindow = null
    }

    companion object {
        private const val MENU_WIDTH_DP = 224f
    }
}
