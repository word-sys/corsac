// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.anim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.view.View
import android.view.animation.PathInterpolator
import androidx.recyclerview.widget.DefaultItemAnimator

object CorsacMotion {
    const val FAST_MS = 110L
    const val NORMAL_MS = 150L
    const val SHEET_MS = 180L
    const val REMOVE_MS = 130L

    val ENTER_INTERPOLATOR = PathInterpolator(0.2f, 0f, 0f, 1f)
    val EXIT_INTERPOLATOR = PathInterpolator(0.4f, 0f, 1f, 1f)

    enum class EdgeDirection {
        TOP,
        BOTTOM,
        START,
        END,
    }

    fun computeEnterTranslation(edge: EdgeDirection, travelPx: Float): Pair<Float, Float> {
        val safeTravel = if (travelPx.isNaN() || travelPx <= 0f) 0f else travelPx
        if (safeTravel == 0f) return 0f to 0f
        return when (edge) {
            EdgeDirection.TOP -> 0f to -safeTravel
            EdgeDirection.BOTTOM -> 0f to safeTravel
            EdgeDirection.START -> -safeTravel to 0f
            EdgeDirection.END -> safeTravel to 0f
        }
    }

    fun clampedDuration(
        durationMs: Long,
        minMs: Long = FAST_MS,
        maxMs: Long = SHEET_MS,
    ): Long = durationMs.coerceIn(minMs, maxMs)

    fun showOverlay(
        view: View,
        edge: EdgeDirection,
        travelDp: Float = 16f,
        durationMs: Long = NORMAL_MS,
        onEnd: (() -> Unit)? = null,
    ) {
        view.animate().cancel()
        view.animate().setListener(null)
        val travelPx = travelDp * view.resources.displayMetrics.density
        val (startX, startY) = computeEnterTranslation(edge, travelPx)
        view.translationX = startX
        view.translationY = startY
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .translationY(0f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(ENTER_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    private var canceled = false

                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                        if (!canceled) {
                            view.alpha = 1f
                            view.translationX = 0f
                            view.translationY = 0f
                            onEnd?.invoke()
                        }
                    }
                },
            )
            .start()
    }

    fun hideOverlay(
        view: View,
        edge: EdgeDirection,
        travelDp: Float = 12f,
        durationMs: Long = FAST_MS,
        endVisibility: Int = View.GONE,
        onEnd: (() -> Unit)? = null,
    ) {
        view.animate().cancel()
        view.animate().setListener(null)
        if (view.visibility != View.VISIBLE) {
            cancelAndReset(view)
            view.visibility = endVisibility
            onEnd?.invoke()
            return
        }
        val travelPx = travelDp * view.resources.displayMetrics.density
        val (endX, endY) = computeEnterTranslation(edge, travelPx)
        view.animate()
            .alpha(0f)
            .translationX(endX)
            .translationY(endY)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(EXIT_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    private var canceled = false

                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                        if (!canceled) {
                            view.visibility = endVisibility
                            view.alpha = 1f
                            view.translationX = 0f
                            view.translationY = 0f
                            onEnd?.invoke()
                        }
                    }
                },
            )
            .start()
    }

    fun fadeIn(view: View, durationMs: Long = FAST_MS) {
        view.animate().cancel()
        view.animate().setListener(null)
        if (view.visibility == View.VISIBLE && view.alpha >= 1f) {
            return
        }
        if (view.visibility != View.VISIBLE) {
            view.alpha = 0f
            view.visibility = View.VISIBLE
        }
        view.animate()
            .alpha(1f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(ENTER_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                    }
                },
            )
            .start()
    }

    fun fadeOut(
        view: View,
        durationMs: Long = FAST_MS,
        endVisibility: Int = View.GONE,
        onEnd: (() -> Unit)? = null,
    ) {
        view.animate().cancel()
        view.animate().setListener(null)
        if (view.visibility != View.VISIBLE) {
            view.alpha = 1f
            view.visibility = endVisibility
            onEnd?.invoke()
            return
        }
        view.animate()
            .alpha(0f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(EXIT_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    private var canceled = false

                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                        if (!canceled) {
                            view.visibility = endVisibility
                            view.alpha = 1f
                            onEnd?.invoke()
                        }
                    }
                },
            )
            .start()
    }

    fun nudgeSwap(view: View, travelDp: Float = 6f, durationMs: Long = FAST_MS) {
        view.animate().cancel()
        view.animate().setListener(null)
        val travelPx = travelDp * view.resources.displayMetrics.density
        view.alpha = 0.55f
        view.translationY = travelPx
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(ENTER_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                    }
                },
            )
            .start()
    }

    fun nudgeHorizontal(view: View, travelDp: Float = 12f, durationMs: Long = FAST_MS) {
        view.animate().cancel()
        view.animate().setListener(null)
        val travelPx = travelDp * view.resources.displayMetrics.density
        view.alpha = 0.55f
        view.translationX = travelPx
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(ENTER_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                    }
                },
            )
            .start()
    }

    fun pulseIcon(view: View, durationMs: Long = FAST_MS) {
        view.animate().cancel()
        view.animate().setListener(null)
        view.alpha = 0.45f
        view.animate()
            .alpha(1f)
            .setDuration(clampedDuration(durationMs))
            .setInterpolator(ENTER_INTERPOLATOR)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.animate().setListener(null)
                    }
                },
            )
            .start()
    }

    fun cancelAndReset(view: View) {
        view.animate().cancel()
        view.animate().setListener(null)
        view.alpha = 1f
        view.translationX = 0f
        view.translationY = 0f
    }

    fun createSharpItemAnimator(): DefaultItemAnimator = DefaultItemAnimator().apply {
        addDuration = NORMAL_MS
        removeDuration = REMOVE_MS
        moveDuration = NORMAL_MS
        changeDuration = FAST_MS
        supportsChangeAnimations = false
    }
}
