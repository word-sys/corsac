// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class SessionStateSerializer private constructor(
    private val sessionsDirProvider: () -> File,
) {
    constructor(sessionsDir: File) : this({ sessionsDir })

    constructor(context: Context) : this(
        sessionsDirProvider = context.applicationContext.let { appCtx ->
            { File(appCtx.filesDir, SESSIONS_DIR_NAME) }
        },
    )

    private val sessionsDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        sessionsDirProvider()
    }

    data class RestoredSession(
        val tabs: List<TabModel>,
        val activeTabId: String?,
    )

    private val lock = Any()
    private val lastWrittenStateByTabId = HashMap<String, String>()
    private var lastWrittenTabsJson: String? = null
    @Volatile
    internal var stateFileWriteCount: Int = 0
        private set
    @Volatile
    internal var tabsFileWriteCount: Int = 0
        private set
    private val tabsFile: File
        get() = File(sessionsDir, TABS_FILE_NAME)

    fun save(
        tabs: List<TabModel>,
        activeTabId: String?,
        isDisposableContainer: (String?) -> Boolean = { it == TabContainer.ID_DISPOSABLE },
    ) {
        synchronized(lock) {
            val normalTabs = tabs.filterNot { it.isPrivate || isDisposableContainer(it.containerId) }
            if (!sessionsDir.exists() && !sessionsDir.mkdirs()) {
                return
            }

            val expectedStateNames = HashSet<String>(normalTabs.size)
            val activeIds = HashSet<String>(normalTabs.size)
            val tabsArray = JSONArray()
            normalTabs.forEach { tab ->
                activeIds.add(tab.id)
                val stateTarget = stateFile(tab.id)
                val state = tab.serializedState
                if (!state.isNullOrBlank()) {
                    if (lastWrittenStateByTabId[tab.id] != state || !stateTarget.exists()) {
                        if (writeAtomically(stateTarget, state)) {
                            lastWrittenStateByTabId[tab.id] = state
                            stateFileWriteCount++
                        }
                    }
                    expectedStateNames.add(stateTarget.name)
                } else {
                    lastWrittenStateByTabId.remove(tab.id)
                    if (stateTarget.exists()) {
                        stateTarget.delete()
                    }
                }
                tabsArray.put(tab.toMetadataJson())
            }
            lastWrittenStateByTabId.keys.retainAll(activeIds)

            val persistedActiveId = activeTabId
                ?.takeIf { id -> normalTabs.any { it.id == id } }
                ?: normalTabs.firstOrNull()?.id

            val root = JSONObject().apply {
                put(KEY_VERSION, SCHEMA_VERSION)
                if (persistedActiveId != null) {
                    put(KEY_ACTIVE_TAB_ID, persistedActiveId)
                }
                put(KEY_TABS, tabsArray)
            }
            val serializedTabsJson = root.toString()
            if (lastWrittenTabsJson != serializedTabsJson || !tabsFile.exists()) {
                if (writeAtomically(tabsFile, serializedTabsJson)) {
                    lastWrittenTabsJson = serializedTabsJson
                    tabsFileWriteCount++
                }
            }
            pruneOrphansLocked(expectedStateNames)
        }
    }

    fun saveTabState(
        tab: TabModel,
        isDisposableContainer: (String?) -> Boolean = { it == TabContainer.ID_DISPOSABLE },
    ) {
        if (tab.isPrivate || isDisposableContainer(tab.containerId)) return
        val state = tab.serializedState
        if (state.isNullOrBlank()) return
        synchronized(lock) {
            if (!sessionsDir.exists() && !sessionsDir.mkdirs()) {
                return
            }
            val target = stateFile(tab.id)
            if (lastWrittenStateByTabId[tab.id] == state && target.exists()) {
                return
            }
            if (writeAtomically(target, state)) {
                lastWrittenStateByTabId[tab.id] = state
                stateFileWriteCount++
            }
        }
    }

    fun deleteTabState(tabId: String) {
        synchronized(lock) {
            lastWrittenStateByTabId.remove(tabId)
            val target = stateFile(tabId)
            val tmp = File(sessionsDir, "${target.name}$TMP_SUFFIX")
            if (target.exists()) target.delete()
            if (tmp.exists()) tmp.delete()
        }
    }

    fun load(): RestoredSession {
        return if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) {
            try {
                ioExecutor.submit<RestoredSession> { loadInternal() }.get()
            } catch (_: Exception) {
                RestoredSession(emptyList(), null)
            }
        } else {
            loadInternal()
        }
    }

    private fun loadInternal(): RestoredSession {
        synchronized(lock) {
            if (!tabsFile.exists()) {
                pruneOrphansLocked(emptySet())
                return RestoredSession(emptyList(), null)
            }

            val root = try {
                JSONObject(tabsFile.readText(Charsets.UTF_8))
            } catch (_: IOException) {
                return RestoredSession(emptyList(), null)
            } catch (_: JSONException) {
                return RestoredSession(emptyList(), null)
            }

            val tabsArray = root.optJSONArray(KEY_TABS) ?: JSONArray()
            val expectedStateNames = HashSet<String>(tabsArray.length())
            val restoredTabs = mutableListOf<TabModel>()

            for (i in 0 until tabsArray.length()) {
                val obj = tabsArray.optJSONObject(i) ?: continue
                if (obj.optBoolean(KEY_IS_PRIVATE, false)) continue
                val containerId = obj.optString(KEY_CONTAINER_ID).takeIf { it.isNotBlank() }
                if (containerId == TabContainer.ID_DISPOSABLE) continue
                val id = obj.optString(KEY_ID)
                if (id.isBlank()) continue

                val file = stateFile(id)
                val serialized = if (file.exists()) {
                    try {
                        expectedStateNames.add(file.name)
                        file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
                    } catch (_: IOException) {
                        null
                    }
                } else {
                    null
                }

                val createdAt = obj.optLong(KEY_CREATED_AT, 0L)
                restoredTabs.add(
                    TabModel(
                        id = id,
                        url = obj.optString(KEY_URL),
                        title = obj.optString(KEY_TITLE),
                        isPrivate = false,
                        isDesktopMode = obj.optBoolean(KEY_IS_DESKTOP_MODE, false),
                        parentTabId = obj.optString(KEY_PARENT_TAB_ID).takeIf { it.isNotBlank() },
                        createdAt = createdAt,
                        lastAccessedAt = obj.optLong(KEY_LAST_ACCESSED_AT, createdAt),
                        thumbnailPath = obj.optString(KEY_THUMBNAIL_PATH).takeIf { it.isNotBlank() },
                        isSuspended = true,
                        serializedState = serialized,
                        containerId = containerId,
                        isPinned = obj.optBoolean(KEY_IS_PINNED, false),
                    ),
                )
            }

            pruneOrphansLocked(expectedStateNames)
            lastWrittenStateByTabId.clear()
            restoredTabs.forEach { tab ->
                val state = tab.serializedState
                if (!state.isNullOrBlank()) {
                    lastWrittenStateByTabId[tab.id] = state
                }
            }
            lastWrittenTabsJson = null

            val savedActive = root.optString(KEY_ACTIVE_TAB_ID).takeIf { it.isNotBlank() }
            val resolvedActive = savedActive
                ?.takeIf { id -> restoredTabs.any { it.id == id } }
                ?: restoredTabs.firstOrNull()?.id

            return RestoredSession(tabs = restoredTabs, activeTabId = resolvedActive)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            lastWrittenStateByTabId.clear()
            lastWrittenTabsJson = null
            if (!sessionsDir.exists()) return
            sessionsDir.listFiles()?.forEach { file ->
                if (file.name == TABS_FILE_NAME ||
                    file.name == "$TABS_FILE_NAME$TMP_SUFFIX" ||
                    isStateOrTempFile(file.name)
                ) {
                    file.delete()
                }
            }
        }
    }

    private fun pruneOrphansLocked(expectedStateNames: Set<String>) {
        val entries = sessionsDir.listFiles() ?: return
        for (file in entries) {
            val name = file.name
            if (name.endsWith(TMP_SUFFIX)) {
                file.delete()
            } else if (name.startsWith(STATE_FILE_PREFIX) &&
                name.endsWith(STATE_FILE_SUFFIX) &&
                name !in expectedStateNames
            ) {
                file.delete()
            }
        }
    }

    private fun writeAtomically(target: File, content: String): Boolean {
        val tmp = File(sessionsDir, "${target.name}$TMP_SUFFIX")
        return try {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (tmp.renameTo(target)) {
                true
            } else {
                if (target.exists()) target.delete()
                val moved = tmp.renameTo(target)
                if (!moved) tmp.delete()
                moved
            }
        } catch (_: IOException) {
            if (tmp.exists()) tmp.delete()
            false
        }
    }

    private fun stateFile(tabId: String): File =
        File(sessionsDir, "$STATE_FILE_PREFIX${sanitizeId(tabId)}$STATE_FILE_SUFFIX")

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private fun isStateOrTempFile(name: String): Boolean =
        name.endsWith(TMP_SUFFIX) || (name.startsWith(STATE_FILE_PREFIX) && name.endsWith(STATE_FILE_SUFFIX))

    private fun TabModel.toMetadataJson(): JSONObject = JSONObject().apply {
        put(KEY_ID, id)
        put(KEY_URL, url)
        put(KEY_TITLE, title)
        put(KEY_IS_DESKTOP_MODE, isDesktopMode)
        if (parentTabId != null) put(KEY_PARENT_TAB_ID, parentTabId)
        if (!containerId.isNullOrBlank()) put(KEY_CONTAINER_ID, containerId)
        put(KEY_CREATED_AT, createdAt)
        put(KEY_LAST_ACCESSED_AT, lastAccessedAt)
        if (thumbnailPath != null) put(KEY_THUMBNAIL_PATH, thumbnailPath)
        put(KEY_IS_PINNED, isPinned)
    }

    companion object {
        const val SESSIONS_DIR_NAME = "sessions"
        private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "CorsacSessionIO").apply {
                isDaemon = true
            }
        }
        const val TABS_FILE_NAME = "tabs.json"
        private const val STATE_FILE_PREFIX = "state_"
        private const val STATE_FILE_SUFFIX = ".json"
        private const val TMP_SUFFIX = ".tmp"
        private const val SCHEMA_VERSION = 1

        private const val KEY_VERSION = "version"
        private const val KEY_ACTIVE_TAB_ID = "activeTabId"
        private const val KEY_TABS = "tabs"
        private const val KEY_ID = "id"
        private const val KEY_URL = "url"
        private const val KEY_TITLE = "title"
        private const val KEY_IS_PRIVATE = "isPrivate"
        private const val KEY_CONTAINER_ID = "containerId"
        private const val KEY_IS_DESKTOP_MODE = "isDesktopMode"
        private const val KEY_PARENT_TAB_ID = "parentTabId"
        private const val KEY_CREATED_AT = "createdAt"
        private const val KEY_LAST_ACCESSED_AT = "lastAccessedAt"
        private const val KEY_THUMBNAIL_PATH = "thumbnailPath"
        private const val KEY_IS_PINNED = "isPinned"
    }
}
