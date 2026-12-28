// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.home

import android.content.Context
import android.view.View
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import androidx.room.Room
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.settings.AppearanceSettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import java.util.Arrays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
@Config(sdk = [23])
class HomeCustomizationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(SearchEngineStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ContainerStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, 0).edit().clear().commit()
    }

    @Test
    fun allEightHomeLayoutVisibilityCombinationsRenderExpectedSections() {
        val home = HomeView(ThemeController.wrapWithActiveTheme(context))
        val brandRow = home.findViewById<View>(R.id.home_brand_row)
        val quickChips = home.findViewById<View>(R.id.home_quick_chips)
        val topSites = home.findViewById<View>(R.id.home_top_sites_section)
        val divider = home.findViewById<View>(R.id.home_section_divider)
        val density = home.resources.displayMetrics.density

        for (showWordmark in listOf(true, false)) {
            for (showQuickChips in listOf(true, false)) {
                for (showTopSites in listOf(true, false)) {
                    home.applyLayoutConfig(
                        HomeLayoutConfig(
                            showWordmark = showWordmark,
                            showQuickChips = showQuickChips,
                            showTopSites = showTopSites,
                        ),
                    )
                    home.render(isPrivate = false, topSites = emptyList())

                    val label = "wordmark=$showWordmark chips=$showQuickChips topSites=$showTopSites"
                    assertEquals(
                        "$label brandRow",
                        if (showWordmark) View.VISIBLE else View.GONE,
                        brandRow.visibility,
                    )
                    assertEquals(
                        "$label quickChips",
                        if (showQuickChips) View.VISIBLE else View.GONE,
                        quickChips.visibility,
                    )
                    assertEquals(
                        "$label topSites",
                        if (showTopSites) View.VISIBLE else View.GONE,
                        topSites.visibility,
                    )
                    val expectDivider = showTopSites && (showWordmark || showQuickChips)
                    assertEquals(
                        "$label divider",
                        if (expectDivider) View.VISIBLE else View.GONE,
                        divider.visibility,
                    )
                    val expectedTopPad = if (!showWordmark) (16f * density).toInt() else 0
                    assertEquals("$label quickChips topPad", expectedTopPad, quickChips.paddingTop)
                }
            }
        }
    }

    @Test
    fun privateModeAlwaysHidesTopSitesAndRespectsWordmarkAndChipsToggles() {
        val home = HomeView(ThemeController.wrapWithActiveTheme(context))
        home.applyLayoutConfig(
            HomeLayoutConfig(
                showWordmark = false,
                showQuickChips = false,
                showTopSites = true,
            ),
        )
        home.render(isPrivate = true, topSites = emptyList())

        assertEquals(View.GONE, home.findViewById<View>(R.id.home_brand_row).visibility)
        assertEquals(View.GONE, home.findViewById<View>(R.id.home_quick_chips).visibility)
        assertEquals(View.GONE, home.findViewById<View>(R.id.home_top_sites_section).visibility)
        assertEquals(View.GONE, home.findViewById<View>(R.id.home_section_divider).visibility)
        assertEquals(View.VISIBLE, home.findViewById<View>(R.id.home_private_notice).visibility)
    }

    @Test
    fun preferencesAppearanceUiAndBackupRoundTripSyncAllHomeToggles() = runBlocking {
        val prefs = CorsacPreferences(context)
        assertTrue(prefs.homeShowWordmark)
        assertTrue(prefs.homeShowQuickChips)
        assertTrue(prefs.homeShowTopSites)
        assertTrue(CorsacPreferences.KEY_HOME_SHOW_WORDMARK in CorsacPreferences.BROWSER_CHROME_KEYS)
        assertTrue(CorsacPreferences.KEY_HOME_SHOW_QUICK_CHIPS in CorsacPreferences.BROWSER_CHROME_KEYS)
        assertTrue(CorsacPreferences.KEY_HOME_SHOW_TOP_SITES in CorsacPreferences.BROWSER_CHROME_KEYS)

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.openSubScreen(AppearanceSettingsFragment(), "Appearance")
            activity.supportFragmentManager.executePendingTransactions()
            val frag = activity.supportFragmentManager
                .findFragmentById(R.id.settings_container) as AppearanceSettingsFragment
            assertTrue(frag.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HOME_SHOW_WORDMARK)!!.isChecked)
            assertTrue(frag.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HOME_SHOW_QUICK_CHIPS)!!.isChecked)
            assertTrue(frag.findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HOME_SHOW_TOP_SITES)!!.isChecked)
        } finally {
            controller.pause().stop().destroy()
        }

        prefs.homeShowWordmark = false
        prefs.homeShowQuickChips = false
        prefs.homeShowTopSites = false

        var db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = BackupRepository(
                bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
                sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
                searchEngineStore = SearchEngineStore(context),
                containerStore = ContainerStore(context),
                preferences = prefs,
                themeStore = ThemeStore(context),
                ioDispatcher = Dispatchers.Unconfined,
            )
            val pass = "home-backup-pass".toCharArray()
            val envelope = repo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

            clearPrefs()
            db.close()
            db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            val freshRepo = BackupRepository(
                bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
                sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
                searchEngineStore = SearchEngineStore(context),
                containerStore = ContainerStore(context),
                preferences = CorsacPreferences(context),
                themeStore = ThemeStore(context),
                ioDispatcher = Dispatchers.Unconfined,
            )
            freshRepo.importEncrypted(envelope, pass)

            val restored = CorsacPreferences(context)
            assertFalse(restored.homeShowWordmark)
            assertFalse(restored.homeShowQuickChips)
            assertFalse(restored.homeShowTopSites)

            // Backward compatibility: legacy archive omitting home keys preserves existing toggles.
            val legacyJson = JSONObject().apply {
                put("format", "corsac-backup")
                put("schemaVersion", 1)
                put("preferences", JSONObject().apply {
                    put("homepageUrl", "about:home")
                })
            }
            val legacyEnv = EncryptedBackupCodec.encrypt(
                legacyJson.toString(),
                pass,
                iterations = EncryptedBackupCodec.MIN_ITERATIONS,
            )
            freshRepo.importEncrypted(legacyEnv, pass)
            Arrays.fill(pass, '\u0000')
            assertFalse(CorsacPreferences(context).homeShowWordmark)
            assertFalse(CorsacPreferences(context).homeShowQuickChips)
            assertFalse(CorsacPreferences(context).homeShowTopSites)
        } finally {
            db.close()
        }
    }

    @Test
    fun homeViewRendersSynchronouslyWithoutInitializingGeckoRuntime() {
        val app = CorsacApplication.from(context)
        assertFalse(app.runtimeManager.isInitialized)

        val home = HomeView(ThemeController.wrapWithActiveTheme(context))
        home.applyLayoutConfig(HomeLayoutConfig(showWordmark = false, showQuickChips = true, showTopSites = true))
        home.render(isPrivate = false, topSites = emptyList())

        assertFalse(app.runtimeManager.isInitialized)
    }
}
