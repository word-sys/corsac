// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentPreset
import io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentSelection
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class SitePreferencesAndClearDataTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository
    private lateinit var store: SitePreferencesStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        val directExecutor = Executor { it.run() }
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        repo = SitePermissionRepository(db.sitePermissionDao(), ioDispatcher = Dispatchers.Unconfined)
        store = SitePreferencesStore(repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun normalZoomAndUserAgentPersistInSitePermissionsAndResetToDefault(): Unit = runBlocking {
        assertEquals(100, store.getZoomPercent("https://example.com/page", isPrivate = false))
        assertTrue(store.getUserAgentSelection("https://example.com/page", isPrivate = false).isDefault)

        assertEquals(130, store.setZoomPercent("https://example.com/page", 130, isPrivate = false))
        assertEquals(
            UserAgentPreset.CHROME_ANDROID,
            store.setUserAgentSelection(
                "https://example.com/page",
                UserAgentSelection(UserAgentPreset.CHROME_ANDROID),
                isPrivate = false,
            ).preset,
        )
        assertEquals(2, repo.listForOrigin("https://example.com").size)

        val reloaded = SitePreferencesStore(repo)
        reloaded.preload()
        assertEquals(130, reloaded.getZoomPercent("https://example.com/other", isPrivate = false))
        assertEquals(
            UserAgentPreset.CHROME_ANDROID.userAgent,
            reloaded.getEffectiveUserAgent("https://example.com/other", isPrivate = false),
        )

        // Custom UA sanitizes control characters and persists.
        val custom = reloaded.setUserAgentSelection(
            "https://custom.example",
            UserAgentSelection(UserAgentPreset.CUSTOM, "MyBrowser/1.0\r\nExtra"),
            isPrivate = false,
        )
        assertEquals("MyBrowser/1.0  Extra", custom.effectiveUserAgent())

        // Resetting deletes the site_permissions rows cleanly.
        reloaded.setZoomPercent("https://example.com", 100, isPrivate = false)
        reloaded.setUserAgentSelection(
            "https://example.com",
            UserAgentSelection(UserAgentPreset.DEFAULT),
            isPrivate = false,
        )
        assertTrue(repo.listForOrigin("https://example.com").isEmpty())
    }

    @Test
    fun privateBrowsingZoomAndUserAgentStayInMemoryAndNeverTouchRoom(): Unit = runBlocking {
        store.setZoomPercent("https://normal.example", 140, isPrivate = false)
        store.setUserAgentSelection(
            "https://normal.example",
            UserAgentSelection(UserAgentPreset.SAFARI_IOS),
            isPrivate = false,
        )

        // Private mode starts clean and does not inherit normal overrides.
        assertEquals(100, store.getZoomPercent("https://normal.example", isPrivate = true))
        assertTrue(store.getUserAgentSelection("https://normal.example", isPrivate = true).isDefault)

        store.setZoomPercent("https://secret.example", 160, isPrivate = true)
        store.setUserAgentSelection(
            "https://secret.example",
            UserAgentSelection(UserAgentPreset.DESKTOP_LINUX),
            isPrivate = true,
        )
        assertEquals(160, store.getZoomPercent("https://secret.example", isPrivate = true))
        assertEquals(100, store.getZoomPercent("https://secret.example", isPrivate = false))
        assertEquals(
            UserAgentPreset.DESKTOP_LINUX.userAgent,
            store.getEffectiveUserAgent("https://secret.example", isPrivate = true),
        )
        assertNull(store.getEffectiveUserAgent("https://secret.example", isPrivate = false))
        assertTrue(repo.listForOrigin("https://secret.example").isEmpty())

        store.clearPrivate()
        assertEquals(100, store.getZoomPercent("https://secret.example", isPrivate = true))
        assertNull(store.getEffectiveUserAgent("https://secret.example", isPrivate = true))
        assertEquals(140, store.getZoomPercent("https://normal.example", isPrivate = false))
    }

    @Test
    fun clearHostRemovesOnlyTargetHostSitePreferencesAndData(): Unit = runBlocking {
        store.setZoomPercent("https://example.com", 120, isPrivate = false)
        store.setUserAgentSelection(
            "https://example.com:8443",
            UserAgentSelection(UserAgentPreset.DESKTOP_LINUX),
            isPrivate = false,
        )
        store.setZoomPercent("https://other.example", 150, isPrivate = false)

        repo.deleteForHost("example.com")
        store.clearHost("example.com")

        assertEquals(100, store.getZoomPercent("https://example.com", isPrivate = false))
        assertNull(store.getEffectiveUserAgent("https://example.com:8443", isPrivate = false))
        assertTrue(repo.listForOrigin("https://example.com").isEmpty())
        assertTrue(repo.listForOrigin("https://example.com:8443").isEmpty())
        assertEquals(150, store.getZoomPercent("https://other.example", isPrivate = false))
        assertEquals(1, repo.listForOrigin("https://other.example").size)
    }

    @Test
    fun securityInfoDialogExposesZoomUaControlsAndGuardsClearSiteData(): Unit = runBlocking {
        store.setZoomPercent("https://example.com", 120, isPrivate = false)
        store.setUserAgentSelection(
            "https://example.com",
            UserAgentSelection(UserAgentPreset.CHROME_ANDROID),
            isPrivate = false,
        )

        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val zoomChanges = mutableListOf<Int>()
            val clearedHosts = mutableListOf<String>()
            val normalDialog = SecurityInfoDialog.show(
                activity = activity,
                state = TabState(tabId = "1", url = "https://example.com/article", isSecure = true),
                trackingProtectionEnabled = true,
                onToggleTrackingProtection = {},
                onClearSiteData = { clearedHosts.add(it) },
                permissionRepository = repo,
                mainDispatcher = Dispatchers.Unconfined,
                zoomPercent = 100,
                onZoomChanged = { zoomChanges.add(it) },
                userAgentSelection = UserAgentSelection(UserAgentPreset.DEFAULT),
                onUserAgentChanged = {},
            )!!
            ShadowLooper.idleMainLooper()

            assertEquals(View.VISIBLE, normalDialog.findViewById<View>(R.id.security_zoom_row)!!.visibility)
            assertEquals(View.VISIBLE, normalDialog.findViewById<View>(R.id.security_ua_row)!!.visibility)
            assertEquals(View.VISIBLE, normalDialog.findViewById<View>(R.id.security_clear_site_data)!!.visibility)
            assertEquals(View.GONE, normalDialog.findViewById<View>(R.id.security_permissions_section)!!.visibility)
            assertEquals(0, normalDialog.findViewById<LinearLayout>(R.id.security_permissions_list)!!.childCount)

            val zoomValue = normalDialog.findViewById<TextView>(R.id.security_zoom_value)!!
            assertEquals("100%", zoomValue.text.toString())
            normalDialog.findViewById<View>(R.id.security_zoom_increase)!!.performClick()
            assertEquals("110%", zoomValue.text.toString())
            normalDialog.findViewById<View>(R.id.security_zoom_decrease)!!.performClick()
            assertEquals("100%", zoomValue.text.toString())
            normalDialog.findViewById<View>(R.id.security_zoom_increase)!!.performClick()
            normalDialog.findViewById<View>(R.id.security_zoom_reset)!!.performClick()
            assertEquals("100%", zoomValue.text.toString())
            assertEquals(listOf(110, 100, 110, 100), zoomChanges)

            // Clear data requires confirmation before invoking callback.
            normalDialog.findViewById<Button>(R.id.security_clear_site_data)!!.performClick()
            assertFalse(normalDialog.isShowing)
            assertTrue(clearedHosts.isEmpty())
            val confirmDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            confirmDialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            ShadowLooper.idleMainLooper()
            assertTrue(clearedHosts.isEmpty())

            val normalDialog2 = SecurityInfoDialog.show(
                activity = activity,
                state = TabState(tabId = "2", url = "https://example.com/article", isSecure = true),
                trackingProtectionEnabled = true,
                onToggleTrackingProtection = {},
                onClearSiteData = { clearedHosts.add(it) },
                permissionRepository = repo,
                mainDispatcher = Dispatchers.Unconfined,
            )!!
            normalDialog2.findViewById<Button>(R.id.security_clear_site_data)!!.performClick()
            val confirmDialog2 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            confirmDialog2.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            ShadowLooper.idleMainLooper()
            assertEquals(listOf("example.com"), clearedHosts)

            // Private mode hides Clear data for this site while keeping Zoom & UA controls.
            val privateDialog = SecurityInfoDialog.show(
                activity = activity,
                state = TabState(tabId = "3", url = "https://example.com", isSecure = true, isPrivate = true),
                trackingProtectionEnabled = true,
                onToggleTrackingProtection = {},
                onClearSiteData = { clearedHosts.add(it) },
                permissionRepository = repo,
                mainDispatcher = Dispatchers.Unconfined,
                zoomPercent = 100,
                onZoomChanged = {},
                userAgentSelection = UserAgentSelection(UserAgentPreset.DEFAULT),
                onUserAgentChanged = {},
            )!!
            assertEquals(View.GONE, privateDialog.findViewById<View>(R.id.security_clear_site_data)!!.visibility)
            assertEquals(View.VISIBLE, privateDialog.findViewById<View>(R.id.security_zoom_row)!!.visibility)
            assertEquals(View.VISIBLE, privateDialog.findViewById<View>(R.id.security_ua_row)!!.visibility)
            privateDialog.dismiss()

            val session = CorsacSession(tabId = "ua-test")
            assertNull(session.userAgentOverride())
            session.setUserAgentOverride(UserAgentPreset.DESKTOP_LINUX.userAgent)
            assertEquals(UserAgentPreset.DESKTOP_LINUX.userAgent, session.userAgentOverride())
            session.setUserAgentOverride(null)
            assertNull(session.userAgentOverride())

            assertEquals(
                1.0f,
                GeckoRuntimeManager.computeEffectiveFontScale(100, false, 1.0f, 1.2f),
                0.001f,
            )
            assertEquals(
                1.3f,
                GeckoRuntimeManager.computeEffectiveFontScale(130, false, 1.0f, 1.2f),
                0.001f,
            )
            assertEquals(
                1.44f,
                GeckoRuntimeManager.computeEffectiveFontScale(120, true, 1.0f, 1.2f),
                0.001f,
            )
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
