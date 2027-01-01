// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.util.SparseArray
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogPermissionPromptBinding
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.SitePermissionPolicy
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.MediaSource

class SessionPermissionDelegate(
    activity: Activity,
    private val preferencesOverride: CorsacPreferences? = null,
    private val repositoryOverride: SitePermissionRepository? = null,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : GeckoSession.PermissionDelegate {
    private val activityRef = WeakReference(activity)
    private val pendingCallbacks = SparseArray<GeckoSession.PermissionDelegate.Callback>()
    private var nextRequestCode = REQUEST_CODE_BASE
    private val job = SupervisorJob()
    private val scope = CoroutineScope(mainDispatcher + job)

    private val preferences: CorsacPreferences?
        get() = preferencesOverride ?: activityRef.get()?.let {
            CorsacPreferences(it.applicationContext)
        }

    private val permissionRepository: SitePermissionRepository?
        get() = repositoryOverride ?: (activityRef.get()?.applicationContext as? CorsacApplication)
            ?.sitePermissionRepository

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
        val initialActivity = activeActivity()
            ?: return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        val normalizedOrigin = SitePermissionRepository.normalizeOrigin(perm.uri)
        val originKey = normalizedOrigin ?: perm.uri
        val displayHost = extractOrigin(perm.uri)
        val isPrivate = session.settings.usePrivateMode
        val permType = mapContentPermissionType(perm.permission)
        val label = contentPermissionLabel(initialActivity, perm.permission)
        val prefs = preferences
        val repo = permissionRepository
        val result = GeckoResult<Int>()
        var completed = false

        fun completeOnce(value: Int) {
            if (completed) return
            completed = true
            result.complete(value)
        }

        scope.launch {
            val decision = if (prefs != null) {
                resolveContentDecision(
                    origin = originKey,
                    permissionType = permType,
                    isPrivate = isPrivate,
                    preferences = prefs,
                    repository = repo,
                )
            } else {
                PermissionDecision.PROMPT
            }

            when (decision) {
                PermissionDecision.ALLOW -> completeOnce(ContentPermission.VALUE_ALLOW)
                PermissionDecision.DENY -> completeOnce(ContentPermission.VALUE_DENY)
                PermissionDecision.PROMPT -> {
                    val activity = activeActivity() ?: run {
                        completeOnce(ContentPermission.VALUE_DENY)
                        return@launch
                    }
                    val canRemember = !isPrivate && permType != null && normalizedOrigin != null
                    showPermissionPrompt(
                        activity = activity,
                        message = activity.getString(R.string.permission_dialog_message, displayHost, label),
                        showRememberCheckbox = canRemember,
                        onAllow = { remember ->
                            if (canRemember && remember) {
                                scope.launch {
                                    recordDecisionIfAllowed(
                                        origin = normalizedOrigin!!,
                                        types = listOf(permType),
                                        allowed = true,
                                        remember = true,
                                        isPrivate = isPrivate,
                                        repository = repo,
                                    )
                                }
                            }
                            completeOnce(ContentPermission.VALUE_ALLOW)
                        },
                        onDeny = { remember ->
                            if (canRemember && remember) {
                                scope.launch {
                                    recordDecisionIfAllowed(
                                        origin = normalizedOrigin!!,
                                        types = listOf(permType),
                                        allowed = false,
                                        remember = true,
                                        isPrivate = isPrivate,
                                        repository = repo,
                                    )
                                }
                            }
                            completeOnce(ContentPermission.VALUE_DENY)
                        },
                        onDismiss = { completeOnce(ContentPermission.VALUE_DENY) },
                    )
                }
            }
        }

        return result
    }

    override fun onMediaPermissionRequest(
        session: GeckoSession,
        uri: String,
        video: Array<out MediaSource>?,
        audio: Array<out MediaSource>?,
        callback: GeckoSession.PermissionDelegate.MediaCallback,
    ) {
        val initialActivity = activeActivity() ?: run {
            callback.reject()
            return
        }
        val hasCamera = ContextCompat.checkSelfPermission(
            initialActivity,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        val hasAudio = ContextCompat.checkSelfPermission(
            initialActivity,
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

        val label = mediaPermissionLabel(initialActivity, selectedVideo, selectedAudio)
        val normalizedOrigin = SitePermissionRepository.normalizeOrigin(uri)
        val originKey = normalizedOrigin ?: uri
        val displayHost = extractOrigin(uri)
        val isPrivate = session.settings.usePrivateMode
        val hardwareTypes = mapMediaPermissionTypes(selectedVideo, selectedAudio)
        val isScreenShare = selectedVideo?.source == MediaSource.SOURCE_SCREEN
        val prefs = preferences
        val repo = permissionRepository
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

        scope.launch {
            val decision = if (prefs != null) {
                resolveMediaTypesDecision(
                    origin = originKey,
                    hardwareTypes = hardwareTypes,
                    isScreenShare = isScreenShare,
                    isPrivate = isPrivate,
                    preferences = prefs,
                    repository = repo,
                )
            } else {
                PermissionDecision.PROMPT
            }

            when (decision) {
                PermissionDecision.ALLOW -> grantOnce()
                PermissionDecision.DENY -> rejectOnce()
                PermissionDecision.PROMPT -> {
                    val activity = activeActivity() ?: run {
                        rejectOnce()
                        return@launch
                    }
                    val canRemember = !isPrivate &&
                        hardwareTypes.isNotEmpty() &&
                        !isScreenShare &&
                        normalizedOrigin != null
                    showPermissionPrompt(
                        activity = activity,
                        message = activity.getString(R.string.permission_dialog_message, displayHost, label),
                        showRememberCheckbox = canRemember,
                        onAllow = { remember ->
                            if (canRemember && remember) {
                                scope.launch {
                                    recordDecisionIfAllowed(
                                        origin = normalizedOrigin!!,
                                        types = hardwareTypes,
                                        allowed = true,
                                        remember = true,
                                        isPrivate = isPrivate,
                                        repository = repo,
                                    )
                                }
                            }
                            grantOnce()
                        },
                        onDeny = { remember ->
                            if (canRemember && remember) {
                                scope.launch {
                                    recordDecisionIfAllowed(
                                        origin = normalizedOrigin!!,
                                        types = hardwareTypes,
                                        allowed = false,
                                        remember = true,
                                        isPrivate = isPrivate,
                                        repository = repo,
                                    )
                                }
                            }
                            rejectOnce()
                        },
                        onDismiss = { rejectOnce() },
                    )
                }
            }
        }
    }

    private fun showPermissionPrompt(
        activity: Activity,
        message: String,
        showRememberCheckbox: Boolean,
        onAllow: (remember: Boolean) -> Unit,
        onDeny: (remember: Boolean) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val promptBinding = DialogPermissionPromptBinding.inflate(LayoutInflater.from(activity))
        promptBinding.permissionPromptMessage.text = message
        promptBinding.permissionPromptRemember.visibility =
            if (showRememberCheckbox) View.VISIBLE else View.GONE
        promptBinding.permissionPromptRemember.isChecked = false

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.permission_dialog_title)
            .setView(promptBinding.root)
            .setPositiveButton(R.string.permission_allow) { _, _ ->
                onAllow(showRememberCheckbox && promptBinding.permissionPromptRemember.isChecked)
            }
            .setNegativeButton(R.string.permission_deny) { _, _ ->
                onDeny(showRememberCheckbox && promptBinding.permissionPromptRemember.isChecked)
            }
            .setOnDismissListener { onDismiss() }
            .show()
    }

    fun detach() {
        job.cancel()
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

    enum class PermissionDecision {
        ALLOW,
        DENY,
        PROMPT,
    }

    companion object {
        private const val REQUEST_CODE_BASE = 2001

        fun mapContentPermissionType(permission: Int): SitePermissionType? = when (permission) {
            GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION ->
                SitePermissionType.NOTIFICATIONS
            GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION ->
                SitePermissionType.GEOLOCATION
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ->
                SitePermissionType.AUTOPLAY_AUDIBLE
            GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                SitePermissionType.AUTOPLAY_INAUDIBLE
            GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE ->
                SitePermissionType.PERSISTENT_STORAGE
            GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ->
                SitePermissionType.DRM
            GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS ->
                SitePermissionType.STORAGE_ACCESS
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS ->
                SitePermissionType.LOCAL_DEVICE
            GeckoSession.PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS ->
                SitePermissionType.LOCAL_NETWORK
            GeckoSession.PermissionDelegate.PERMISSION_XR ->
                SitePermissionType.XR
            else -> null
        }

        fun mapMediaPermissionTypes(
            video: MediaSource?,
            audio: MediaSource?,
        ): List<SitePermissionType> = buildList {
            if (video?.source == MediaSource.SOURCE_CAMERA) {
                add(SitePermissionType.CAMERA)
            }
            if (audio?.source == MediaSource.SOURCE_MICROPHONE) {
                add(SitePermissionType.MICROPHONE)
            }
        }

        suspend fun resolveContentDecision(
            origin: String,
            permissionType: SitePermissionType?,
            isPrivate: Boolean,
            preferences: CorsacPreferences,
            repository: SitePermissionRepository?,
        ): PermissionDecision {
            if (permissionType == null) return PermissionDecision.PROMPT
            val isAutoplay = permissionType == SitePermissionType.AUTOPLAY_AUDIBLE ||
                permissionType == SitePermissionType.AUTOPLAY_INAUDIBLE
            if (isAutoplay) {
                if (isPrivate) {
                    val privateOverride = repository?.getPrivateAutoplayPolicy(origin)
                    if (privateOverride != null) {
                        val allowed = if (permissionType == SitePermissionType.AUTOPLAY_AUDIBLE) {
                            privateOverride.audibleAllowed
                        } else {
                            privateOverride.inaudibleAllowed
                        }
                        return if (allowed) PermissionDecision.ALLOW else PermissionDecision.DENY
                    }
                } else if (repository != null) {
                    val saved = repository.isAllowed(origin, permissionType.dbKey)
                    if (saved != null) {
                        return if (saved) PermissionDecision.ALLOW else PermissionDecision.DENY
                    }
                }
                if (preferences.hasExplicitAutoplayPolicy()) {
                    val globalPolicy = preferences.autoplayPolicy
                    val allowed = if (permissionType == SitePermissionType.AUTOPLAY_AUDIBLE) {
                        globalPolicy.audibleAllowed
                    } else {
                        globalPolicy.inaudibleAllowed
                    }
                    return if (allowed) PermissionDecision.ALLOW else PermissionDecision.DENY
                }
            } else if (!isPrivate && repository != null) {
                val saved = repository.isAllowed(origin, permissionType.dbKey)
                if (saved != null) {
                    return if (saved) PermissionDecision.ALLOW else PermissionDecision.DENY
                }
            }
            return when (preferences.getSitePermissionPolicy(permissionType)) {
                SitePermissionPolicy.BLOCK -> PermissionDecision.DENY
                SitePermissionPolicy.ALLOW -> if (permissionType.allowSilentGlobalAllow) {
                    PermissionDecision.ALLOW
                } else {
                    PermissionDecision.PROMPT
                }
                SitePermissionPolicy.ASK -> PermissionDecision.PROMPT
            }
        }

        suspend fun resolveMediaDecision(
            origin: String,
            video: MediaSource?,
            audio: MediaSource?,
            isPrivate: Boolean,
            preferences: CorsacPreferences,
            repository: SitePermissionRepository?,
        ): PermissionDecision = resolveMediaTypesDecision(
            origin = origin,
            hardwareTypes = mapMediaPermissionTypes(video, audio),
            isScreenShare = video?.source == MediaSource.SOURCE_SCREEN,
            isPrivate = isPrivate,
            preferences = preferences,
            repository = repository,
        )

        suspend fun resolveMediaTypesDecision(
            origin: String,
            hardwareTypes: List<SitePermissionType>,
            isScreenShare: Boolean,
            isPrivate: Boolean,
            preferences: CorsacPreferences,
            repository: SitePermissionRepository?,
        ): PermissionDecision {
            if (hardwareTypes.isEmpty()) return PermissionDecision.PROMPT
            val decisions = hardwareTypes.map { type ->
                resolveContentDecision(
                    origin = origin,
                    permissionType = type,
                    isPrivate = isPrivate,
                    preferences = preferences,
                    repository = repository,
                )
            }
            if (decisions.any { it == PermissionDecision.DENY }) {
                return PermissionDecision.DENY
            }
            if (isScreenShare) {
                return PermissionDecision.PROMPT
            }
            return if (decisions.all { it == PermissionDecision.ALLOW }) {
                PermissionDecision.ALLOW
            } else {
                PermissionDecision.PROMPT
            }
        }

        suspend fun recordDecisionIfAllowed(
            origin: String,
            types: List<SitePermissionType>,
            allowed: Boolean,
            remember: Boolean,
            isPrivate: Boolean,
            repository: SitePermissionRepository?,
        ): Boolean {
            if (!remember || isPrivate || repository == null || types.isEmpty()) {
                return false
            }
            types.forEach { type ->
                repository.setPermission(origin, type.dbKey, allowed)
            }
            return true
        }
    }
}
