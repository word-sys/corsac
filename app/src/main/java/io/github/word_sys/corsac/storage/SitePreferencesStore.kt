// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class SitePreferencesStore(
    private val repository: SitePermissionRepository,
) {
    enum class UserAgentPreset(val key: String, val userAgent: String?) {
        DEFAULT("default", null),
        DESKTOP_LINUX(
            "desktop_linux",
            "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0",
        ),
        CHROME_ANDROID(
            "chrome_android",
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        ),
        SAFARI_IOS(
            "safari_ios",
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1",
        ),
        CUSTOM("custom", null),
        ;

        companion object {
            fun fromKey(key: String?): UserAgentPreset? =
                values().firstOrNull { it.key == key }
        }
    }

    data class UserAgentSelection(
        val preset: UserAgentPreset = UserAgentPreset.DEFAULT,
        val customUserAgent: String? = null,
    ) {
        fun effectiveUserAgent(): String? = when (preset) {
            UserAgentPreset.DEFAULT -> null
            UserAgentPreset.CUSTOM -> sanitizeUserAgent(customUserAgent)
            else -> preset.userAgent
        }

        val isDefault: Boolean
            get() = preset == UserAgentPreset.DEFAULT || effectiveUserAgent() == null
    }

    private val normalZoomOverrides = ConcurrentHashMap<String, Int>()
    private val privateZoomOverrides = ConcurrentHashMap<String, Int>()
    private val normalUaOverrides = ConcurrentHashMap<String, UserAgentSelection>()
    private val privateUaOverrides = ConcurrentHashMap<String, UserAgentSelection>()

    suspend fun preload() {
        val entries = runCatching { repository.listAll() }.getOrDefault(emptyList())
        preloadFrom(entries)
    }

    fun preloadFrom(entries: List<SitePermissionEntity>) {
        normalZoomOverrides.clear()
        normalUaOverrides.clear()
        for (entity in entries) {
            decodeZoomPermissionType(entity.permissionType)?.let { zoom ->
                if (zoom != DEFAULT_ZOOM_PERCENT) {
                    normalZoomOverrides[entity.origin] = zoom
                }
            }
            decodeUserAgentPermissionType(entity.permissionType)?.let { selection ->
                if (!selection.isDefault) {
                    normalUaOverrides[entity.origin] = selection
                }
            }
        }
    }

    fun getZoomPercent(url: String?, isPrivate: Boolean): Int {
        val origin = SitePermissionRepository.normalizeOrigin(url) ?: return DEFAULT_ZOOM_PERCENT
        val source = if (isPrivate) privateZoomOverrides else normalZoomOverrides
        return source[origin] ?: DEFAULT_ZOOM_PERCENT
    }

    suspend fun setZoomPercent(
        url: String?,
        percent: Int,
        isPrivate: Boolean,
    ): Int {
        val origin = SitePermissionRepository.normalizeOrigin(url) ?: return DEFAULT_ZOOM_PERCENT
        val clamped = clampZoomPercent(percent)
        if (isPrivate) {
            if (clamped == DEFAULT_ZOOM_PERCENT) {
                privateZoomOverrides.remove(origin)
            } else {
                privateZoomOverrides[origin] = clamped
            }
            return clamped
        }
        if (clamped == DEFAULT_ZOOM_PERCENT) {
            normalZoomOverrides.remove(origin)
            repository.deletePermissionsWithPrefix(origin, PREFIX_ZOOM)
        } else {
            normalZoomOverrides[origin] = clamped
            repository.deletePermissionsWithPrefix(origin, PREFIX_ZOOM)
            repository.setPermission(origin, encodeZoomPermissionType(clamped), allowed = true)
        }
        return clamped
    }

    fun getUserAgentSelection(url: String?, isPrivate: Boolean): UserAgentSelection {
        val origin = SitePermissionRepository.normalizeOrigin(url)
            ?: return UserAgentSelection(UserAgentPreset.DEFAULT)
        val source = if (isPrivate) privateUaOverrides else normalUaOverrides
        return source[origin] ?: UserAgentSelection(UserAgentPreset.DEFAULT)
    }

    fun getEffectiveUserAgent(url: String?, isPrivate: Boolean): String? =
        getUserAgentSelection(url, isPrivate).effectiveUserAgent()

    suspend fun setUserAgentSelection(
        url: String?,
        selection: UserAgentSelection,
        isPrivate: Boolean,
    ): UserAgentSelection {
        val normalized = normalizeSelection(selection)
        val origin = SitePermissionRepository.normalizeOrigin(url)
            ?: return UserAgentSelection(UserAgentPreset.DEFAULT)
        if (isPrivate) {
            if (normalized.isDefault) {
                privateUaOverrides.remove(origin)
            } else {
                privateUaOverrides[origin] = normalized
            }
            return normalized
        }
        if (normalized.isDefault) {
            normalUaOverrides.remove(origin)
            repository.deletePermissionsWithPrefix(origin, PREFIX_USER_AGENT)
        } else {
            val encoded = encodeUserAgentPermissionType(normalized)
                ?: return UserAgentSelection(UserAgentPreset.DEFAULT)
            normalUaOverrides[origin] = normalized
            repository.deletePermissionsWithPrefix(origin, PREFIX_USER_AGENT)
            repository.setPermission(origin, encoded, allowed = true)
        }
        return normalized
    }

    fun clearPrivate() {
        privateZoomOverrides.clear()
        privateUaOverrides.clear()
    }

    fun clearHost(host: String) {
        val normalizedHost = host.trim().lowercase(Locale.ROOT)
        if (normalizedHost.isEmpty()) return
        removeMatchingHost(normalZoomOverrides, normalizedHost)
        removeMatchingHost(privateZoomOverrides, normalizedHost)
        removeMatchingHost(normalUaOverrides, normalizedHost)
        removeMatchingHost(privateUaOverrides, normalizedHost)
    }

    fun clearAll() {
        normalZoomOverrides.clear()
        privateZoomOverrides.clear()
        normalUaOverrides.clear()
        privateUaOverrides.clear()
    }

    private fun normalizeSelection(selection: UserAgentSelection): UserAgentSelection {
        return when (selection.preset) {
            UserAgentPreset.DEFAULT -> UserAgentSelection(UserAgentPreset.DEFAULT)
            UserAgentPreset.CUSTOM -> {
                val sanitized = sanitizeUserAgent(selection.customUserAgent)
                if (sanitized == null) {
                    UserAgentSelection(UserAgentPreset.DEFAULT)
                } else {
                    UserAgentSelection(UserAgentPreset.CUSTOM, sanitized)
                }
            }
            else -> UserAgentSelection(selection.preset)
        }
    }

    private fun <T : Any> removeMatchingHost(map: ConcurrentHashMap<String, T>, host: String) {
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
        const val PREFIX_ZOOM = "zoom:"
        const val PREFIX_USER_AGENT = "ua:"
        private const val PREFIX_UA_PRESET = "ua:preset:"
        private const val PREFIX_UA_CUSTOM = "ua:custom:"
        const val DEFAULT_ZOOM_PERCENT = 100
        const val MIN_ZOOM_PERCENT = 50
        const val MAX_ZOOM_PERCENT = 200
        const val ZOOM_STEP_PERCENT = 10
        const val MAX_USER_AGENT_LENGTH = 512

        fun isPreferencePermissionType(permissionType: String): Boolean =
            permissionType.startsWith(PREFIX_ZOOM) || permissionType.startsWith(PREFIX_USER_AGENT)

        fun clampZoomPercent(percent: Int): Int =
            percent.coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)

        fun sanitizeUserAgent(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val cleaned = buildString(raw.length) {
                for (ch in raw) {
                    when {
                        ch == '\r' || ch == '\n' -> append(' ')
                        ch.isISOControl() -> Unit
                        else -> append(ch)
                    }
                }
            }.trim()
            if (cleaned.isEmpty()) return null
            return if (cleaned.length > MAX_USER_AGENT_LENGTH) {
                cleaned.substring(0, MAX_USER_AGENT_LENGTH).trim()
            } else {
                cleaned
            }
        }

        fun encodeZoomPermissionType(percent: Int): String =
            "$PREFIX_ZOOM${clampZoomPercent(percent)}"

        fun decodeZoomPermissionType(permissionType: String): Int? {
            if (!permissionType.startsWith(PREFIX_ZOOM)) return null
            val parsed = permissionType.removePrefix(PREFIX_ZOOM).toIntOrNull() ?: return null
            return clampZoomPercent(parsed)
        }

        fun encodeUserAgentPermissionType(selection: UserAgentSelection): String? {
            if (selection.isDefault) return null
            return when (selection.preset) {
                UserAgentPreset.DEFAULT -> null
                UserAgentPreset.CUSTOM -> {
                    val sanitized = sanitizeUserAgent(selection.customUserAgent) ?: return null
                    "$PREFIX_UA_CUSTOM$sanitized"
                }
                else -> "$PREFIX_UA_PRESET${selection.preset.key}"
            }
        }

        fun decodeUserAgentPermissionType(permissionType: String): UserAgentSelection? {
            if (!permissionType.startsWith(PREFIX_USER_AGENT)) return null
            return when {
                permissionType.startsWith(PREFIX_UA_PRESET) -> {
                    val key = permissionType.removePrefix(PREFIX_UA_PRESET)
                    val preset = UserAgentPreset.fromKey(key) ?: return null
                    if (preset == UserAgentPreset.DEFAULT || preset == UserAgentPreset.CUSTOM) return null
                    UserAgentSelection(preset)
                }
                permissionType.startsWith(PREFIX_UA_CUSTOM) -> {
                    val raw = permissionType.removePrefix(PREFIX_UA_CUSTOM)
                    val sanitized = sanitizeUserAgent(raw) ?: return null
                    UserAgentSelection(UserAgentPreset.CUSTOM, sanitized)
                }
                else -> null
            }
        }
    }
}
