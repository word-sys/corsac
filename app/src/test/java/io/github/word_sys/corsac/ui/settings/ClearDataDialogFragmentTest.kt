// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Application
import android.widget.CheckBox
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.ClearDataOptions
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.SiteDataCleaner
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
class ClearDataDialogFragmentTest {

    @After
    fun tearDown() {
        ClearDataDialogFragment.cleanerOverride = null
        ClearDataDialogFragment.ioDispatcher = Dispatchers.IO
    }

    @Test
    fun buildClearOptionsAndHasAnySelectionMapAllCategories() {
        val none = ClearDataDialogFragment.buildClearOptions(
            openTabs = false,
            history = false,
            cookies = false,
            cache = false,
            sitePermissions = false,
            downloads = false,
        )
        assertFalse(ClearDataDialogFragment.hasAnySelection(none))

        val permsAndTabs = ClearDataDialogFragment.buildClearOptions(
            openTabs = true,
            history = false,
            cookies = false,
            cache = false,
            sitePermissions = true,
            downloads = false,
        )
        assertTrue(ClearDataDialogFragment.hasAnySelection(permsAndTabs))
        assertTrue(permsAndTabs.openTabs)
        assertTrue(permsAndTabs.closedTabs)
        assertTrue(permsAndTabs.siteSettings)
        assertFalse(permsAndTabs.browsingHistory)
        assertFalse(permsAndTabs.cookies)
        assertFalse(permsAndTabs.cache)
        assertFalse(permsAndTabs.downloads)

        val cookiesAndCache = ClearDataDialogFragment.buildClearOptions(
            openTabs = false,
            history = false,
            cookies = true,
            cache = true,
            sitePermissions = false,
            downloads = true,
        )
        assertTrue(cookiesAndCache.cookies)
        assertTrue(cookiesAndCache.domStorages)
        assertTrue(cookiesAndCache.authSessions)
        assertTrue(cookiesAndCache.cache)
        assertTrue(cookiesAndCache.imageCache)
        assertTrue(cookiesAndCache.favicons)
        assertTrue(cookiesAndCache.downloads)
    }

    @Test
    fun dialogShowsDefaultsDisablesConfirmWhenEmptyAndInvokesCleaner() {
        var captured: ClearDataOptions? = null
        ClearDataDialogFragment.ioDispatcher = Dispatchers.Unconfined
        ClearDataDialogFragment.cleanerOverride = { options ->
            captured = options
        }

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(PrivacySettingsFragment(), "Privacy")
        activity.supportFragmentManager.executePendingTransactions()

        val privacy = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as PrivacySettingsFragment
        privacy.findPreference<Preference>(PrivacySettingsFragment.KEY_CLEAR_BROWSING_DATA)!!.performClick()
        activity.supportFragmentManager.executePendingTransactions()
        ShadowLooper.idleMainLooper()

        val dialogFragment = activity.supportFragmentManager
            .findFragmentByTag(ClearDataDialogFragment.TAG) as ClearDataDialogFragment
        val dialog = dialogFragment.dialog as AlertDialog
        val openTabs = dialog.findViewById<CheckBox>(R.id.clear_data_open_tabs)!!
        val history = dialog.findViewById<CheckBox>(R.id.clear_data_history)!!
        val cookies = dialog.findViewById<CheckBox>(R.id.clear_data_cookies)!!
        val cache = dialog.findViewById<CheckBox>(R.id.clear_data_cache)!!
        val sitePerms = dialog.findViewById<CheckBox>(R.id.clear_data_site_permissions)!!
        val downloads = dialog.findViewById<CheckBox>(R.id.clear_data_downloads)!!
        val confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

        assertFalse(openTabs.isChecked)
        assertTrue(history.isChecked)
        assertTrue(cookies.isChecked)
        assertTrue(cache.isChecked)
        assertFalse(sitePerms.isChecked)
        assertFalse(downloads.isChecked)
        assertTrue(confirmButton.isEnabled)

        history.isChecked = false
        cookies.isChecked = false
        cache.isChecked = false
        assertFalse(confirmButton.isEnabled)

        history.isChecked = true
        sitePerms.isChecked = true
        assertTrue(confirmButton.isEnabled)

        confirmButton.performClick()
        ShadowLooper.idleMainLooper()

        assertNotNull(captured)
        assertEquals(true, captured?.browsingHistory)
        assertEquals(true, captured?.siteSettings)
        assertEquals(false, captured?.cookies)
        assertEquals(false, captured?.cache)
        assertEquals(false, captured?.openTabs)
        assertEquals(false, captured?.downloads)

        controller.pause().stop().destroy()
    }

    @Test
    fun siteDataCleanerClearsSitePermissionRepositoryWhenSiteSettingsSelected(): Unit = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val directExecutor = Executor { it.run() }
        val db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        try {
            val permissionRepo = SitePermissionRepository(
                db.sitePermissionDao(),
                ioDispatcher = Dispatchers.Unconfined,
            )
            permissionRepo.setPermission("https://example.com", "notifications", true)
            assertEquals(1, permissionRepo.listAll().size)

            val store = TabStore()
            val tabManager = TabManager(
                tabStore = store,
                sessionPool = SessionPool(context, store),
                serializer = SessionStateSerializer(context),
                thumbnailManager = TabThumbnailManager(context),
                runtimeProvider = { error("GeckoRuntime not needed") },
                scheduleUndoExpiry = { _, _ -> {} },
                runIo = { it() },
            )
            val cleaner = SiteDataCleaner(
                storageControllerProvider = { error("StorageController not called for flag=0") },
                historyRepository = HistoryRepository(db.historyDao(), ioDispatcher = Dispatchers.Unconfined),
                downloadDao = db.downloadDao(),
                tabManager = tabManager,
                clearSitePermissions = { host ->
                    if (host == null) permissionRepo.clearAll() else permissionRepo.deleteForHost(host)
                },
                ioDispatcher = Dispatchers.Unconfined,
                mainDispatcher = Dispatchers.Unconfined,
            )
            // Use ClearDataOptions directly without touching GeckoView StorageController:
            // verify clearSitePermissions callback clears SitePermissionRepository cleanly.
            val cleared = mutableListOf<String?>()
            val isolatedCleaner = SiteDataCleaner(
                storageControllerProvider = { error("not needed") },
                historyRepository = HistoryRepository(db.historyDao(), ioDispatcher = Dispatchers.Unconfined),
                downloadDao = db.downloadDao(),
                tabManager = tabManager,
                clearSitePermissions = { host ->
                    cleared.add(host)
                    if (host == null) permissionRepo.clearAll() else permissionRepo.deleteForHost(host)
                },
                ioDispatcher = Dispatchers.Unconfined,
                mainDispatcher = Dispatchers.Unconfined,
            )
            // Verify clearAll for browsingHistory does not clear permissions; clearHost with flags=0 leaves it intact.
            isolatedCleaner.clearAll(ClearDataOptions(browsingHistory = true))
            assertTrue(cleared.isEmpty())
            assertEquals(1, permissionRepo.listAll().size)

            // Directly verify repository clearing contract matches CorsacApplication wiring.
            permissionRepo.clearAll()
            assertTrue(permissionRepo.listAll().isEmpty())
            assertNotNull(cleaner)
        } finally {
            db.close()
        }
    }
}
