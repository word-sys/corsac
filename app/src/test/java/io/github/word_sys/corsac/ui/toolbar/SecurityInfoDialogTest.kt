// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.app.Application
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.SiteJavaScriptStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SecurityInfoDialogTest {
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        val directExecutor = Executor { it.run() }
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        repo = SitePermissionRepository(db.sitePermissionDao(), ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun displaysOverridesTogglesAndResetsPermission(): Unit = runBlocking {
        repo.setPermission("https://example.com", SitePermissionType.NOTIFICATIONS.dbKey, allowed = true)

        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        val dialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "1", url = "https://example.com/article", isSecure = true),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
        )
        assertNotNull(dialog)
        ShadowLooper.idleMainLooper()

        val section = dialog!!.findViewById<LinearLayout>(R.id.security_permissions_section)!!
        val list = dialog.findViewById<LinearLayout>(R.id.security_permissions_list)!!
        assertEquals(View.VISIBLE, section.visibility)
        assertEquals(1, list.childCount)

        val row = list.getChildAt(0)
        assertEquals("Notifications", row.findViewById<TextView>(R.id.security_perm_name).text.toString())
        assertEquals("Allowed", row.findViewById<TextView>(R.id.security_perm_state).text.toString())
        assertEquals("Block", row.findViewById<TextView>(R.id.security_perm_toggle).text.toString())

        row.findViewById<TextView>(R.id.security_perm_toggle).performClick()
        ShadowLooper.idleMainLooper()
        assertEquals(false, repo.isAllowed("https://example.com", SitePermissionType.NOTIFICATIONS.dbKey))
        val updatedRow = list.getChildAt(0)
        assertEquals("Blocked", updatedRow.findViewById<TextView>(R.id.security_perm_state).text.toString())
        assertEquals("Allow", updatedRow.findViewById<TextView>(R.id.security_perm_toggle).text.toString())

        updatedRow.findViewById<TextView>(R.id.security_perm_reset).performClick()
        ShadowLooper.idleMainLooper()
        assertNull(repo.isAllowed("https://example.com", SitePermissionType.NOTIFICATIONS.dbKey))
        assertEquals(View.GONE, section.visibility)

        dialog.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun hidesPermissionsSectionInPrivateModeEvenWithSavedOverrides(): Unit = runBlocking {
        repo.setPermission("https://example.com", SitePermissionType.NOTIFICATIONS.dbKey, allowed = true)

        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        val dialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "2", url = "https://example.com", isSecure = true, isPrivate = true),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(View.GONE, dialog!!.findViewById<View>(R.id.security_permissions_section)!!.visibility)

        dialog.dismiss()
        controller.pause().stop().destroy()
    }

    @Test
    fun hidesPermissionsSectionWhenNoOverridesOrLocalPage() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        val webDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "3", url = "https://clean.example", isSecure = true),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(View.GONE, webDialog!!.findViewById<View>(R.id.security_permissions_section)!!.visibility)
        webDialog.dismiss()

        val homeDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "4", url = "about:home", isSecure = false),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(View.GONE, homeDialog!!.findViewById<View>(R.id.security_permissions_section)!!.visibility)
        homeDialog.dismiss()

        controller.pause().stop().destroy()
    }

    @Test
    fun resolveHttpsOnlyUiStateCoversModesAndTabStates() {
        val httpNormal = TabState(tabId = "1", url = "http://router.lan/", isSecure = false, isPrivate = false)
        val httpPrivate = httpNormal.copy(isPrivate = true)
        val httpsNormal = httpNormal.copy(url = "https://example.com", isSecure = true)
        val blockedPrivate = httpPrivate.copy(isHttpsOnlyBlocked = true)

        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.NONE,
            SecurityInfoDialog.resolveHttpsOnlyUiState(httpNormal, CorsacPreferences.HTTPS_ONLY_OFF),
        )
        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.NONE,
            SecurityInfoDialog.resolveHttpsOnlyUiState(httpNormal, CorsacPreferences.HTTPS_ONLY_PRIVATE),
        )
        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.BYPASSED,
            SecurityInfoDialog.resolveHttpsOnlyUiState(httpPrivate, CorsacPreferences.HTTPS_ONLY_PRIVATE),
        )
        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.BYPASSED,
            SecurityInfoDialog.resolveHttpsOnlyUiState(httpNormal, CorsacPreferences.HTTPS_ONLY_ALWAYS),
        )
        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.NONE,
            SecurityInfoDialog.resolveHttpsOnlyUiState(httpsNormal, CorsacPreferences.HTTPS_ONLY_ALWAYS),
        )
        assertEquals(
            SecurityInfoDialog.HttpsOnlyUiState.BLOCKED,
            SecurityInfoDialog.resolveHttpsOnlyUiState(blockedPrivate, CorsacPreferences.HTTPS_ONLY_PRIVATE),
        )
    }

    @Test
    fun showsHttpsOnlyBypassAndReenableActionInNormalAndPrivateTabs() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        var revokedHost: String? = null
        val normalDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "1", url = "http://router.lan/", isSecure = false, isPrivate = false),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS,
            onRevokeHttpsOnlyBypass = { host -> revokedHost = host },
        )!!
        assertEquals(View.VISIBLE, normalDialog.findViewById<View>(R.id.security_https_only_section)!!.visibility)
        assertEquals(
            activity.getString(R.string.security_https_only_bypassed_session),
            normalDialog.findViewById<TextView>(R.id.security_https_only_status)!!.text.toString(),
        )
        val reenableBtn = normalDialog.findViewById<Button>(R.id.security_https_only_reenable)!!
        assertEquals(View.VISIBLE, reenableBtn.visibility)
        reenableBtn.performClick()
        assertEquals("router.lan", revokedHost)

        val privateDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "2", url = "http://secret.lan/", isSecure = false, isPrivate = true),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_PRIVATE,
            onRevokeHttpsOnlyBypass = {},
        )!!
        assertEquals(
            activity.getString(R.string.security_https_only_bypassed_private),
            privateDialog.findViewById<TextView>(R.id.security_https_only_status)!!.text.toString(),
        )
        privateDialog.dismiss()

        val blockedDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(
                tabId = "3",
                url = "http://blocked.lan/",
                isSecure = false,
                isPrivate = true,
                isHttpsOnlyBlocked = true,
            ),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
            httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_PRIVATE,
            onRevokeHttpsOnlyBypass = {},
        )!!
        assertEquals(View.VISIBLE, blockedDialog.findViewById<View>(R.id.security_https_only_section)!!.visibility)
        assertEquals(
            activity.getString(R.string.security_status_https_only_blocked),
            blockedDialog.findViewById<TextView>(R.id.security_status_text)!!.text.toString(),
        )
        assertEquals(View.GONE, blockedDialog.findViewById<View>(R.id.security_https_only_reenable)!!.visibility)
        blockedDialog.dismiss()

        controller.pause().stop().destroy()
    }

    @Test
    fun javascriptSwitchTogglesAndDeduplicatesFromPermissionsList(): Unit = runBlocking {
        repo.setPermission(
            "https://example.com",
            SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT,
            allowed = false,
        )

        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)

        var toggledTo: Boolean? = null
        val webDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "1", url = "https://example.com/page", isSecure = true),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
            javascriptEnabled = false,
            onToggleJavascript = { toggledTo = it },
        )!!
        ShadowLooper.idleMainLooper()

        val jsRow = webDialog.findViewById<View>(R.id.security_javascript_row)!!
        val jsSwitch = webDialog.findViewById<SwitchCompat>(R.id.security_javascript_switch)!!
        assertEquals(View.VISIBLE, jsRow.visibility)
        assertEquals(false, jsSwitch.isChecked)
        // Dedicated switch avoids duplicating the Room "javascript" entry in the lower list.
        assertEquals(View.GONE, webDialog.findViewById<View>(R.id.security_permissions_section)!!.visibility)

        jsSwitch.isChecked = true
        assertEquals(true, toggledTo)
        webDialog.dismiss()

        val homeDialog = SecurityInfoDialog.show(
            activity = activity,
            state = TabState(tabId = "2", url = "about:home", isSecure = false),
            trackingProtectionEnabled = true,
            onToggleTrackingProtection = {},
            onClearSiteData = {},
            permissionRepository = repo,
            mainDispatcher = Dispatchers.Unconfined,
            javascriptEnabled = true,
            onToggleJavascript = {},
        )!!
        assertEquals(View.GONE, homeDialog.findViewById<View>(R.id.security_javascript_row)!!.visibility)
        homeDialog.dismiss()

        controller.pause().stop().destroy()
    }

    class TestHostActivity : AppCompatActivity()
}
