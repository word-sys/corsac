// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.util.SparseArray
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import java.lang.ref.WeakReference
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

class SessionPermissionDelegate(activity: Activity) : GeckoSession.PermissionDelegate {
    private val activityRef = WeakReference(activity)
    private val pendingCallbacks = SparseArray<GeckoSession.PermissionDelegate.Callback>()
    private var nextRequestCode = REQUEST_CODE_BASE

    override fun onAndroidPermissionsRequest(
        session: GeckoSession,
        permissions: Array<out String>?,
        callback: GeckoSession.PermissionDelegate.Callback,
    ) {
        if (permissions.isNullOrEmpty()) {
            callback.grant()
            return
        }
        val activity = activeActivity() ?: run {
            callback.reject()
            return
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            callback.grant()
            return
        }
        val requestCode = nextRequestCode++
        pendingCallbacks.put(requestCode, callback)
        ActivityCompat.requestPermissions(activity, missing.toTypedArray(), requestCode)
    }

    fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ): Boolean {
        val callback = pendingCallbacks.get(requestCode) ?: return false
        pendingCallbacks.remove(requestCode)
        val allGranted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (allGranted) {
            callback.grant()
        } else {
            callback.reject()
        }
        return true
    }

    override fun onContentPermissionRequest(
        session: GeckoSession,
        perm: ContentPermission,
    ): GeckoResult<Int> {
        val activity = activeActivity()
            ?: return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        val origin = extractOrigin(perm.uri)
        val label = contentPermissionLabel(activity, perm.permission)
        val result = GeckoResult<Int>()
        var completed = false

        fun completeOnce(value: Int) {
            if (completed) return
            completed = true
            result.complete(value)
        }

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.permission_dialog_title)
            .setMessage(activity.getString(R.string.permission_dialog_message, origin, label))
            .setPositiveButton(R.string.permission_allow) { _, _ ->
                completeOnce(ContentPermission.VALUE_ALLOW)
            }
            .setNegativeButton(R.string.permission_deny) { _, _ ->
                completeOnce(ContentPermission.VALUE_DENY)
            }
            .setOnDismissListener {
                completeOnce(ContentPermission.VALUE_DENY)
            }
            .show()

        return result
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out MediaSource>?,
        audio: Array<out MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
    ) {
        val activity = activeActivity() ?: run {
            callback.reject()
            return
        }
        val hasCamera = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        val hasAudio = ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        val allowedVideo = video?.filter { it.source != MediaSource.SOURCE_CAMERA || hasCamera }
        val selectedVideo = allowedVideo?.let { list ->
            list.firstOrNull { it.source == MediaSource.SOURCE_CAMERA }
                ?: list.firstOrNull { it.source == MediaSource.SOURCE_SCREEN }
                ?: list.firstOrNull()
        }

        val allowedAudio = audio?.filter { it.source != MediaSource.SOURCE_MICROPHONE || hasAudio }
        val selectedAudio = allowedAudio?.let { list ->
            list.firstOrNull { it.source == MediaSource.SOURCE_MICROPHONE }
                ?: list.firstOrNull()
        }

        if ((video != null && selectedVideo == null) ||
            (audio != null && selectedAudio == null) ||
            (selectedVideo == null && selectedAudio == null)
        ) {
            callback.reject()
            return
        }

        val label = mediaPermissionLabel(activity, selectedVideo, selectedAudio)
        val origin = extractOrigin(uri)
        var completed = false

        fun grantOnce() {
            if (completed) return
            completed = true
            callback.grant(selectedVideo, selectedAudio)
        }

        fun rejectOnce() {
            if (completed) return
            completed = true
            callback.reject()
        }

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.permission_dialog_title)
            .setMessage(activity.getString(R.string.permission_dialog_message, origin, label))
            .setPositiveButton(R.string.permission_allow) { _, _ -> grantOnce() }
            .setNegativeButton(R.string.permission_deny) { _, _ -> rejectOnce() }
            .setOnDismissListener { rejectOnce() }
            .show()
    }

    fun detach() {
        for (i in 0 until pendingCallbacks.size()) {
            pendingCallbacks.valueAt(i).reject()
        }
        pendingCallbacks.clear()
        activityRef.clear()
    }

    private fun activeActivity(): Activity? {
        val activity = activityRef.get() ?: return null
        return if (activity.isFinishing || activity.isDestroyed) null else activity
    }

    private fun extractOrigin(uriString: String): String {
        val uri = Uri.parse(uriString)
        val host = uri.host
        return if (!host.isNullOrBlank()) host else uriString
    }

    private fun contentPermissionLabel(activity: Activity, permission: Int): String {
        val resId = when (permission) {
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> R.string.permission_geolocation
            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> R.string.permission_notifications
            GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> R.string.permission_persistent_storage
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE -> R.string.permission_autoplay_audible
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> R.string.permission_autoplay_inaudible
            GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> R.string.permission_drm
            GeckoSession.PermissionDelegate.PERMISSION_XR -> R.string.permission_xr
            GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> R.string.permission_storage_access
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> R.string.permission_local_device
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS -> R.string.permission_local_network
            else -> R.string.permission_generic
        }
        return activity.getString(resId)
    }

    private fun mediaPermissionLabel(
        activity: Activity,
        video: MediaSource?,
        audio: MediaSource?,
    ): String {
        val resId = when {
            video != null && audio != null -> if (video.source == MediaSource.SOURCE_SCREEN) {
                R.string.permission_screen_and_microphone
            } else {
                R.string.permission_camera_and_microphone
            }
            video != null -> if (video.source == MediaSource.SOURCE_SCREEN) {
                R.string.permission_screen
            } else {
                R.string.permission_camera
            }
            else -> R.string.permission_microphone
        }
        return activity.getString(resId)
    }

    companion object {
        private const val REQUEST_CODE_BASE = 2001
    }
}
