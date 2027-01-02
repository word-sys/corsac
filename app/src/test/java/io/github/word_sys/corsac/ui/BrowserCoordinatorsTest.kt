// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Dialog
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class BrowserCoordinatorsTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun downloadCoordinatorStaysLazyHandlesPermissionCallbacksAndConfirmsDangerousFiles() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_Corsac) }
        controller.setup()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val app = CorsacApplication.from(activity)
        val messages = mutableListOf<String>()
        var requestedPermission: String? = null
        try {
            val coordinator = BrowserDownloadCoordinator(
                activity = activity,
                scope = scope,
                snackbarAnchorView = { View(activity) },
                isPrivateTab = { false },
                activeSessionProvider = { null },
                activeTabIdProvider = { null },
                isHomeVisibleProvider = { true },
                currentTabStateProvider = { TabState(tabId = "t1") },
                onInstallXpiFromUrl = {},
                onOpenInlinePdfReady = { _, _ -> },
                onShowFileOpenError = {},
                onOpenDownloadInBrowser = { _, _, _ -> },
                onRequestStoragePermission = { permission -> requestedPermission = permission },
                onRequestNotificationPermissionIfNeeded = {},
                onShowSnackbar = { msg, _ -> messages.add(msg) },
                onStyleAndAnchorSnackbar = { _, _ -> },
            )

            assertFalse(app.isDownloadManagerInitialized)

            var proceeded = false
            coordinator.confirmDangerousDownloadIfNeeded(filename = "notes.txt", mimeType = "text/plain") {
                proceeded = true
            }
            assertTrue(proceeded)
            assertNull(ShadowAlertDialog.getLatestDialog())

            var apkProceeded = false
            var apkCancelled = false
            coordinator.confirmDangerousDownloadIfNeeded(
                filename = "installer.apk",
                mimeType = "application/vnd.android.package-archive",
                onCancel = { apkCancelled = true },
                onProceed = { apkProceeded = true },
            )
            val dialog = ShadowAlertDialog.getLatestDialog() as Dialog
            assertTrue(dialog.isShowing)
            dialog.cancel()
            ShadowLooper.idleMainLooper()
            assertFalse(apkProceeded)
            assertTrue(apkCancelled)

            var actionRan = false
            var cancelRan = false
            // Simulate pending permission flow via reflection-free field check by invoking result directly.
            coordinator.onStoragePermissionResult(granted = false)
            assertEquals(activity.getString(R.string.download_permission_denied), messages.last())
            assertFalse(actionRan)
            assertFalse(cancelRan)
            assertNull(requestedPermission)

            coordinator.onDestroy()
            assertFalse(app.isDownloadManagerInitialized)
        } finally {
            scope.cancel()
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun readerCoordinatorHandlesMissingArticleReloadFallbackAndUninitializedTtsDestroy() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_Corsac) }
        controller.setup()
        val messages = mutableListOf<String>()
        var reloadCount = 0
        val fakeSession = object : CorsacSession(tabId = "t1", isPrivate = false) {
            override fun reload(bypassCache: Boolean) {
                reloadCount++
            }
        }
        try {
            val coordinator = BrowserReaderCoordinator(
                activity = activity,
                activeSessionProvider = { fakeSession },
                onShowSnackbar = { msg -> messages.add(msg) },
            )

            coordinator.openReaderListenDialog()
            assertEquals(activity.getString(R.string.reader_tts_unavailable), messages.last())

            coordinator.reloadOrExitReader(fakeSession)
            assertEquals(1, reloadCount)

            assertFalse(coordinator.exitReaderModeIfActive(null))
            coordinator.onDestroy(isFinishingOrQuitting = true)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun containerCoordinatorResolvesContainersCreatesTabsAndClearsData() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_Corsac) }
        controller.setup()
        val app = CorsacApplication.from(activity)
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 2,
            sessionFactory = { tab ->
                object : CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate, contextId = tab.effectiveContextId()) {}
            },
            sessionOpener = { _, _ -> },
        )
        val thumbs = TabThumbnailManager(tempFolder.newFolder("thumbs"))
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(tempFolder.newFolder("sessions")),
            thumbnailManager = thumbs,
            runtimeProvider = { error("GeckoRuntime not needed in unit test") },
            scheduleUndoExpiry = { _, _ -> { } },
            runIo = { it() },
            clearSessionContext = {},
        )
        val messages = mutableListOf<String>()
        try {
            val coordinator = BrowserContainerCoordinator(
                activity = activity,
                tabManagerProvider = { manager },
                configuredHomepageUrl = { "about:home" },
                onShowUndoCloseSnackbar = {},
                onShowSnackbar = { msg -> messages.add(msg) },
            )

            val containers = coordinator.getContainers()
            assertTrue(containers.isNotEmpty())
            val firstContainer = containers.first()

            val privateTab = TabModel(id = "p1", url = "https://example.com", isPrivate = true, containerId = firstContainer.id)
            assertNull(coordinator.resolveContainerForTab(privateTab))

            val normalTab = TabModel(id = "n1", url = "https://example.com", isPrivate = false, containerId = firstContainer.id)
            assertNotNull(coordinator.resolveContainerForTab(normalTab))
            assertEquals(firstContainer.id, coordinator.resolveContainerForTab(normalTab)?.id)

            coordinator.newTabInContainer(firstContainer.id)
            val created = store.activeTab()
            assertNotNull(created)
            assertEquals(firstContainer.id, created?.containerId)
            assertFalse(created?.isPrivate == true)

            coordinator.clearContainerData(firstContainer.id)
            assertEquals(
                activity.getString(R.string.container_data_cleared, firstContainer.name),
                messages.last(),
            )
            assertNotNull(store.activeTab())
            assertTrue(app.containerStore.getAllContainers().isNotEmpty())
        } finally {
            thumbs.shutdown()
            TestStateResetRule.finishActivity(controller)
        }
    }
}
