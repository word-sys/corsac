// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.word_sys.corsac.tabs.TabContainer
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class ContainerStore(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    @Volatile
    private var cachedRaw: String? = null
    @Volatile
    private var cachedCustom: List<TabContainer> = emptyList()

    fun getAllContainers(): List<TabContainer> = TabContainer.DEFAULT_CONTAINERS + getCustomContainers()

    fun getCustomContainers(): List<TabContainer> {
        val raw = prefs.getString(KEY_CUSTOM_CONTAINERS, null) ?: return emptyList()
        if (raw == cachedRaw) {
            return cachedCustom
        }
        return parseCustomContainers(raw).also { parsed ->
            cachedCustom = parsed
            cachedRaw = raw
        }
    }

    fun findById(id: String?): TabContainer? {
        if (id.isNullOrBlank()) return null
        TabContainer.DEFAULT_CONTAINERS.firstOrNull { it.id == id }?.let { return it }
        return getCustomContainers().firstOrNull { it.id == id }
    }

    fun isDisposable(id: String?): Boolean = findById(id)?.isDisposable == true

    fun addCustomContainer(
        name: String,
        colorIndex: Int,
        isDisposable: Boolean = false,
    ): TabContainer? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed.length > TabContainer.MAX_NAME_LENGTH) return null
        val size = TabContainer.COLOR_RES_IDS.size
        val normalizedColor = ((colorIndex % size) + size) % size
        val container = TabContainer(
            id = "custom-${UUID.randomUUID()}",
            name = trimmed,
            colorIndex = normalizedColor,
            isDisposable = isDisposable,
            isBuiltIn = false,
        )
        saveCustomContainers(getCustomContainers() + container)
        return container
    }

    fun removeCustomContainer(id: String): Boolean {
        if (TabContainer.DEFAULT_CONTAINERS.any { it.id == id }) return false
        val current = getCustomContainers()
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        saveCustomContainers(next)
        return true
    }

    private fun saveCustomContainers(containers: List<TabContainer>) {
        val array = JSONArray()
        containers.forEach { container ->
            val obj = JSONObject().apply {
                put("id", container.id)
                put("name", container.name)
                put("colorIndex", container.colorIndex)
                put("isDisposable", container.isDisposable)
            }
            array.put(obj)
        }
        val json = array.toString()
        cachedCustom = containers.toList()
        cachedRaw = json
        prefs.edit().putString(KEY_CUSTOM_CONTAINERS, json).apply()
    }

    private fun parseCustomContainers(raw: String): List<TabContainer> {
        return try {
            val array = JSONArray(raw)
            val size = TabContainer.COLOR_RES_IDS.size
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name").trim()
                    if (id.isBlank() || name.isEmpty() || name.length > TabContainer.MAX_NAME_LENGTH) continue
                    val rawColor = obj.optInt("colorIndex", 0)
                    val colorIndex = ((rawColor % size) + size) % size
                    add(
                        TabContainer(
                            id = id,
                            name = name,
                            colorIndex = colorIndex,
                            isDisposable = obj.optBoolean("isDisposable", false),
                            isBuiltIn = false,
                        ),
                    )
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    companion object {
        internal const val PREFS_NAME = "corsac_containers"
        internal const val KEY_CUSTOM_CONTAINERS = "custom_containers_json"
    }
}
