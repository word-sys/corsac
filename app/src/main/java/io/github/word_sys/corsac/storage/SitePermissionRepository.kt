// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.dao.SitePermissionDao
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SitePermissionRepository(
    private val dao: SitePermissionDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val normalAutoplayOverrides = ConcurrentHashMap<String, AutoplayPolicy>()
    private val privateAutoplayOverrides = ConcurrentHashMap<String, AutoplayPolicy>()

    fun preloadAutoplayFrom(entries: List<SitePermissionEntity>) {
        normalAutoplayOverrides.clear()
        val grouped = HashMap<String, MutableMap<String, Boolean>>()
        for (entity in entries) {
            if (entity.permissionType == SitePermissionType.AUTOPLAY_AUDIBLE.dbKey ||
                entity.permissionType == SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey
            ) {
                grouped.getOrPut(entity.origin) { HashMap(2) }[entity.permissionType] =
                    entity.allowed
            }
        }
        for ((origin, values) in grouped) {
            val audible = values[SitePermissionType.AUTOPLAY_AUDIBLE.dbKey] ?: false
            val inaudible = values[SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey] ?: true
            normalAutoplayOverrides[origin] = AutoplayPolicy.fromPermissions(audible, inaudible)
        }
    }

    fun getCachedAutoplayPolicy(origin: String?, isPrivate: Boolean): AutoplayPolicy? {
        val normalized = normalizeOrigin(origin) ?: return null
        return if (isPrivate) {
            privateAutoplayOverrides[normalized]
        } else {
            normalAutoplayOverrides[normalized]
        }
    }

    fun getPrivateAutoplayPolicy(origin: String?): AutoplayPolicy? {
        val normalized = normalizeOrigin(origin) ?: return null
        return privateAutoplayOverrides[normalized]
    }

    fun setPrivateAutoplayPolicy(origin: String?, policy: AutoplayPolicy?): Boolean {
        val normalized = normalizeOrigin(origin) ?: return false
        if (policy == null) {
            privateAutoplayOverrides.remove(normalized)
        } else {
            privateAutoplayOverrides[normalized] = policy
        }
        return true
    }

    fun clearPrivateAutoplayPolicies() {
        privateAutoplayOverrides.clear()
    }

    suspend fun getAutoplayPolicy(
        origin: String,
        isPrivate: Boolean = false,
    ): AutoplayPolicy? {
        if (isPrivate) {
            return getPrivateAutoplayPolicy(origin)
        }
        val normalized = normalizeOrigin(origin) ?: return null
        val audible = getPermission(normalized, SitePermissionType.AUTOPLAY_AUDIBLE.dbKey)
        val inaudible = getPermission(normalized, SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey)
        if (audible == null && inaudible == null) {
            normalAutoplayOverrides.remove(normalized)
            return null
        }
        val policy = AutoplayPolicy.fromPermissions(
            audibleAllowed = audible?.allowed ?: false,
            inaudibleAllowed = inaudible?.allowed ?: true,
        )
        normalAutoplayOverrides[normalized] = policy
        return policy
    }

    suspend fun setAutoplayPolicy(
        origin: String,
        policy: AutoplayPolicy?,
        isPrivate: Boolean = false,
    ): Boolean {
        if (isPrivate) {
            return setPrivateAutoplayPolicy(origin, policy)
        }
        val normalized = normalizeOrigin(origin) ?: return false
        if (policy == null) {
            deletePermission(normalized, SitePermissionType.AUTOPLAY_AUDIBLE.dbKey)
            deletePermission(normalized, SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey)
            normalAutoplayOverrides.remove(normalized)
        } else {
            setPermission(
                normalized,
                SitePermissionType.AUTOPLAY_AUDIBLE.dbKey,
                policy.audibleAllowed,
            )
            setPermission(
                normalized,
                SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey,
                policy.inaudibleAllowed,
            )
            normalAutoplayOverrides[normalized] = policy
        }
        return true
    }

    suspend fun setPermission(
        origin: String,
        permissionType: String,
        allowed: Boolean,
    ): SitePermissionEntity? = withContext(ioDispatcher) {
        val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext null
        val normalizedType = permissionType.trim()
        if (normalizedType.isEmpty()) return@withContext null
        val entity = SitePermissionEntity(
            origin = normalizedOrigin,
            permissionType = normalizedType,
            allowed = allowed,
            updatedAt = clock(),
        )
        dao.upsert(entity)
        entity
    }

    suspend fun getPermission(
        origin: String,
        permissionType: String,
    ): SitePermissionEntity? = withContext(ioDispatcher) {
        val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext null
        val normalizedType = permissionType.trim()
        if (normalizedType.isEmpty()) return@withContext null
        dao.find(normalizedOrigin, normalizedType)
    }

    suspend fun isAllowed(
        origin: String,
        permissionType: String,
    ): Boolean? = getPermission(origin, permissionType)?.allowed

    suspend fun listForOrigin(origin: String): List<SitePermissionEntity> =
        withContext(ioDispatcher) {
            val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext emptyList()
            dao.listForOrigin(normalizedOrigin)
        }

    suspend fun listAll(): List<SitePermissionEntity> = withContext(ioDispatcher) {
        dao.listAll()
    }

    suspend fun deletePermission(
        origin: String,
        permissionType: String,
    ): Boolean = withContext(ioDispatcher) {
        val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext false
        val normalizedType = permissionType.trim()
        if (normalizedType.isEmpty()) return@withContext false
        val deleted = dao.delete(normalizedOrigin, normalizedType) > 0
        if (deleted &&
            (normalizedType == SitePermissionType.AUTOPLAY_AUDIBLE.dbKey ||
                normalizedType == SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey)
        ) {
            val remainingAudible = dao.find(normalizedOrigin, SitePermissionType.AUTOPLAY_AUDIBLE.dbKey)
            val remainingInaudible = dao.find(normalizedOrigin, SitePermissionType.AUTOPLAY_INAUDIBLE.dbKey)
            if (remainingAudible == null && remainingInaudible == null) {
                normalAutoplayOverrides.remove(normalizedOrigin)
            } else {
                normalAutoplayOverrides[normalizedOrigin] = AutoplayPolicy.fromPermissions(
                    audibleAllowed = remainingAudible?.allowed ?: false,
                    inaudibleAllowed = remainingInaudible?.allowed ?: true,
                )
            }
        }
        deleted
    }

    suspend fun deletePermissionsWithPrefix(
        origin: String,
        prefix: String,
    ): Int = withContext(ioDispatcher) {
        val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext 0
        if (prefix.isEmpty()) return@withContext 0
        val matching = dao.listForOrigin(normalizedOrigin)
            .filter { it.permissionType.startsWith(prefix) }
        var deleted = 0
        for (entity in matching) {
            deleted += dao.delete(normalizedOrigin, entity.permissionType)
        }
        deleted
    }

    suspend fun deleteOrigin(origin: String): Int = withContext(ioDispatcher) {
        val normalizedOrigin = normalizeOrigin(origin) ?: return@withContext 0
        normalAutoplayOverrides.remove(normalizedOrigin)
        dao.deleteOrigin(normalizedOrigin)
    }

    suspend fun deleteForHost(host: String): Int = withContext(ioDispatcher) {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (normalizedHost.isEmpty()) return@withContext 0
        removeAutoplayForHost(normalAutoplayOverrides, normalizedHost)
        removeAutoplayForHost(privateAutoplayOverrides, normalizedHost)
        val escaped = escapeLike(normalizedHost)
        dao.deleteForHost(
            host = normalizedHost,
            schemePattern = "%://$escaped",
            schemePortPattern = "%://$escaped:%",
        )
    }

    suspend fun clearAll(): Int = withContext(ioDispatcher) {
        normalAutoplayOverrides.clear()
        privateAutoplayOverrides.clear()
        dao.clearAll()
    }

    private fun removeAutoplayForHost(
        map: ConcurrentHashMap<String, AutoplayPolicy>,
        host: String,
    ) {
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
        private val IGNORED_SCHEMES = listOf(
            "about:",
            "data:",
            "javascript:",
            "blob:",
            "moz-extension:",
            "resource:",
        )

        fun normalizeOrigin(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val lower = trimmed.lowercase(Locale.ROOT)
            if (IGNORED_SCHEMES.any { lower.startsWith(it) }) return null

            if (trimmed.contains("://")) {
                return try {
                    val uri = URI(trimmed)
                    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
                    if (scheme != "http" && scheme != "https") return null
                    val rawAuthority = uri.rawAuthority?.substringAfterLast('@')?.takeIf { it.isNotBlank() }
                        ?: return null
                    val parsedHost: String
                    val parsedPort: Int
                    if (rawAuthority.startsWith('[')) {
                        val closeBracket = rawAuthority.indexOf(']')
                        if (closeBracket < 0) return null
                        parsedHost = rawAuthority.substring(0, closeBracket + 1).lowercase(Locale.ROOT)
                        val portPart = rawAuthority.substring(closeBracket + 1)
                        parsedPort = if (portPart.startsWith(':')) {
                            portPart.substring(1).toIntOrNull() ?: return null
                        } else {
                            -1
                        }
                    } else {
                        val colon = rawAuthority.lastIndexOf(':')
                        if (colon >= 0) {
                            parsedHost = rawAuthority.substring(0, colon).lowercase(Locale.ROOT)
                            parsedPort = rawAuthority.substring(colon + 1).toIntOrNull() ?: return null
                        } else {
                            parsedHost = rawAuthority.lowercase(Locale.ROOT)
                            parsedPort = -1
                        }
                    }
                    if (parsedHost.isBlank()) return null
                    val isDefaultPort = (scheme == "http" && parsedPort == 80) ||
                        (scheme == "https" && parsedPort == 443)
                    if (parsedPort > 0 && !isDefaultPort) {
                        "$scheme://$parsedHost:$parsedPort"
                    } else {
                        "$scheme://$parsedHost"
                    }
                } catch (_: URISyntaxException) {
                    null
                }
            }

            if (trimmed.contains(':') || trimmed.contains('/') || trimmed.any { it.isWhitespace() }) {
                return null
            }
            return lower
        }

        private fun escapeLike(value: String): String =
            value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
    }
}
