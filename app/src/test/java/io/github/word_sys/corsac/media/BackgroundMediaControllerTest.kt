// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.media

import android.app.Notification
import android.content.Context
import android.content.Intent
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.settings.AppearanceSettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.MediaSession as GeckoMediaSession
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class BackgroundMediaControllerTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    private class FakeTransport : BackgroundMediaController.MediaTransport {
        var playCalls = 0
        var pauseCalls = 0
        var stopCalls = 0
        var nextCalls = 0
        var prevCalls = 0

        override fun play() {
            playCalls++
        }

        override fun pause() {
            pauseCalls++
        }

        override fun stop() {
            stopCalls++
        }

        override fun nextTrack() {
            nextCalls++
        }

        override fun previousTrack() {
            prevCalls++
        }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @After
    fun tearDown() {
        MediaActionReceiver.actionHandlerOverride = null
    }

    @Test
    fun mediaSessionTransitionsManagePlaybackPositionMetadataAndBackgroundKeepAlive() {
        var bgEnabled = true
        val controller = BackgroundMediaController(context) { bgEnabled }
        val transport = FakeTransport()

        assertNull(controller.keepAliveTabIdForBackground(bgEnabled))

        controller.onActivated(tabId = "tab-1", isPrivate = false, transport = transport)
        controller.onMetadata(
            tabId = "tab-1",
            isPrivate = false,
            title = "Symphony No. 9",
            artist = "Beethoven",
            album = "Classics",
        )
        controller.onFeatures(tabId = "tab-1", features = GeckoMediaSession.Feature.NEXT_TRACK)
        controller.onPlay(tabId = "tab-1", isPrivate = false, transport = transport)
        controller.onPositionState(
            tabId = "tab-1",
            durationSec = 180.5,
            positionSec = 42.25,
            playbackRate = 1.25,
        )

        val state = controller.activeState!!
        assertEquals(BackgroundMediaController.PlaybackState.PLAYING, state.playbackState)
        assertEquals("Symphony No. 9", state.title)
        assertEquals("Beethoven", state.artist)
        assertTrue(state.supportsNextTrack)
        assertEquals(180_500L, state.durationMs)
        assertEquals(42_250L, state.positionMs)
        assertEquals(1.25f, state.playbackRate, 0.01f)
        assertEquals("tab-1", controller.keepAliveTabIdForBackground(bgEnabled))
        assertTrue(controller.notificationPublished)
        val playingNotif = controller.lastPublishedNotification!!
        assertEquals(Notification.VISIBILITY_PUBLIC, playingNotif.visibility)
        assertEquals("Symphony No. 9", playingNotif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Beethoven", playingNotif.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(3, playingNotif.actions.size)

        controller.onPause(tabId = "tab-1")
        assertEquals(BackgroundMediaController.PlaybackState.PAUSED, controller.activeState!!.playbackState)
        assertNull(controller.keepAliveTabIdForBackground(bgEnabled))
        assertTrue(controller.notificationPublished)

        // Closing an unrelated tab must not clear the active media session.
        controller.onTabClosed("tab-other")
        assertNotNull(controller.activeState)

        controller.onDeactivated("tab-1")
        assertNull(controller.activeState)
        assertFalse(controller.notificationPublished)
    }

    @Test
    fun privateTabMetadataNeverLeaksTitleArtistOrAlbumAndUsesSecretVisibility() {
        val controller = BackgroundMediaController(context) { true }
        val transport = FakeTransport()

        controller.onActivated(tabId = "priv-1", isPrivate = true, transport = transport)
        controller.onMetadata(
            tabId = "priv-1",
            isPrivate = true,
            title = "Sensitive Podcast Title",
            artist = "Secret Host",
            album = "Private Feed",
        )
        controller.onPlay(tabId = "priv-1", isPrivate = true, transport = transport)

        val notification = controller.lastPublishedNotification!!
        val title = notification.extras.getString(Notification.EXTRA_TITLE).orEmpty()
        val text = notification.extras.getString(Notification.EXTRA_TEXT).orEmpty()
        assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
        assertEquals(context.getString(R.string.media_notification_private_title), title)
        assertEquals(context.getString(R.string.media_notification_private_artist), text)
        assertFalse(title.contains("Sensitive"))
        assertFalse(text.contains("Secret"))
        assertFalse(text.contains("Private Feed"))

        val resolved = BackgroundMediaController.resolveNotificationMetadata(
            state = controller.activeState!!,
            privateTitle = "Private",
            privateSubtitle = "Hidden",
            defaultTitle = "Playing",
        )
        assertEquals("Private", resolved.title)
        assertEquals("Hidden", resolved.subtitle)
        assertEquals(Notification.VISIBILITY_SECRET, resolved.visibility)
        controller.stopAll()
    }

    @Test
    fun mediaActionReceiverDispatchesPlayPauseNextAndCloseIntents() {
        val controller = BackgroundMediaController(context) { true }
        val transport = FakeTransport()
        controller.onActivated("tab-1", isPrivate = false, transport = transport)
        controller.onFeatures("tab-1", GeckoMediaSession.Feature.NEXT_TRACK)
        controller.onPlay("tab-1", isPrivate = false, transport = transport)

        val receiver = MediaActionReceiver()
        val dispatched = mutableListOf<String>()
        MediaActionReceiver.actionHandlerOverride = { action ->
            dispatched.add(action)
            controller.handleAction(action)
        }

        receiver.onReceive(context, Intent(MediaActionReceiver.ACTION_PAUSE))
        assertEquals(1, transport.pauseCalls)
        assertEquals(BackgroundMediaController.PlaybackState.PAUSED, controller.activeState!!.playbackState)

        receiver.onReceive(context, Intent(MediaActionReceiver.ACTION_PLAY))
        assertEquals(1, transport.playCalls)
        assertEquals(BackgroundMediaController.PlaybackState.PLAYING, controller.activeState!!.playbackState)

        receiver.onReceive(context, Intent(MediaActionReceiver.ACTION_NEXT))
        assertEquals(1, transport.nextCalls)

        receiver.onReceive(context, Intent(MediaActionReceiver.ACTION_TOGGLE))
        assertEquals(2, transport.pauseCalls)
        assertEquals(BackgroundMediaController.PlaybackState.PAUSED, controller.activeState!!.playbackState)

        receiver.onReceive(context, Intent(MediaActionReceiver.ACTION_CLOSE))
        assertEquals(1, transport.stopCalls)
        assertNull(controller.activeState)
        assertFalse(controller.notificationPublished)
        assertEquals(
            listOf(
                MediaActionReceiver.ACTION_PAUSE,
                MediaActionReceiver.ACTION_PLAY,
                MediaActionReceiver.ACTION_NEXT,
                MediaActionReceiver.ACTION_TOGGLE,
                MediaActionReceiver.ACTION_CLOSE,
            ),
            dispatched,
        )
    }

    @Test
    fun disablingBackgroundPlaybackPreferenceCancelsNotificationAndDisablesKeepAlive() {
        var bgEnabled = true
        val controller = BackgroundMediaController(context) { bgEnabled }
        val transport = FakeTransport()

        controller.onActivated("tab-1", isPrivate = false, transport = transport)
        controller.onPlay("tab-1", isPrivate = false, transport = transport)
        assertTrue(controller.notificationPublished)
        assertEquals("tab-1", controller.keepAliveTabIdForBackground(true))

        bgEnabled = false
        controller.onBackgroundPlaybackPreferenceChanged(false)
        assertFalse(controller.notificationPublished)
        assertNull(controller.keepAliveTabIdForBackground(false))
        // Does not forcibly stop active foreground playback.
        assertEquals(0, transport.stopCalls)
        assertEquals(BackgroundMediaController.PlaybackState.PLAYING, controller.activeState!!.playbackState)

        bgEnabled = true
        controller.onBackgroundPlaybackPreferenceChanged(true)
        assertTrue(controller.notificationPublished)
        assertEquals("tab-1", controller.keepAliveTabIdForBackground(true))
        controller.stopAll()
    }

    @Test
    fun appearanceSettingsDisplaysOptInBackgroundPlaybackDefaultOff() {
        val prefs = CorsacPreferences(context)
        assertFalse(prefs.backgroundMediaPlaybackEnabled)

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.openSubScreen(AppearanceSettingsFragment(), "Appearance")
            activity.supportFragmentManager.executePendingTransactions()
            val fragment = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as AppearanceSettingsFragment
            val toggle = fragment.findPreference<SwitchPreferenceCompat>(
                CorsacPreferences.KEY_BACKGROUND_MEDIA_PLAYBACK,
            )
            assertNotNull(toggle)
            assertFalse(toggle!!.isChecked)
            assertEquals(activity.getString(R.string.pref_background_media_title), toggle.title.toString())
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
