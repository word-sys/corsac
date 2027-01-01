// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BackupRepository(
    private val bookmarkRepository: BookmarkRepository,
    private val sitePermissionRepository: SitePermissionRepository,
    private val searchEngineStore: SearchEngineStore,
    private val containerStore: ContainerStore,
    private val preferences: CorsacPreferences,
    private val themeStore: ThemeStore? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pinnedTabsProvider: () -> List<PinnedTabBackup> = { emptyList() },
    private val onRestorePinnedTabs: (List<PinnedTabBackup>) -> Int = { 0 },
    private val installedExtensionsProvider: () -> List<ExtensionManifestEntry> = { emptyList() },
    private val installedExtensionIdsProvider: () -> Set<String> = { emptySet() },
) {
    data class PinnedTabBackup(
        val url: String,
        val title: String,
        val isDesktopMode: Boolean = false,
        val containerId: String? = null,
        val containerName: String? = null,
    )

    data class ExtensionManifestEntry(
        val id: String,
        val name: String,
        val version: String = "",
        val enabled: Boolean = true,
    ) {
        fun amoReinstallUrl(): String = buildAmoAddonUrl(id)
    }

    data class ImportSummary(
        val bookmarksImported: Int,
        val searchEnginesImported: Int,
        val containersImported: Int,
        val sitePermissionsImported: Int,
        val preferencesApplied: Int,
        val customThemesImported: Int = 0,
        val pinnedTabsRestored: Int = 0,
        val extensionManifest: List<ExtensionManifestEntry> = emptyList(),
        val missingExtensions: List<ExtensionManifestEntry> = emptyList(),
        val schemaVersion: Int = SCHEMA_VERSION,
    )

    suspend fun exportEncrypted(
        passphrase: CharArray,
        iterations: Int = EncryptedBackupCodec.DEFAULT_ITERATIONS,
    ): ByteArray = withContext(ioDispatcher) {
        val root = JSONObject().apply {
            put(KEY_FORMAT, FORMAT_ID)
            put(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            put(KEY_EXPORTED_AT, System.currentTimeMillis())
            put(KEY_APP_VERSION, BuildConfig.VERSION_NAME)
            put(KEY_BOOKMARKS, JSONObject(BookmarkHtmlCodec.exportJson(bookmarkRepository.listAll())))
            put(KEY_SEARCH_ENGINES, encodeSearchEngines())
            put(KEY_CONTAINERS, encodeCustomContainers())
            put(KEY_CUSTOM_THEMES, encodeCustomThemes())
            put(KEY_SITE_PERMISSIONS, encodeSitePermissions())
            put(KEY_PREFERENCES, encodePreferences())
            put(KEY_PINNED_TABS, encodePinnedTabs(pinnedTabsProvider()))
            put(KEY_INSTALLED_EXTENSIONS, encodeExtensionManifestArray(installedExtensionsProvider()))
        }
        EncryptedBackupCodec.encrypt(root.toString(), passphrase, iterations)
    }

    suspend fun importEncrypted(
        envelope: ByteArray,
        passphrase: CharArray,
    ): ImportSummary = withContext(ioDispatcher) {
        val json = EncryptedBackupCodec.decrypt(envelope, passphrase)
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            throw EncryptedBackupCodec.InvalidBackupFormatException("Backup payload is not valid JSON")
        }
        val schemaVersion = root.optInt(KEY_SCHEMA_VERSION, -1)
        if (root.optString(KEY_FORMAT) != FORMAT_ID ||
            schemaVersion !in MIN_SUPPORTED_SCHEMA_VERSION..SCHEMA_VERSION
        ) {
            throw EncryptedBackupCodec.InvalidBackupFormatException("Unsupported backup payload schema")
        }

        val bookmarksCount = root.optJSONObject(KEY_BOOKMARKS)?.let { bmObj ->
            val nodes = BookmarkHtmlCodec.parseJson(bmObj.toString())
            BookmarkHtmlCodec.importIntoRepository(nodes, bookmarkRepository)
        } ?: 0

        val enginesCount = root.optJSONObject(KEY_SEARCH_ENGINES)?.let { decodeSearchEngines(it) } ?: 0
        val containersCount = root.optJSONArray(KEY_CONTAINERS)?.let { decodeCustomContainers(it) } ?: 0
        val themesCount = root.optJSONArray(KEY_CUSTOM_THEMES)?.let { decodeCustomThemes(it) } ?: 0
        val permsCount = root.optJSONArray(KEY_SITE_PERMISSIONS)?.let { decodeSitePermissions(it) } ?: 0
        val prefsCount = root.optJSONObject(KEY_PREFERENCES)?.let { decodePreferences(it) } ?: 0
        val pinnedTabs = root.optJSONArray(KEY_PINNED_TABS)?.let { decodePinnedTabs(it) }.orEmpty()
        val pinnedTabsRestored = if (pinnedTabs.isNotEmpty()) {
            onRestorePinnedTabs(pinnedTabs)
        } else {
            0
        }
        val manifest = root.optJSONArray(KEY_INSTALLED_EXTENSIONS)
            ?.let { decodeExtensionManifestArray(it) }
            .orEmpty()
        val installedIds = installedExtensionIdsProvider()
        val missingExtensions = manifest.filter { it.id !in installedIds }

        ImportSummary(
            bookmarksImported = bookmarksCount,
            searchEnginesImported = enginesCount,
            containersImported = containersCount,
            sitePermissionsImported = permsCount,
            preferencesApplied = prefsCount,
            customThemesImported = themesCount,
            pinnedTabsRestored = pinnedTabsRestored,
            extensionManifest = manifest,
            missingExtensions = missingExtensions,
            schemaVersion = schemaVersion,
        )
    }

    private fun encodeSearchEngines(): JSONObject {
        val customArr = JSONArray()
        searchEngineStore.getCustomEngines().forEach { engine ->
            customArr.put(
                JSONObject().apply {
                    put("name", engine.name)
                    put("searchUrlTemplate", engine.searchUrlTemplate)
                    if (engine.suggestionUrlTemplate != null) {
                        put("suggestionUrlTemplate", engine.suggestionUrlTemplate)
                    }
                },
            )
        }
        return JSONObject().apply {
            val active = searchEngineStore.getActiveEngine()
            put("activeEngineId", active.id)
            put("activeEngineTemplate", active.searchUrlTemplate)
            put("customEngines", customArr)
        }
    }

    private fun decodeSearchEngines(obj: JSONObject): Int {
        var added = 0
        val existingByTemplate = searchEngineStore.getAllEngines()
            .associateBy { it.searchUrlTemplate }
            .toMutableMap()

        val customArr = obj.optJSONArray("customEngines")
        if (customArr != null) {
            for (i in 0 until customArr.length()) {
                val item = customArr.optJSONObject(i) ?: continue
                val name = item.optString("name")
                val template = item.optString("searchUrlTemplate")
                val suggest = item.optString("suggestionUrlTemplate").takeIf { it.isNotBlank() }
                if (template in existingByTemplate) continue
                val created = searchEngineStore.addCustomEngine(name, template, suggest)
                if (created != null) {
                    existingByTemplate[created.searchUrlTemplate] = created
                    added += 1
                }
            }
        }
        val activeTemplate = obj.optString("activeEngineTemplate").takeIf { it.isNotBlank() }
        val activeId = obj.optString("activeEngineId").takeIf { it.isNotBlank() }
        val resolvedId = activeTemplate?.let { existingByTemplate[it]?.id } ?: activeId
        if (resolvedId != null) {
            searchEngineStore.setActiveEngine(resolvedId)
        }
        return added
    }

    private fun encodeCustomContainers(): JSONArray {
        val arr = JSONArray()
        containerStore.getCustomContainers().forEach { container ->
            arr.put(
                JSONObject().apply {
                    put("name", container.name)
                    put("colorIndex", container.colorIndex)
                    put("isDisposable", container.isDisposable)
                },
            )
        }
        return arr
    }

    private fun decodeCustomContainers(arr: JSONArray): Int {
        var added = 0
        val existingNames = containerStore.getAllContainers()
            .map { it.name.lowercase() }
            .toMutableSet()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val name = item.optString("name").trim()
            if (name.isEmpty() || name.lowercase() in existingNames) continue
            val created = containerStore.addCustomContainer(
                name = name,
                colorIndex = item.optInt("colorIndex", 0),
                isDisposable = item.optBoolean("isDisposable", false),
            )
            if (created != null) {
                existingNames.add(created.name.lowercase())
                added += 1
            }
        }
        return added
    }

    private fun encodeCustomThemes(): JSONArray {
        val arr = JSONArray()
        themeStore?.getAll().orEmpty().forEach { spec ->
            arr.put(spec.toJsonObject())
        }
        return arr
    }

    private fun decodeCustomThemes(arr: JSONArray): Int {
        val store = themeStore ?: return 0
        var added = 0
        val existingIds = store.getAll().map { it.id }.toMutableSet()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val parsed = CustomThemeSpec.fromJsonObject(item) ?: continue
            if (parsed.id in existingIds) continue
            val saved = store.save(parsed, autoFixOnAccent = false)
            if (saved != null) {
                existingIds.add(saved.id)
                added += 1
            }
        }
        return added
    }

    private suspend fun encodeSitePermissions(): JSONArray {
        val arr = JSONArray()
        sitePermissionRepository.listAll().forEach { entity ->
            arr.put(
                JSONObject().apply {
                    put("origin", entity.origin)
                    put("permissionType", entity.permissionType)
                    put("allowed", entity.allowed)
                },
            )
        }
        return arr
    }

    private suspend fun decodeSitePermissions(arr: JSONArray): Int {
        var applied = 0
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val origin = item.optString("origin")
            val type = item.optString("permissionType")
            if (!item.has("allowed")) continue
            val allowed = item.optBoolean("allowed")
            if (sitePermissionRepository.setPermission(origin, type, allowed) != null) {
                applied += 1
            }
        }
        return applied
    }

    private fun encodePreferences(): JSONObject = JSONObject().apply {
        put("homepageUrl", preferences.homepageUrl)
        put("restoreTabsOnStartup", preferences.restoreTabsOnStartup)
        put("pictureInPictureEnabled", preferences.pictureInPictureEnabled)
        put("idleTabSleepMode", preferences.idleTabSleepMode)
        put("pullToRefreshEnabled", preferences.pullToRefreshEnabled)
        put("toolbarPosition", preferences.toolbarPositionValue)
        put("hideToolbarOnScroll", preferences.hideToolbarOnScroll)
        put("trackingProtectionLevel", preferences.trackingProtectionLevel)
        put("cookiePolicy", preferences.cookiePolicy)
        put("cookieBannerMode", preferences.cookieBannerMode)
        put("queryParameterStrippingMode", preferences.queryParameterStrippingMode)
        put("stripTrackingOnShareEnabled", preferences.stripTrackingOnShareEnabled)
        put("bounceTrackingProtectionMode", preferences.bounceTrackingProtectionMode)
        put("fingerprintingProtectionMode", preferences.fingerprintingProtectionMode)
        put("resistFingerprintingEnabled", preferences.resistFingerprintingEnabled)
        put("httpsOnlyMode", preferences.httpsOnlyMode)
        put("safeBrowsingEnabled", preferences.safeBrowsingEnabled)
        put("safeBrowsingRealTimeEnabled", preferences.safeBrowsingRealTimeEnabled)
        put("globalPrivacyControlEnabled", preferences.globalPrivacyControlEnabled)
        put("sendDoNotTrackEnabled", preferences.sendDoNotTrackEnabled)
        put("privateFlagSecureEnabled", preferences.privateFlagSecureEnabled)
        put("privateAutoCloseMode", preferences.privateAutoCloseMode)
        put("lockPrivateAndBackupEnabled", preferences.lockPrivateAndBackupEnabled)
        put("webrtcPolicy", preferences.webrtcPolicy)
        put("refererTrimmingPolicy", preferences.refererTrimmingPolicy)
        put("dohMode", preferences.dohMode)
        put("dohProvider", preferences.dohProvider)
        put("dohCustomUri", preferences.dohCustomUri)
        put("dohExcludedDomainsRaw", preferences.dohExcludedDomainsRaw)
        put("proxyMode", preferences.proxyMode)
        put("proxyHost", preferences.proxyHost)
        put("proxyPort", preferences.proxyPort)
        put("proxyNoProxyFor", preferences.proxyNoProxyFor)
        put("clearDataOnQuitEnabled", preferences.clearDataOnQuitEnabled)
        put("clearOnQuitCategories", JSONArray(preferences.clearOnQuitCategories.sorted()))
        put("showBurnSessionAction", preferences.showBurnSessionAction)
        put("automaticFontSizing", preferences.automaticFontSizing)
        put("fontSizePercent", preferences.fontSizePercent)
        put("openLinksInExternalApps", preferences.openLinksInAppsPolicy)
        put("blockWebFontsEnabled", preferences.blockWebFontsEnabled)
        put("reduceVisualEffectsEnabled", preferences.reduceVisualEffectsEnabled)
        put("enginePerformanceMode", preferences.enginePerformanceMode)
        put("imageLoadingPolicy", preferences.imageLoadingPolicy)
        put("defaultJavascriptEnabled", preferences.defaultJavascriptEnabled)
        put("autoplayPolicy", preferences.autoplayPolicy.prefValue)
        put("hardenedJsNoJitEnabled", preferences.hardenedJsNoJitEnabled)
        preferences.appThemeValue?.let { put("appTheme", it) }
        put("uiShapeStyle", preferences.uiShapeStyle.prefValue)
        put("toolbarDensity", preferences.toolbarDensity.prefValue)
        put("showCardBorders", preferences.showCardBorders)
        put("homeShowWordmark", preferences.homeShowWordmark)
        put("homeShowQuickChips", preferences.homeShowQuickChips)
        put("homeShowTopSites", preferences.homeShowTopSites)
    }

    private fun decodePreferences(obj: JSONObject): Int {
        var applied = 0
        if (obj.has("homepageUrl")) { preferences.homepageUrl = obj.optString("homepageUrl"); applied++ }
        if (obj.has("restoreTabsOnStartup")) { preferences.restoreTabsOnStartup = obj.optBoolean("restoreTabsOnStartup"); applied++ }
        if (obj.has("pictureInPictureEnabled")) { preferences.pictureInPictureEnabled = obj.optBoolean("pictureInPictureEnabled"); applied++ }
        if (obj.has("idleTabSleepMode")) { preferences.idleTabSleepMode = obj.optString("idleTabSleepMode"); applied++ }
        if (obj.has("pullToRefreshEnabled")) { preferences.pullToRefreshEnabled = obj.optBoolean("pullToRefreshEnabled"); applied++ }
        if (obj.has("toolbarPosition")) { preferences.toolbarPositionValue = obj.optString("toolbarPosition"); applied++ }
        if (obj.has("hideToolbarOnScroll")) { preferences.hideToolbarOnScroll = obj.optBoolean("hideToolbarOnScroll"); applied++ }
        if (obj.has("trackingProtectionLevel")) { preferences.trackingProtectionLevel = obj.optString("trackingProtectionLevel"); applied++ }
        if (obj.has("cookiePolicy")) { preferences.cookiePolicy = obj.optString("cookiePolicy"); applied++ }
        if (obj.has("cookieBannerMode")) { preferences.cookieBannerMode = obj.optString("cookieBannerMode"); applied++ }
        if (obj.has("queryParameterStrippingMode")) { preferences.queryParameterStrippingMode = obj.optString("queryParameterStrippingMode"); applied++ }
        if (obj.has("stripTrackingOnShareEnabled")) { preferences.stripTrackingOnShareEnabled = obj.optBoolean("stripTrackingOnShareEnabled"); applied++ }
        if (obj.has("bounceTrackingProtectionMode")) { preferences.bounceTrackingProtectionMode = obj.optString("bounceTrackingProtectionMode"); applied++ }
        if (obj.has("fingerprintingProtectionMode")) { preferences.fingerprintingProtectionMode = obj.optString("fingerprintingProtectionMode"); applied++ }
        if (obj.has("resistFingerprintingEnabled")) { preferences.resistFingerprintingEnabled = obj.optBoolean("resistFingerprintingEnabled"); applied++ }
        if (obj.has("httpsOnlyMode")) { preferences.httpsOnlyMode = obj.optString("httpsOnlyMode"); applied++ }
        if (obj.has("safeBrowsingEnabled")) { preferences.safeBrowsingEnabled = obj.optBoolean("safeBrowsingEnabled"); applied++ }
        if (obj.has("safeBrowsingRealTimeEnabled")) { preferences.safeBrowsingRealTimeEnabled = obj.optBoolean("safeBrowsingRealTimeEnabled"); applied++ }
        if (obj.has("globalPrivacyControlEnabled")) { preferences.globalPrivacyControlEnabled = obj.optBoolean("globalPrivacyControlEnabled"); applied++ }
        if (obj.has("sendDoNotTrackEnabled")) { preferences.sendDoNotTrackEnabled = obj.optBoolean("sendDoNotTrackEnabled"); applied++ }
        if (obj.has("privateFlagSecureEnabled")) { preferences.privateFlagSecureEnabled = obj.optBoolean("privateFlagSecureEnabled"); applied++ }
        if (obj.has("privateAutoCloseMode")) { preferences.privateAutoCloseMode = obj.optString("privateAutoCloseMode"); applied++ }
        if (obj.has("lockPrivateAndBackupEnabled")) { preferences.lockPrivateAndBackupEnabled = obj.optBoolean("lockPrivateAndBackupEnabled"); applied++ }
        if (obj.has("webrtcPolicy")) { preferences.webrtcPolicy = obj.optString("webrtcPolicy"); applied++ }
        if (obj.has("refererTrimmingPolicy")) { preferences.refererTrimmingPolicy = obj.optString("refererTrimmingPolicy"); applied++ }
        if (obj.has("dohMode")) { preferences.dohMode = obj.optString("dohMode"); applied++ }
        if (obj.has("dohProvider")) { preferences.dohProvider = obj.optString("dohProvider"); applied++ }
        if (obj.has("dohCustomUri")) { preferences.dohCustomUri = obj.optString("dohCustomUri"); applied++ }
        if (obj.has("dohExcludedDomainsRaw")) { preferences.dohExcludedDomainsRaw = obj.optString("dohExcludedDomainsRaw"); applied++ }
        if (obj.has("proxyMode")) { preferences.proxyMode = obj.optString("proxyMode"); applied++ }
        if (obj.has("proxyHost")) { preferences.proxyHost = obj.optString("proxyHost"); applied++ }
        if (obj.has("proxyPort")) { preferences.proxyPort = obj.optInt("proxyPort"); applied++ }
        if (obj.has("proxyNoProxyFor")) { preferences.proxyNoProxyFor = obj.optString("proxyNoProxyFor"); applied++ }
        if (obj.has("clearDataOnQuitEnabled")) { preferences.clearDataOnQuitEnabled = obj.optBoolean("clearDataOnQuitEnabled"); applied++ }
        if (obj.has("showBurnSessionAction")) { preferences.showBurnSessionAction = obj.optBoolean("showBurnSessionAction"); applied++ }
        obj.optJSONArray("clearOnQuitCategories")?.let { catArr ->
            val set = mutableSetOf<String>()
            for (i in 0 until catArr.length()) {
                val value = catArr.optString(i)
                if (value.isNotBlank()) set.add(value)
            }
            preferences.clearOnQuitCategories = set
            applied++
        }
        if (obj.has("automaticFontSizing")) { preferences.automaticFontSizing = obj.optBoolean("automaticFontSizing"); applied++ }
        if (obj.has("fontSizePercent")) { preferences.fontSizePercent = obj.optInt("fontSizePercent"); applied++ }
        if (obj.has("openLinksInExternalApps")) { preferences.openLinksInAppsPolicy = obj.optString("openLinksInExternalApps"); applied++ }
        if (obj.has("blockWebFontsEnabled")) { preferences.blockWebFontsEnabled = obj.optBoolean("blockWebFontsEnabled"); applied++ }
        if (obj.has("reduceVisualEffectsEnabled")) { preferences.reduceVisualEffectsEnabled = obj.optBoolean("reduceVisualEffectsEnabled"); applied++ }
        if (obj.has("enginePerformanceMode")) { preferences.enginePerformanceMode = obj.optString("enginePerformanceMode"); applied++ }
        if (obj.has("imageLoadingPolicy")) { preferences.imageLoadingPolicy = obj.optString("imageLoadingPolicy"); applied++ }
        if (obj.has("defaultJavascriptEnabled")) { preferences.defaultJavascriptEnabled = obj.optBoolean("defaultJavascriptEnabled"); applied++ }
        if (obj.has("autoplayPolicy")) { preferences.autoplayPolicy = AutoplayPolicy.fromPrefValue(obj.optString("autoplayPolicy")); applied++ }
        if (obj.has("hardenedJsNoJitEnabled")) { preferences.hardenedJsNoJitEnabled = obj.optBoolean("hardenedJsNoJitEnabled"); applied++ }
        val rawAppTheme = when {
            obj.has("appTheme") -> obj.optString("appTheme", "")
            obj.has("app_theme") -> obj.optString("app_theme", "")
            else -> null
        }
        if (!rawAppTheme.isNullOrBlank()) {
            val trimmed = rawAppTheme.trim()
            val builtIn = AppThemePalette.fromPrefValue(trimmed)
            if (builtIn != null) {
                preferences.appThemeValue = builtIn.prefValue
                applied++
            } else if (trimmed.startsWith(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)) {
                val customId = trimmed.removePrefix(CustomThemeSpec.CUSTOM_THEME_PREF_PREFIX)
                if (CustomThemeSpec.isValidId(customId) && themeStore?.findById(customId) != null) {
                    preferences.appThemeValue = trimmed
                    applied++
                }
            }
        }
        val rawShapeStyle = when {
            obj.has("uiShapeStyle") -> obj.optString("uiShapeStyle", "")
            obj.has("ui_shape_style") -> obj.optString("ui_shape_style", "")
            else -> null
        }
        if (!rawShapeStyle.isNullOrBlank()) {
            preferences.uiShapeStyle = UiShapeStyle.fromPrefValue(rawShapeStyle)
            applied++
        }
        val rawToolbarDensity = when {
            obj.has("toolbarDensity") -> obj.optString("toolbarDensity", "")
            obj.has("toolbar_density") -> obj.optString("toolbar_density", "")
            else -> null
        }
        if (!rawToolbarDensity.isNullOrBlank()) {
            preferences.toolbarDensity = ToolbarDensity.fromPrefValue(rawToolbarDensity)
            applied++
        }
        when {
            obj.has("showCardBorders") -> {
                preferences.showCardBorders = obj.optBoolean("showCardBorders")
                applied++
            }
            obj.has("show_card_borders") -> {
                preferences.showCardBorders = obj.optBoolean("show_card_borders")
                applied++
            }
        }
        if (obj.has("homeShowWordmark")) { preferences.homeShowWordmark = obj.optBoolean("homeShowWordmark"); applied++ }
        if (obj.has("homeShowQuickChips")) { preferences.homeShowQuickChips = obj.optBoolean("homeShowQuickChips"); applied++ }
        if (obj.has("homeShowTopSites")) { preferences.homeShowTopSites = obj.optBoolean("homeShowTopSites"); applied++ }
        return applied
    }

    companion object {
        private const val FORMAT_ID = "corsac-backup"
        const val MIN_SUPPORTED_SCHEMA_VERSION = 1
        const val SCHEMA_VERSION = 2
        private const val KEY_FORMAT = "format"
        private const val KEY_SCHEMA_VERSION = "schemaVersion"
        private const val KEY_EXPORTED_AT = "exportedAt"
        private const val KEY_APP_VERSION = "appVersion"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_SEARCH_ENGINES = "searchEngines"
        private const val KEY_CONTAINERS = "containers"
        private const val KEY_CUSTOM_THEMES = "customThemes"
        private const val KEY_SITE_PERMISSIONS = "sitePermissions"
        private const val KEY_PREFERENCES = "preferences"
        private const val KEY_PINNED_TABS = "pinnedTabs"
        private const val KEY_INSTALLED_EXTENSIONS = "installedExtensions"
        const val AMO_ADDON_SEARCH_BASE = "https://addons.mozilla.org/android/search/?q="
        const val AMO_ADDON_DETAIL_BASE = "https://addons.mozilla.org/android/addon/"

        fun buildAmoAddonUrl(extensionId: String): String {
            val clean = extensionId.trim()
            if (clean.isEmpty()) return "https://addons.mozilla.org/android/"
            val encoded = runCatching { URLEncoder.encode(clean, "UTF-8") }.getOrDefault(clean)
            return "$AMO_ADDON_SEARCH_BASE$encoded"
        }

        fun encodePinnedTabs(entries: List<PinnedTabBackup>): JSONArray {
            val arr = JSONArray()
            entries.forEach { entry ->
                val cleanUrl = entry.url.trim()
                if (cleanUrl.isEmpty()) return@forEach
                arr.put(
                    JSONObject().apply {
                        put("url", cleanUrl)
                        put("title", entry.title.trim())
                        put("isDesktopMode", entry.isDesktopMode)
                        entry.containerId?.takeIf { it.isNotBlank() }?.let { put("containerId", it) }
                        entry.containerName?.takeIf { it.isNotBlank() }?.let { put("containerName", it) }
                    },
                )
            }
            return arr
        }

        fun decodePinnedTabs(arr: JSONArray): List<PinnedTabBackup> {
            val result = ArrayList<PinnedTabBackup>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val url = item.optString("url").trim()
                if (url.isEmpty()) continue
                result.add(
                    PinnedTabBackup(
                        url = url,
                        title = item.optString("title").trim(),
                        isDesktopMode = item.optBoolean("isDesktopMode", false),
                        containerId = item.optString("containerId").trim().takeIf { it.isNotEmpty() },
                        containerName = item.optString("containerName").trim().takeIf { it.isNotEmpty() },
                    ),
                )
            }
            return result
        }

        fun encodeExtensionManifestArray(entries: List<ExtensionManifestEntry>): JSONArray {
            val arr = JSONArray()
            entries.forEach { entry ->
                val cleanId = entry.id.trim()
                if (cleanId.isEmpty()) return@forEach
                arr.put(
                    JSONObject().apply {
                        put("id", cleanId)
                        put("name", entry.name.trim().ifEmpty { cleanId })
                        put("version", entry.version.trim())
                        put("enabled", entry.enabled)
                    },
                )
            }
            return arr
        }

        fun decodeExtensionManifestArray(arr: JSONArray): List<ExtensionManifestEntry> {
            val seen = HashSet<String>()
            val result = ArrayList<ExtensionManifestEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                if (id.isEmpty() || !seen.add(id)) continue
                result.add(
                    ExtensionManifestEntry(
                        id = id,
                        name = item.optString("name").trim().ifEmpty { id },
                        version = item.optString("version").trim(),
                        enabled = item.optBoolean("enabled", true),
                    ),
                )
            }
            return result
        }

        fun encodeExtensionManifestJson(entries: List<ExtensionManifestEntry>): String =
            encodeExtensionManifestArray(entries).toString()

        fun decodeExtensionManifestJson(rawJson: String?): List<ExtensionManifestEntry> {
            if (rawJson.isNullOrBlank()) return emptyList()
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return decodeExtensionManifestArray(arr)
        }
    }
}
