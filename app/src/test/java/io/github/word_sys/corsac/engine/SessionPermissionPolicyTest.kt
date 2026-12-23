// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.content.Context
import androidx.appcompat.widget.Toolbar
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.SessionPermissionDelegate.PermissionDecision
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.SitePermissionPolicy
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.PrivacySettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.SitePermissionsSettingsFragment
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SessionPermissionPolicyTest {
    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository
    private lateinit var prefs: CorsacPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        db = CorsacDatabase.createInMemory(context)
        repo = SitePermissionRepository(db.sitePermissionDao())
        prefs = CorsacPreferences(context)
    }

    @After
    fun tearDown() {
        db.close()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @Test
    fun notificationsDefaultToBlockSilently() = runBlocking {
        assertEquals(
            SitePermissionPolicy.BLOCK,
            prefs.getSitePermissionPolicy(SitePermissionType.NOTIFICATIONS),
        )
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin = "https://example.com",
                permissionType = SitePermissionType.NOTIFICATIONS,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin = "https://example.com",
                permissionType = SitePermissionType.NOTIFICATIONS,
                isPrivate = true,
                preferences = prefs,
                repository = repo,
            ),
        )
    }

    @Test
    fun savedPerSiteOverridesTakePrecedenceOverGlobalDefaults() = runBlocking {
        val origin = "https://example.com"
        repo.setPermission(origin, SitePermissionType.NOTIFICATIONS.dbKey, allowed = true)
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin = origin,
                permissionType = SitePermissionType.NOTIFICATIONS,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )

        prefs.setSitePermissionPolicy(SitePermissionType.GEOLOCATION, SitePermissionPolicy.ALLOW)
        repo.setPermission(origin, SitePermissionType.GEOLOCATION.dbKey, allowed = false)
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin = origin,
                permissionType = SitePermissionType.GEOLOCATION,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )

        repo.deletePermission(origin, SitePermissionType.GEOLOCATION.dbKey)
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveContentDecision(
                origin = origin,
                permissionType = SitePermissionType.GEOLOCATION,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )
    }

    @Test
    fun hardwarePermissionsClampSilentGlobalAllowAndDenyCombinedWhenEitherBlocked() = runBlocking {
        val origin = "https://meet.example"
        prefs.setSitePermissionPolicy(SitePermissionType.CAMERA, SitePermissionPolicy.ALLOW)
        assertEquals(
            SitePermissionPolicy.ASK,
            prefs.getSitePermissionPolicy(SitePermissionType.CAMERA),
        )
        assertEquals(
            PermissionDecision.PROMPT,
            SessionPermissionDelegate.resolveMediaTypesDecision(
                origin = origin,
                hardwareTypes = listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE),
                isScreenShare = false,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )

        prefs.setSitePermissionPolicy(SitePermissionType.MICROPHONE, SitePermissionPolicy.BLOCK)
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveMediaTypesDecision(
                origin = origin,
                hardwareTypes = listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE),
                isScreenShare = false,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )

        prefs.setSitePermissionPolicy(SitePermissionType.MICROPHONE, SitePermissionPolicy.ASK)
        repo.setPermission(origin, SitePermissionType.CAMERA.dbKey, allowed = true)
        repo.setPermission(origin, SitePermissionType.MICROPHONE.dbKey, allowed = true)
        assertEquals(
            PermissionDecision.ALLOW,
            SessionPermissionDelegate.resolveMediaTypesDecision(
                origin = origin,
                hardwareTypes = listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE),
                isScreenShare = false,
                isPrivate = false,
                preferences = prefs,
                repository = repo,
            ),
        )
    }

    @Test
    fun privateModeNeverPersistsAndIgnoresNormalModeOverrides() = runBlocking {
        val origin = "https://private.example"
        val persisted = SessionPermissionDelegate.recordDecisionIfAllowed(
            origin = origin,
            types = listOf(SitePermissionType.GEOLOCATION),
            allowed = true,
            remember = true,
            isPrivate = true,
            repository = repo,
        )
        assertFalse(persisted)
        assertTrue(repo.listAll().isEmpty())

        repo.setPermission(origin, SitePermissionType.NOTIFICATIONS.dbKey, allowed = true)
        assertEquals(
            PermissionDecision.DENY,
            SessionPermissionDelegate.resolveContentDecision(
                origin = origin,
                permissionType = SitePermissionType.NOTIFICATIONS,
                isPrivate = true,
                preferences = prefs,
                repository = repo,
            ),
        )
    }

    @Test
    fun settingsNavigationOpensSitePermissionsWithExpectedDefaults() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        val main = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as MainSettingsFragment
        main.findPreference<Preference>(MainSettingsFragment.KEY_PRIVACY)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val privacy = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        privacy.findPreference<Preference>("pref_screen_site_permissions")!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()

        val toolbar = activity.findViewById<Toolbar>(R.id.settings_toolbar)
        assertEquals(activity.getString(R.string.settings_site_permissions_title), toolbar.title.toString())

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as SitePermissionsSettingsFragment
        val notifications = fragment.findPreference<ListPreference>(SitePermissionType.NOTIFICATIONS.prefKey)
        val geolocation = fragment.findPreference<ListPreference>(SitePermissionType.GEOLOCATION.prefKey)
        val camera = fragment.findPreference<ListPreference>(SitePermissionType.CAMERA.prefKey)

        assertEquals("block", notifications?.value)
        assertEquals("ask", geolocation?.value)
        assertEquals("ask", camera?.value)
        assertEquals(2, camera?.entries?.size)

        controller.pause().stop().destroy()
    }
}
