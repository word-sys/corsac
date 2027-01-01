// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.annotation.RequiresApi
import java.lang.ref.WeakReference
import org.mozilla.geckoview.GeckoSession

class FullscreenManager(
    activity: Activity,
    private val toolbarContainerProvider: () -> View? = { null },
) {
    private val activityRef = WeakReference(activity)

    var isFullscreen: Boolean = false
        private set

    var isInPictureInPicture: Boolean = false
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

    fun tryEnterPictureInPicture(
        pipEnabledByUser: Boolean,
        isPlayingMedia: Boolean,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val activity = activeActivity() ?: return false
        val hasPipFeature =
            activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val eligible = isPictureInPictureEligible(
            sdkInt = Build.VERSION.SDK_INT,
            hasSystemPipFeature = hasPipFeature,
            pipEnabledByUser = pipEnabledByUser,
            isFullscreen = isFullscreen,
            isPlayingMedia = isPlayingMedia,
            isAlreadyInPip = isInPictureInPicture,
            isActivityFinishingOrDestroyed = activity.isFinishing || activity.isDestroyed,
        )
        if (!eligible) return false
        return enterPictureInPictureApi26(activity)
    }

    fun onPictureInPictureModeChanged(isInPip: Boolean) {
        isInPictureInPicture = isInPip
        if (isInPip) {
            toolbarContainerProvider()?.visibility = View.GONE
        } else if (isFullscreen) {
            activeActivity()?.let { applyImmersiveSystemUi(it) }
            toolbarContainerProvider()?.visibility = View.GONE
        } else {
            toolbarContainerProvider()?.visibility = savedToolbarVisibility
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun enterPictureInPictureApi26(activity: Activity): Boolean {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        return runCatching {
            activity.enterPictureInPictureMode(params)
        }.getOrDefault(false)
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
        if (!isInPictureInPicture) {
            toolbarContainerProvider()?.visibility = savedToolbarVisibility
        }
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
        fun isPictureInPictureEligible(
            sdkInt: Int,
            hasSystemPipFeature: Boolean,
            pipEnabledByUser: Boolean,
            isFullscreen: Boolean,
            isPlayingMedia: Boolean,
            isAlreadyInPip: Boolean,
            isActivityFinishingOrDestroyed: Boolean,
        ): Boolean =
            sdkInt >= Build.VERSION_CODES.O &&
                hasSystemPipFeature &&
                pipEnabledByUser &&
                isFullscreen &&
                isPlayingMedia &&
                !isAlreadyInPip &&
                !isActivityFinishingOrDestroyed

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
