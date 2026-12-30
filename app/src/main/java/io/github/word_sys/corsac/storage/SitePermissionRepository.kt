// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.dao.SitePermissionDao
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SitePermissionRepository(
    private val dao: SitePermissionDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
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
        dao.delete(normalizedOrigin, normalizedType) > 0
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
        dao.deleteOrigin(normalizedOrigin)
    }

    suspend fun deleteForHost(host: String): Int = withContext(ioDispatcher) {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (normalizedHost.isEmpty()) return@withContext 0
        val escaped = escapeLike(normalizedHost)
        dao.deleteForHost(
            host = normalizedHost,
            schemePattern = "%://$escaped",
            schemePortPattern = "%://$escaped:%",
        )
    }

    suspend fun clearAll(): Int = withContext(ioDispatcher) {
        dao.clearAll()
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
