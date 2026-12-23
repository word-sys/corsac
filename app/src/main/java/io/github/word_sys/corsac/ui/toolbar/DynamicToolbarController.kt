// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

data class DynamicToolbarLayout(
    val clampedHiddenOffsetPx: Float,
    val toolbarTranslationY: Float,
    val contentTranslationY: Float,
    val dynamicToolbarMaxHeight: Int,
    val verticalClipping: Int,
    val contentOffsetEnabled: Boolean,
)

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

    fun onPageNavigation(animate: Boolean = true) {
        lastScrollY = 0
        expand(animate = animate)
    }

    fun onToolbarPositionChanged() {
        hiddenOffsetPx = 0f
        lastScrollY = 0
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
        if (isFullscreen || !isEnabled) {
            lastScrollY = 0
        }
        val layout = computeLayout(
            position = positionController.position,
            toolbarHeightPx = positionController.toolbarHeightPx(),
            requestedHiddenOffsetPx = hiddenOffsetPx,
            isEnabled = isEnabled,
            isFullscreen = isFullscreen,
            isLockedVisible = isLockedVisible,
        )
        positionController.setContentOffsetEnabled(layout.contentOffsetEnabled)
        // Call setDynamicToolbarMaxHeight before setVerticalClipping because GeckoView resets clipping to 0 on max-height updates.
        geckoView.setDynamicToolbarMaxHeight(layout.dynamicToolbarMaxHeight)
        toolbar.translationY = layout.toolbarTranslationY
        contentContainer.translationY = layout.contentTranslationY
        geckoView.setVerticalClipping(layout.verticalClipping)
        hiddenOffsetPx = layout.clampedHiddenOffsetPx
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
        val layout = computeLayout(
            position = positionController.position,
            toolbarHeightPx = positionController.toolbarHeightPx(),
            requestedHiddenOffsetPx = offsetPx,
            isEnabled = isEnabled,
            isFullscreen = isFullscreen,
            isLockedVisible = isLockedVisible,
        )
        hiddenOffsetPx = layout.clampedHiddenOffsetPx
        toolbar.translationY = layout.toolbarTranslationY
        contentContainer.translationY = layout.contentTranslationY
        geckoView.setVerticalClipping(layout.verticalClipping)
    }

    companion object {
        private const val SNAP_REVEAL_DELTA_PX = 24
        private const val ANIMATION_DURATION_MS = 160L

        fun computeLayout(
            position: ToolbarPosition,
            toolbarHeightPx: Int,
            requestedHiddenOffsetPx: Float,
            isEnabled: Boolean,
            isFullscreen: Boolean,
            isLockedVisible: Boolean = false,
        ): DynamicToolbarLayout {
            val safeMax = toolbarHeightPx.coerceAtLeast(0)
            if (isFullscreen) {
                return DynamicToolbarLayout(
                    clampedHiddenOffsetPx = 0f,
                    toolbarTranslationY = 0f,
                    contentTranslationY = 0f,
                    dynamicToolbarMaxHeight = 0,
                    verticalClipping = 0,
                    contentOffsetEnabled = false,
                )
            }
            if (!isEnabled) {
                return DynamicToolbarLayout(
                    clampedHiddenOffsetPx = 0f,
                    toolbarTranslationY = 0f,
                    contentTranslationY = 0f,
                    dynamicToolbarMaxHeight = 0,
                    verticalClipping = 0,
                    contentOffsetEnabled = true,
                )
            }
            val sanitized = if (requestedHiddenOffsetPx.isNaN()) 0f else requestedHiddenOffsetPx
            val hidden = if (isLockedVisible) 0f else sanitized.coerceIn(0f, safeMax.toFloat())
            val clipping = (-hidden).roundToInt().coerceIn(-safeMax, 0)
            val toolbarTranslationY = if (position == ToolbarPosition.TOP) -hidden else hidden
            val contentTranslationY = if (position == ToolbarPosition.TOP) safeMax - hidden else 0f
            return DynamicToolbarLayout(
                clampedHiddenOffsetPx = hidden,
                toolbarTranslationY = toolbarTranslationY,
                contentTranslationY = contentTranslationY,
                dynamicToolbarMaxHeight = safeMax,
                verticalClipping = clipping,
                contentOffsetEnabled = false,
            )
        }
    }
}
