// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.word_sys.corsac.util.UrlClassifier
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class SearchEngine(
    val id: String,
    val name: String,
    val searchUrlTemplate: String,
    val suggestionUrlTemplate: String? = null,
    val isCustom: Boolean = false,
) {
    fun buildSearchUrl(query: String): String =
        UrlClassifier.buildSearchUrl(query, searchUrlTemplate)

    fun buildSuggestionUrl(query: String): String? =
        suggestionUrlTemplate?.let { UrlClassifier.buildSearchUrl(query, it) }
}

class SearchEngineStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    @Volatile
    private var cachedCustomRaw: String? = null
    @Volatile
    private var cachedCustomEngines: List<SearchEngine> = emptyList()

    fun getAllEngines(): List<SearchEngine> = BUNDLED_ENGINES + getCustomEngines()

    fun getCustomEngines(): List<SearchEngine> {
        val raw = prefs.getString(KEY_CUSTOM_ENGINES, null) ?: return emptyList()
        if (raw == cachedCustomRaw) {
            return cachedCustomEngines
        }
        return parseCustomEngines(raw).also { parsed ->
            cachedCustomEngines = parsed
            cachedCustomRaw = raw
        }
    }

    fun getActiveEngine(): SearchEngine {
        val activeId = prefs.getString(KEY_ACTIVE_ENGINE_ID, DEFAULT_ENGINE_ID)
        BUNDLED_ENGINES.firstOrNull { it.id == activeId }?.let { return it }
        return getCustomEngines().firstOrNull { it.id == activeId } ?: DEFAULT_ENGINE
    }

    fun setActiveEngine(id: String): Boolean {
        if (getAllEngines().none { it.id == id }) return false
        prefs.edit().putString(KEY_ACTIVE_ENGINE_ID, id).apply()
        return true
    }

    fun isValidTemplate(template: String): Boolean {
        val trimmed = template.trim()
        if (trimmed.isEmpty() || !trimmed.contains("%s") || trimmed.any { it.isWhitespace() }) {
            return false
        }
        val probe = trimmed.replace("%s", "query")
        return try {
            val uri = URI(probe)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: URISyntaxException) {
            false
        }
    }

    fun addCustomEngine(
        name: String,
        searchUrlTemplate: String,
        suggestionUrlTemplate: String? = null,
    ): SearchEngine? {
        val trimmedName = name.trim()
        val trimmedSearch = searchUrlTemplate.trim()
        val trimmedSuggest = suggestionUrlTemplate?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedName.isEmpty() || !isValidTemplate(trimmedSearch)) return null
        if (trimmedSuggest != null && !isValidTemplate(trimmedSuggest)) return null

        val engine = SearchEngine(
            id = "custom-${UUID.randomUUID()}",
            name = trimmedName,
            searchUrlTemplate = trimmedSearch,
            suggestionUrlTemplate = trimmedSuggest,
            isCustom = true,
        )
        saveCustomEngines(getCustomEngines() + engine)
        return engine
    }

    fun updateCustomEngine(
        id: String,
        name: String,
        searchUrlTemplate: String,
        suggestionUrlTemplate: String? = null,
    ): SearchEngine? {
        val trimmedName = name.trim()
        val trimmedSearch = searchUrlTemplate.trim()
        val trimmedSuggest = suggestionUrlTemplate?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedName.isEmpty() || !isValidTemplate(trimmedSearch)) return null
        if (trimmedSuggest != null && !isValidTemplate(trimmedSuggest)) return null

        val current = getCustomEngines()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return null

        val updated = current[index].copy(
            name = trimmedName,
            searchUrlTemplate = trimmedSearch,
            suggestionUrlTemplate = trimmedSuggest,
        )
        val next = current.toMutableList().apply { set(index, updated) }
        saveCustomEngines(next)
        return updated
    }

    fun removeCustomEngine(id: String): Boolean {
        if (BUNDLED_ENGINES.any { it.id == id }) return false
        val current = getCustomEngines()
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        saveCustomEngines(next)
        if (prefs.getString(KEY_ACTIVE_ENGINE_ID, DEFAULT_ENGINE_ID) == id) {
            prefs.edit().putString(KEY_ACTIVE_ENGINE_ID, DEFAULT_ENGINE_ID).apply()
        }
        return true
    }

    private fun saveCustomEngines(engines: List<SearchEngine>) {
        val array = JSONArray()
        engines.forEach { engine ->
            val obj = JSONObject().apply {
                put("id", engine.id)
                put("name", engine.name)
                put("searchUrlTemplate", engine.searchUrlTemplate)
                if (engine.suggestionUrlTemplate != null) {
                    put("suggestionUrlTemplate", engine.suggestionUrlTemplate)
                }
            }
            array.put(obj)
        }
        val json = array.toString()
        cachedCustomEngines = engines.toList()
        cachedCustomRaw = json
        prefs.edit().putString(KEY_CUSTOM_ENGINES, json).apply()
    }

    private fun parseCustomEngines(raw: String): List<SearchEngine> {
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    val searchTemplate = obj.optString("searchUrlTemplate")
                    val suggestionTemplate = obj.optString("suggestionUrlTemplate")
                        .takeIf { it.isNotBlank() }
                    if (id.isBlank() || name.isBlank() || !isValidTemplate(searchTemplate)) continue
                    add(
                        SearchEngine(
                            id = id,
                            name = name,
                            searchUrlTemplate = searchTemplate,
                            suggestionUrlTemplate = suggestionTemplate,
                            isCustom = true,
                        ),
                    )
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    companion object {
        internal const val PREFS_NAME = "corsac_search_engines"
        internal const val KEY_ACTIVE_ENGINE_ID = "active_engine_id"
        private const val KEY_CUSTOM_ENGINES = "custom_engines_json"
        const val DEFAULT_ENGINE_ID = "duckduckgo"

        private val DEFAULT_ENGINE = SearchEngine(
            id = "duckduckgo",
            name = "DuckDuckGo",
            searchUrlTemplate = "https://duckduckgo.com/?q=%s",
            suggestionUrlTemplate = "https://duckduckgo.com/ac/?q=%s&type=list",
            isCustom = false,
        )

        val BUNDLED_ENGINES: List<SearchEngine> = listOf(
            DEFAULT_ENGINE,
            SearchEngine(
                id = "google",
                name = "Google",
                searchUrlTemplate = "https://www.google.com/search?q=%s",
                suggestionUrlTemplate = "https://suggestqueries.google.com/complete/search?client=firefox&q=%s",
                isCustom = false,
            ),
            SearchEngine(
                id = "startpage",
                name = "Startpage",
                searchUrlTemplate = "https://www.startpage.com/do/search?q=%s",
                suggestionUrlTemplate = "https://www.startpage.com/osuggestions?q=%s",
                isCustom = false,
            ),
            SearchEngine(
                id = "wikipedia",
                name = "Wikipedia",
                searchUrlTemplate = "https://en.wikipedia.org/w/index.php?search=%s",
                suggestionUrlTemplate = "https://en.wikipedia.org/w/api.php?action=opensearch&search=%s",
                isCustom = false,
            ),
        )
    }
}
