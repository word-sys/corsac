// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.menu

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemTabHistoryBinding
import io.github.word_sys.corsac.databinding.PopupTabHistoryBinding
import io.github.word_sys.corsac.engine.SessionHistoryEntry
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition

class TabHistoryPopup(private val context: Context) {
    private var popupWindow: PopupWindow? = null

    val isShowing: Boolean
        get() = popupWindow?.isShowing == true

    internal val popupContentView: View?
        get() = popupWindow?.contentView

    fun show(
        anchor: View,
        toolbarPosition: ToolbarPosition,
        title: CharSequence,
        entries: List<SessionHistoryEntry>,
        onEntrySelected: (SessionHistoryEntry) -> Unit,
    ) {
        dismiss()
        if (entries.isEmpty()) return

        val inflater = LayoutInflater.from(context)
        val binding = PopupTabHistoryBinding.inflate(inflater)
        val tokens = ThemeController.activeTokens(context)
        val density = context.resources.displayMetrics.density

        binding.tabHistoryTitle.text = title
        binding.tabHistoryTitle.setTextColor(tokens.textSecondary)
        binding.tabHistoryTitle.setBackgroundColor(tokens.bg)
        binding.tabHistoryDivider.setBackgroundColor(tokens.divider)

        entries.forEach { entry ->
            val row = ItemTabHistoryBinding.inflate(inflater, binding.tabHistoryList, false)
            row.tabHistoryItemTitle.text = entry.title
            row.tabHistoryItemTitle.setTextColor(tokens.textPrimary)
            row.tabHistoryItemUrl.text = entry.url
            row.tabHistoryItemUrl.setTextColor(tokens.textSecondary)
            row.root.setOnClickListener {
                dismiss()
                onEntrySelected(entry)
            }
            binding.tabHistoryList.addView(row.root)
        }

        val widthPx = (POPUP_WIDTH_DP * density).toInt()
        val displayMetrics = context.resources.displayMetrics
        val maxHeightPx = (displayMetrics.heightPixels * MAX_HEIGHT_RATIO).toInt()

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
        val marginPx = (MARGIN_DP * density).toInt()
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
        private const val POPUP_WIDTH_DP = 268
        private const val MARGIN_DP = 8
        private const val MAX_HEIGHT_RATIO = 0.65f
    }
}
