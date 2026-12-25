// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class TopSite(
    val id: String,
    val title: String,
    val url: String,
    val isPinned: Boolean = true,
)

class TopSitesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )
    @Volatile
    private var cachedRaw: String? = null
    @Volatile
    private var cachedSites: List<TopSite>? = null

    fun getAll(): List<TopSite> {
        val raw = prefs.getString(KEY_TOP_SITES, null)
        if (raw == null) {
            val defaults = defaultSites()
            saveAll(defaults)
            return defaults
        }
        val cached = cachedSites
        if (raw == cachedRaw && cached != null) {
            return cached
        }
        return parse(raw).also { parsed ->
            cachedSites = parsed
            cachedRaw = raw
        }
    }

    fun pin(title: String, url: String): List<TopSite> {
        val current = getAll().toMutableList()
        val existingIndex = current.indexOfFirst { it.url.equals(url, ignoreCase = true) }
        if (existingIndex >= 0) {
            current[existingIndex] = current[existingIndex].copy(title = title, isPinned = true)
        } else {
            current.add(TopSite(id = UUID.randomUUID().toString(), title = title, url = url, isPinned = true))
        }
        saveAll(current)
        return current
    }

    fun togglePin(id: String): List<TopSite> {
        val updated = getAll().map { site ->
            if (site.id == id) site.copy(isPinned = !site.isPinned) else site
        }
        saveAll(updated)
        return updated
    }

    fun remove(id: String): List<TopSite> {
        val updated = getAll().filterNot { it.id == id }
        saveAll(updated)
        return updated
    }

    fun resetDefaults(): List<TopSite> {
        val defaults = defaultSites()
        saveAll(defaults)
        return defaults
    }

    private fun saveAll(sites: List<TopSite>) {
        val array = JSONArray()
        sites.forEach { site ->
            val obj = JSONObject().apply {
                put("id", site.id)
                put("title", site.title)
                put("url", site.url)
                put("isPinned", site.isPinned)
            }
            array.put(obj)
        }
        val json = array.toString()
        cachedSites = sites.toList()
        cachedRaw = json
        prefs.edit().putString(KEY_TOP_SITES, json).apply()
    }

    private fun parse(raw: String): List<TopSite> {
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val title = obj.optString("title")
                    val url = obj.optString("url")
                    if (id.isBlank() || url.isBlank()) continue
                    add(TopSite(id = id, title = title, url = url, isPinned = obj.optBoolean("isPinned", true)))
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun defaultSites(): List<TopSite> = listOf(
        TopSite(id = "default-wikipedia", title = "Wikipedia", url = "https://en.wikipedia.org"),
        TopSite(id = "default-duckduckgo", title = "DuckDuckGo", url = "https://duckduckgo.com"),
        TopSite(id = "default-github", title = "GitHub", url = "https://github.com"),
        TopSite(id = "default-example", title = "Example", url = "https://example.com"),
    )

    companion object {
        internal const val PREFS_NAME = "corsac_top_sites"
        internal const val KEY_TOP_SITES = "top_sites_json"
    }
}
