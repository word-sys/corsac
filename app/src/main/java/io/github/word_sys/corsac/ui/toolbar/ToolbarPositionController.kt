// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.R

enum class ToolbarPosition {
    TOP,
    BOTTOM,
}

class ToolbarPositionController(
    private val toolbar: BrowserToolbarView,
    private val contentContainer: View,
) {
    var position: ToolbarPosition = ToolbarPosition.TOP
        private set

    private var contentOffsetEnabled: Boolean = true
    private var hasApplied: Boolean = false
    internal var applyCount: Int = 0
        private set

    fun apply(newPosition: ToolbarPosition) {
        if (hasApplied && position == newPosition) return
        hasApplied = true
        applyCount++
        position = newPosition
        toolbar.toolbarPosition = newPosition
        (toolbar.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            lp.gravity = if (newPosition == ToolbarPosition.TOP) Gravity.TOP else Gravity.BOTTOM
            toolbar.layoutParams = lp
        }
        toolbar.setProgressAtTop(newPosition == ToolbarPosition.BOTTOM)
        updateContentMargins()
    }

    fun toggle(): ToolbarPosition {
        val next = if (position == ToolbarPosition.TOP) {
            ToolbarPosition.BOTTOM
        } else {
            ToolbarPosition.TOP
        }
        apply(next)
        return next
    }

    fun setContentOffsetEnabled(enabled: Boolean) {
        contentOffsetEnabled = enabled
        updateContentMargins()
    }

    fun refreshContentMargins() {
        updateContentMargins()
    }

    fun toolbarHeightPx(): Int =
        toolbar.height.takeIf { it > 0 }
            ?: run {
                val base = toolbar.resources.getDimensionPixelSize(R.dimen.toolbar_height) +
                    toolbar.resources.getDimensionPixelSize(R.dimen.progress_bar_height)
                if (toolbar.isTabStripVisible) {
                    base + toolbar.resources.getDimensionPixelSize(R.dimen.tab_strip_height) +
                        toolbar.resources.getDimensionPixelSize(R.dimen.chrome_hairline)
                } else {
                    base
                }
            }

    fun anchorSnackbar(snackbar: Snackbar): Snackbar {
        snackbar.anchorView = if (position == ToolbarPosition.BOTTOM) toolbar else null
        return snackbar
    }

    private fun updateContentMargins() {
        val offset = if (contentOffsetEnabled) toolbarHeightPx() else 0
        (contentContainer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.topMargin = if (position == ToolbarPosition.TOP) offset else 0
            lp.bottomMargin = if (position == ToolbarPosition.BOTTOM) offset else 0
            contentContainer.layoutParams = lp
        }
    }
}
