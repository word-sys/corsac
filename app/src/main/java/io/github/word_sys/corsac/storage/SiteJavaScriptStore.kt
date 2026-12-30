// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache over [SitePermissionRepository] for per-origin JavaScript rules so
 * navigation delegates can resolve `allowJavascript` on the UI thread with zero disk I/O.
 * Private-tab overrides live strictly in memory and never touch Room.
 */
class SiteJavaScriptStore(
    private val repository: SitePermissionRepository,
) {
    private val normalOverrides = ConcurrentHashMap<String, Boolean>()
    private val privateOverrides = ConcurrentHashMap<String, Boolean>()

    suspend fun preload() {
        val entries = runCatching { repository.listAll() }.getOrDefault(emptyList())
        preloadFrom(entries)
    }

    fun preloadFrom(entries: List<SitePermissionEntity>) {
        normalOverrides.clear()
        for (entity in entries) {
            if (entity.permissionType == PERMISSION_TYPE_JAVASCRIPT) {
                normalOverrides[entity.origin] = entity.allowed
            }
        }
    }

    fun isJavascriptAllowed(
        url: String?,
        isPrivate: Boolean,
        defaultAllowed: Boolean = true,
    ): Boolean {
        val origin = SitePermissionRepository.normalizeOrigin(url) ?: return true
        return if (isPrivate) {
            privateOverrides[origin] ?: normalOverrides[origin] ?: defaultAllowed
        } else {
            normalOverrides[origin] ?: defaultAllowed
        }
    }

    suspend fun setJavascriptAllowed(
        url: String?,
        allowed: Boolean,
        isPrivate: Boolean,
        defaultAllowed: Boolean = true,
    ): String? {
        val origin = SitePermissionRepository.normalizeOrigin(url) ?: return null
        if (isPrivate) {
            privateOverrides[origin] = allowed
            return origin
        }
        if (allowed == defaultAllowed) {
            normalOverrides.remove(origin)
            repository.deletePermission(origin, PERMISSION_TYPE_JAVASCRIPT)
        } else {
            normalOverrides[origin] = allowed
            repository.setPermission(origin, PERMISSION_TYPE_JAVASCRIPT, allowed = allowed)
        }
        return origin
    }

    fun syncNormalOverride(origin: String, allowed: Boolean?) {
        val normalized = SitePermissionRepository.normalizeOrigin(origin) ?: return
        if (allowed == null) {
            normalOverrides.remove(normalized)
        } else {
            normalOverrides[normalized] = allowed
        }
    }

    fun clearPrivate() {
        privateOverrides.clear()
    }

    fun clearHost(host: String) {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (normalizedHost.isEmpty()) return
        removeMatchingHost(normalOverrides, normalizedHost)
        removeMatchingHost(privateOverrides, normalizedHost)
    }

    fun clearAll() {
        normalOverrides.clear()
        privateOverrides.clear()
    }

    private fun removeMatchingHost(map: ConcurrentHashMap<String, Boolean>, host: String) {
        val exactSuffix = "://$host"
        val portPrefix = "://$host:"
        val keysEnum = map.keys()
        val toRemove = ArrayList<String>()
        while (keysEnum.hasMoreElements()) {
            val origin = keysEnum.nextElement()
            if (origin == host || origin.endsWith(exactSuffix) || origin.contains(portPrefix)) {
                toRemove.add(origin)
            }
        }
        for (key in toRemove) {
            map.remove(key)
        }
    }

    companion object {
        const val PERMISSION_TYPE_JAVASCRIPT = "javascript"
    }
}
