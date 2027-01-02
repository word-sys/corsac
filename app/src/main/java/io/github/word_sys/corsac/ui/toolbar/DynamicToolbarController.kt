// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import androidx.core.view.animation.PathInterpolatorCompat
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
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
    private var geckoView: GeckoView? = null,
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
    private var accumulatedDeltaY: Int = 0
    private var targetCollapsed: Boolean = false
    private var animatingTargetPx: Float = Float.NaN
    private var animator: ValueAnimator? = null
    private val settleInterpolator = PathInterpolatorCompat.create(0.2f, 0f, 0f, 1f)
    private val hideTriggerDeltaPx: Int by lazy {
        (HIDE_TRIGGER_DP * toolbar.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    }
    private val showTriggerDeltaPx: Int by lazy {
        (SHOW_TRIGGER_DP * toolbar.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    }
    private var baseToolbarTranslationY: Float = 0f
    private var imeGlideOffsetPx: Float = 0f
    private var lastAppliedToolbarTranslationY: Float = Float.NaN
    private var lastAppliedContentTranslationY: Float = Float.NaN
    private var lastAppliedVerticalClipping: Int = Int.MIN_VALUE
    private var lastAppliedMaxHeight: Int = Int.MIN_VALUE

    internal val lastAppliedMaxHeightForTesting: Int
        get() = lastAppliedMaxHeight

    internal val lastAppliedVerticalClippingForTesting: Int
        get() = lastAppliedVerticalClipping

    fun setImeGlideOffset(offsetPx: Float) {
        val sanitized = if (offsetPx.isNaN()) 0f else offsetPx
        if (sanitized == imeGlideOffsetPx) return
        imeGlideOffsetPx = sanitized
        applyToolbarTranslation()
    }

    fun setFullscreen(fullscreen: Boolean) {
        if (isFullscreen == fullscreen) return
        isFullscreen = fullscreen
        syncMode()
    }

    fun setLockedVisible(locked: Boolean) {
        isLockedVisible = locked
        if (locked) {
            accumulatedDeltaY = 0
            targetCollapsed = false
            expand(animate = true)
        }
    }

    fun onPageNavigation(animate: Boolean = true) {
        lastScrollY = 0
        accumulatedDeltaY = 0
        targetCollapsed = false
        expand(animate = animate)
    }

    fun onToolbarPositionChanged() {
        hiddenOffsetPx = 0f
        lastScrollY = 0
        accumulatedDeltaY = 0
        targetCollapsed = false
        animatingTargetPx = Float.NaN
        syncMode()
    }

    fun onShowDynamicToolbar() {
        expand(animate = true)
    }

    fun onHideDynamicToolbar() {
        collapse(animate = true)
    }

    fun onToolbarHeightChanged() {
        if (!isEnabled || isFullscreen) return
        val currentHeight = positionController.toolbarHeightPx()
        if (geckoView == null || currentHeight != lastAppliedMaxHeight) {
            syncMode()
        }
    }

    fun expand(animate: Boolean = true) {
        accumulatedDeltaY = 0
        targetCollapsed = false
        if (!isEnabled || isFullscreen) {
            syncMode()
            return
        }
        animateOffsetTo(0f, animate)
    }

    fun collapse(animate: Boolean = true) {
        if (!isEnabled || isFullscreen || isLockedVisible) return
        accumulatedDeltaY = 0
        targetCollapsed = true
        animateOffsetTo(positionController.toolbarHeightPx().toFloat(), animate)
    }

    fun attachGeckoView(view: GeckoView) {
        if (geckoView === view) return
        geckoView = view
        lastAppliedMaxHeight = Int.MIN_VALUE
        lastAppliedVerticalClipping = Int.MIN_VALUE
        syncMode()
    }

    fun detach() {
        animator?.cancel()
        animator = null
        animatingTargetPx = Float.NaN
    }

    override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
        if (!isEnabled || isFullscreen || isLockedVisible) return
        val deltaY = scrollY - lastScrollY
        lastScrollY = scrollY

        val maxHeight = positionController.toolbarHeightPx()
        if (maxHeight <= 0) return

        val decision = evaluateScrollSnap(
            scrollY = scrollY,
            deltaY = deltaY,
            accumulatedDeltaY = accumulatedDeltaY,
            toolbarHeightPx = maxHeight,
            isTargetCollapsed = if (scrollY <= 0) (targetCollapsed || hiddenOffsetPx > 0f) else targetCollapsed,
            hideTriggerDeltaPx = hideTriggerDeltaPx,
            showTriggerDeltaPx = showTriggerDeltaPx,
        )
        accumulatedDeltaY = decision.nextAccumulatedDeltaY
        when (decision.action) {
            ScrollSnapAction.COLLAPSE -> collapse(animate = true)
            ScrollSnapAction.EXPAND -> expand(animate = true)
            ScrollSnapAction.NONE -> Unit
        }
    }

    private fun syncMode() {
        animator?.cancel()
        animator = null
        animatingTargetPx = Float.NaN
        if (isFullscreen || !isEnabled || isLockedVisible) {
            lastScrollY = 0
            accumulatedDeltaY = 0
            targetCollapsed = false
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
        geckoView?.let { gv ->
            if (layout.dynamicToolbarMaxHeight != lastAppliedMaxHeight) {
                gv.setDynamicToolbarMaxHeight(layout.dynamicToolbarMaxHeight)
                lastAppliedMaxHeight = layout.dynamicToolbarMaxHeight
                lastAppliedVerticalClipping = Int.MIN_VALUE
            }
        }
        baseToolbarTranslationY = layout.toolbarTranslationY
        applyToolbarTranslation()
        if (layout.contentTranslationY != lastAppliedContentTranslationY) {
            contentContainer.translationY = layout.contentTranslationY
            lastAppliedContentTranslationY = layout.contentTranslationY
        }
        geckoView?.let { gv ->
            if (layout.verticalClipping != lastAppliedVerticalClipping) {
                gv.setVerticalClipping(layout.verticalClipping)
                lastAppliedVerticalClipping = layout.verticalClipping
            }
        }
        hiddenOffsetPx = layout.clampedHiddenOffsetPx
    }

    private fun animateOffsetTo(targetPx: Float, animate: Boolean) {
        val maxHeight = positionController.toolbarHeightPx().toFloat().coerceAtLeast(0f)
        val clamped = targetPx.coerceIn(0f, maxHeight)
        if (animate && animator?.isRunning == true && animatingTargetPx == clamped) {
            return
        }
        animator?.cancel()
        animator = null
        animatingTargetPx = Float.NaN
        if (!animate || hiddenOffsetPx == clamped) {
            applyOffset(clamped)
            return
        }
        val fraction = if (maxHeight > 0f) (abs(clamped - hiddenOffsetPx) / maxHeight).coerceIn(0f, 1f) else 1f
        val durationMs = (ANIMATION_DURATION_MS * fraction).roundToLong()
            .coerceIn(MIN_ANIMATION_DURATION_MS, ANIMATION_DURATION_MS)
        animatingTargetPx = clamped
        val newAnimator = ValueAnimator.ofFloat(hiddenOffsetPx, clamped)
        newAnimator.duration = durationMs
        newAnimator.interpolator = settleInterpolator
        newAnimator.addUpdateListener { applyOffset(it.animatedValue as Float) }
        newAnimator.addListener(
            object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animator === newAnimator) {
                        animator = null
                        animatingTargetPx = Float.NaN
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (animator === newAnimator) {
                        animator = null
                        animatingTargetPx = Float.NaN
                    }
                }
            },
        )
        animator = newAnimator
        newAnimator.start()
    }

    private fun applyOffset(offsetPx: Float) {
        val safeMax = positionController.toolbarHeightPx().coerceAtLeast(0)
        val hidden: Float
        val clipping: Int
        val toolbarTranslationY: Float
        val contentTranslationY: Float
        if (isFullscreen || !isEnabled) {
            hidden = 0f
            clipping = 0
            toolbarTranslationY = 0f
            contentTranslationY = 0f
        } else {
            val sanitized = if (offsetPx.isNaN()) 0f else offsetPx
            hidden = if (isLockedVisible) 0f else sanitized.coerceIn(0f, safeMax.toFloat())
            clipping = (-hidden).roundToInt().coerceIn(-safeMax, 0)
            toolbarTranslationY = if (positionController.position == ToolbarPosition.TOP) -hidden else hidden
            contentTranslationY = if (positionController.position == ToolbarPosition.TOP) safeMax - hidden else 0f
        }
        hiddenOffsetPx = hidden
        baseToolbarTranslationY = toolbarTranslationY
        applyToolbarTranslation()
        if (contentTranslationY != lastAppliedContentTranslationY) {
            contentContainer.translationY = contentTranslationY
            lastAppliedContentTranslationY = contentTranslationY
        }
        geckoView?.let { gv ->
            if (isEnabled && !isFullscreen && safeMax != lastAppliedMaxHeight) {
                gv.setDynamicToolbarMaxHeight(safeMax)
                lastAppliedMaxHeight = safeMax
                lastAppliedVerticalClipping = Int.MIN_VALUE
            }
            if (clipping != lastAppliedVerticalClipping) {
                gv.setVerticalClipping(clipping)
                lastAppliedVerticalClipping = clipping
            }
        }
    }

    private fun applyToolbarTranslation() {
        val target = baseToolbarTranslationY + imeGlideOffsetPx
        if (target != lastAppliedToolbarTranslationY) {
            toolbar.translationY = target
            lastAppliedToolbarTranslationY = target
        }
    }

    enum class ScrollSnapAction {
        NONE,
        COLLAPSE,
        EXPAND,
    }

    data class ScrollSnapDecision(
        val action: ScrollSnapAction,
        val nextAccumulatedDeltaY: Int,
    )

    companion object {
        private const val HIDE_TRIGGER_DP = 18f
        private const val SHOW_TRIGGER_DP = 14f
        private const val ANIMATION_DURATION_MS = 140L
        private const val MIN_ANIMATION_DURATION_MS = 50L

        fun evaluateScrollSnap(
            scrollY: Int,
            deltaY: Int,
            accumulatedDeltaY: Int,
            toolbarHeightPx: Int,
            isTargetCollapsed: Boolean,
            hideTriggerDeltaPx: Int,
            showTriggerDeltaPx: Int,
        ): ScrollSnapDecision {
            if (scrollY <= 0) {
                val action = if (isTargetCollapsed) ScrollSnapAction.EXPAND else ScrollSnapAction.NONE
                return ScrollSnapDecision(action = action, nextAccumulatedDeltaY = 0)
            }
            if (deltaY == 0) {
                return ScrollSnapDecision(ScrollSnapAction.NONE, accumulatedDeltaY)
            }
            if (deltaY > 0) {
                if (isTargetCollapsed) {
                    return ScrollSnapDecision(ScrollSnapAction.NONE, 0)
                }
                val nextAccum = (if (accumulatedDeltaY > 0) accumulatedDeltaY else 0) + deltaY
                return if (scrollY >= toolbarHeightPx / 2 && nextAccum >= hideTriggerDeltaPx) {
                    ScrollSnapDecision(ScrollSnapAction.COLLAPSE, 0)
                } else {
                    ScrollSnapDecision(ScrollSnapAction.NONE, nextAccum)
                }
            }
            if (!isTargetCollapsed) {
                return ScrollSnapDecision(ScrollSnapAction.NONE, 0)
            }
            val nextAccum = (if (accumulatedDeltaY < 0) accumulatedDeltaY else 0) + deltaY
            return if (-nextAccum >= showTriggerDeltaPx) {
                ScrollSnapDecision(ScrollSnapAction.EXPAND, 0)
            } else {
                ScrollSnapDecision(ScrollSnapAction.NONE, nextAccum)
            }
        }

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
