// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.app.Application
import io.github.word_sys.corsac.engine.SessionNavigationDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebExtension
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class ExtensionLogicTest {

    @Test
    fun permissionLabelsFormatsKnownApiPermissions() {
        assertEquals("Access your data for all websites", PermissionLabels.formatPermission("<all_urls>"))
        assertEquals("Access browser tabs", PermissionLabels.formatPermission("tabs"))
        assertEquals("Inspect network requests", PermissionLabels.formatPermission("webRequest"))
        assertEquals("Modify or block network requests", PermissionLabels.formatPermission("webRequestBlocking"))
        assertEquals("Store data locally in the browser", PermissionLabels.formatPermission("storage"))
        assertEquals("Read and modify site cookies", PermissionLabels.formatPermission("cookies"))
        assertEquals("Access browsing history", PermissionLabels.formatPermission("history"))
        assertEquals("Download files and read download history", PermissionLabels.formatPermission("downloads"))
        assertEquals("Get data from the clipboard", PermissionLabels.formatPermission("clipboardRead"))
        assertEquals("Input data to the clipboard", PermissionLabels.formatPermission("clipboardWrite"))
        assertEquals("Display notifications to you", PermissionLabels.formatPermission("notifications"))
        assertNull(PermissionLabels.formatPermission("nonexistentPermissionApi"))
        assertNull(PermissionLabels.formatPermission("   "))
    }

    @Test
    fun permissionLabelsFormatsHostWildcardsAndExactHosts() {
        assertEquals("Access your data for all websites", PermissionLabels.formatHostPattern("<all_urls>"))
        assertEquals("Access your data for all websites", PermissionLabels.formatHostPattern("*://*/*"))
        assertEquals("Access your data for all websites", PermissionLabels.formatHostPattern("https://*/*"))
        assertEquals(
            "Access your data for sites in the example.com domain",
            PermissionLabels.formatHostPattern("https://*.example.com/*"),
        )
        assertEquals(
            "Access your data for api.github.com",
            PermissionLabels.formatHostPattern("https://api.github.com/repos/*"),
        )
        assertEquals(
            "Access your data for example.org",
            PermissionLabels.formatHostPattern("https://example.org:8443/path"),
        )
    }

    @Test
    fun permissionLabelsDeduplicatesAndCollapsesAllSitesAndOrdersSections() {
        val collapsed = PermissionLabels.formatPermissions(
            permissions = arrayOf("tabs", "storage", "tabs", "https://example.com/*"),
            origins = arrayOf("*://*/*", "https://*.example.org/*"),
            dataCollectionPermissions = arrayOf("none", "technicalAndInteraction"),
        )
        assertEquals(
            listOf(
                "Access your data for all websites",
                "Access browser tabs",
                "Store data locally in the browser",
                "Collect technical and interaction data",
            ),
            collapsed,
        )

        val scoped = PermissionLabels.formatPermissions(
            permissions = arrayOf("storage"),
            origins = arrayOf("https://example.com/*", "https://example.com/api/*", "https://*.docs.example/*"),
            dataCollectionPermissions = arrayOf("browsingActivity", "none"),
        )
        assertEquals(
            listOf(
                "Access your data for example.com",
                "Access your data for sites in the docs.example domain",
                "Store data locally in the browser",
                "Collect browsing activity",
            ),
            scoped,
        )
    }

    @Test
    fun amoXpiDetectionAcceptsOnlyHttpsAmoXpiUrls() {
        assertTrue(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/firefox/downloads/file/123/ublock.xpi"))
        assertTrue(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/firefox/downloads/file/123/ublock.xpi?src=dp"))
        assertTrue(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/firefox/downloads/file/123/UBLOCK.XPI"))

        assertFalse(ExtensionInstaller.isAmoXpiUrl("https://evil.example/addon.xpi"))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org.evil.com/a.xpi"))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("http://addons.mozilla.org/firefox/downloads/file/123/ublock.xpi"))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/en-US/android/addon/ublock-origin/"))
        assertFalse(ExtensionInstaller.isAmoXpiUrl(null))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("   "))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/a.xpi\nignored"))
        assertFalse(ExtensionInstaller.isAmoXpiUrl("https://addons.mozilla.org/a.xpi\u0000"))
    }

    @Test
    fun xpinstallMimeAndResponseDetectionRules() {
        assertTrue(ExtensionInstaller.isXpinstallMimeType("application/x-xpinstall"))
        assertTrue(ExtensionInstaller.isXpinstallMimeType("application/x-xpinstall; charset=utf-8"))
        assertTrue(ExtensionInstaller.isXpinstallMimeType("APPLICATION/X-XPINSTALL"))

        assertFalse(ExtensionInstaller.isXpinstallMimeType("application/zip"))
        assertFalse(ExtensionInstaller.isXpinstallMimeType("application/octet-stream"))
        assertFalse(ExtensionInstaller.isXpinstallMimeType(null))

        assertTrue(
            ExtensionInstaller.isExtensionInstallResponse(
                url = "https://example.com/download",
                contentTypeHeader = "application/x-xpinstall",
            ),
        )
        assertTrue(
            ExtensionInstaller.isExtensionInstallResponse(
                url = "https://addons.mozilla.org/firefox/downloads/file/123/ublock.xpi",
                contentTypeHeader = "application/octet-stream",
            ),
        )
        assertFalse(
            ExtensionInstaller.isExtensionInstallResponse(
                url = "https://example.com/addon.xpi",
                contentTypeHeader = "application/octet-stream",
            ),
        )
    }

    @Test
    fun actionStateMergeAppliesPerTabOverridesAndPreservesDefaults() {
        val defaultBrowserAction = ExtensionActionState(
            extensionId = "ublock@example",
            extensionName = "Content Blocker",
            type = ExtensionActionType.BROWSER_ACTION,
            title = "Blocker (Default)",
            badgeText = "3",
            badgeBackgroundColor = 0xFF112233.toInt(),
            badgeTextColor = 0xFFFFFFFF.toInt(),
            enabled = true,
        )

        val overridden = ExtensionActionState.merge(
            defaultState = defaultBrowserAction,
            overrideState = ActionOverride(
                title = null,
                badgeText = "12",
                badgeBackgroundColor = 0xFF445566.toInt(),
                badgeTextColor = 0xFF000000.toInt(),
                enabled = false,
            ),
            extensionId = "ublock@example",
            extensionName = "Content Blocker",
            type = ExtensionActionType.BROWSER_ACTION,
        )
        assertEquals("Blocker (Default)", overridden.title)
        assertEquals("12", overridden.badgeText)
        assertEquals(0xFF445566.toInt(), overridden.badgeBackgroundColor)
        assertEquals(0xFF000000.toInt(), overridden.badgeTextColor)
        assertFalse(overridden.enabled)

        val clearedBadge = ExtensionActionState.merge(
            defaultState = defaultBrowserAction,
            overrideState = ActionOverride(badgeText = ""),
            extensionId = "ublock@example",
            extensionName = "Content Blocker",
            type = ExtensionActionType.BROWSER_ACTION,
        )
        assertNull(clearedBadge.badgeText)

        val inheritedBadge = ExtensionActionState.merge(
            defaultState = defaultBrowserAction,
            overrideState = ActionOverride(badgeText = null),
            extensionId = "ublock@example",
            extensionName = "Content Blocker",
            type = ExtensionActionType.BROWSER_ACTION,
        )
        assertEquals("3", inheritedBadge.badgeText)

        val defaultBrowserFallback = ExtensionActionState.merge(
            defaultState = null,
            overrideState = null,
            extensionId = "fallback@example",
            extensionName = "Fallback Extension",
            type = ExtensionActionType.BROWSER_ACTION,
        )
        assertEquals("Fallback Extension", defaultBrowserFallback.title)
        assertTrue(defaultBrowserFallback.enabled)

        val defaultPageFallback = ExtensionActionState.merge(
            defaultState = null,
            overrideState = null,
            extensionId = "page@example",
            extensionName = "Page Action Extension",
            type = ExtensionActionType.PAGE_ACTION,
        )
        assertEquals("Page Action Extension", defaultPageFallback.title)
        assertFalse(defaultPageFallback.enabled)
    }

    @Test
    fun aboutAddonsUriDetectionHandlesVariants() {
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("about:addons"))
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("ABOUT:ADDONS"))
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("about:addons/"))
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("about:addons#installed"))
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("about:addons?x=1"))
        assertTrue(SessionNavigationDelegate.isAboutAddonsUri("  about:addons  "))

        assertFalse(SessionNavigationDelegate.isAboutAddonsUri("about:home"))
        assertFalse(SessionNavigationDelegate.isAboutAddonsUri("about:blank"))
        assertFalse(SessionNavigationDelegate.isAboutAddonsUri("https://addons.mozilla.org"))
        assertFalse(SessionNavigationDelegate.isAboutAddonsUri(""))
        assertFalse(SessionNavigationDelegate.isAboutAddonsUri("   "))
        assertFalse(SessionNavigationDelegate.isAboutAddonsUri(null))
    }

    @Test
    fun readerNativeAppMatchesGeckoSchema() {
        assertTrue(ReaderModeController.NATIVE_APP.matches(Regex("^\\w+(\\.\\w+)*$")))
    }

    @Test
    fun actionDelegateSkipsNotificationsWhenNoExtensionActionsExist() {
        val delegate = CorsacActionDelegate()
        var callbackCount = 0
        delegate.addListener(
            CorsacActionDelegate.Listener { _, _ -> callbackCount++ },
            notifyImmediately = false,
        )

        delegate.setActiveSession(null)
        delegate.trimIconCache()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertTrue(delegate.actionsForSession(null).isEmpty())
        assertEquals(0, callbackCount)
    }

    @Test
    fun extensionManagerColdHomePathNeverSpawnsGeckoRuntime() {
        var runtimeCalls = 0
        val manager = ExtensionManager {
            runtimeCalls++
            error("GeckoRuntime must not spawn on about:home")
        }
        var listenerCalls = 0
        manager.addListener(
            ExtensionManager.Listener { listenerCalls++ },
            notifyImmediately = false,
        )

        manager.setTabDelegate(object : WebExtension.TabDelegate {})
        manager.setActiveTabSession(null)
        val userCount = manager.activeUserExtensionCount()
        val current = manager.currentExtensions()
        manager.trimIconCaches()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertEquals(0, runtimeCalls)
        assertEquals(0, userCount)
        assertTrue(current.isEmpty())
        assertEquals(0, listenerCalls)
    }
}
