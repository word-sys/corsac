// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import java.util.Arrays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class FullscreenPictureInPictureTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun eligibilityReturnsFalseBelowApi26() {
        for (sdk in listOf(23, 24, 25)) {
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
        }
    }

    @Test
    fun eligibilityEnforcesAllGuardsOnApi26AndAbove() {
        for (sdk in listOf(26, 35)) {
            assertTrue(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = false,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = false,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = false,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = false,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = true,
                    isActivityFinishingOrDestroyed = false,
                ),
            )
            assertFalse(
                FullscreenManager.isPictureInPictureEligible(
                    sdkInt = sdk,
                    hasSystemPipFeature = true,
                    pipEnabledByUser = true,
                    isFullscreen = true,
                    isPlayingMedia = true,
                    isAlreadyInPip = false,
                    isActivityFinishingOrDestroyed = true,
                ),
            )
        }
    }

    @Test
    fun tryEnterPictureInPictureIsSafeNoOpOnApi23() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
        try {
            val activity = controller.get()
            val toolbar = FrameLayout(activity)
            val manager = FullscreenManager(activity) { toolbar }

            manager.onFullScreenChanged(true)
            assertTrue(manager.isFullscreen)
            assertEquals(View.GONE, toolbar.visibility)

            assertFalse(manager.tryEnterPictureInPicture(pipEnabledByUser = true, isPlayingMedia = true))
            assertFalse(manager.isInPictureInPicture)
            manager.detach()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun pipModeChangeHidesAndRestoresToolbarChromeCleanly() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
        try {
            val activity = controller.get()
            val toolbar = FrameLayout(activity).apply { visibility = View.VISIBLE }
            val manager = FullscreenManager(activity) { toolbar }

            // Enter fullscreen then enter PiP; exiting fullscreen during PiP keeps chrome hidden.
            manager.onFullScreenChanged(true)
            assertEquals(View.GONE, toolbar.visibility)
            manager.onPictureInPictureModeChanged(true)
            assertTrue(manager.isInPictureInPicture)
            assertEquals(View.GONE, toolbar.visibility)

            manager.onFullScreenChanged(false)
            assertFalse(manager.isFullscreen)
            assertEquals(View.GONE, toolbar.visibility)

            manager.onPictureInPictureModeChanged(false)
            assertFalse(manager.isInPictureInPicture)
            assertEquals(View.VISIBLE, toolbar.visibility)

            // Exiting PiP while still in fullscreen keeps chrome hidden.
            manager.onFullScreenChanged(true)
            manager.onPictureInPictureModeChanged(true)
            manager.onPictureInPictureModeChanged(false)
            assertTrue(manager.isFullscreen)
            assertEquals(View.GONE, toolbar.visibility)

            manager.detach()
            assertEquals(View.VISIBLE, toolbar.visibility)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun appearanceSettingsHidesPipToggleOnApi23AndBackupRoundTripsPref() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = CorsacPreferences(context)
        assertTrue(prefs.pictureInPictureEnabled)

        val settingsController = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            val activity = settingsController.get()
            val main = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as MainSettingsFragment
            main.findPreference<Preference>(MainSettingsFragment.KEY_APPEARANCE)!!.performClick()
            activity.supportFragmentManager.executePendingTransactions()
            val appearance = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as io.github.word_sys.corsac.ui.settings.AppearanceSettingsFragment
            val pipPref = appearance.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_PICTURE_IN_PICTURE)
            assertNotNull(pipPref)
            assertFalse(pipPref!!.isVisible)
        } finally {
            settingsController.pause().stop().destroy()
        }

        prefs.pictureInPictureEnabled = false
        val db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = BackupRepository(
                bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
                sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
                searchEngineStore = SearchEngineStore(context),
                containerStore = ContainerStore(context),
                preferences = prefs,
                ioDispatcher = Dispatchers.Unconfined,
            )
            val pass = "pip-backup-pass".toCharArray()
            val envelope = repo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)
            prefs.pictureInPictureEnabled = true
            repo.importEncrypted(envelope, pass)
            Arrays.fill(pass, '\u0000')
            assertFalse(prefs.pictureInPictureEnabled)
        } finally {
            db.close()
        }
    }
}
