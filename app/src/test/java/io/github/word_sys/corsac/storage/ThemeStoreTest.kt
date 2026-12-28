// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.graphics.Color
import androidx.appcompat.app.AppCompatDelegate
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
@Config(sdk = [23])
class ThemeStoreTest {
    private lateinit var context: Context
    private lateinit var store: ThemeStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        store = ThemeStore(context)
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun sampleSpec(
        id: String = "custom-sample",
        name: String = "Midnight Ink",
        isDark: Boolean = true,
        accent: Int = Color.parseColor("#88C0D0"),
        onAccent: Int = Color.parseColor("#11111B"),
        privateAccent: Int? = Color.parseColor("#CBA6F7"),
    ): CustomThemeSpec = CustomThemeSpec(
        id = id,
        name = name,
        isDark = isDark,
        bg = Color.parseColor("#12151C"),
        surface = Color.parseColor("#1C212B"),
        surfaceElevated = Color.parseColor("#0D1016"),
        divider = Color.parseColor("#2E3440"),
        textPrimary = Color.parseColor("#ECEFF4"),
        textSecondary = Color.parseColor("#B8C1CE"),
        accent = accent,
        onAccent = onAccent,
        touchHighlight = Color.parseColor("#2EECEFF4"),
        shapeStyle = UiShapeStyle.ROUNDED,
        toolbarDensity = ToolbarDensity.COMFORTABLE,
        showBorders = false,
        privateAccent = privateAccent,
    )

    @Test
    fun crudOperationsValidateNamesEnforceCapAndDeleteCleanly() {
        assertTrue(store.getAll().isEmpty())

        assertNull(store.save(sampleSpec(name = "   ")))
        assertNull(store.save(sampleSpec(name = "x".repeat(CustomThemeSpec.MAX_NAME_LENGTH + 1))))
        assertNull(store.save(sampleSpec(id = "bad id/with spaces")))

        val saved = store.save(sampleSpec())
        assertNotNull(saved)
        assertEquals(1, store.getAll().size)
        assertEquals("Midnight Ink", store.findById("custom-sample")?.name)

        val updated = store.save(sampleSpec(name = "Midnight Ink v2"))
        assertEquals("Midnight Ink v2", updated?.name)
        assertEquals(1, store.getAll().size)

        store.replaceAll(
            (1..ThemeStore.MAX_CUSTOM_THEMES).map { idx ->
                sampleSpec(id = "theme-$idx", name = "Theme $idx")
            },
        )
        assertEquals(ThemeStore.MAX_CUSTOM_THEMES, store.getAll().size)
        assertNull(store.save(sampleSpec(id = "theme-overflow", name = "Overflow")))

        assertTrue(store.delete("theme-1"))
        assertFalse(store.delete("theme-1"))
        assertEquals(ThemeStore.MAX_CUSTOM_THEMES - 1, store.getAll().size)
        assertNull(store.findById("theme-1"))
    }

    @Test
    fun volatileCacheDetectsExternalWritesAndRespectsInvalidateCache() {
        val prefs = context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE)
        val first = ThemeStore(prefs)
        val saved = first.save(sampleSpec())!!
        assertEquals(1, first.getAll().size)

        prefs.edit().remove(ThemeStore.KEY_CUSTOM_THEMES).commit()
        assertTrue(first.getAll().isEmpty())

        first.save(saved)
        first.invalidateCache()
        assertEquals(saved.id, first.findById(saved.id)?.id)
    }

    @Test
    fun duplicateBuiltInAndDuplicateCustomPreservePaletteColorsAndAssignFreshIds() {
        val nordCopy = store.duplicateBuiltIn(
            context = context,
            palette = AppThemePalette.NORD,
            surfaceStyle = UiSurfaceStyle(UiShapeStyle.PILL, ToolbarDensity.COMPACT, showBorders = true),
        )
        assertNotNull(nordCopy)
        assertTrue(nordCopy!!.isDark)
        assertEquals(UiShapeStyle.PILL, nordCopy.shapeStyle)
        assertEquals(ToolbarDensity.COMPACT, nordCopy.toolbarDensity)
        assertEquals(Color.parseColor("#2E3440"), nordCopy.bg)
        assertEquals(Color.parseColor("#88C0D0"), nordCopy.accent)

        val secondCopy = store.duplicateCustom(nordCopy.id, "Nord Alt")
        assertNotNull(secondCopy)
        assertNotEquals(nordCopy.id, secondCopy!!.id)
        assertEquals("Nord Alt", secondCopy.name)
        assertEquals(nordCopy.bg, secondCopy.bg)
        assertEquals(nordCopy.accent, secondCopy.accent)
        assertNull(store.duplicateCustom("missing-id"))
    }

    @Test
    fun jsonExportAndImportRoundTripIsLosslessAndRejectsInvalidColors() {
        val original = sampleSpec()
        val exported = store.exportThemeJson(original)
        val imported = store.importThemeJson(exported)

        assertNotNull(imported)
        assertNotEquals(original.id, imported!!.id)
        assertEquals(original.name, imported.name)
        assertEquals(original.isDark, imported.isDark)
        assertEquals(original.bg, imported.bg)
        assertEquals(original.surface, imported.surface)
        assertEquals(original.surfaceElevated, imported.surfaceElevated)
        assertEquals(original.divider, imported.divider)
        assertEquals(original.textPrimary, imported.textPrimary)
        assertEquals(original.textSecondary, imported.textSecondary)
        assertEquals(original.accent, imported.accent)
        assertEquals(original.onAccent, imported.onAccent)
        assertEquals(original.touchHighlight, imported.touchHighlight)
        assertEquals(original.shapeStyle, imported.shapeStyle)
        assertEquals(original.toolbarDensity, imported.toolbarDensity)
        assertEquals(original.showBorders, imported.showBorders)
        assertEquals(original.privateAccent, imported.privateAccent)

        // Invalid color, wrong schema, wrong type, and malformed JSON are rejected.
        val badColorJson = original.toJsonObject().apply { put("bg", "#12345") }.toString()
        assertNull(store.parseImportedThemeJson(badColorJson))

        val badPrivateJson = original.toJsonObject().apply { put("privateAccent", "not-a-color") }.toString()
        assertNull(store.parseImportedThemeJson(badPrivateJson))

        val badSchemaJson = JSONObject().apply {
            put("schema", 99)
            put("type", ThemeStore.EXPORT_TYPE)
            put("theme", original.toJsonObject())
        }.toString()
        assertNull(store.parseImportedThemeJson(badSchemaJson))

        val badTypeJson = JSONObject().apply {
            put("schema", ThemeStore.EXPORT_SCHEMA_VERSION)
            put("type", "other-app")
            put("theme", original.toJsonObject())
        }.toString()
        assertNull(store.parseImportedThemeJson(badTypeJson))

        assertNull(store.parseImportedThemeJson("{not valid json"))
        assertNull(CustomThemeSpec.parseHexColor("#FFF"))
        assertNull(CustomThemeSpec.parseHexColor("#12345678", allowAlpha = false))
        assertNotNull(CustomThemeSpec.parseHexColor("#2E123456", allowAlpha = true))
    }

    @Test
    fun wcagContrastGuardCalculatesRatiosFlagsWarningsAndAutoFixesOnAccent() {
        val good = sampleSpec()
        val goodAudit = good.auditContrast()
        assertFalse(goodAudit.hasLowContrastWarning)
        assertTrue(goodAudit.textOnBgRatio >= CustomThemeSpec.MIN_AA_CONTRAST)
        assertTrue(goodAudit.onAccentRatio >= CustomThemeSpec.MIN_AA_CONTRAST)

        // White text on light cyan accent fails AA and must be flagged + auto-fixed to black.
        val badOnAccent = sampleSpec(accent = Color.parseColor("#88C0D0"), onAccent = Color.WHITE)
        assertTrue(badOnAccent.auditContrast().hasLowContrastWarning)
        val fixed = badOnAccent.autoFixOnAccent()
        assertEquals(Color.BLACK, fixed.onAccent)
        assertFalse(fixed.auditContrast().hasLowContrastWarning)

        val savedAutoFixed = store.save(badOnAccent, autoFixOnAccent = true)!!
        assertEquals(Color.BLACK, savedAutoFixed.onAccent)

        // Low primary text contrast on bg is flagged as warning.
        val lowText = sampleSpec().copy(textPrimary = Color.parseColor("#252830"))
        assertTrue(lowText.auditContrast().hasLowContrastWarning)
    }
}
