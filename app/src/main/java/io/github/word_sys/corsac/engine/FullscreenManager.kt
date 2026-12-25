// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import java.lang.ref.WeakReference
import org.mozilla.geckoview.GeckoSession

class FullscreenManager(
    activity: Activity,
    private val toolbarContainerProvider: () -> View? = { null },
) {
    private val activityRef = WeakReference(activity)

    var isFullscreen: Boolean = false
        private set

    private var savedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    // Required for immersive sticky fullscreen on API 23-29.
    @Suppress("DEPRECATION")
    private var savedSystemUiVisibility: Int = View.SYSTEM_UI_FLAG_VISIBLE
    private var savedToolbarVisibility: Int = View.VISIBLE
    private var savedDisplayCutoutMode: Int = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT

    fun onFullScreenChanged(fullScreen: Boolean) {
        if (fullScreen == isFullscreen) return
        if (fullScreen) {
            enterFullscreen()
        } else {
            exitFullscreenUi()
        }
    }

    fun onBackPressed(session: GeckoSession?): Boolean {
        if (!isFullscreen) return false
        if (session != null && session.isOpen) {
            session.exitFullScreen()
        }
        exitFullscreenUi()
        return true
    }

    fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus || !isFullscreen) return
        val activity = activeActivity() ?: return
        applyImmersiveSystemUi(activity)
    }

    fun detach() {
        if (isFullscreen) {
            exitFullscreenUi()
        }
        activityRef.clear()
    }

    private fun enterFullscreen() {
        val activity = activeActivity() ?: return
        isFullscreen = true
        savedOrientation = activity.requestedOrientation
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        toolbarContainerProvider()?.let {
            savedToolbarVisibility = it.visibility
            it.visibility = View.GONE
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            savedSystemUiVisibility = activity.window.decorView.systemUiVisibility
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = activity.window.attributes
            savedDisplayCutoutMode = attrs.layoutInDisplayCutoutMode
            attrs.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            activity.window.attributes = attrs
        }
        applyImmersiveSystemUi(activity)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private fun exitFullscreenUi() {
        isFullscreen = false
        val activity = activityRef.get() ?: return
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attrs = activity.window.attributes
            attrs.layoutInDisplayCutoutMode = savedDisplayCutoutMode
            activity.window.attributes = attrs
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.window.insetsController?.show(WindowInsets.Type.systemBars())
        } else {
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = savedSystemUiVisibility
        }

        activity.requestedOrientation = savedOrientation
        toolbarContainerProvider()?.visibility = savedToolbarVisibility
    }

    private fun applyImmersiveSystemUi(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.window.insetsController?.let { controller ->
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = FULLSCREEN_SYSTEM_UI_FLAGS
        }
    }

    private fun activeActivity(): Activity? {
        val activity = activityRef.get() ?: return null
        return if (activity.isFinishing || activity.isDestroyed) null else activity
    }

    companion object {
        @Suppress("DEPRECATION")
        private const val FULLSCREEN_SYSTEM_UI_FLAGS =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}
