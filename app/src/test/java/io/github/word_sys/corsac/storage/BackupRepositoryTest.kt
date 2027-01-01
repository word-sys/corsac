// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import android.content.Context
import android.graphics.Color
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import androidx.room.Room
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import java.util.Arrays
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class BackupRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: CorsacDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearAllStorage()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        clearAllStorage()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearAllStorage() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(SearchEngineStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ContainerStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ThemeController.LEGACY_PREFS_NAME, 0).edit().clear().commit()
    }

    private fun freshDb() {
        db.close()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    private fun createRepo(themeStore: ThemeStore = ThemeStore(context)): BackupRepository =
        BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = ContainerStore(context),
            preferences = CorsacPreferences(context),
            themeStore = themeStore,
            ioDispatcher = Dispatchers.Unconfined,
        )

    private fun sampleTheme(
        id: String,
        name: String,
        isDark: Boolean = true,
        accent: Int = Color.rgb(136, 192, 208),
        shapeStyle: UiShapeStyle = UiShapeStyle.ROUNDED,
        toolbarDensity: ToolbarDensity = ToolbarDensity.COMFORTABLE,
        showBorders: Boolean = false,
    ): CustomThemeSpec = CustomThemeSpec(
        id = id,
        name = name,
        isDark = isDark,
        bg = if (isDark) Color.rgb(20, 24, 32) else Color.rgb(245, 247, 250),
        surface = if (isDark) Color.rgb(32, 38, 48) else Color.rgb(232, 236, 242),
        surfaceElevated = if (isDark) Color.rgb(42, 50, 62) else Color.rgb(255, 255, 255),
        divider = if (isDark) Color.rgb(60, 70, 84) else Color.rgb(200, 206, 214),
        textPrimary = if (isDark) Color.rgb(236, 239, 244) else Color.rgb(26, 32, 44),
        textSecondary = if (isDark) Color.rgb(180, 190, 204) else Color.rgb(88, 98, 112),
        accent = accent,
        onAccent = CustomThemeSpec.bestOnColor(accent),
        touchHighlight = CustomThemeSpec.defaultTouchHighlight(isDark, if (isDark) Color.WHITE else Color.BLACK),
        shapeStyle = shapeStyle,
        toolbarDensity = toolbarDensity,
        showBorders = showBorders,
    )

    @Test
    fun roundTripsBuiltInThemeShapeDensityBordersAndCustomThemes() = runBlocking {
        val prefs = CorsacPreferences(context)
        val themeStore = ThemeStore(context)
        ThemeController.setAppThemePalette(context, AppThemePalette.NORD)
        prefs.uiShapeStyle = UiShapeStyle.PILL
        prefs.toolbarDensity = ToolbarDensity.COMFORTABLE
        prefs.showCardBorders = false
        prefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT

        val t1 = sampleTheme(id = "custom-alpha", name = "Alpine Night")
        val t2 = sampleTheme(
            id = "custom-beta",
            name = "Paper Mint",
            isDark = false,
            accent = Color.rgb(28, 116, 88),
            shapeStyle = UiShapeStyle.SUBTLE,
            toolbarDensity = ToolbarDensity.COMPACT,
            showBorders = true,
        )
        assertNotNull(themeStore.save(t1, autoFixOnAccent = false))
        assertNotNull(themeStore.save(t2, autoFixOnAccent = false))

        val pass = "themes-backup-pass".toCharArray()
        val envelope = createRepo(themeStore).exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

        freshDb()
        clearAllStorage()
        val restoredStore = ThemeStore(context)
        val summary = createRepo(restoredStore).importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')

        assertEquals(2, summary.customThemesImported)
        assertEquals(AppThemePalette.NORD, ThemeController.getAppThemePalette(context))
        assertNull(ThemeController.getActiveCustomThemeId(context))
        val restoredPrefs = CorsacPreferences(context)
        assertEquals(UiShapeStyle.PILL, restoredPrefs.uiShapeStyle)
        assertEquals(ToolbarDensity.COMFORTABLE, restoredPrefs.toolbarDensity)
        assertFalse(restoredPrefs.showCardBorders)
        assertEquals(CorsacPreferences.COOKIE_BANNER_REJECT, restoredPrefs.cookieBannerMode)

        restoredStore.invalidateCache()
        assertEquals(2, restoredStore.getAll().size)
        assertEquals(t1, restoredStore.findById("custom-alpha"))
        assertEquals(t2, restoredStore.findById("custom-beta"))
    }

    @Test
    fun roundTripsActiveCustomThemeEndToEnd() = runBlocking {
        val themeStore = ThemeStore(context)
        val activeTheme = sampleTheme(
            id = "custom-active-1",
            name = "Midnight Amber",
            accent = Color.rgb(255, 179, 71),
            shapeStyle = UiShapeStyle.ROUNDED,
            toolbarDensity = ToolbarDensity.COMPACT,
            showBorders = false,
        )
        assertNotNull(themeStore.save(activeTheme, autoFixOnAccent = false))
        ThemeController.setActiveCustomTheme(context, activeTheme)

        val pass = "active-theme-pass".toCharArray()
        val envelope = createRepo(themeStore).exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

        freshDb()
        clearAllStorage()
        val restoredStore = ThemeStore(context)
        val summary = createRepo(restoredStore).importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')

        assertEquals(1, summary.customThemesImported)
        val resolved = ThemeController.getActiveCustomTheme(context)
        assertNotNull(resolved)
        assertEquals(activeTheme, resolved)
        assertEquals(UiShapeStyle.ROUNDED, CorsacPreferences(context).uiShapeStyle)
        assertEquals(ToolbarDensity.COMPACT, CorsacPreferences(context).toolbarDensity)
        assertFalse(CorsacPreferences(context).showCardBorders)
    }

    @Test
    fun importsLegacyV03xBackupWithoutThemesOrShapeFieldsBackwardCompatibly() = runBlocking {
        // Pre-populate local custom theme and shape preferences that must remain intact.
        val localStore = ThemeStore(context)
        val localTheme = sampleTheme(id = "custom-local", name = "Keep Me")
        assertNotNull(localStore.save(localTheme, autoFixOnAccent = false))
        val localPrefs = CorsacPreferences(context)
        localPrefs.uiShapeStyle = UiShapeStyle.ROUNDED
        localPrefs.toolbarDensity = ToolbarDensity.COMFORTABLE
        localPrefs.showCardBorders = false
        localPrefs.cookieBannerMode = CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT
        ThemeController.setActiveCustomTheme(context, localTheme)

        val legacyPayload = JSONObject().apply {
            put("format", "corsac-backup")
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("appVersion", "0.3.1-esr153")
            put("bookmarks", JSONObject().apply { put("children", JSONArray()) })
            put("preferences", JSONObject().apply {
                put("homepageUrl", "https://legacy.example")
                put("httpsOnlyMode", CorsacPreferences.HTTPS_ONLY_ALWAYS)
            })
        }
        val pass = "legacy-pass".toCharArray()
        val envelope = EncryptedBackupCodec.encrypt(
            legacyPayload.toString(),
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )

        val summary = createRepo(localStore).importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')

        assertEquals(0, summary.customThemesImported)
        assertEquals("https://legacy.example", CorsacPreferences(context).homepageUrl)
        assertEquals(CorsacPreferences.HTTPS_ONLY_ALWAYS, CorsacPreferences(context).httpsOnlyMode)
        assertEquals(UiShapeStyle.ROUNDED, CorsacPreferences(context).uiShapeStyle)
        assertEquals(ToolbarDensity.COMFORTABLE, CorsacPreferences(context).toolbarDensity)
        assertFalse(CorsacPreferences(context).showCardBorders)
        assertEquals(
            CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT,
            CorsacPreferences(context).cookieBannerMode,
        )
        assertEquals(localTheme, ThemeController.getActiveCustomTheme(context))
        assertEquals(1, localStore.getAll().size)
    }

    @Test
    fun ignoresMalformedCustomThemesDuplicatesAndDanglingActiveCustomTheme() = runBlocking {
        val localStore = ThemeStore(context)
        val existing = sampleTheme(id = "custom-dup", name = "Original Theme")
        assertNotNull(localStore.save(existing, autoFixOnAccent = false))
        ThemeController.setAppThemePalette(context, AppThemePalette.CLASSIC_GRAY)

        val validNew = sampleTheme(id = "custom-new-valid", name = "Fresh Valid")
        val duplicateOverwrite = sampleTheme(id = "custom-dup", name = "Should Not Overwrite")
        val malformed = validNew.toJsonObject().apply {
            put("id", "custom-bad")
            put("bg", "not-a-hex")
        }

        val payload = JSONObject().apply {
            put("format", "corsac-backup")
            put("schemaVersion", 1)
            put("exportedAt", System.currentTimeMillis())
            put("appVersion", "0.4.0-esr153")
            put("customThemes", JSONArray().apply {
                put(validNew.toJsonObject())
                put(duplicateOverwrite.toJsonObject())
                put(malformed)
            })
            put("preferences", JSONObject().apply {
                put("appTheme", "custom:nonexistent-id")
            })
        }
        val pass = "validation-pass".toCharArray()
        val envelope = EncryptedBackupCodec.encrypt(
            payload.toString(),
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )

        val summary = createRepo(localStore).importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')

        assertEquals(1, summary.customThemesImported)
        assertEquals(2, localStore.getAll().size)
        assertEquals("Original Theme", localStore.findById("custom-dup")?.name)
        assertTrue(localStore.findById("custom-new-valid") != null)
        assertNull(localStore.findById("custom-bad"))
        assertEquals(AppThemePalette.CLASSIC_GRAY, ThemeController.getAppThemePalette(context))
    }
}
