// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

object PermissionLabels {
    private const val ALL_WEBSITES_LABEL = "Access your data for all websites"

    private val KNOWN_PERMISSIONS = mapOf(
        "<all_urls>" to ALL_WEBSITES_LABEL,
        "tabs" to "Access browser tabs",
        "webRequest" to "Inspect network requests",
        "webRequestBlocking" to "Modify or block network requests",
        "storage" to "Store data locally in the browser",
        "unlimitedStorage" to "Store unlimited amounts of client-side data",
        "cookies" to "Read and modify site cookies",
        "history" to "Access browsing history",
        "downloads" to "Download files and read download history",
        "downloads.open" to "Open downloaded files in external apps",
        "clipboardRead" to "Get data from the clipboard",
        "clipboardWrite" to "Input data to the clipboard",
        "notifications" to "Display notifications to you",
        "bookmarks" to "Read and modify bookmarks",
        "browsingData" to "Clear browsing history, cookies, and related data",
        "management" to "Monitor extension usage and manage themes",
        "nativeMessaging" to "Exchange messages with the browser",
        "privacy" to "Read and modify privacy settings",
        "proxy" to "Control browser proxy settings",
        "webNavigation" to "Access browser activity during navigation",
        "geolocation" to "Access your location",
        "find" to "Read text of open tabs",
        "topSites" to "Access browsing history top sites",
        "sessions" to "Access recently closed tabs",
        "activeTab" to "Access your data for the active tab",
        "scripting" to "Execute scripts on web pages",
        "declarativeNetRequest" to "Block or redirect network requests",
        "declarativeNetRequestWithHostAccess" to "Block or redirect network requests on allowed sites",
        "userScripts" to "Run unverified user scripts on web pages",
    )

    private val DATA_COLLECTION_PERMISSIONS = mapOf(
        "technicalAndInteraction" to "Collect technical and interaction data",
        "browsingActivity" to "Collect browsing activity",
        "websiteActivity" to "Collect website activity",
        "websiteContent" to "Collect website content",
        "searchTerms" to "Collect search terms",
        "locationInfo" to "Collect location information",
        "bookmarksInfo" to "Collect bookmarks information",
        "personallyIdentifyingInfo" to "Collect personally identifying information",
        "authenticationInfo" to "Collect authentication information",
        "financialAndPaymentInfo" to "Collect financial and payment information",
        "healthInfo" to "Collect health information",
    )

    private val ALL_SITES_PATTERNS = setOf(
        "<all_urls>",
        "*://*/*",
        "http://*/*",
        "https://*/*",
        "ws://*/*",
        "wss://*/*",
        "*://*",
    )

    fun formatPermission(permission: String): String? {
        val trimmed = permission.trim()
        if (trimmed.isEmpty()) return null
        KNOWN_PERMISSIONS[trimmed]?.let { return it }
        if (trimmed.contains("://")) {
            return formatHostPattern(trimmed)
        }
        return null
    }

    fun formatHostPattern(pattern: String): String? {
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed in ALL_SITES_PATTERNS) return ALL_WEBSITES_LABEL
        val schemeSep = trimmed.indexOf("://")
        if (schemeSep < 0) return null
        val rest = trimmed.substring(schemeSep + 3)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringBefore(':').trim()
        if (host.isEmpty() || host == "*") return ALL_WEBSITES_LABEL
        return if (host.startsWith("*.")) {
            val domain = host.removePrefix("*.")
            if (domain.isEmpty()) {
                ALL_WEBSITES_LABEL
            } else {
                "Access your data for sites in the $domain domain"
            }
        } else {
            "Access your data for $host"
        }
    }

    fun formatDataCollectionPermission(permission: String): String? {
        val trimmed = permission.trim()
        if (trimmed.isEmpty() || trimmed.equals("none", ignoreCase = true)) return null
        return DATA_COLLECTION_PERMISSIONS[trimmed] ?: "Collect $trimmed data"
    }

    fun formatPermissions(
        permissions: Array<String>?,
        origins: Array<String>? = null,
        dataCollectionPermissions: Array<String>? = null,
    ): List<String> {
        var hasAllSites = false
        val hostLabels = LinkedHashSet<String>()
        val apiLabels = LinkedHashSet<String>()
        val dataLabels = LinkedHashSet<String>()

        fun addOrigin(origin: String) {
            val label = formatHostPattern(origin) ?: return
            if (label == ALL_WEBSITES_LABEL) {
                hasAllSites = true
            } else {
                hostLabels.add(label)
            }
        }

        origins?.forEach(::addOrigin)
        permissions?.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@forEach
            val label = formatPermission(trimmed) ?: return@forEach
            if (label == ALL_WEBSITES_LABEL) {
                hasAllSites = true
            } else if (trimmed.contains("://")) {
                hostLabels.add(label)
            } else {
                apiLabels.add(label)
            }
        }
        dataCollectionPermissions?.forEach { raw ->
            formatDataCollectionPermission(raw)?.let(dataLabels::add)
        }

        val ordered = LinkedHashSet<String>()
        if (hasAllSites) {
            ordered.add(ALL_WEBSITES_LABEL)
        } else {
            ordered.addAll(hostLabels)
        }
        ordered.addAll(apiLabels)
        ordered.addAll(dataLabels)
        return ordered.toList()
    }
}
