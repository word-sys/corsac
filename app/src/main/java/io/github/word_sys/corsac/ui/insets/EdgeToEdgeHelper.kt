// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.insets

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat

object EdgeToEdgeHelper {
    data class ResolvedSystemPadding(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val imeBottom: Int,
        val navBottom: Int,
    )

    fun computePadding(
        systemBars: Insets,
        displayCutout: Insets,
        ime: Insets,
        isFullscreen: Boolean,
        includeIme: Boolean = true,
    ): ResolvedSystemPadding {
        if (isFullscreen) {
            return ResolvedSystemPadding(
                left = 0,
                top = 0,
                right = 0,
                bottom = if (includeIme) ime.bottom else 0,
                imeBottom = ime.bottom,
                navBottom = 0,
            )
        }
        val left = maxOf(systemBars.left, displayCutout.left)
        val top = maxOf(systemBars.top, displayCutout.top)
        val right = maxOf(systemBars.right, displayCutout.right)
        val navBottom = maxOf(systemBars.bottom, displayCutout.bottom)
        val bottom = if (includeIme) maxOf(navBottom, ime.bottom) else navBottom
        return ResolvedSystemPadding(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            imeBottom = ime.bottom,
            navBottom = navBottom,
        )
    }

    fun computeImeGlideTranslationY(
        endBottomInsetPx: Int,
        currentBottomInsetPx: Int,
        isBottomDocked: Boolean,
    ): Float {
        if (!isBottomDocked) return 0f
        return (endBottomInsetPx - currentBottomInsetPx).toFloat()
    }

    fun enableEdgeToEdge(window: Window?) {
        val win = window ?: return
        WindowCompat.setDecorFitsSystemWindows(win, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            win.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                win.isStatusBarContrastEnforced = false
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = win.attributes
            val desiredMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (attrs.layoutInDisplayCutoutMode != desiredMode) {
                attrs.layoutInDisplayCutoutMode = desiredMode
                win.attributes = attrs
            }
        }
    }

    fun applyEdgeToEdgeInsets(
        window: Window?,
        rootView: View,
        includeIme: Boolean = true,
        isFullscreenProvider: () -> Boolean = { false },
        onPaddingApplied: ((ResolvedSystemPadding) -> Unit)? = null,
    ) {
        enableEdgeToEdge(window)
        val initialLeft = rootView.paddingLeft
        val initialTop = rootView.paddingTop
        val initialRight = rootView.paddingRight
        val initialBottom = rootView.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val displayCutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val resolved = computePadding(
                systemBars = systemBars,
                displayCutout = displayCutout,
                ime = ime,
                isFullscreen = isFullscreenProvider(),
                includeIme = includeIme,
            )
            view.setPadding(
                initialLeft + resolved.left,
                initialTop + resolved.top,
                initialRight + resolved.right,
                initialBottom + resolved.bottom,
            )
            onPaddingApplied?.invoke(resolved)
            insets
        }
        requestApplyInsetsWhenAttached(rootView)
    }

    fun installImeGlide(
        rootView: ViewGroup,
        endBottomInsetProvider: () -> Int,
        isBottomDocked: () -> Boolean,
        onGlideOffsetChanged: (Float) -> Unit,
    ) {
        var imeAnimationActive = false
        var savedClipToPadding = rootView.clipToPadding

        ViewCompat.setWindowInsetsAnimationCallback(
            rootView,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onPrepare(animation: WindowInsetsAnimationCompat) {
                    if ((animation.typeMask and WindowInsetsCompat.Type.ime()) != 0) {
                        if (!imeAnimationActive) {
                            savedClipToPadding = rootView.clipToPadding
                            rootView.clipToPadding = false
                            imeAnimationActive = true
                        }
                    }
                }

                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat {
                    val hasIme = runningAnimations.any {
                        (it.typeMask and WindowInsetsCompat.Type.ime()) != 0
                    }
                    if (hasIme) {
                        val currentBottom = maxOf(
                            insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom,
                            insets.getInsets(WindowInsetsCompat.Type.displayCutout()).bottom,
                            insets.getInsets(WindowInsetsCompat.Type.ime()).bottom,
                        )
                        val offset = computeImeGlideTranslationY(
                            endBottomInsetPx = endBottomInsetProvider(),
                            currentBottomInsetPx = currentBottom,
                            isBottomDocked = isBottomDocked(),
                        )
                        onGlideOffsetChanged(offset)
                    }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    if ((animation.typeMask and WindowInsetsCompat.Type.ime()) != 0) {
                        if (imeAnimationActive) {
                            rootView.clipToPadding = savedClipToPadding
                            imeAnimationActive = false
                        }
                        onGlideOffsetChanged(0f)
                    }
                }
            },
        )
    }

    private fun requestApplyInsetsWhenAttached(view: View) {
        if (view.isAttachedToWindow) {
            ViewCompat.requestApplyInsets(view)
        } else {
            view.addOnAttachStateChangeListener(
                object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        v.removeOnAttachStateChangeListener(this)
                        ViewCompat.requestApplyInsets(v)
                    }

                    override fun onViewDetachedFromWindow(v: View) = Unit
                },
            )
        }
    }
}
