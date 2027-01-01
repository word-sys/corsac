// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.SessionPermissionDelegate.PermissionDecision
import io.github.word_sys.corsac.storage.AutoplayPolicy
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePermissionPolicy
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.PrivacySettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import java.util.Arrays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class AutoplayPolicyTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository
    private lateinit var prefs: CorsacPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined)
        prefs = CorsacPreferences(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun globalAutoplayPolicyDefaultsToBlockAudioAndResolvesAllThreeModes() = runBlocking {
        val origin = "https://video.example"
        assertEquals(AutoplayPolicy.BLOCK_AUDIO, prefs.autoplayPolicy)
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )

        prefs.autoplayPolicy = AutoplayPolicy.ALLOW
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )

        prefs.autoplayPolicy = AutoplayPolicy.BLOCK_AUDIO_AND_VIDEO
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )

        // Directly setting a granular permission clears explicit coarse autoplay mode.
        prefs.setSitePermissionPolicy(SitePermissionType.AUTOPLAY_AUDIBLE, SitePermissionPolicy.ASK)
        assertEquals(
            PermissionDecision.PROMPT,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
    }

    @Test
    fun perOriginOverrideTakesPrecedenceOverGlobalDefaultAndResetsCleanly() = runBlocking {
        val origin = "https://music.example"
        prefs.autoplayPolicy = AutoplayPolicy.BLOCK_AUDIO_AND_VIDEO

        repo.setAutoplayPolicy(origin, AutoplayPolicy.ALLOW, isPrivate = false)
        assertEquals(AutoplayPolicy.ALLOW, repo.getCachedAutoplayPolicy(origin, isPrivate = false))
        assertEquals(AutoplayPolicy.ALLOW, repo.getAutoplayPolicy(origin, isPrivate = false))
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )

        repo.setAutoplayPolicy(origin, AutoplayPolicy.BLOCK_AUDIO, isPrivate = false)
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )

        repo.setAutoplayPolicy(origin, null, isPrivate = false)
        assertNull(repo.getCachedAutoplayPolicy(origin, isPrivate = false))
        assertNull(repo.getAutoplayPolicy(origin, isPrivate = false))
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_INAUDIBLE, false, prefs, repo,
            ),
        )
    }

    @Test
    fun privateBrowsingAutoplayOverridesAreSessionOnlyAndIsolatedFromNormalMode() = runBlocking {
        val origin = "https://private-video.example"
        prefs.autoplayPolicy = AutoplayPolicy.BLOCK_AUDIO

        repo.setAutoplayPolicy(origin, AutoplayPolicy.ALLOW, isPrivate = true)
        assertTrue(repo.listAll().isEmpty())
        assertNull(repo.getCachedAutoplayPolicy(origin, isPrivate = false))
        assertEquals(AutoplayPolicy.ALLOW, repo.getCachedAutoplayPolicy(origin, isPrivate = true))
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, true, prefs, repo,
            ),
        )
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, false, prefs, repo,
            ),
        )

        repo.clearPrivateAutoplayPolicies()
        assertNull(repo.getCachedAutoplayPolicy(origin, isPrivate = true))
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin, SitePermissionType.AUTOPLAY_AUDIBLE, true, prefs, repo,
            ),
        )
    }

    @Test
    fun securityInfoDialogDisplaysAndDispatchesPerSiteAutoplayPicker() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).create()
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.start().resume()
        try {
            val recorded = mutableListOf<AutoplayPolicy?>()
            val dialog = SecurityInfoDialog.show(
                activity = activity,
                state = TabState(tabId = "t1", url = "https://media.example/watch"),
                trackingProtectionEnabled = true,
                onToggleTrackingProtection = {},
                onClearSiteData = {},
                permissionRepository = repo,
                mainDispatcher = Dispatchers.Unconfined,
                defaultAutoplayPolicy = AutoplayPolicy.BLOCK_AUDIO,
                autoplayOverride = null,
                onAutoplayPolicyChanged = { recorded.add(it) },
            )!!
            val row = dialog.findViewById<android.view.View>(R.id.security_autoplay_row)!!
            val selector = dialog.findViewById<android.widget.TextView>(R.id.security_autoplay_selector)!!
            assertEquals(android.view.View.VISIBLE, row.visibility)
            assertEquals("Default (Block Audio)", selector.text.toString())

            selector.performClick()
            val picker = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertNotNull(picker)
            // Index 3 = Block Audio & Video
            picker.listView.performItemClick(null, 3, 3L)
            assertEquals(listOf<AutoplayPolicy?>(AutoplayPolicy.BLOCK_AUDIO_AND_VIDEO), recorded)
            assertEquals("Block Audio & Video", selector.text.toString())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun privacySettingsAndBackupSyncGlobalAutoplayPolicy() = runBlocking {
        val settingsController = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        try {
            val activity = settingsController.get()
            val main = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as MainSettingsFragment
            main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
            activity.supportFragmentManager.executePendingTransactions()
            val privacy = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
            val autoplayPref = privacy.findPreference<ListPreference>(CorsacPreferences.KEY_AUTOPLAY_POLICY)
            assertNotNull(autoplayPref)
            assertEquals("block_audio", autoplayPref!!.value)
            assertTrue(autoplayPref.callChangeListener("block_all"))
            assertEquals(AutoplayPolicy.BLOCK_AUDIO_AND_VIDEO, prefs.autoplayPolicy)
        } finally {
            settingsController.pause().stop().destroy()
        }

        val backupRepo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = repo,
            searchEngineStore = SearchEngineStore(context),
            containerStore = ContainerStore(context),
            preferences = prefs,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val pass = "autoplay-backup-pass".toCharArray()
        val envelope = backupRepo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)
        prefs.autoplayPolicy = AutoplayPolicy.ALLOW
        backupRepo.importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')
        assertEquals(AutoplayPolicy.BLOCK_AUDIO_AND_VIDEO, prefs.autoplayPolicy)
    }
}
