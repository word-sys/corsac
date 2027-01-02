// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class ThemeStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    @Volatile
    private var cachedRaw: String? = null

    @Volatile
    private var cachedThemes: List<CustomThemeSpec> = emptyList()

    internal fun rawThemesJson(): String? = prefs.getString(KEY_CUSTOM_THEMES, null)

    fun invalidateCache() {
        cachedRaw = null
        cachedThemes = emptyList()
        ThemeController.invalidateTokenCache()
    }

    fun getAll(): List<CustomThemeSpec> {
        val raw = prefs.getString(KEY_CUSTOM_THEMES, null) ?: run {
            cachedRaw = null
            cachedThemes = emptyList()
            return emptyList()
        }
        if (raw == cachedRaw) {
            return cachedThemes
        }
        return parseThemesList(raw).also { parsed ->
            cachedThemes = parsed
            cachedRaw = raw
        }
    }

    fun findById(id: String?): CustomThemeSpec? {
        if (id.isNullOrBlank()) return null
        return getAll().firstOrNull { it.id == id }
    }

    fun save(
        spec: CustomThemeSpec,
        autoFixOnAccent: Boolean = true,
    ): CustomThemeSpec? {
        val trimmedName = spec.name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > CustomThemeSpec.MAX_NAME_LENGTH) {
            return null
        }
        if (!CustomThemeSpec.isValidId(spec.id)) {
            return null
        }
        val normalized = spec.copy(name = trimmedName).let {
            if (autoFixOnAccent) it.autoFixOnAccent() else it
        }
        val current = getAll()
        val existingIdx = current.indexOfFirst { it.id == normalized.id }
        val next = if (existingIdx >= 0) {
            current.toMutableList().apply { set(existingIdx, normalized) }
        } else {
            if (current.size >= MAX_CUSTOM_THEMES) return null
            current + normalized
        }
        persistList(next)
        return normalized
    }

    fun delete(id: String): Boolean {
        val current = getAll()
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        persistList(next)
        return true
    }

    fun duplicateBuiltIn(
        context: Context,
        palette: AppThemePalette,
        customName: String? = null,
        surfaceStyle: UiSurfaceStyle = ThemeController.getUiSurfaceStyle(context),
    ): CustomThemeSpec? {
        val baseName = customName?.trim()?.takeIf { it.isNotEmpty() }
            ?: "${context.getString(ThemeController.paletteLabelRes(palette))} Copy"
        val spec = CustomThemeSpec.fromBuiltInPalette(
            context = context,
            palette = palette,
            name = baseName.take(CustomThemeSpec.MAX_NAME_LENGTH),
            id = CustomThemeSpec.newId(),
            surfaceStyle = surfaceStyle,
        )
        return save(spec, autoFixOnAccent = false)
    }

    fun duplicateCustom(
        id: String,
        newName: String? = null,
    ): CustomThemeSpec? {
        val source = findById(id) ?: return null
        val targetName = newName?.trim()?.takeIf { it.isNotEmpty() }
            ?: "${source.name} Copy"
        val copy = source.copy(
            id = CustomThemeSpec.newId(),
            name = targetName.take(CustomThemeSpec.MAX_NAME_LENGTH),
        )
        return save(copy, autoFixOnAccent = false)
    }

    fun replaceAll(themes: List<CustomThemeSpec>) {
        val seenIds = HashSet<String>()
        val valid = buildList(themes.size.coerceAtMost(MAX_CUSTOM_THEMES)) {
            for (spec in themes) {
                if (size >= MAX_CUSTOM_THEMES) break
                val trimmedName = spec.name.trim()
                if (trimmedName.isEmpty() || trimmedName.length > CustomThemeSpec.MAX_NAME_LENGTH) continue
                if (!CustomThemeSpec.isValidId(spec.id)) continue
                if (!seenIds.add(spec.id)) continue
                add(spec.copy(name = trimmedName))
            }
        }
        persistList(valid)
    }

    fun exportThemeJson(spec: CustomThemeSpec): String =
        JSONObject().apply {
            put("schema", EXPORT_SCHEMA_VERSION)
            put("type", EXPORT_TYPE)
            put("theme", spec.toJsonObject())
        }.toString(2)

    fun parseImportedThemeJson(
        raw: String,
        assignFreshId: Boolean = true,
        autoFixOnAccent: Boolean = true,
    ): CustomThemeSpec? {
        if (raw.isBlank() || raw.length > MAX_IMPORT_BYTES) return null
        val root = try {
            JSONObject(raw)
        } catch (_: JSONException) {
            return null
        }
        val themeObj = if (root.has("theme")) {
            val type = root.optString("type", "")
            if (type.isNotEmpty() && type != EXPORT_TYPE) return null
            val schema = root.optInt("schema", EXPORT_SCHEMA_VERSION)
            if (schema != EXPORT_SCHEMA_VERSION) return null
            root.optJSONObject("theme") ?: return null
        } else {
            root
        }
        val parsed = CustomThemeSpec.fromJsonObject(
            obj = themeObj,
            fallbackId = if (assignFreshId) CustomThemeSpec.newId() else null,
        ) ?: return null
        val withId = if (assignFreshId) parsed.copy(id = CustomThemeSpec.newId()) else parsed
        return if (autoFixOnAccent) withId.autoFixOnAccent() else withId
    }

    fun importThemeJson(raw: String): CustomThemeSpec? {
        val parsed = parseImportedThemeJson(raw, assignFreshId = true, autoFixOnAccent = true)
            ?: return null
        return save(parsed, autoFixOnAccent = false)
    }

    private fun persistList(themes: List<CustomThemeSpec>) {
        val array = JSONArray()
        themes.forEach { array.put(it.toJsonObject()) }
        val json = array.toString()
        cachedThemes = themes.toList()
        cachedRaw = json
        prefs.edit().putString(KEY_CUSTOM_THEMES, json).apply()
        ThemeController.invalidateTokenCache()
    }

    private fun parseThemesList(raw: String): List<CustomThemeSpec> {
        return try {
            val array = JSONArray(raw)
            val seenIds = HashSet<String>()
            buildList(array.length().coerceAtMost(MAX_CUSTOM_THEMES)) {
                for (i in 0 until array.length()) {
                    if (size >= MAX_CUSTOM_THEMES) break
                    val obj = array.optJSONObject(i) ?: continue
                    val parsed = CustomThemeSpec.fromJsonObject(obj) ?: continue
                    if (!seenIds.add(parsed.id)) continue
                    add(parsed)
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    companion object {
        const val PREFS_NAME = "corsac_custom_themes"
        const val KEY_CUSTOM_THEMES = "custom_themes_json"
        const val EXPORT_SCHEMA_VERSION = 1
        const val EXPORT_TYPE = "corsac-theme"
        const val MAX_CUSTOM_THEMES = 32
        private const val MAX_IMPORT_BYTES = 16_384
    }
}
