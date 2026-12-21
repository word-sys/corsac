// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class DynamicToolbarController(
    private val toolbar: BrowserToolbarView,
    private val contentContainer: View,
    private val geckoView: GeckoView,
    private val positionController: ToolbarPositionController,
) : GeckoSession.ScrollDelegate {

    var isEnabled: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            syncMode()
        }

    private var isFullscreen: Boolean = false
    private var isLockedVisible: Boolean = false
    private var hiddenOffsetPx: Float = 0f
    private var lastScrollY: Int = 0
    private var animator: ValueAnimator? = null

    fun setFullscreen(fullscreen: Boolean) {
        if (isFullscreen == fullscreen) return
        isFullscreen = fullscreen
        syncMode()
    }

    fun setLockedVisible(locked: Boolean) {
        isLockedVisible = locked
        if (locked) {
            expand(animate = true)
        }
    }

    fun onPageNavigation() {
        lastScrollY = 0
        expand(animate = true)
    }

    fun onToolbarPositionChanged() {
        syncMode()
    }

    fun expand(animate: Boolean = true) {
        if (!isEnabled || isFullscreen) {
            syncMode()
            return
        }
        animateOffsetTo(0f, animate)
    }

    fun collapse(animate: Boolean = true) {
        if (!isEnabled || isFullscreen || isLockedVisible) return
        animateOffsetTo(positionController.toolbarHeightPx().toFloat(), animate)
    }

    fun detach() {
        animator?.cancel()
        animator = null
    }

    override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
        if (!isEnabled || isFullscreen || isLockedVisible) return
        val deltaY = scrollY - lastScrollY
        lastScrollY = scrollY

        if (scrollY <= 0) {
            expand(animate = true)
            return
        }
        val maxHeight = positionController.toolbarHeightPx().toFloat()
        if (maxHeight <= 0f) return

        if (deltaY > 0) {
            if (scrollY < maxHeight / 2f) return
            animator?.cancel()
            applyOffset(hiddenOffsetPx + deltaY)
        } else if (deltaY < 0) {
            if (deltaY <= -SNAP_REVEAL_DELTA_PX) {
                expand(animate = true)
            } else {
                animator?.cancel()
                applyOffset(hiddenOffsetPx + deltaY)
            }
        }
    }

    private fun syncMode() {
        animator?.cancel()
        animator = null
        when {
            isFullscreen -> {
                positionController.setContentOffsetEnabled(false)
                geckoView.setDynamicToolbarMaxHeight(0)
                geckoView.setVerticalClipping(0)
                toolbar.translationY = 0f
                contentContainer.translationY = 0f
                hiddenOffsetPx = 0f
            }
            !isEnabled -> {
                positionController.setContentOffsetEnabled(true)
                geckoView.setDynamicToolbarMaxHeight(0)
                geckoView.setVerticalClipping(0)
                toolbar.translationY = 0f
                contentContainer.translationY = 0f
                hiddenOffsetPx = 0f
            }
            else -> {
                positionController.setContentOffsetEnabled(false)
                geckoView.setDynamicToolbarMaxHeight(positionController.toolbarHeightPx())
                applyOffset(if (isLockedVisible) 0f else hiddenOffsetPx)
            }
        }
    }

    private fun animateOffsetTo(targetPx: Float, animate: Boolean) {
        animator?.cancel()
        val clamped = targetPx.coerceIn(0f, positionController.toolbarHeightPx().toFloat())
        if (!animate || hiddenOffsetPx == clamped) {
            applyOffset(clamped)
            return
        }
        animator = ValueAnimator.ofFloat(hiddenOffsetPx, clamped).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { applyOffset(it.animatedValue as Float) }
            start()
        }
    }

    private fun applyOffset(offsetPx: Float) {
        val maxHeight = positionController.toolbarHeightPx().toFloat()
        hiddenOffsetPx = offsetPx.coerceIn(0f, maxHeight)
        val visiblePx = (maxHeight - hiddenOffsetPx).toInt().coerceAtLeast(0)

        // GeckoView expects negative vertical clipping while the dynamic toolbar occupies viewport height.
        if (positionController.position == ToolbarPosition.TOP) {
            toolbar.translationY = -hiddenOffsetPx
            contentContainer.translationY = maxHeight - hiddenOffsetPx
            geckoView.setVerticalClipping(-visiblePx)
        } else {
            toolbar.translationY = hiddenOffsetPx
            contentContainer.translationY = 0f
            geckoView.setVerticalClipping(-visiblePx)
        }
    }

    companion object {
        private const val SNAP_REVEAL_DELTA_PX = 24
        private const val ANIMATION_DURATION_MS = 160L
    }
}
