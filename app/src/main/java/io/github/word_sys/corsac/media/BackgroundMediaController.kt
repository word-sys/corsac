// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.media

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession as PlatformMediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.ui.BrowserActivity
import org.mozilla.geckoview.MediaSession as GeckoMediaSession

class BackgroundMediaController(
    context: Context,
    private val backgroundPlaybackEnabledProvider: () -> Boolean,
) {
    interface MediaTransport {
        fun play()
        fun pause()
        fun stop()
        fun nextTrack()
        fun previousTrack()
    }

    class GeckoMediaTransport(
        private val mediaSession: GeckoMediaSession,
    ) : MediaTransport {
        override fun play() {
            mediaSession.play()
        }

        override fun pause() {
            mediaSession.pause()
        }

        override fun stop() {
            mediaSession.stop()
        }

        override fun nextTrack() {
            mediaSession.nextTrack()
        }

        override fun previousTrack() {
            mediaSession.previousTrack()
        }
    }

    enum class PlaybackState {
        IDLE,
        PLAYING,
        PAUSED,
    }

    data class MediaState(
        val tabId: String,
        val isPrivate: Boolean,
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val playbackState: PlaybackState = PlaybackState.IDLE,
        val supportsNextTrack: Boolean = false,
        val durationMs: Long = 0L,
        val positionMs: Long = 0L,
        val playbackRate: Float = 1f,
    )

    data class PublicMetadata(
        val title: String,
        val subtitle: String,
        val visibility: Int,
    )

    private val appContext = context.applicationContext ?: context
    private var platformSession: PlatformMediaSession? = null
    private var activeTransport: MediaTransport? = null

    var activeState: MediaState? = null
        private set

    internal var lastPublishedNotification: Notification? = null
        private set

    internal var notificationPublished: Boolean = false
        private set

    fun createSessionListener(): CorsacSession.MediaSessionListener =
        object : CorsacSession.MediaSessionListener {
            override fun onMediaActivated(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
            ) {
                onActivated(tabId, isPrivate, GeckoMediaTransport(mediaSession))
            }

            override fun onMediaDeactivated(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
            ) {
                onDeactivated(tabId)
            }

            override fun onMediaMetadata(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
                metadata: GeckoMediaSession.Metadata,
            ) {
                onMetadata(
                    tabId = tabId,
                    isPrivate = isPrivate,
                    title = metadata.title,
                    artist = metadata.artist,
                    album = metadata.album,
                )
            }

            override fun onMediaFeatures(tabId: String, isPrivate: Boolean, features: Long) {
                onFeatures(tabId, features)
            }

            override fun onMediaPlay(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
            ) {
                onPlay(tabId, isPrivate, GeckoMediaTransport(mediaSession))
            }

            override fun onMediaPause(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
            ) {
                onPause(tabId)
            }

            override fun onMediaStop(
                tabId: String,
                isPrivate: Boolean,
                mediaSession: GeckoMediaSession,
            ) {
                onStop(tabId)
            }

            override fun onMediaPositionState(
                tabId: String,
                isPrivate: Boolean,
                state: GeckoMediaSession.PositionState,
            ) {
                onPositionState(
                    tabId = tabId,
                    durationSec = state.duration,
                    positionSec = state.position,
                    playbackRate = state.playbackRate,
                )
            }
        }

    fun onActivated(tabId: String, isPrivate: Boolean, transport: MediaTransport) {
        val current = activeState
        activeTransport = transport
        activeState = if (current != null && current.tabId == tabId) {
            current.copy(isPrivate = isPrivate)
        } else {
            MediaState(tabId = tabId, isPrivate = isPrivate)
        }
    }

    fun onMetadata(
        tabId: String,
        isPrivate: Boolean,
        title: String?,
        artist: String?,
        album: String?,
    ) {
        val current = activeState ?: MediaState(tabId = tabId, isPrivate = isPrivate)
        if (current.tabId != tabId) return
        activeState = current.copy(
            isPrivate = isPrivate,
            title = title.orEmpty(),
            artist = artist.orEmpty(),
            album = album.orEmpty(),
        )
        syncNotificationIfActive()
    }

    fun onFeatures(tabId: String, features: Long) {
        val current = activeState ?: return
        if (current.tabId != tabId) return
        val supportsNext = (features and GeckoMediaSession.Feature.NEXT_TRACK) != 0L
        activeState = current.copy(supportsNextTrack = supportsNext)
        syncNotificationIfActive()
    }

    fun onPlay(tabId: String, isPrivate: Boolean, transport: MediaTransport? = null) {
        if (transport != null) {
            activeTransport = transport
        }
        val current = activeState
        activeState = if (current != null && current.tabId == tabId) {
            current.copy(isPrivate = isPrivate, playbackState = PlaybackState.PLAYING)
        } else {
            MediaState(tabId = tabId, isPrivate = isPrivate, playbackState = PlaybackState.PLAYING)
        }
        syncNotificationIfActive()
    }

    fun onPause(tabId: String) {
        val current = activeState ?: return
        if (current.tabId != tabId) return
        activeState = current.copy(playbackState = PlaybackState.PAUSED)
        syncNotificationIfActive()
    }

    fun onPositionState(
        tabId: String,
        durationSec: Double,
        positionSec: Double,
        playbackRate: Double,
    ) {
        val current = activeState ?: return
        if (current.tabId != tabId) return
        val safeDurationMs = sanitizeSecondsToMs(durationSec)
        val safePositionMs = sanitizeSecondsToMs(positionSec)
        val safeRate = if (playbackRate.isFinite() && playbackRate >= 0.0) {
            playbackRate.toFloat()
        } else {
            1f
        }
        activeState = current.copy(
            durationMs = safeDurationMs,
            positionMs = safePositionMs,
            playbackRate = safeRate,
        )
        if (backgroundPlaybackEnabledProvider()) {
            updatePlatformSession(activeState!!)
        }
    }

    fun onStop(tabId: String) {
        clearIfMatching(tabId)
    }

    fun onDeactivated(tabId: String) {
        clearIfMatching(tabId)
    }

    fun onTabClosed(tabId: String) {
        clearIfMatching(tabId)
    }

    fun stopAll() {
        runCatching { activeTransport?.stop() }
        clearAll()
    }

    fun onBackgroundPlaybackPreferenceChanged(enabled: Boolean) {
        if (!enabled) {
            cancelNotificationAndReleaseSession()
        } else if (activeState?.playbackState == PlaybackState.PLAYING) {
            syncNotificationIfActive()
        }
    }

    fun keepAliveTabIdForBackground(backgroundPlaybackEnabled: Boolean): String? {
        if (!backgroundPlaybackEnabled) return null
        val state = activeState ?: return null
        return if (state.playbackState == PlaybackState.PLAYING) state.tabId else null
    }

    fun handleAction(action: String?): Boolean {
        val state = activeState ?: return false
        val transport = activeTransport ?: return false
        return when (action) {
            MediaActionReceiver.ACTION_PLAY -> {
                transport.play()
                activeState = state.copy(playbackState = PlaybackState.PLAYING)
                syncNotificationIfActive()
                true
            }
            MediaActionReceiver.ACTION_PAUSE -> {
                transport.pause()
                activeState = state.copy(playbackState = PlaybackState.PAUSED)
                syncNotificationIfActive()
                true
            }
            MediaActionReceiver.ACTION_TOGGLE -> {
                if (state.playbackState == PlaybackState.PLAYING) {
                    transport.pause()
                    activeState = state.copy(playbackState = PlaybackState.PAUSED)
                } else {
                    transport.play()
                    activeState = state.copy(playbackState = PlaybackState.PLAYING)
                }
                syncNotificationIfActive()
                true
            }
            MediaActionReceiver.ACTION_NEXT -> {
                transport.nextTrack()
                true
            }
            MediaActionReceiver.ACTION_CLOSE -> {
                transport.stop()
                clearAll()
                true
            }
            else -> false
        }
    }

    private fun clearIfMatching(tabId: String) {
        if (activeState?.tabId != tabId) return
        clearAll()
    }

    private fun clearAll() {
        activeTransport = null
        activeState = null
        cancelNotificationAndReleaseSession()
    }

    private fun syncNotificationIfActive() {
        val state = activeState ?: run {
            cancelNotificationAndReleaseSession()
            return
        }
        if (state.playbackState == PlaybackState.IDLE || !backgroundPlaybackEnabledProvider()) {
            cancelNotificationAndReleaseSession()
            return
        }
        val session = ensurePlatformSession()
        updatePlatformSession(state)
        val notification = buildNotification(state, session)
        lastPublishedNotification = notification
        notificationPublished = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()
        try {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun ensurePlatformSession(): PlatformMediaSession {
        platformSession?.let { return it }
        return PlatformMediaSession(appContext, MEDIA_SESSION_TAG).apply {
            setCallback(
                object : PlatformMediaSession.Callback() {
                    override fun onPlay() {
                        handleAction(MediaActionReceiver.ACTION_PLAY)
                    }

                    override fun onPause() {
                        handleAction(MediaActionReceiver.ACTION_PAUSE)
                    }

                    override fun onSkipToNext() {
                        handleAction(MediaActionReceiver.ACTION_NEXT)
                    }

                    override fun onStop() {
                        handleAction(MediaActionReceiver.ACTION_CLOSE)
                    }
                },
            )
            isActive = true
            platformSession = this
        }
    }

    private fun updatePlatformSession(state: MediaState) {
        val session = platformSession ?: return
        val metadata = resolveNotificationMetadata(
            state = state,
            privateTitle = appContext.getString(R.string.media_notification_private_title),
            privateSubtitle = appContext.getString(R.string.media_notification_private_artist),
            defaultTitle = appContext.getString(R.string.media_notification_default_title),
        )
        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, metadata.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, metadata.subtitle)
        if (!state.isPrivate && state.durationMs > 0L) {
            metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
        }
        session.setMetadata(metaBuilder.build())

        var actions = PlatformPlaybackState.ACTION_PLAY_PAUSE or PlatformPlaybackState.ACTION_STOP
        actions = actions or if (state.playbackState == PlaybackState.PLAYING) {
            PlatformPlaybackState.ACTION_PAUSE
        } else {
            PlatformPlaybackState.ACTION_PLAY
        }
        if (state.supportsNextTrack) {
            actions = actions or PlatformPlaybackState.ACTION_SKIP_TO_NEXT
        }
        val platformState = if (state.playbackState == PlaybackState.PLAYING) {
            PlatformPlaybackState.STATE_PLAYING
        } else {
            PlatformPlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlatformPlaybackState.Builder()
                .setActions(actions)
                .setState(platformState, state.positionMs, state.playbackRate)
                .build(),
        )
        session.isActive = true
    }

    private fun buildNotification(
        state: MediaState,
        session: PlatformMediaSession,
    ): Notification {
        val metadata = resolveNotificationMetadata(
            state = state,
            privateTitle = appContext.getString(R.string.media_notification_private_title),
            privateSubtitle = appContext.getString(R.string.media_notification_private_artist),
            defaultTitle = appContext.getString(R.string.media_notification_default_title),
        )
        val isPlaying = state.playbackState == PlaybackState.PLAYING

        val contentIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_OPEN_APP,
            Intent(appContext, BrowserActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appContext)
        }
        builder
            .setSmallIcon(if (isPlaying) R.drawable.ic_media_play else R.drawable.ic_media_pause)
            .setContentTitle(metadata.title)
            .setContentText(metadata.subtitle)
            .setContentIntent(contentIntent)
            .setVisibility(metadata.visibility)
            .setOngoing(isPlaying)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)

        val compactIndices = ArrayList<Int>(3)
        var actionIndex = 0
        val toggleAction = if (isPlaying) {
            action(
                iconRes = R.drawable.ic_media_pause,
                title = appContext.getString(R.string.media_action_pause),
                action = MediaActionReceiver.ACTION_PAUSE,
                requestCode = REQUEST_CODE_PAUSE,
            )
        } else {
            action(
                iconRes = R.drawable.ic_media_play,
                title = appContext.getString(R.string.media_action_play),
                action = MediaActionReceiver.ACTION_PLAY,
                requestCode = REQUEST_CODE_PLAY,
            )
        }
        builder.addAction(toggleAction)
        compactIndices.add(actionIndex++)

        if (state.supportsNextTrack) {
            builder.addAction(
                action(
                    iconRes = R.drawable.ic_media_next,
                    title = appContext.getString(R.string.media_action_next),
                    action = MediaActionReceiver.ACTION_NEXT,
                    requestCode = REQUEST_CODE_NEXT,
                ),
            )
            compactIndices.add(actionIndex++)
        }

        builder.addAction(
            action(
                iconRes = R.drawable.ic_close,
                title = appContext.getString(R.string.media_action_close),
                action = MediaActionReceiver.ACTION_CLOSE,
                requestCode = REQUEST_CODE_CLOSE,
            ),
        )
        compactIndices.add(actionIndex)

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(session.sessionToken)
            .setShowActionsInCompactView(*compactIndices.toIntArray())
        builder.setStyle(mediaStyle)
        return builder.build()
    }

    private fun action(
        iconRes: Int,
        title: CharSequence,
        action: String,
        requestCode: Int,
    ): Notification.Action {
        val intent = Intent(appContext, MediaActionReceiver::class.java).apply {
            this.action = action
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(
            Icon.createWithResource(appContext, iconRes),
            title,
            pendingIntent,
        ).build()
    }

    private fun cancelNotificationAndReleaseSession() {
        NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
        notificationPublished = false
        lastPublishedNotification = null
        platformSession?.let { session ->
            runCatching {
                session.isActive = false
                session.release()
            }
        }
        platformSession = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.media_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "corsac_media_playback"
        const val NOTIFICATION_ID = 1002
        private const val MEDIA_SESSION_TAG = "corsac-media"
        private const val REQUEST_CODE_OPEN_APP = 2001
        private const val REQUEST_CODE_PLAY = 2002
        private const val REQUEST_CODE_PAUSE = 2003
        private const val REQUEST_CODE_NEXT = 2004
        private const val REQUEST_CODE_CLOSE = 2005

        fun resolveNotificationMetadata(
            state: MediaState,
            privateTitle: String,
            privateSubtitle: String,
            defaultTitle: String,
        ): PublicMetadata {
            if (state.isPrivate) {
                return PublicMetadata(
                    title = privateTitle,
                    subtitle = privateSubtitle,
                    visibility = Notification.VISIBILITY_SECRET,
                )
            }
            val title = state.title.trim().ifEmpty { defaultTitle }
            val subtitle = state.artist.trim().ifEmpty { state.album.trim() }
            return PublicMetadata(
                title = title,
                subtitle = subtitle,
                visibility = Notification.VISIBILITY_PUBLIC,
            )
        }

        internal fun sanitizeSecondsToMs(seconds: Double): Long {
            if (!seconds.isFinite() || seconds <= 0.0) return 0L
            return (seconds * 1000.0).toLong().coerceAtLeast(0L)
        }
    }
}
