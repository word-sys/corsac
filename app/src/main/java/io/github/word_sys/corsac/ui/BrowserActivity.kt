// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Browser
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ActivityBrowserBinding
import io.github.word_sys.corsac.databinding.DialogReaderTtsBinding
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.databinding.ViewFindInPageBinding
import io.github.word_sys.corsac.databinding.ViewTabCrashOverlayBinding
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import io.github.word_sys.corsac.downloads.FilenameSanitizer
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.FullscreenManager
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.engine.SessionHistoryDelegate
import io.github.word_sys.corsac.engine.SessionNavigationDelegate
import io.github.word_sys.corsac.engine.CorsacSelectionActionDelegate
import io.github.word_sys.corsac.engine.SessionPermissionDelegate
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.extensions.CorsacActionDelegate
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.extensions.ReaderTtsController
import io.github.word_sys.corsac.media.BackgroundMediaController
import io.github.word_sys.corsac.storage.AutoplayPolicy
import io.github.word_sys.corsac.storage.ClearDataOptions
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.HttpsOnlyBypassStore
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.ReaderAppearance
import io.github.word_sys.corsac.storage.TopSite
import io.github.word_sys.corsac.storage.TopSitesStore
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.tabs.PrivateBrowsingNotification
import io.github.word_sys.corsac.tabs.SessionRestoreGuard
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabExportHelper
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.awesome.AwesomeAdapter
import io.github.word_sys.corsac.ui.awesome.AwesomeScreenController
import io.github.word_sys.corsac.ui.awesome.SearchSuggestionClient
import io.github.word_sys.corsac.ui.bookmarks.BookmarksFragment
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.extensions.ExtensionPopupDialogFragment
import io.github.word_sys.corsac.util.LeakWatch
import io.github.word_sys.corsac.ui.extensions.ExtensionsFragment
import io.github.word_sys.corsac.ui.find.FindInPageController
import io.github.word_sys.corsac.ui.history.HistoryFragment
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.home.TopSitesAdapter
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.menu.TabHistoryPopup
import io.github.word_sys.corsac.ui.reader.ReaderAppearanceDialog
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import io.github.word_sys.corsac.ui.theme.AppThemeMode
import io.github.word_sys.corsac.ui.theme.ThemeManager
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import io.github.word_sys.corsac.ui.toolbar.DynamicToolbarController
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import io.github.word_sys.corsac.ui.toolbar.TabCounterMenuPopup
import io.github.word_sys.corsac.util.NotificationPermissionHelper
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.ui.toolbar.ToolbarPositionController
import io.github.word_sys.corsac.util.DeviceLockHelper
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import io.github.word_sys.corsac.util.HomeScreenShortcutHelper
import io.github.word_sys.corsac.util.PrintPdfHelper
import io.github.word_sys.corsac.util.SavePageHelper
import io.github.word_sys.corsac.util.ShareHelper
import io.github.word_sys.corsac.util.UrlTrackingSanitizer
import io.github.word_sys.corsac.util.UrlClassifier
import io.github.word_sys.corsac.util.WindowSecurityHelper
import java.io.File
import java.lang.ref.WeakReference
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebResponse

class BrowserActivity :
    AppCompatActivity(),
    TabTrayFragment.Callbacks,
    BookmarksFragment.Callbacks,
    HistoryFragment.Callbacks,
    DownloadsFragment.Callbacks,
    ExtensionsFragment.Callbacks,
    ExtensionPopupDialogFragment.Callbacks,
    ReaderAppearanceDialog.Callbacks {
    private lateinit var binding: ActivityBrowserBinding
    private lateinit var tabManager: TabManager
    private var activeSession: CorsacSession? = null
    private var activeTabId: String? = null
    private var appliedThemePalette: AppThemePalette = AppThemePalette.LIGHT
    private var appliedThemeSignature: String = ""
    private var isHomeVisible: Boolean = false
    private var wasActiveSessionLoading: Boolean = false
    private var undoSnackbar: Snackbar? = null
    private lateinit var permissionDelegate: SessionPermissionDelegate
    private fun ensureDownloadManager(): CorsacDownloadManager =
        CorsacApplication.from(this).downloadManager.also { manager ->
            if (manager.onXpiResponse !== xpiResponseHandler) {
                manager.onXpiResponse = xpiResponseHandler
            }
        }
    private var extensionUiObserversBound = false
    private fun ensureExtensionUiObserversBound(app: CorsacApplication = CorsacApplication.from(this)) {
        if (extensionUiObserversBound) return
        extensionUiObserversBound = true
        val extManager = app.extensionManager
        extManager.actionDelegate.addListener(extensionActionsListener)
        extManager.actionDelegate.setPopupHandler(extensionPopupHandler)
        if (isActivityResumed) {
            extManager.attachPromptActivity(this)
        }
    }
    private val xpiResponseHandler: (WebResponse) -> Boolean = { response ->
        runCatching { response.body?.close() }
        installExtensionFromUrl(response.uri)
        true
    }
    private lateinit var fullscreenManager: FullscreenManager
    private lateinit var toolbarPositionController: ToolbarPositionController
    private lateinit var dynamicToolbarController: DynamicToolbarController
    private var lastBottomInsetPx: Int = 0
    private var isImeVisible: Boolean = false
    private var backCallback: OnBackPressedCallback? = null
    private var findInPageController: FindInPageController? = null
    private var awesomeScreenController: AwesomeScreenController? = null
    private var homeView: HomeView? = null
    private var geckoView: GeckoView? = null
    internal val isGeckoViewInflatedForTesting: Boolean
        get() = geckoView != null
    internal fun ensureGeckoViewForTesting(): GeckoView = ensureGeckoView()
    private val homeViewCallbacks = object : HomeView.Callbacks {
        override fun onOpenUrl(url: String) {
            loadUrlInActiveTab(url)
        }

        override fun onPreconnectUrl(url: String) {
            triggerLocalPreconnect(url)
        }

        override fun onTopSiteLongClick(site: TopSite) {
            TopSitesAdapter.showItemActionsDialog(
                activity = this@BrowserActivity,
                site = site,
                onTogglePin = { toggled ->
                    refreshTopSites(topSitesStore.togglePin(toggled.id))
                },
                onRemove = { removed ->
                    refreshTopSites(topSitesStore.remove(removed.id))
                },
            )
        }

        override fun onOpenBookmarks() {
            ensureAwesomeScreenController().show("", AwesomeScreenController.HomePanelTab.BOOKMARKS)
        }

        override fun onOpenHistory() {
            ensureAwesomeScreenController().show("", AwesomeScreenController.HomePanelTab.HISTORY)
        }

        override fun onOpenDownloads() {
            openDownloads()
        }

        override fun onOpenExtensions() {
            openExtensions()
        }
    }
    private var overflowMenuInitialized = false
    private val overflowMenu: BrowserOverflowMenu by lazy {
        overflowMenuInitialized = true
        BrowserOverflowMenu(this)
    }
    private var tabHistoryPopupInitialized = false
    private val tabHistoryPopup: TabHistoryPopup by lazy {
        tabHistoryPopupInitialized = true
        TabHistoryPopup(this)
    }
    private var tabCounterMenuInitialized = false
    private val tabCounterMenuPopup: TabCounterMenuPopup by lazy {
        tabCounterMenuInitialized = true
        TabCounterMenuPopup(this)
    }
    private val selectionActionDelegate: CorsacSelectionActionDelegate by lazy {
        CorsacSelectionActionDelegate(
            activity = this,
            searchEngineProvider = { searchEngineStore.getActiveEngine() },
            onSearchSelectedText = { _, searchUrl, isPrivate ->
                if (!isDestroyed && !isFinishing && ::tabManager.isInitialized) {
                    val activeTab = tabManager.tabStore.activeTab()
                    tabManager.createTab(
                        url = searchUrl,
                        isPrivate = isPrivate,
                        parentTabId = activeTab?.id,
                        select = true,
                        containerId = if (isPrivate) null else activeTab?.containerId,
                    )
                }
            },
        )
    }
    private var overflowMenuJob: Job? = null
    private var pinnedExtensionAction: ExtensionActionState? = null
    private val extensionActionsListener = CorsacActionDelegate.Listener { _, actions ->
        updatePinnedExtensionUi(actions)
    }
    private val extensionPopupHandler = CorsacActionDelegate.PopupHandler { extension, _, isToggle ->
        openExtensionPopup(extension, isToggle)
    }
    private val topSitesStore: TopSitesStore by lazy { TopSitesStore(this) }
    private lateinit var topSitesAdapter: TopSitesAdapter
    private lateinit var awesomeAdapter: AwesomeAdapter
    private var pendingInitialWebTabId: String? = null
    private val searchEngineStore: SearchEngineStore by lazy { SearchEngineStore(this) }
    private var searchSuggestionClientInitialized = false
    private val searchSuggestionClient: SearchSuggestionClient by lazy {
        searchSuggestionClientInitialized = true
        SearchSuggestionClient(
            runtimeProvider = { CorsacApplication.from(this).runtimeManager.getOrCreate() },
        )
    }
    internal val toolbarPositionApplyCountForTesting: Int
        get() = toolbarPositionController.applyCount
    internal val isSearchSuggestionClientInitializedForTesting: Boolean
        get() = searchSuggestionClientInitialized
    private var tabCrashOverlayBinding: ViewTabCrashOverlayBinding? = null
    private lateinit var sessionRestoreGuard: SessionRestoreGuard
    private var deferredCrashLoopRestore: SessionStateSerializer.RestoredSession? = null
    private val stableLaunchRunnable = Runnable {
        if (!isDestroyed && !isFinishing && ::sessionRestoreGuard.isInitialized) {
            sessionRestoreGuard.markLaunchStable()
        }
    }
    private var isActivityStarted = false
    private var isActivityResumed = false
    private var isQuitting = false
    private var currentScrollY: Int = 0
    private var allowSwipeToRefresh: Boolean = true
    private var pullToRefreshPrefEnabled: Boolean = true
    private var hasIntentToolbarPositionOverride: Boolean = false
    private var hasIntentDynamicToolbarOverride: Boolean = false
    private var pendingFilePickerCallback: ((Int, Intent?) -> Unit)? = null
    private var pendingTabExportPayload: String? = null
    private var pendingPrivateUnlockAction: (() -> Unit)? = null
    private var pendingPrivateUnlockCancel: (() -> Unit)? = null
    private var isDeviceCredentialPromptActive = false
    private var privateContentConcealed = false
    private var lastAppliedSystemBarPrivate: Boolean? = null
    private var lastAppliedFlagSecure: Boolean? = null

    private val deviceCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        isDeviceCredentialPromptActive = false
        val onUnlocked = pendingPrivateUnlockAction
        val onCancel = pendingPrivateUnlockCancel
        pendingPrivateUnlockAction = null
        pendingPrivateUnlockCancel = null
        if (result.resultCode == Activity.RESULT_OK) {
            CorsacApplication.from(this).privateLockGate.markUnlocked()
            revealPrivateContentIfConcealed()
            onUnlocked?.invoke()
        } else {
            onCancel?.invoke()
        }
    }
    private var pendingDownloadAction: (() -> Unit)? = null
    private var pendingDownloadCancel: (() -> Unit)? = null
    private var pendingFileReadAction: (() -> Unit)? = null
    private var pendingFileReadCancel: (() -> Unit)? = null
    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingDownloadAction
        val cancel = pendingDownloadCancel
        pendingDownloadAction = null
        pendingDownloadCancel = null
        if (granted) {
            action?.invoke()
        } else {
            cancel?.invoke()
            showSnackbar(getString(R.string.download_permission_denied))
        }
    }
    private val readStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingFileReadAction
        val cancel = pendingFileReadCancel
        pendingFileReadAction = null
        pendingFileReadCancel = null
        if (granted) {
            action?.invoke()
        } else {
            cancel?.invoke()
            showSnackbar(getString(R.string.file_open_permission_denied))
        }
    }
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted && ::tabManager.isInitialized) {
            val privateCount = tabManager.tabStore.snapshot().tabs.count { it.isPrivate }
            PrivateBrowsingNotification.update(this, privateCount)
        }
    }
    private var onCloseFindInPage: (() -> Boolean)? = null
    private var onOpenFindInPage: (() -> Unit)? = null
    private var onCloseChildTabToParent: (() -> Boolean)? = null

    private val tabStoreListener = TabStore.Listener { snapshot ->
        runOnUiThread {
            handleTabStoreSnapshot(snapshot)
        }
    }

    private val preferenceChangeListener = CorsacPreferences.ChangeListener { key ->
        if (key == CorsacPreferences.KEY_BACKGROUND_MEDIA_PLAYBACK) {
            runOnUiThread {
                if (!isDestroyed) {
                    val app = CorsacApplication.from(this)
                    app.backgroundMediaController.onBackgroundPlaybackPreferenceChanged(
                        app.preferences.backgroundMediaPlaybackEnabled,
                    )
                }
            }
        }
        if (key in CorsacPreferences.BROWSER_CHROME_KEYS) {
            runOnUiThread {
                if (!isDestroyed && ::toolbarPositionController.isInitialized) {
                    applyAppearancePreferences()
                }
            }
        }
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFilePickerCallback
        pendingFilePickerCallback = null
        callback?.invoke(result.resultCode, result.data)
    }

    private val savePdfLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(PrintPdfHelper.PDF_MIME_TYPE),
    ) { uri ->
        if (uri == null || isDestroyed) return@registerForActivityResult
        val session = activeSession ?: return@registerForActivityResult
        showSnackbar(getString(R.string.pdf_saving))
        lifecycleScope.launch {
            val outcome = PrintPdfHelper.exportSessionToUri(
                context = this@BrowserActivity,
                session = session.session,
                targetUri = uri,
            )
            if (isDestroyed) return@launch
            val messageRes = if (outcome.isSuccess) R.string.pdf_saved else R.string.pdf_export_failed
            showSnackbar(getString(messageRes))
        }
    }

    private val exportTabsMarkdownLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(TabExportHelper.Format.MARKDOWN.mimeType),
    ) { uri ->
        writePendingTabExport(uri)
    }

    private val exportTabsTextLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(TabExportHelper.Format.PLAIN_URLS.mimeType),
    ) { uri ->
        writePendingTabExport(uri)
    }

    private val contextMenuCallbacks = object : WebContextMenuDialog.Callbacks {
        override fun onOpenInNewTab(url: String, isPrivate: Boolean) {
            openUrlInSession(url, isPrivate, linkToParent = true)
        }

        override fun onOpenInBackgroundTab(url: String) {
            val newTab = tabManager.openBackgroundTab(url = url, parentTabId = activeTabId)
            val snackbar = Snackbar.make(
                binding.browserRoot,
                R.string.snackbar_background_tab_opened,
                Snackbar.LENGTH_LONG,
            ).setAction(R.string.action_switch_tab) {
                if (tabManager.tabStore.getTab(newTab.id) != null) {
                    tabManager.selectTab(newTab.id)
                }
            }
            applySharpSnackbarStyle(snackbar, isPrivate = newTab.isPrivate)
            toolbarPositionController.anchorSnackbar(snackbar).show()
        }

        override fun onOpenInContainer(url: String, containerId: String) {
            openUrlInSession(
                url = url,
                isPrivate = false,
                linkToParent = true,
                containerId = containerId,
            )
        }

        override fun onViewImage(url: String) {
            loadUrlInActiveTab(url)
        }

        override fun onDownloadImage(url: String) {
            onDownloadImageRequested(url)
        }
    }

    private val sessionScrollDelegate = object : GeckoSession.ScrollDelegate {
        override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
            currentScrollY = scrollY
            dynamicToolbarController.onScrollChanged(session, scrollX, scrollY)
        }
    }

    private val navigationListener = object : SessionNavigationDelegate.Listener {
        override fun onLocationChanged(url: String, hasUserGesture: Boolean) {
            currentScrollY = 0
            dynamicToolbarController.onPageNavigation()
            if (findInPageController?.isShowing == true &&
                !url.startsWith("data:", ignoreCase = true)
            ) {
                findInPageController?.dismiss()
            }
            activeSession?.let { session ->
                val app = CorsacApplication.from(this@BrowserActivity)
                if (HttpsOnlyBypassStore.isHttpsOnlyActive(app.preferences.httpsOnlyMode, session.isPrivate) &&
                    HttpsOnlyBypassStore.isHttpUrl(url)
                ) {
                    app.httpsOnlyBypassStore.recordBypass(url, session.isPrivate)
                }
                app.readerModeController.onSessionNavigated(session, url)
            }
        }

        override fun onResolveAllowJavascript(url: String): Boolean {
            val app = CorsacApplication.from(this@BrowserActivity)
            val isPrivate = activeSession?.isPrivate == true
            return app.siteJavaScriptStore.isJavascriptAllowed(
                url = url,
                isPrivate = isPrivate,
                defaultAllowed = app.preferences.defaultJavascriptEnabled,
            )
        }

        override fun onApplySitePreferences(session: GeckoSession, url: String) {
            val app = CorsacApplication.from(this@BrowserActivity)
            val isPrivate = session.settings.usePrivateMode
            val uaOverride = app.sitePreferencesStore.getEffectiveUserAgent(url, isPrivate)
            if (session.settings.userAgentOverride != uaOverride) {
                session.settings.userAgentOverride = uaOverride
            }
            if (activeSession?.session === session) {
                val zoomPercent = app.sitePreferencesStore.getZoomPercent(url, isPrivate)
                app.runtimeManager.applySiteZoomPercent(
                    zoomPercent = zoomPercent,
                    prefs = app.preferences,
                    systemFontScale = resources.configuration.fontScale,
                )
            }
        }

        override fun onNewSession(openerTabId: String, uri: String): GeckoResult<GeckoSession> {
            val created = tabManager.openChildTabForNewSession(openerTabId, uri)
            // Defer selecting the child tab until Gecko opens the returned unopened session.
            binding.browserRoot.post {
                if (!isDestroyed && tabManager.tabStore.getTab(created.tab.id) != null) {
                    tabManager.selectTab(created.tab.id)
                }
            }
            return GeckoResult.fromValue(created.session.session)
        }

        override fun onExternalUri(uri: String): Boolean =
            ExternalAppIntentHandler.handleUri(this@BrowserActivity, uri) { fallbackUrl ->
                loadUrlInActiveTab(fallbackUrl)
            }

        override fun onInternalAboutUri(uri: String): Boolean {
            if (HomeView.isHomeUrl(uri)) {
                showHomeForActiveTab(uri)
                return true
            }
            if (SessionNavigationDelegate.isAboutAddonsUri(uri)) {
                runOnUiThread { openExtensions() }
                return true
            }
            return false
        }

        override fun onExtensionInstallUrl(url: String): Boolean {
            installExtensionFromUrl(url)
            return true
        }
    }

    private val contentListener = object : SessionContentDelegate.Listener {
        override fun onFullScreen(fullScreen: Boolean) {
            dynamicToolbarController.setFullscreen(fullScreen)
            fullscreenManager.onFullScreenChanged(fullScreen)
            updateSwipeRefreshEnabled()
            ViewCompat.requestApplyInsets(binding.browserRoot)
            updateBackCallbackEnabled()
        }

        override fun onContextMenu(screenX: Int, screenY: Int, element: ContextElement) {
            val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
            val containers = if (isPrivate) {
                emptyList()
            } else {
                CorsacApplication.from(this@BrowserActivity).containerStore.getAllContainers()
            }
            WebContextMenuDialog.show(
                activity = this@BrowserActivity,
                element = element,
                callbacks = contextMenuCallbacks,
                isPrivateTab = isPrivate,
                containers = containers,
                allowBackgroundTab = true,
            )
        }

        override fun onXpiInstallResponse(url: String): Boolean {
            installExtensionFromUrl(url)
            return true
        }

        override fun onExternalResponse(response: WebResponse) {
            val contentType = response.headers.entries
                .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                ?.value
            val contentDisposition = response.headers.entries
                .firstOrNull { it.key.equals("content-disposition", ignoreCase = true) }
                ?.value
            val isAttachment = contentDisposition
                ?.contains("attachment", ignoreCase = true) == true
            val isInlinePdf = IncomingFileHandler.normalizeMimeType(contentType) == "application/pdf" &&
                !isAttachment &&
                response.body != null
            if (isInlinePdf) {
                val targetTabId = activeTabId ?: tabManager.tabStore.activeTabId()
                val rawName = Uri.parse(response.uri).lastPathSegment ?: "document.pdf"
                lifecycleScope.launch {
                    val result = IncomingFileHandler.stageStream(
                        context = this@BrowserActivity,
                        input = response.body!!,
                        rawFilename = rawName,
                        mimeType = "application/pdf",
                    )
                    if (isDestroyed) return@launch
                    when (result) {
                        is IncomingFileHandler.OpenFileResult.Ready -> {
                            hideCrashBanner()
                            currentScrollY = 0
                            dynamicToolbarController.onPageNavigation()
                            if (targetTabId != null && targetTabId == activeTabId) {
                                loadUrlInActiveTab(result.fileUri)
                            } else {
                                tabManager.createTab(
                                    url = result.fileUri,
                                    isPrivate = activeSession?.state?.isPrivate == true,
                                    select = true,
                                )
                            }
                        }
                        else -> showFileOpenError(result)
                    }
                }
                return
            }
            val isXpi = CorsacDownloadManager.isXpiResponse(response.uri, contentType, contentDisposition)
            val startDownload = {
                requestNotificationPermissionIfNeeded()
                runWithStoragePermission(
                    onCancel = { runCatching { response.body?.close() } },
                ) {
                    val referer = activeSession?.state?.url?.takeIf { it.isNotBlank() }
                    val userAgent = activeSession?.session?.settings?.userAgentOverride
                    val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
                    lifecycleScope.launch {
                        val outcome = ensureDownloadManager().handleExternalResponse(
                            response = response,
                            referer = referer,
                            userAgent = userAgent,
                            isPrivate = isPrivate,
                        )
                        if (outcome != null && !isDestroyed) {
                            presentDownloadOutcome(outcome)
                        }
                    }
                }
            }
            if (isXpi) {
                startDownload()
            } else {
                val (filename, resolvedMime) = CorsacDownloadManager.resolveExternalResponseMetadata(response)
                confirmDangerousDownloadIfNeeded(
                    filename = filename,
                    mimeType = resolvedMime,
                    onCancel = { runCatching { response.body?.close() } },
                    onProceed = startDownload,
                )
            }
        }

        override fun onCrash() {
            showCrashOverlay(isKilled = false)
        }

        override fun onKill() {
            if (isActivityResumed) {
                showCrashOverlay(isKilled = true)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        appliedThemePalette = ThemeController.applySavedActivityTheme(this)
        appliedThemeSignature = ThemeController.getActiveThemeSignature(this)
        super.onCreate(savedInstanceState)
        val isColdExternalHttpLink = isColdExternalHttpViewIntent(intent, savedInstanceState)
        if (isColdExternalHttpLink) {
            (applicationContext as? CorsacApplication)?.prewarmForColdExternalLink()
        }
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val tokens = ThemeController.activeTokens(this)
        binding.browserRoot.setBackgroundColor(tokens.bg)
        binding.browserToolbar.applyTokens(tokens)

        permissionDelegate = SessionPermissionDelegate(this)
        fullscreenManager = FullscreenManager(this) { binding.browserToolbar }
        val app = CorsacApplication.from(this)
        toolbarPositionController = ToolbarPositionController(
            toolbar = binding.browserToolbar,
            contentContainer = binding.contentContainer,
        )
        val intentToolbarPosition = resolveToolbarPositionFromIntent(intent)
        val initialToolbarPosition = if (intentToolbarPosition != null) {
            hasIntentToolbarPositionOverride = true
            intentToolbarPosition
        } else if (app.preferences.isBottomToolbar) {
            ToolbarPosition.BOTTOM
        } else {
            ToolbarPosition.TOP
        }
        toolbarPositionController.apply(initialToolbarPosition)
        dynamicToolbarController = DynamicToolbarController(
            toolbar = binding.browserToolbar,
            contentContainer = binding.contentContainer,
            geckoView = null,
            positionController = toolbarPositionController,
        )
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = window,
            rootView = binding.browserRoot,
            includeIme = true,
            isFullscreenProvider = { fullscreenManager.isFullscreen },
        ) { resolved ->
            lastBottomInsetPx = resolved.bottom
            val imeNow = resolved.imeBottom > 0
            if (imeNow != isImeVisible) {
                isImeVisible = imeNow
                updateToolbarLock()
            }
        }
        EdgeToEdgeHelper.installImeGlide(
            rootView = binding.browserRoot,
            endBottomInsetProvider = { lastBottomInsetPx },
            isBottomDocked = { toolbarPositionController.position == ToolbarPosition.BOTTOM },
        ) { offsetPx ->
            dynamicToolbarController.setImeGlideOffset(offsetPx)
            findInPageController?.setImeGlideOffset(offsetPx)
        }
        binding.browserToolbar.post {
            if (!isDestroyed) {
                dynamicToolbarController.onToolbarPositionChanged()
            }
        }
        configureSwipeRefresh()
        applyAppearancePreferences()
        app.preferences.registerListener(preferenceChangeListener)
        applyDynamicToolbarFromIntent(intent)
        binding.browserToolbar.onTabsClicked = { openTabTray() }
        binding.browserToolbar.onTabsLongClicked = { showTabCounterMenu() }
        binding.browserToolbar.onPullOpenTabTray = { openTabTray() }
        binding.browserToolbar.onStripTabSelected = { tab ->
            if (::tabManager.isInitialized) {
                tabManager.selectTab(tab.id)
            }
        }
        binding.browserToolbar.onStripTabClosed = { tab ->
            if (::tabManager.isInitialized) {
                handleCloseTab(tab.id, fromTray = false)
            }
        }
        binding.browserToolbar.onStripNewTabClicked = {
            if (::tabManager.isInitialized) {
                val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
                onNewTab(isPrivate)
            }
        }
        binding.browserToolbar.resolveStripContainer = { id ->
            if (id.isNullOrBlank()) null else CorsacApplication.from(this).containerStore.findById(id)
        }
        binding.browserToolbar.onPinnedExtensionClicked = {
            pinnedExtensionAction?.takeIf { it.enabled }?.rawAction?.click()
        }
        onCloseChildTabToParent = { closeChildTabToParent() }
        onCloseFindInPage = { findInPageController?.dismiss() == true }
        onOpenFindInPage = { openFindInPage() }
        binding.browserToolbar.onUrlClicked = {
            val state = currentTabState()
            ensureAwesomeScreenController().show(state.url, currentTitle = state.title)
            binding.browserRoot.post {
                if (!isDestroyed && !isQuitting) {
                    app.runtimeManager.warmUpForUrlTapIfEligible(this)
                }
            }
        }
        binding.browserToolbar.onUrlLongClicked = { copyCurrentUrl() }
        binding.browserToolbar.onSwipeTab = { direction -> switchTabBySwipe(direction) }
        binding.browserToolbar.onMenuClicked = { showOverflowMenu() }
        binding.browserToolbar.onSecurityClicked = {
            activeSession?.let { session ->
                SecurityInfoDialog.show(
                    activity = this,
                    state = session.state,
                    trackingProtectionEnabled = session.session.settings.useTrackingProtection,
                    onToggleTrackingProtection = { enabled ->
                        session.session.settings.useTrackingProtection = enabled
                        session.reload()
                    },
                    onClearSiteData = ::clearSiteDataForHost,
                    httpsOnlyMode = app.preferences.httpsOnlyMode,
                    onRevokeHttpsOnlyBypass = { host ->
                        revokeHttpsOnlyBypassForHost(host, session)
                    },
                    javascriptEnabled = session.session.settings.allowJavascript,
                    onToggleJavascript = { enabled ->
                        toggleJavascriptForSession(session, enabled)
                    },
                    zoomPercent = app.sitePreferencesStore.getZoomPercent(session.state.url, session.isPrivate),
                    onZoomChanged = { nextZoom ->
                        updateZoomForSession(session, nextZoom)
                    },
                    userAgentSelection = app.sitePreferencesStore.getUserAgentSelection(
                        session.state.url,
                        session.isPrivate,
                    ),
                    onUserAgentChanged = { selection ->
                        updateUserAgentForSession(session, selection)
                    },
                    defaultAutoplayPolicy = app.preferences.autoplayPolicy,
                    autoplayOverride = app.sitePermissionRepository.getCachedAutoplayPolicy(
                        session.state.url,
                        session.isPrivate,
                    ),
                    onAutoplayPolicyChanged = { policy ->
                        updateAutoplayPolicyForSession(session, policy)
                    },
                )
            }
        }
        binding.browserToolbar.onReaderClicked = { toggleReaderMode() }
        binding.browserToolbar.onReaderLongClicked = {
            if (activeSession?.state?.isReaderActive == true) {
                openReaderAppearanceDialog()
            }
        }
        binding.browserToolbar.onReloadOrStopClicked = {
            val session = activeSession
            if (session == null) {
                refreshTopSites()
            } else if (session.state.isLoading) {
                session.stop()
            } else {
                reloadOrExitReader(session)
            }
        }
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation(this)
            }
        }
        backCallback = callback
        onBackPressedDispatcher.addCallback(this, callback)
        supportFragmentManager.addOnBackStackChangedListener { updateBackCallbackEnabled() }
        updateBackCallbackEnabled()
        tabManager = app.tabManager
        tabManager.tabStore.addListener(tabStoreListener)
        sessionRestoreGuard = SessionRestoreGuard(this)
        val pendingColdFileIntent = if (savedInstanceState == null &&
            IncomingFileHandler.isFileOrContentViewIntent(intent)
        ) {
            intent
        } else {
            null
        }
        val initialTab = if (savedInstanceState == null) {
            if (intent?.action == PrivateBrowsingNotification.ACTION_CLOSE_PRIVATE_TABS) {
                tabManager.closePrivateTabsImmediately()
                tabManager.restoreOrCreateInitialTab(
                    initialUrl = null,
                    defaultUrl = configuredHomepageUrl(),
                    restoreSavedTabs = app.preferences.restoreTabsOnStartup,
                )
            } else if (pendingColdFileIntent != null) {
                tabManager.restoreOrCreateInitialTab(
                    initialUrl = null,
                    defaultUrl = configuredHomepageUrl(),
                    restoreSavedTabs = app.preferences.restoreTabsOnStartup,
                )
            } else if (!isColdExternalHttpLink) {
                val launchDecision = sessionRestoreGuard.onColdLaunchStart(app.preferences.restoreTabsOnStartup)
                if (launchDecision.shouldSkipAutoRestore) {
                    val saved = tabManager.loadSavedSnapshotFromDisk()
                    if (saved.tabs.isNotEmpty()) {
                        deferredCrashLoopRestore = saved
                    }
                    tabManager.restoreOrCreateInitialTab(
                        initialUrl = null,
                        defaultUrl = HomeView.URL_ABOUT_HOME,
                        restoreSavedTabs = false,
                        deferPersistOnCreate = true,
                    )
                } else {
                    if (app.preferences.restoreTabsOnStartup) {
                        binding.browserRoot.postDelayed(
                            stableLaunchRunnable,
                            SessionRestoreGuard.CRASH_WINDOW_MS,
                        )
                    }
                    val initialView = if (isExternalNavigableIntentAction(intent?.action)) {
                        parseExternalIntent(
                            intent = intent,
                            activeTab = null,
                            searchTemplate = searchEngineStore.getActiveEngine().searchUrlTemplate,
                        )
                    } else {
                        null
                    }
                    tabManager.restoreOrCreateInitialTab(
                        initialUrl = initialView?.url,
                        defaultUrl = configuredHomepageUrl(),
                        restoreSavedTabs = app.preferences.restoreTabsOnStartup,
                        replaceActiveTab = intent?.getBooleanExtra(EXTRA_OPEN_IN_ACTIVE_TAB, false) == true,
                    )
                }
            } else {
                val initialView = parseExternalIntent(
                    intent = intent,
                    activeTab = null,
                    searchTemplate = searchEngineStore.getActiveEngine().searchUrlTemplate,
                )
                tabManager.restoreOrCreateInitialTab(
                    initialUrl = initialView?.url,
                    defaultUrl = configuredHomepageUrl(),
                    restoreSavedTabs = app.preferences.restoreTabsOnStartup,
                    replaceActiveTab = intent?.getBooleanExtra(EXTRA_OPEN_IN_ACTIVE_TAB, false) == true,
                )
            }
        } else {
            val savedId = savedInstanceState.getString(KEY_ACTIVE_TAB_ID)
            val restored = savedId?.let { tabManager.tabStore.getTab(it) }
            if (restored != null) {
                tabManager.tabStore.selectTab(restored.id) ?: restored
            } else {
                tabManager.restoreOrCreateInitialTab(
                    initialUrl = null,
                    defaultUrl = configuredHomepageUrl(),
                )
            }
        }
        val isInitialHome = HomeView.isHomeUrl(initialTab.url) &&
            initialTab.serializedState.isNullOrEmpty() &&
            !tabManager.sessionPool.contains(initialTab.id)
        if (savedInstanceState == null && pendingColdFileIntent == null && !isInitialHome && !isColdExternalHttpLink) {
            activeTabId = initialTab.id
            setHomeVisible(false, animate = false)
            binding.browserToolbar.setPrivateMode(initialTab.isPrivate)
            binding.browserToolbar.setContainer(resolveContainerForTab(initialTab))
            applySystemBarPrivacyTint(initialTab.isPrivate)
            binding.browserToolbar.render(
                TabState(
                    tabId = initialTab.id,
                    url = initialTab.url,
                    title = initialTab.title,
                    isPrivate = initialTab.isPrivate,
                ),
            )
            pendingInitialWebTabId = initialTab.id
            Looper.myQueue().addIdleHandler {
                if (!isDestroyed && !isQuitting && pendingInitialWebTabId == initialTab.id) {
                    pendingInitialWebTabId = null
                    val target = tabManager.tabStore.getTab(initialTab.id)
                        ?: tabManager.tabStore.activeTab()
                    if (target != null) {
                        switchToTab(target)
                    }
                }
                false
            }
        } else {
            switchToTab(initialTab)
        }
        updateTabCounter(tabManager.tabStore.snapshot())
        val promptRestore = deferredCrashLoopRestore
        if (promptRestore != null) {
            deferredCrashLoopRestore = null
            binding.browserRoot.post {
                if (!isDestroyed && !isFinishing) {
                    val snackbar = Snackbar.make(
                        binding.browserRoot,
                        R.string.session_restore_guard_message,
                        SESSION_RESTORE_SNACKBAR_DURATION_MS,
                    ).setAction(R.string.session_restore_guard_action) {
                        val restoredActive = tabManager.restoreSavedSnapshot(promptRestore)
                        if (restoredActive != null) {
                            switchToTab(restoredActive)
                        }
                        updateTabCounter(tabManager.tabStore.snapshot())
                    }
                    applySharpSnackbarStyle(snackbar, isPrivate = false)
                    toolbarPositionController.anchorSnackbar(snackbar).show()
                }
            }
        }
        if (pendingColdFileIntent != null) {
            handleIncomingFileIntent(pendingColdFileIntent)
        }
        handleSettingsActionExtras(intent)
        applyThemeModeFromIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        activeTabId?.let { outState.putString(KEY_ACTIVE_TAB_ID, it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        (applicationContext as? CorsacApplication)
            ?.takeIf { GeckoRuntimeManager.isAnyRuntimeInitialized() }
            ?.runtimeManager
            ?.onConfigurationChanged(newConfig)
        updateTabStripVisibility(newConfig)
        ViewCompat.requestApplyInsets(binding.browserRoot)
        binding.browserToolbar.post {
            if (!isDestroyed) {
                toolbarPositionController.refreshContentMargins()
                dynamicToolbarController.onToolbarPositionChanged()
                findInPageController?.onToolbarPositionChanged()
            }
        }
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        updateTabStripVisibility(newConfig)
        ViewCompat.requestApplyInsets(binding.browserRoot)
        binding.browserToolbar.post {
            if (!isDestroyed) {
                toolbarPositionController.refreshContentMargins()
                dynamicToolbarController.onToolbarPositionChanged()
                findInPageController?.onToolbarPositionChanged()
            }
        }
    }

    private fun isCurrentlyInPictureInPictureMode(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!::fullscreenManager.isInitialized || isQuitting || isHomeVisible) return
        val app = CorsacApplication.from(this)
        val activeId = activeSession?.tabId
        val mediaState = app.backgroundMediaController.activeState
        val isPlayingActiveVideo = activeId != null &&
            mediaState != null &&
            mediaState.tabId == activeId &&
            mediaState.playbackState == BackgroundMediaController.PlaybackState.PLAYING
        fullscreenManager.tryEnterPictureInPicture(
            pipEnabledByUser = app.preferences.pictureInPictureEnabled,
            isPlayingMedia = isPlayingActiveVideo,
        )
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (::fullscreenManager.isInitialized) {
            fullscreenManager.onPictureInPictureModeChanged(isInPictureInPictureMode)
        }
        if (isInPictureInPictureMode) {
            if (overflowMenuInitialized && overflowMenu.isShowing) overflowMenu.dismiss()
            if (tabHistoryPopupInitialized && tabHistoryPopup.isShowing) tabHistoryPopup.dismiss()
            if (tabCounterMenuInitialized && tabCounterMenuPopup.isShowing) tabCounterMenuPopup.dismiss()
            if (awesomeScreenController?.isShowing == true) awesomeScreenController?.dismiss(animate = false)
            if (findInPageController?.isShowing == true) findInPageController?.dismiss()
            binding.swipeRefresh.isEnabled = false
            binding.browserToolbar.visibility = View.GONE
        } else {
            if (!::fullscreenManager.isInitialized || !fullscreenManager.isFullscreen) {
                binding.browserToolbar.visibility = View.VISIBLE
                dynamicToolbarController.setFullscreen(false)
                updateSwipeRefreshEnabled()
            }
            updateTabStripVisibility(newConfig)
            ViewCompat.requestApplyInsets(binding.browserRoot)
            binding.browserToolbar.post {
                if (!isDestroyed) {
                    toolbarPositionController.refreshContentMargins()
                    dynamicToolbarController.onToolbarPositionChanged()
                    findInPageController?.onToolbarPositionChanged()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isActivityStarted = true
        val app = CorsacApplication.from(this)
        app.privateTimeoutController.onAppForegrounded()
        if (::tabManager.isInitialized) {
            val keepTabId = app.backgroundMediaController.keepAliveTabIdForBackground(
                app.preferences.backgroundMediaPlaybackEnabled,
            )
            tabManager.sleepIdleTabs(
                maxIdleMs = app.preferences.idleTabSleepTimeoutMs,
                keepAliveTabIds = setOfNotNull(keepTabId),
            )
        }
        val session = activeSession ?: return
        val gv = ensureGeckoView()
        val current = gv.session
        if (current !== session.session) {
            if (current != null) {
                gv.releaseSession()
            }
            gv.setSession(session.session)
        }
        session.setActive(true)
        if (::tabManager.isInitialized) {
            tabManager.syncTabPriorityHints(session.tabId)
        }
    }

    override fun onStop() {
        isActivityStarted = false
        overflowMenuJob?.cancel()
        overflowMenuJob = null
        awesomeScreenController?.cancelPendingWork()
        awesomeScreenController?.cancelAnimations()
        if (searchSuggestionClientInitialized) {
            searchSuggestionClient.cancel()
        }
        findInPageController?.cancelAnimations()
        homeView?.let { CorsacMotion.cancelAndReset(it) }
        tabCrashOverlayBinding?.root?.let { CorsacMotion.cancelAndReset(it) }
        if ((isFinishing || isQuitting) && ::sessionRestoreGuard.isInitialized) {
            binding.browserRoot.removeCallbacks(stableLaunchRunnable)
            sessionRestoreGuard.markCleanExit()
        }
        val app = CorsacApplication.from(this)
        val keepTabId = if (!isQuitting) {
            app.backgroundMediaController.keepAliveTabIdForBackground(
                app.preferences.backgroundMediaPlaybackEnabled,
            )
        } else {
            null
        }
        if (isQuitting) {
            app.backgroundMediaController.stopAll()
            app.stopReaderTtsIfInitialized()
        }
        if (activeSession?.tabId != keepTabId) {
            activeSession?.setActive(false)
        }
        if (::tabManager.isInitialized) {
            tabManager.deactivateWarmSessions(keepAliveTabIds = setOfNotNull(keepTabId))
            if (!isQuitting) {
                tabManager.flushPersistAsync()
            }
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (ThemeController.getAppThemePalette(this) != appliedThemePalette ||
            ThemeController.getActiveThemeSignature(this) != appliedThemeSignature
        ) {
            recreate()
            return
        }
        isActivityResumed = true
        applyAppearancePreferences()
        val app = CorsacApplication.from(this)
        if (app.isExtensionManagerInitialized || extensionUiObserversBound) {
            ensureExtensionUiObserversBound(app)
            app.extensionManager.attachPromptActivity(this)
        }
        if (activeSession?.state?.isSuspended == true) {
            recoverActiveSession()
        }
        if (::tabManager.isInitialized &&
            tabManager.tabStore.activeTab()?.isPrivate == true &&
            app.privateLockGate.needsUnlock() &&
            !isDeviceCredentialPromptActive
        ) {
            concealPrivateContent()
            requirePrivateUnlock(
                onCancel = { exitLockedPrivateTabToNormal() },
                onUnlocked = { revealPrivateContentIfConcealed() },
            )
        }
    }

    override fun onPause() {
        isActivityResumed = false
        if (!isQuitting && !isCurrentlyInPictureInPictureMode()) {
            activeSession?.let { session ->
                geckoView?.let { gv ->
                    tabManager.captureThumbnail(session.tabId, gv)
                }
            }
        }
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingInitialWebTabId = null
        if (overflowMenuInitialized && overflowMenu.isShowing) {
            overflowMenu.dismiss()
        }
        if (tabHistoryPopupInitialized && tabHistoryPopup.isShowing) {
            tabHistoryPopup.dismiss()
        }
        if (tabCounterMenuInitialized && tabCounterMenuPopup.isShowing) {
            tabCounterMenuPopup.dismiss()
        }
        if (awesomeScreenController?.isShowing == true) {
            awesomeScreenController?.dismiss(animate = false)
        }
        if (findInPageController?.isShowing == true) {
            findInPageController?.dismiss(animate = false)
        }
        (supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment)
            ?.dismissAllowingStateLoss()
        applyAppearancePreferences()
        applyToolbarPositionFromIntent(intent)
        applyDynamicToolbarFromIntent(intent)
        if (intent.action == PrivateBrowsingNotification.ACTION_CLOSE_PRIVATE_TABS) {
            tabManager.closePrivateTabsImmediately()
            if (tabManager.tabStore.activeTab() == null) {
                tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
            }
            applyThemeModeFromIntent(intent)
            return
        }
        if (IncomingFileHandler.isFileOrContentViewIntent(intent)) {
            handleIncomingFileIntent(intent)
            handleSettingsActionExtras(intent)
            applyThemeModeFromIntent(intent)
            return
        }
        val viewRequest = parseExternalIntent(
            intent = intent,
            activeTab = tabManager.tabStore.activeTab(),
            searchTemplate = searchEngineStore.getActiveEngine().searchUrlTemplate,
        )
        if (viewRequest != null) {
            hideCrashBanner()
            currentScrollY = 0
            dynamicToolbarController.onPageNavigation()
            when (viewRequest.target) {
                ExternalLinkTarget.ACTIVE_TAB -> loadUrlInActiveTab(viewRequest.url)
                ExternalLinkTarget.NEW_TAB -> tabManager.createTab(
                    url = viewRequest.url,
                    isPrivate = false,
                    parentTabId = null,
                    select = true,
                )
            }
        }
        handleSettingsActionExtras(intent)
        applyThemeModeFromIntent(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        if (!permissionDelegate.onRequestPermissionsResult(requestCode, permissions, grantResults)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        fullscreenManager.onWindowFocusChanged(hasFocus)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val shortcut = resolveKeyboardShortcut(event) ?: return super.dispatchKeyEvent(event)
        when (shortcut) {
            KeyboardShortcut.FOCUS_URL_BAR -> {
                val state = currentTabState()
                ensureAwesomeScreenController().show(state.url, currentTitle = state.title)
                return true
            }
            KeyboardShortcut.NEW_TAB -> {
                openUrlInSession(configuredHomepageUrl(), isPrivate = false)
                return true
            }
            KeyboardShortcut.REOPEN_CLOSED_TAB -> {
                if (::tabManager.isInitialized) {
                    if (tabManager.pendingUndoBatch() != null) {
                        tabManager.undoClose()
                    } else {
                        tabManager.reopenRecentlyClosedTab()
                    }
                }
                return true
            }
            KeyboardShortcut.CLOSE_TAB -> {
                activeTabId?.let { handleCloseTab(it, fromTray = false) }
                return true
            }
            KeyboardShortcut.FIND_IN_PAGE -> {
                onOpenFindInPage?.invoke()
                return true
            }
            KeyboardShortcut.RELOAD -> {
                activeSession?.reload(bypassCache = false)
                return true
            }
            KeyboardShortcut.RELOAD_BYPASS_CACHE -> {
                activeSession?.reload(bypassCache = true)
                return true
            }
            KeyboardShortcut.NEXT_TAB -> {
                switchTabBySwipe(direction = 1, wrap = true)
                return true
            }
            KeyboardShortcut.PREV_TAB -> {
                switchTabBySwipe(direction = -1, wrap = true)
                return true
            }
            KeyboardShortcut.GO_BACK -> {
                activeSession?.takeIf { it.state.canGoBack }?.goBack()
                return true
            }
            KeyboardShortcut.GO_FORWARD -> {
                activeSession?.takeIf { it.state.canGoForward }?.goForward()
                return true
            }
        }
    }

    internal fun shouldInterceptBackNavigation(): Boolean {
        val currentSession = activeSession
        return fullscreenManager.isFullscreen ||
            findInPageController?.isShowing == true ||
            awesomeScreenController?.isShowing == true ||
            (overflowMenuInitialized && overflowMenu.isShowing) ||
            (tabHistoryPopupInitialized && tabHistoryPopup.isShowing) ||
            (tabCounterMenuInitialized && tabCounterMenuPopup.isShowing) ||
            supportFragmentManager.backStackEntryCount > 0 ||
            currentSession?.state?.isReaderActive == true ||
            currentSession?.state?.canGoBack == true ||
            (::tabManager.isInitialized && tabManager.hasOpenParentForActiveTab())
    }

    private fun updateBackCallbackEnabled() {
        backCallback?.isEnabled = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            shouldInterceptBackNavigation()
    }

    private fun handleBackNavigation(callback: OnBackPressedCallback) {
        val currentSession = activeSession
        if (currentSession != null && fullscreenManager.onBackPressed(currentSession.session)) {
            dynamicToolbarController.setFullscreen(false)
            updateSwipeRefreshEnabled()
            ViewCompat.requestApplyInsets(binding.browserRoot)
            updateBackCallbackEnabled()
            return
        }
        if (onCloseFindInPage?.invoke() == true) {
            updateBackCallbackEnabled()
            return
        }
        if (awesomeScreenController?.isShowing == true) {
            awesomeScreenController?.dismiss()
            updateBackCallbackEnabled()
            return
        }
        if (overflowMenuInitialized && overflowMenu.isShowing) {
            overflowMenu.dismiss()
            updateBackCallbackEnabled()
            return
        }
        if (tabHistoryPopupInitialized && tabHistoryPopup.isShowing) {
            tabHistoryPopup.dismiss()
            updateBackCallbackEnabled()
            return
        }
        if (tabCounterMenuInitialized && tabCounterMenuPopup.isShowing) {
            tabCounterMenuPopup.dismiss()
            updateBackCallbackEnabled()
            return
        }
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
            updateBackCallbackEnabled()
            return
        }
        if (currentSession != null &&
            CorsacApplication.from(this).readerModeController.exitReaderMode(currentSession)
        ) {
            updateBackCallbackEnabled()
            return
        }
        if (currentSession != null && currentSession.state.canGoBack) {
            currentSession.goBack()
            updateBackCallbackEnabled()
            return
        }
        if (onCloseChildTabToParent?.invoke() == true) {
            updateBackCallbackEnabled()
            return
        }
        if (!moveTaskToBack(true)) {
            callback.isEnabled = false
            onBackPressedDispatcher.onBackPressed()
            callback.isEnabled = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                shouldInterceptBackNavigation()
        }
    }

    override fun onDestroy() {
        val app = CorsacApplication.from(this)
        if (isFinishing || isQuitting) {
            app.stopReaderTtsIfInitialized()
        }
        if (app.isDownloadManagerInitialized && app.downloadManager.onXpiResponse === xpiResponseHandler) {
            app.downloadManager.onXpiResponse = null
        }
        app.preferences.unregisterListener(preferenceChangeListener)
        if (app.isExtensionManagerInitialized) {
            val extManager = app.extensionManager
            extManager.detachPromptActivity(this)
            extManager.actionDelegate.removeListener(extensionActionsListener)
            extManager.actionDelegate.clearPopupHandler(extensionPopupHandler)
        }
        undoSnackbar?.dismiss()
        undoSnackbar = null
        if (::tabManager.isInitialized) {
            tabManager.tabStore.removeListener(tabStoreListener)
        }
        if (searchSuggestionClientInitialized) {
            searchSuggestionClient.shutdown()
        }
        awesomeScreenController?.cancelAnimations()
        findInPageController?.dismiss(animate = false)
        binding.browserRoot.removeCallbacks(stableLaunchRunnable)
        findInPageController?.cancelAnimations()
        homeView?.let { CorsacMotion.cancelAndReset(it) }
        tabCrashOverlayBinding?.root?.let { CorsacMotion.cancelAndReset(it) }
        if (overflowMenuInitialized) {
            overflowMenu.dismiss()
        }
        if (tabHistoryPopupInitialized) {
            tabHistoryPopup.dismiss()
        }
        if (tabCounterMenuInitialized) {
            tabCounterMenuPopup.dismiss()
        }
        pendingDownloadCancel?.invoke()
        pendingDownloadCancel = null
        pendingDownloadAction = null
        pendingFilePickerCallback = null
        pendingPrivateUnlockAction = null
        pendingPrivateUnlockCancel = null
        dynamicToolbarController.detach()
        fullscreenManager.detach()
        geckoView?.setOnTouchListener(null)
        activeSession?.setActive(false)
        detachActiveSession()
        permissionDelegate.detach()
        geckoView?.let { gv ->
            gv.releaseSession()
            LeakWatch.watch("BrowserActivity.GeckoView", gv)
        }
        LeakWatch.watch("BrowserActivity", this)
        if (isFinishing && !isQuitting && ::tabManager.isInitialized) {
            tabManager.flushPersistAsync()
        }
        tabCrashOverlayBinding = null
        super.onDestroy()
    }

    private fun handleTabStoreSnapshot(snapshot: TabStore.Snapshot) {
        if (isDestroyed || isQuitting) return
        updateTabCounter(snapshot)
        val targetTab = snapshot.activeTab
        if (targetTab == null) {
            if (supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) == null) {
                tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
            }
            return
        }
        if (targetTab.id != activeTabId) {
            switchToTab(targetTab)
        }
    }

    private fun updateTabCounter(snapshot: TabStore.Snapshot) {
        val showPrivateCount = snapshot.activeTab?.isPrivate == true
        val count = snapshot.tabs.count { it.isPrivate == showPrivateCount }
        binding.browserToolbar.setTabCount(count)
        binding.browserToolbar.updateTabStrip(snapshot.tabs, snapshot.activeTabId, showPrivateCount)
    }

    private fun currentTabState(): TabState {
        activeSession?.let { return it.state }
        val tab = tabManager.tabStore.activeTab()
        return TabState(
            tabId = tab?.id ?: activeTabId.orEmpty(),
            url = tab?.url ?: DEFAULT_HOME_URL,
            title = tab?.title.orEmpty(),
            isDesktopMode = tab?.isDesktopMode == true,
            isPrivate = tab?.isPrivate == true,
        )
    }

    private fun updateToolbarLock() {
        val findShowing = findInPageController?.isShowing == true
        val awesomeShowing = awesomeScreenController?.isShowing == true
        dynamicToolbarController.setLockedVisible(
            isHomeVisible || awesomeShowing || findShowing || isImeVisible,
        )
        updateBackCallbackEnabled()
    }

    private fun ensureFindInPageController(): FindInPageController {
        findInPageController?.let { return it }
        val inflated = binding.findInPageStub.inflate()
        val findBinding = ViewFindInPageBinding.bind(inflated)
        return FindInPageController(
            binding = findBinding,
            sessionProvider = { activeSession },
            toolbarPositionProvider = { toolbarPositionController.position },
            onVisibilityChanged = { updateToolbarLock() },
        ).also {
            findInPageController = it
        }
    }

    private fun ensureAwesomeScreenController(): AwesomeScreenController {
        awesomeScreenController?.let { return it }
        val app = CorsacApplication.from(this)
        val inflated = binding.awesomeScreenStub.inflate()
        val awesomeBinding = ViewAwesomeScreenBinding.bind(inflated)
        val controller = AwesomeScreenController(
            binding = awesomeBinding,
            searchTemplateProvider = { searchEngineStore.getActiveEngine().searchUrlTemplate },
            searchEnginesProvider = { searchEngineStore.getAllEngines() },
            onNavigate = { url -> loadUrlInActiveTab(url) },
            onVisibilityChanged = { updateToolbarLock() },
            toolbarPositionProvider = { toolbarPositionController.position },
        )
        topSitesAdapter = TopSitesAdapter(
            onSiteClick = { site ->
                controller.dismiss()
                loadUrlInActiveTab(site.url)
            },
            onSiteLongClick = { site ->
                TopSitesAdapter.showItemActionsDialog(
                    activity = this,
                    site = site,
                    onTogglePin = { toggled ->
                        refreshTopSites(topSitesStore.togglePin(toggled.id))
                    },
                    onRemove = { removed ->
                        refreshTopSites(topSitesStore.remove(removed.id))
                    },
                )
            },
            onSiteTouchDown = { site -> triggerLocalPreconnect(site.url) },
        )
        controller.topSitesBinding.topSitesRecycler.apply {
            layoutManager = TopSitesAdapter.createListLayoutManager(this@BrowserActivity)
            setHasFixedSize(true)
            setItemViewCacheSize(8)
            adapter = topSitesAdapter
        }
        topSitesAdapter.submitList(topSitesStore.getAll())
        awesomeAdapter = AwesomeAdapter(
            onNavigateUrl = { url ->
                controller.dismiss()
                loadUrlInActiveTab(url)
            },
            onSwitchToTab = { tabId ->
                controller.dismiss()
                tabManager.selectTab(tabId)
            },
            onSearchQuery = { query ->
                val searchUrl = searchEngineStore.getActiveEngine().buildSearchUrl(query)
                controller.dismiss()
                loadUrlInActiveTab(searchUrl)
            },
            onInsertSuggestion = { query -> controller.setInputText(query) },
            onUrlTouchDown = { url -> triggerLocalPreconnect(url) },
        )
        controller.recyclerView.adapter = awesomeAdapter
        controller.connectLiveQueries(
            AwesomeScreenController.LiveQuerySources(
                scope = lifecycleScope,
                adapter = awesomeAdapter,
                tabStore = app.tabManager.tabStore,
                bookmarkRepository = app.bookmarkRepository,
                historyRepository = app.historyRepository,
                searchEngineProvider = { searchEngineStore.getActiveEngine() },
                searchSuggestionClient = searchSuggestionClient,
                isPrivateProvider = { app.tabManager.tabStore.activeTab()?.isPrivate == true },
                suggestionsEnabledProvider = { app.preferences.searchSuggestionsEnabled },
                privateSuggestionsEnabledProvider = { app.preferences.privateSearchSuggestionsEnabled },
            ),
        )
        awesomeScreenController = controller
        return controller
    }

    private fun ensureHomeView(): HomeView {
        homeView?.let { return it }
        val app = CorsacApplication.from(this)
        val view = binding.homeViewStub.inflate() as HomeView
        view.applyTokens(ThemeController.activeTokens(this))
        view.applyLayoutConfig(app.preferences.homeLayoutConfig)
        view.callbacks = homeViewCallbacks
        homeView = view
        return view
    }

    private fun triggerLocalPreconnect(url: String) {
        val app = CorsacApplication.from(this)
        app.runtimeManager.speculativePreconnect(
            url = url,
            isPrivate = currentTabState().isPrivate,
            prefs = app.preferences,
        )
    }

    private fun refreshTopSites(sites: List<TopSite> = topSitesStore.getAll()) {
        if (::topSitesAdapter.isInitialized) {
            topSitesAdapter.submitList(sites)
        }
        homeView?.submitTopSites(sites)
    }

    private fun loadUrlInActiveTab(url: String) {
        pendingInitialWebTabId = null
        if (HomeView.isHomeUrl(url)) {
            showHomeForActiveTab(url)
            return
        }
        if (SessionNavigationDelegate.isAboutAddonsUri(url)) {
            openExtensions()
            return
        }
        val tab = tabManager.tabStore.activeTab()
            ?: tabManager.createTab(url = url, isPrivate = false, select = true)
        tabManager.tabStore.update(tab.id) { it.copy(url = url) }
        val updatedTab = tabManager.tabStore.getTab(tab.id) ?: tab.copy(url = url)
        val current = activeSession
        if (current != null && current.tabId == updatedTab.id) {
            setHomeVisible(false, animate = true)
            updateSwipeRefreshEnabled()
            updateToolbarLock()
            current.loadUrl(url)
        } else {
            switchToTab(updatedTab)
        }
    }

    private fun showHomeForActiveTab(homeUrl: String = HomeView.URL_ABOUT_HOME) {
        pendingInitialWebTabId = null
        val tab = tabManager.tabStore.activeTab() ?: return
        findInPageController?.dismiss(animate = false)
        activeSession?.let { prev ->
            prev.setActive(false)
            detachActiveSession()
            geckoView?.releaseSession()
        }
        activeSession = null
        tabManager.syncTabPriorityHints(null)
        CorsacApplication.from(this).let { app ->
            if (app.isExtensionManagerInitialized) {
                app.extensionManager.setActiveTabSession(null)
            }
        }
        tabManager.tabStore.update(tab.id) { it.copy(url = homeUrl) }
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation()
        val wasHomeVisible = isHomeVisible
        activeTabId = tab.id
        wasActiveSessionLoading = false
        ensureHomeView().render(isPrivate = tab.isPrivate, topSites = topSitesStore.getAll())
        setHomeVisible(true, animate = !wasHomeVisible && activeTabId != null)
        binding.swipeRefresh.isEnabled = false
        binding.swipeRefresh.isRefreshing = false
        updateToolbarLock()
        binding.browserToolbar.setPrivateMode(tab.isPrivate)
        binding.browserToolbar.setContainer(resolveContainerForTab(tab))
        applySystemBarPrivacyTint(tab.isPrivate)
        if (tab.isPrivate) {
            requestNotificationPermissionIfNeeded()
        }
        binding.browserToolbar.render(
            TabState(tabId = tab.id, url = homeUrl, isPrivate = tab.isPrivate),
        )
        binding.browserToolbar.setSiteOverrideBadge(
            zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
            javascriptAllowed = true,
        )
        val app = CorsacApplication.from(this)
        app.runtimeManager.applySiteZoomPercent(
            zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
            prefs = app.preferences,
            systemFontScale = resources.configuration.fontScale,
        )
        updateBackCallbackEnabled()
    }

    private fun switchToTab(tab: TabModel) {
        pendingInitialWebTabId = null
        if (tab.isPrivate) {
            requestNotificationPermissionIfNeeded()
        }
        if (tab.id != activeTabId) {
            findInPageController?.dismiss(animate = false)
        }
        if (HomeView.isHomeUrl(tab.url) &&
            tab.serializedState.isNullOrEmpty() &&
            !tabManager.sessionPool.contains(tab.id)
        ) {
            activeSession?.let { prev ->
                geckoView?.let { gv ->
                    tabManager.captureThumbnail(prev.tabId, gv)
                }
                prev.setActive(false)
                detachActiveSession()
                geckoView?.releaseSession()
            }
            activeSession = null
            tabManager.syncTabPriorityHints(null)
            CorsacApplication.from(this).let { app ->
                if (app.isExtensionManagerInitialized) {
                    app.extensionManager.setActiveTabSession(null)
                }
            }
            hideCrashBanner()
            currentScrollY = 0
            dynamicToolbarController.onPageNavigation(animate = false)
            val hadTab = activeTabId != null
            activeTabId = tab.id
            wasActiveSessionLoading = false
            ensureHomeView().render(isPrivate = tab.isPrivate, topSites = topSitesStore.getAll())
            setHomeVisible(true, animate = hadTab && !isHomeVisible)
            binding.swipeRefresh.isEnabled = false
            binding.swipeRefresh.isRefreshing = false
            updateToolbarLock()
            binding.browserToolbar.setPrivateMode(tab.isPrivate)
            binding.browserToolbar.setContainer(resolveContainerForTab(tab))
            applySystemBarPrivacyTint(tab.isPrivate)
            binding.browserToolbar.render(
                TabState(tabId = tab.id, url = tab.url, isPrivate = tab.isPrivate),
            )
            binding.browserToolbar.setSiteOverrideBadge(
                zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
                javascriptAllowed = true,
            )
            val app = CorsacApplication.from(this)
            app.runtimeManager.applySiteZoomPercent(
                zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
                prefs = app.preferences,
                systemFontScale = resources.configuration.fontScale,
            )
            return
        }

        val current = activeSession
        if (current != null &&
            current.tabId == tab.id &&
            geckoView?.session === current.session
        ) {
            setHomeVisible(false, animate = isHomeVisible)
            updateSwipeRefreshEnabled()
            updateToolbarLock()
            activeTabId = tab.id
            binding.browserToolbar.setPrivateMode(tab.isPrivate)
            binding.browserToolbar.setContainer(resolveContainerForTab(tab))
            applySystemBarPrivacyTint(tab.isPrivate)
            binding.browserToolbar.render(current.state)
            if (isActivityStarted) {
                tabManager.syncTabPriorityHints(tab.id)
            }
            if (SessionContentDelegate.shouldAutoReloadOnSelect(current.state)) {
                recoverActiveSession()
            } else if (SessionContentDelegate.shouldShowCrashOverlayOnSelect(current.state)) {
                showCrashOverlay(isKilled = false)
            }
            return
        }
        if (current != null) {
            geckoView?.let { gv ->
                tabManager.captureThumbnail(current.tabId, gv)
            }
            current.setActive(false)
            detachActiveSession()
            geckoView?.releaseSession()
        }
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation(animate = false)
        setHomeVisible(false, animate = isHomeVisible)
        updateSwipeRefreshEnabled()
        updateToolbarLock()
        val nextSession = tabManager.getOrCreateSession(tab)
        activeSession = nextSession
        activeTabId = tab.id
        wasActiveSessionLoading = nextSession.state.isLoading
        binding.browserToolbar.setPrivateMode(tab.isPrivate)
        binding.browserToolbar.setContainer(resolveContainerForTab(tab))
        applySystemBarPrivacyTint(tab.isPrivate)
        attachSession(nextSession)
        if (isActivityStarted) {
            nextSession.setActive(true)
        }
        tabManager.syncTabPriorityHints(if (isActivityStarted) tab.id else null)
        if (SessionContentDelegate.shouldAutoReloadOnSelect(nextSession.state)) {
            recoverActiveSession()
        } else if (SessionContentDelegate.shouldShowCrashOverlayOnSelect(nextSession.state)) {
            showCrashOverlay(isKilled = false)
        }
        tabManager.sleepIdleTabs(CorsacApplication.from(this).preferences.idleTabSleepTimeoutMs)
        updateBackCallbackEnabled()
    }

    private fun applySystemBarPrivacyTint(isPrivate: Boolean) {
        if (lastAppliedSystemBarPrivate != isPrivate) {
            lastAppliedSystemBarPrivate = isPrivate
            val tokens = ThemeController.activeTokens(this)
            ThemeApplier.applySystemBars(
                window,
                tokens,
                forceDarkBarColor = if (isPrivate) {
                    ContextCompat.getColor(this, R.color.private_chrome_bg)
                } else {
                    null
                },
            )
        }
        val protectPrivate = CorsacApplication.from(this).preferences.privateFlagSecureEnabled
        val shouldSecure = WindowSecurityHelper.shouldApplySecureFlag(isPrivate, protectPrivate)
        if (lastAppliedFlagSecure != shouldSecure) {
            lastAppliedFlagSecure = shouldSecure
            WindowSecurityHelper.applySecureFlag(window, shouldSecure)
        }
    }

    private fun detachActiveSession() {
        activeSession?.detachActivityDelegates()
    }

    private fun attachSession(session: CorsacSession) {
        var lastUiState: TabState? = null
        var lastBadgeUrl: String? = null
        var lastBadgePrivate: Boolean? = null
        var lastBadgeJsAllowed: Boolean? = null
        var lastBackCanGoBack: Boolean? = null
        var lastBackUrl: String? = null
        var lastBackLoading: Boolean? = null
        session.onStateChanged = { state ->
            if (!isDestroyed) {
                tabManager.syncSessionState(session.tabId, state)
                val prevUi = lastUiState
                val uiChanged = prevUi == null ||
                    prevUi.url != state.url ||
                    prevUi.title != state.title ||
                    prevUi.progress != state.progress ||
                    prevUi.isLoading != state.isLoading ||
                    prevUi.isSecure != state.isSecure ||
                    prevUi.securityInfo != state.securityInfo ||
                    prevUi.canGoBack != state.canGoBack ||
                    prevUi.canGoForward != state.canGoForward ||
                    prevUi.isDesktopMode != state.isDesktopMode ||
                    prevUi.isPrivate != state.isPrivate ||
                    prevUi.isReaderable != state.isReaderable ||
                    prevUi.isReaderActive != state.isReaderActive ||
                    prevUi.isCrashed != state.isCrashed ||
                    prevUi.isSuspended != state.isSuspended ||
                    prevUi.isHttpsOnlyBlocked != state.isHttpsOnlyBlocked
                if (uiChanged) {
                    lastUiState = state
                    binding.browserToolbar.render(state)
                }
                val jsAllowed = session.session.settings.allowJavascript
                if (lastBadgeUrl != state.url ||
                    lastBadgePrivate != session.isPrivate ||
                    lastBadgeJsAllowed != jsAllowed
                ) {
                    lastBadgeUrl = state.url
                    lastBadgePrivate = session.isPrivate
                    lastBadgeJsAllowed = jsAllowed
                    updateToolbarSiteOverrideBadge(
                        url = state.url,
                        isPrivate = session.isPrivate,
                        javascriptAllowed = jsAllowed,
                    )
                }
                if (!state.isLoading && binding.swipeRefresh.isRefreshing) {
                    binding.swipeRefresh.isRefreshing = false
                }
                wasActiveSessionLoading = state.isLoading
                if (lastBackCanGoBack != state.canGoBack ||
                    lastBackUrl != state.url ||
                    lastBackLoading != state.isLoading
                ) {
                    lastBackCanGoBack = state.canGoBack
                    lastBackUrl = state.url
                    lastBackLoading = state.isLoading
                    updateBackCallbackEnabled()
                }
            }
        }
        session.navigationListener = navigationListener
        session.contentListener = contentListener
        session.session.scrollDelegate = sessionScrollDelegate
        session.setPromptActivity(this)
        session.promptDelegate.filePickerLauncher = ::launchFilePicker
        session.session.permissionDelegate = permissionDelegate
        session.session.selectionActionDelegate = selectionActionDelegate
        session.session.printDelegate = PrintPdfHelper.createPrintDelegate(
            activityProvider = { takeUnless { isFinishing || isDestroyed } },
            titleProvider = { activeSession?.state?.title },
            urlProvider = { activeSession?.state?.url },
        )
        if (session.session.historyDelegate == null) {
            val app = CorsacApplication.from(this)
            val tabContainerId = tabManager.tabStore.getTab(session.tabId)?.containerId
            val skipHistory = session.isPrivate || app.containerStore.isDisposable(tabContainerId)
            session.session.historyDelegate = SessionHistoryDelegate(
                isPrivate = skipHistory,
                historyRepository = app.historyRepository,
                onHistorySnapshotChanged = { snapshot ->
                    session.updateHistorySnapshot(snapshot)
                },
            )
        }
        val gv = ensureGeckoView()
        val current = gv.session
        if (current !== session.session) {
            if (current != null) {
                gv.releaseSession()
            }
            gv.setSession(session.session)
        }
        val app = CorsacApplication.from(this)
        val activeUrl = session.state.url
        if (activeUrl.isNotBlank()) {
            session.setUserAgentOverride(
                app.sitePreferencesStore.getEffectiveUserAgent(activeUrl, session.isPrivate),
            )
            app.runtimeManager.applySiteZoomPercent(
                zoomPercent = app.sitePreferencesStore.getZoomPercent(activeUrl, session.isPrivate),
                prefs = app.preferences,
                systemFontScale = resources.configuration.fontScale,
            )
        }
        binding.browserToolbar.render(session.state)
        updateToolbarSiteOverrideBadge(
            url = session.state.url,
            isPrivate = session.isPrivate,
            javascriptAllowed = session.session.settings.allowJavascript,
        )
        ensureExtensionUiObserversBound(app)
        app.extensionManager.setActiveTabSession(session)
    }

    private fun openTabTray() {
        if (tabCounterMenuInitialized && tabCounterMenuPopup.isShowing) {
            tabCounterMenuPopup.dismiss()
        }
        if (supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) != null) return
        activeSession?.let { session ->
            geckoView?.let { gv ->
                tabManager.captureThumbnail(session.tabId, gv)
            }
        }
        val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
        TabTrayFragment.newInstance(initialPrivate = isPrivate)
            .show(supportFragmentManager, TabTrayFragment.TAG)
    }

    override fun getTabsSnapshot(): TabStore.Snapshot = tabManager.tabStore.snapshot()

    override fun addTabsListener(listener: TabStore.Listener) {
        tabManager.tabStore.addListener(listener)
    }

    override fun removeTabsListener(listener: TabStore.Listener) {
        tabManager.tabStore.removeListener(listener)
    }

    override fun onSelectTab(tab: TabModel) {
        tabManager.selectTab(tab.id)
    }

    override fun onCloseTab(tab: TabModel) {
        handleCloseTab(tab.id, fromTray = true)
    }

    override fun onNewTab(isPrivate: Boolean) {
        val url = if (isPrivate) DEFAULT_HOME_URL else configuredHomepageUrl()
        tabManager.createTab(url = url, isPrivate = isPrivate, select = true)
    }

    override fun onCloseAllTabs(isPrivate: Boolean) {
        handleCloseAllTabs(isPrivate)
    }

    override fun getContainers(): List<TabContainer> =
        CorsacApplication.from(this).containerStore.getAllContainers()

    override fun onNewTabInContainer(containerId: String?) {
        tabManager.createTab(
            url = configuredHomepageUrl(),
            isPrivate = false,
            select = true,
            containerId = containerId,
        )
    }

    override fun onCloseAllTabsInContainer(containerId: String) {
        val batch = tabManager.closeAllTabsInContainer(containerId) ?: return
        val tray = supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
        if (tray != null) {
            tray.showUndoSnackbar(batch.count, isPrivate = false)
        } else {
            showUndoCloseSnackbar(batch)
        }
    }

    override fun onClearContainerData(containerId: String) {
        val container = CorsacApplication.from(this).containerStore.findById(containerId) ?: return
        tabManager.clearContainerData(containerId)
        if (tabManager.tabStore.activeTab() == null) {
            tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
        }
        showSnackbar(getString(R.string.container_data_cleared, container.name))
    }

    override fun onOpenContainerPicker() {
        showNewContainerTabDialog()
    }

    override fun onOpenManageContainers() {
        showManageContainersDialog()
    }

    override fun onTogglePinTab(tab: TabModel) {
        tabManager.toggleTabPinned(tab.id)
    }

    override fun getRecentlyClosedTabs(): List<TabManager.RecentlyClosedTab> =
        tabManager.recentlyClosedTabs()

    override fun onReopenRecentlyClosedTab(entry: TabManager.RecentlyClosedTab) {
        tabManager.reopenRecentlyClosedTab(entry.id)
    }

    override fun onClearRecentlyClosedTabs() {
        tabManager.clearRecentlyClosedTabs()
    }

    override fun getSleepableBackgroundTabCount(): Int =
        tabManager.countSleepableBackgroundTabs(
            keepAliveTabIds = setOfNotNull(activePlayingMediaTabId()),
        )

    override fun onSleepBackgroundTabs(): Int {
        val evicted = tabManager.sleepBackgroundTabs(
            keepAliveTabIds = setOfNotNull(activePlayingMediaTabId()),
        )
        if (evicted.isNotEmpty()) {
            tabManager.thumbnailManager.trimToHalf()
        }
        return evicted.size
    }

    override fun onBookmarkAllTabs(
        folderTitle: String,
        tabs: List<TabExportHelper.ExportableTab>,
    ) {
        if (tabs.isEmpty()) {
            showTrayOrActivityMessage(getString(R.string.tab_tray_no_web_tabs))
            return
        }
        val app = CorsacApplication.from(this)
        lifecycleScope.launch {
            val created = app.bookmarkRepository.bookmarkTabsToNewFolder(
                folderTitle = folderTitle,
                tabs = tabs.map { it.title to it.url },
            )
            if (isDestroyed) return@launch
            val message = if (created != null) {
                getString(R.string.tab_tray_bookmarked_tabs_count, created.second, created.first.title)
            } else {
                getString(R.string.tab_tray_no_web_tabs)
            }
            showTrayOrActivityMessage(message)
        }
    }

    override fun onShareExportedTabs(title: String, content: String) {
        val chooser = Intent.createChooser(
            TabExportHelper.buildShareIntent(title, content),
            getString(R.string.tab_tray_export_open_tabs),
        )
        runCatching { startActivity(chooser) }
    }

    override fun onSaveExportedTabs(
        format: TabExportHelper.Format,
        suggestedFileName: String,
        content: String,
    ) {
        pendingTabExportPayload = content
        val launcher = when (format) {
            TabExportHelper.Format.MARKDOWN -> exportTabsMarkdownLauncher
            TabExportHelper.Format.PLAIN_URLS -> exportTabsTextLauncher
        }
        launcher.launch(suggestedFileName)
    }

    private fun activePlayingMediaTabId(): String? =
        CorsacApplication.from(this).backgroundMediaController.activeState
            ?.takeIf { it.playbackState == BackgroundMediaController.PlaybackState.PLAYING }
            ?.tabId

    private fun writePendingTabExport(uri: Uri?) {
        val payload = pendingTabExportPayload
        pendingTabExportPayload = null
        if (uri == null || payload == null || isDestroyed) return
        val resolver = contentResolver
        lifecycleScope.launch {
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(payload)
                    } != null
                }
            }.getOrDefault(false)
            if (isDestroyed) return@launch
            val msgRes = if (saved) R.string.tab_tray_export_saved else R.string.tab_tray_export_failed
            showTrayOrActivityMessage(getString(msgRes))
        }
    }

    private fun showTrayOrActivityMessage(message: String) {
        val tray = supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
        if (tray != null && tray.isAdded && tray.dialog?.isShowing == true) {
            tray.showTrayMessage(message)
        } else {
            showSnackbar(message)
        }
    }

    private fun resolveContainerForTab(tab: TabModel): TabContainer? {
        if (tab.isPrivate || tab.containerId.isNullOrBlank()) return null
        return CorsacApplication.from(this).containerStore.findById(tab.containerId)
    }

    private fun showNewContainerTabDialog() {
        val containers = CorsacApplication.from(this).containerStore.getAllContainers()
        val labels = containers.map { container ->
            if (container.isDisposable) {
                "${container.name} [${getString(R.string.container_disposable_suffix)}]"
            } else {
                container.name
            }
        }.toTypedArray()

        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_picker_title)
            .setItems(labels) { _, which ->
                val chosen = containers.getOrNull(which) ?: return@setItems
                onNewTabInContainer(chosen.id)
            }
            .setNeutralButton(R.string.tab_tray_manage_containers) { _, _ ->
                showManageContainersDialog()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showManageContainersDialog() {
        val store = CorsacApplication.from(this).containerStore
        val containers = store.getAllContainers()
        val labels = containers.map { container ->
            val tags = buildList {
                if (container.isBuiltIn) add(getString(R.string.container_builtin_label))
                if (container.isDisposable) add(getString(R.string.container_disposable_suffix))
            }
            if (tags.isEmpty()) container.name else "${container.name} (${tags.joinToString(", ")})"
        }.toTypedArray()

        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_manage_title)
            .setItems(labels) { _, which ->
                val selected = containers.getOrNull(which) ?: return@setItems
                showContainerDetailActionsDialog(selected)
            }
            .setPositiveButton(R.string.container_add_title) { _, _ ->
                showAddContainerDialog()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showContainerDetailActionsDialog(container: TabContainer) {
        val actions = buildList {
            add(getString(R.string.container_action_new_tab, container.name))
            add(getString(R.string.container_action_clear_data, container.name))
            if (!container.isBuiltIn) {
                add(getString(R.string.container_action_delete))
            }
        }.toTypedArray()

        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(container.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> onNewTabInContainer(container.id)
                    1 -> onClearContainerData(container.id)
                    2 -> {
                        val store = CorsacApplication.from(this).containerStore
                        tabManager.clearContainerData(container.id)
                        if (store.removeCustomContainer(container.id)) {
                            showSnackbar(getString(R.string.container_deleted, container.name))
                        }
                        if (tabManager.tabStore.activeTab() == null) {
                            tabManager.createTab(
                                url = configuredHomepageUrl(),
                                isPrivate = false,
                                select = true,
                            )
                        }
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showAddContainerDialog() {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val nameInput = android.widget.EditText(this).apply {
            hint = getString(R.string.container_name_hint)
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(TabContainer.MAX_NAME_LENGTH))
        }
        val disposableBox = android.widget.CheckBox(this).apply {
            text = getString(R.string.container_disposable_checkbox)
        }
        container.addView(nameInput)
        container.addView(disposableBox)

        val store = CorsacApplication.from(this).containerStore
        val nextColorIndex = store.getAllContainers().size % TabContainer.COLOR_RES_IDS.size

        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_add_title)
            .setView(container)
            .setPositiveButton(R.string.custom_engine_action_add) { _, _ ->
                val rawName = nameInput.text?.toString().orEmpty().trim()
                if (rawName.isEmpty()) {
                    showSnackbar(getString(R.string.container_error_name_empty))
                    return@setPositiveButton
                }
                val added = store.addCustomContainer(
                    name = rawName,
                    colorIndex = nextColorIndex,
                    isDisposable = disposableBox.isChecked,
                )
                if (added != null) {
                    showSnackbar(getString(R.string.container_added, added.name))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun loadTabThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit) {
        tabManager.loadThumbnail(tab, onResult)
    }

    override fun onUndoCloseTab() {
        tabManager.undoClose()
    }

    override fun requestPrivateUnlock(onUnlocked: () -> Unit) {
        requirePrivateUnlock(onUnlocked = onUnlocked)
    }

    private fun requirePrivateUnlock(
        onCancel: () -> Unit = {},
        onUnlocked: () -> Unit,
    ) {
        val app = CorsacApplication.from(this)
        if (!app.privateLockGate.needsUnlock()) {
            revealPrivateContentIfConcealed()
            onUnlocked()
            return
        }
        if (isDeviceCredentialPromptActive) return
        val intent = DeviceLockHelper.createConfirmCredentialIntent(
            context = this,
            title = getString(R.string.device_lock_private_title),
            description = getString(R.string.device_lock_private_desc),
        )
        if (intent == null) {
            revealPrivateContentIfConcealed()
            onUnlocked()
            return
        }
        isDeviceCredentialPromptActive = true
        pendingPrivateUnlockAction = onUnlocked
        pendingPrivateUnlockCancel = onCancel
        try {
            deviceCredentialLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            isDeviceCredentialPromptActive = false
            pendingPrivateUnlockAction = null
            pendingPrivateUnlockCancel = null
            revealPrivateContentIfConcealed()
            onUnlocked()
        }
    }

    private fun concealPrivateContent() {
        privateContentConcealed = true
        geckoView?.visibility = View.INVISIBLE
        homeView?.visibility = View.INVISIBLE
    }

    private fun revealPrivateContentIfConcealed() {
        if (!privateContentConcealed) return
        privateContentConcealed = false
        geckoView?.visibility = View.VISIBLE
        homeView?.visibility = if (isHomeVisible) View.VISIBLE else View.GONE
    }

    private fun exitLockedPrivateTabToNormal() {
        revealPrivateContentIfConcealed()
        if (!::tabManager.isInitialized) return
        val existingNormal = tabManager.tabStore.normalTabs().firstOrNull()
        if (existingNormal != null) {
            tabManager.selectTab(existingNormal.id)
        } else {
            tabManager.createTab(
                url = configuredHomepageUrl(),
                isPrivate = false,
                select = true,
            )
        }
    }

    override fun onTabTrayDismissed() {
        if (isDestroyed) return
        if (tabManager.tabStore.activeTab() == null) {
            tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
        }
        tabManager.pendingUndoBatch()?.let { batch ->
            showUndoCloseSnackbar(batch)
        }
    }

    private fun handleCloseTab(tabId: String, fromTray: Boolean) {
        val batch = tabManager.closeTab(tabId) ?: return
        if (!fromTray && tabManager.tabStore.activeTab() == null) {
            tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
        }
        if (fromTray) {
            val tray = supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
            if (tray != null) {
                tray.showUndoSnackbar(batch.count, batch.isPrivate)
                return
            }
        }
        showUndoCloseSnackbar(batch)
    }

    private fun handleCloseAllTabs(isPrivate: Boolean) {
        val batch = tabManager.closeAllTabs(isPrivate) ?: return
        val tray = supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
        if (tray != null) {
            tray.showUndoSnackbar(batch.count, batch.isPrivate)
        } else {
            showUndoCloseSnackbar(batch)
        }
    }

    private fun closeChildTabToParent(): Boolean {
        val batch = tabManager.closeChildTabToParent() ?: return false
        showUndoCloseSnackbar(batch)
        return true
    }

    private fun showUndoCloseSnackbar(batch: TabManager.ClosedTabsBatch) {
        undoSnackbar?.dismiss()
        val message = if (batch.count == 1) {
            getString(R.string.tab_closed_single)
        } else {
            getString(R.string.tab_closed_multiple, batch.count)
        }
        val snackbar = Snackbar.make(binding.browserRoot, message, TabManager.UNDO_TIMEOUT_MS.toInt())
            .setAction(R.string.action_undo) { tabManager.undoClose() }
        applySharpSnackbarStyle(snackbar, isPrivate = batch.isPrivate)
        undoSnackbar = toolbarPositionController.anchorSnackbar(snackbar).also { it.show() }
    }

    private fun applySharpSnackbarStyle(snackbar: Snackbar, isPrivate: Boolean) {
        val bgColor = if (isPrivate) {
            ContextCompat.getColor(this, R.color.private_chrome_surface)
        } else {
            ThemeController.resolveThemeColor(
                this,
                R.attr.corsacChromeSurfaceElevated,
                R.color.chrome_surface_elevated,
            )
        }
        val borderColor = if (isPrivate) {
            ContextCompat.getColor(this, R.color.private_chrome_divider)
        } else {
            ThemeController.resolveThemeColor(this, R.attr.corsacChromeDivider, R.color.chrome_divider)
        }
        val textColor = if (isPrivate) {
            ContextCompat.getColor(this, R.color.private_chrome_text)
        } else {
            ThemeController.resolveThemeColor(
                this,
                R.attr.corsacChromeTextPrimary,
                R.color.chrome_text_primary,
            )
        }
        val actionColor = if (isPrivate) {
            ContextCompat.getColor(this, R.color.private_accent)
        } else {
            ThemeController.resolveThemeColor(this, R.attr.corsacChromeAccent, R.color.chrome_accent)
        }
        val strokePx = resources.displayMetrics.density.toInt().coerceAtLeast(1)
        snackbar.setTextColor(textColor)
        snackbar.setActionTextColor(actionColor)
        snackbar.view.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(bgColor)
                setStroke(strokePx, borderColor)
            }
            elevation = 0f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun configureSwipeRefresh() {
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            ThemeController.resolveThemeColor(
                this,
                R.attr.corsacChromeSurfaceElevated,
                R.color.chrome_surface_elevated,
            ),
        )
        binding.swipeRefresh.setColorSchemeColors(
            ThemeController.resolveThemeColor(this, R.attr.corsacChromeAccent, R.color.chrome_accent),
        )
        binding.swipeRefresh.setOnRefreshListener {
            val session = activeSession
            if (session != null) {
                reloadOrExitReader(session)
            } else {
                binding.swipeRefresh.isRefreshing = false
            }
        }
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            !pullToRefreshPrefEnabled ||
                isHomeVisible ||
                currentScrollY > 0 ||
                !allowSwipeToRefresh ||
                fullscreenManager.isFullscreen
        }
    }

    private fun ensureGeckoView(): GeckoView {
        geckoView?.let { return it }
        val inflated = binding.geckoViewStub.inflate() as GeckoView
        if (privateContentConcealed) {
            inflated.visibility = View.INVISIBLE
        }
        attachGeckoViewTouchListener(inflated)
        geckoView = inflated
        dynamicToolbarController.attachGeckoView(inflated)
        return inflated
    }

    private fun attachGeckoViewTouchListener(view: GeckoView) {
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                allowSwipeToRefresh = false
                // Dispatch ACTION_DOWN once through onTouchEventForDetailResult to avoid double-handling.
                view.onTouchEventForDetailResult(event).accept(
                    { detail ->
                        if (isDestroyed) return@accept
                        allowSwipeToRefresh = detail != null &&
                            (detail.overscrollDirections() and PanZoomController.OVERSCROLL_FLAG_VERTICAL) != 0 &&
                            (detail.scrollableDirections() and PanZoomController.SCROLLABLE_FLAG_TOP) == 0 &&
                            detail.handledResult() != PanZoomController.INPUT_RESULT_HANDLED_CONTENT
                    },
                    null,
                )
                true
            } else {
                false
            }
        }
    }

    fun showSnackbar(message: CharSequence, duration: Int = Snackbar.LENGTH_SHORT) {
        val snackbar = Snackbar.make(binding.browserRoot, message, duration)
        applySharpSnackbarStyle(snackbar, isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true)
        toolbarPositionController.anchorSnackbar(snackbar).show()
    }

    private fun launchFilePicker(intent: Intent, callback: (Int, Intent?) -> Unit): Boolean {
        pendingFilePickerCallback?.invoke(Activity.RESULT_CANCELED, null)
        pendingFilePickerCallback = callback
        return try {
            filePickerLauncher.launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            pendingFilePickerCallback = null
            false
        }
    }

    private fun showCrashOverlay(isKilled: Boolean) {
        val overlay = tabCrashOverlayBinding ?: run {
            val view = layoutInflater.inflate(
                R.layout.view_tab_crash_overlay,
                binding.contentContainer,
                false,
            )
            binding.contentContainer.addView(view)
            ViewTabCrashOverlayBinding.bind(view).also {
                it.tabCrashBtnReload.setOnClickListener { recoverActiveSession() }
                it.tabCrashBtnClose.setOnClickListener { replaceCrashedSession() }
                tabCrashOverlayBinding = it
            }
        }
        val baseTokens = ThemeController.activeTokens(this)
        val isPrivate = activeSession?.isPrivate == true || tabManager.tabStore.activeTab()?.isPrivate == true
        val effectiveTokens = if (isPrivate) {
            val privateBg = ContextCompat.getColor(this, R.color.private_chrome_bg)
            val privateSurface = ContextCompat.getColor(this, R.color.private_chrome_surface)
            val privateDivider = ContextCompat.getColor(this, R.color.private_chrome_divider)
            val privateText = ContextCompat.getColor(this, R.color.private_chrome_text)
            val privateAccent = baseTokens.privateAccent ?: ContextCompat.getColor(this, R.color.private_accent)
            baseTokens.copy(
                isDark = true,
                bg = privateBg,
                surface = privateSurface,
                surfaceElevated = privateSurface,
                divider = privateDivider,
                textPrimary = privateText,
                textSecondary = privateText,
                accent = privateAccent,
                onAccent = CustomThemeSpec.bestOnColor(privateAccent),
            )
        } else {
            baseTokens
        }
        val density = resources.displayMetrics.density
        val strokePx = effectiveTokens.strokeWidthPx(density)
        overlay.tabCrashOverlayRoot.setBackgroundColor(effectiveTokens.bg)
        ThemeApplier.applyCardSurface(
            view = overlay.tabCrashCard,
            tokens = effectiveTokens,
            elevated = true,
            slot = ShapeSlot.MEDIUM,
        )
        overlay.tabCrashTitle.setTextColor(effectiveTokens.textPrimary)
        overlay.tabCrashMessage.setTextColor(effectiveTokens.textSecondary)
        overlay.tabCrashTitle.setText(
            if (isKilled) R.string.crash_overlay_title_killed else R.string.crash_overlay_title_crashed,
        )
        overlay.tabCrashMessage.setText(
            if (isKilled) R.string.crash_overlay_message_killed else R.string.crash_overlay_message_crashed,
        )
        overlay.tabCrashBtnClose.setTextColor(effectiveTokens.textSecondary)
        overlay.tabCrashBtnClose.background = CorsacDrawableFactory.interactiveSurface(
            context = this,
            fillColor = effectiveTokens.surface,
            strokeColor = effectiveTokens.divider,
            rippleColor = effectiveTokens.touchHighlight,
            shapeStyle = effectiveTokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokePx,
        )
        overlay.tabCrashBtnReload.setTextColor(effectiveTokens.onAccent)
        overlay.tabCrashBtnReload.background = CorsacDrawableFactory.interactiveSurface(
            context = this,
            fillColor = effectiveTokens.accent,
            strokeColor = effectiveTokens.accent,
            rippleColor = effectiveTokens.touchHighlight,
            shapeStyle = effectiveTokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokePx,
        )
        CorsacMotion.fadeIn(overlay.root, CorsacMotion.FAST_MS)
    }

    private fun hideCrashBanner() {
        tabCrashOverlayBinding?.root?.let { root ->
            if (root.visibility == View.VISIBLE) {
                CorsacMotion.fadeOut(root, CorsacMotion.FAST_MS)
            }
        }
    }

    private fun setHomeVisible(visible: Boolean, animate: Boolean) {
        isHomeVisible = visible
        if (visible) {
            val view = ensureHomeView()
            if (animate) {
                CorsacMotion.fadeIn(view, CorsacMotion.NORMAL_MS)
            } else {
                CorsacMotion.cancelAndReset(view)
                view.visibility = View.VISIBLE
            }
        } else {
            val view = homeView ?: return
            if (animate) {
                CorsacMotion.fadeOut(view, CorsacMotion.FAST_MS)
            } else {
                CorsacMotion.cancelAndReset(view)
                view.visibility = View.GONE
            }
        }
    }

    private fun recoverActiveSession() {
        val session = activeSession ?: return
        hideCrashBanner()
        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        val restored = session.recover(runtime)
        val gv = ensureGeckoView()
        val current = gv.session
        if (current !== session.session) {
            if (current != null) {
                gv.releaseSession()
            }
            gv.setSession(session.session)
        }
        session.setActive(isActivityStarted)
        CorsacApplication.from(this).extensionManager.let { extManager ->
            extManager.bindSessionDelegates(session)
            extManager.setActiveTabSession(session)
        }
        if (!restored) {
            showHomeForActiveTab()
        }
    }

    private fun replaceCrashedSession() {
        hideCrashBanner()
        activeSession?.let { session ->
            handleCloseTab(session.tabId, fromTray = false)
        }
    }

    private fun openBookmarks() {
        if (supportFragmentManager.findFragmentByTag(BookmarksFragment.TAG) != null) return
        BookmarksFragment.newInstance()
            .show(supportFragmentManager, BookmarksFragment.TAG)
    }

    override fun onOpenBookmark(url: String) {
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation()
        loadUrlInActiveTab(url)
    }

    override fun onOpenBookmarkInNewTab(url: String, isPrivate: Boolean) {
        openUrlInSession(url, isPrivate = isPrivate)
    }

    private fun openHistory() {
        if (supportFragmentManager.findFragmentByTag(HistoryFragment.TAG) != null) return
        HistoryFragment.newInstance()
            .show(supportFragmentManager, HistoryFragment.TAG)
    }

    private fun openDownloads() {
        if (supportFragmentManager.findFragmentByTag(DownloadsFragment.TAG) != null) return
        DownloadsFragment.newInstance()
            .show(supportFragmentManager, DownloadsFragment.TAG)
    }

    private fun openExtensions() {
        if (isDestroyed || isFinishing || supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(ExtensionsFragment.TAG) != null) return
        ensureExtensionUiObserversBound()
        ExtensionsFragment.newInstance()
            .show(supportFragmentManager, ExtensionsFragment.TAG)
    }

    override fun onBrowseAddons(url: String) {
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation()
        loadUrlInActiveTab(url)
    }

    override fun onPinnedExtensionChanged() {
        val actions = CorsacApplication.from(this).extensionManager.actionDelegate
            .actionsForSession(activeSession?.session)
        updatePinnedExtensionUi(actions)
    }

    override fun onOpenDownloadInBrowser(uri: String, filename: String, mimeType: String?) {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        handleIncomingUri(
            uri = parsed,
            mimeType = mimeType ?: IncomingFileHandler.mimeForExtension(
                IncomingFileHandler.extractExtension(filename),
            ),
            allowInternalStaged = false,
            openInNewTab = true,
        )
    }

    override fun onRetryDownload(url: String) {
        val filename = FilenameSanitizer.resolveFilename(url, null, null)
        confirmDangerousDownloadIfNeeded(filename = filename, mimeType = null) {
            requestNotificationPermissionIfNeeded()
            runWithStoragePermission {
                val referer = activeSession?.state?.url?.takeIf { it.isNotBlank() }
                val userAgent = activeSession?.session?.settings?.userAgentOverride
                val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
                lifecycleScope.launch {
                    val outcome = ensureDownloadManager().enqueueUrlDownload(
                        url = url,
                        referer = referer,
                        userAgent = userAgent,
                        isPrivate = isPrivate,
                    )
                    if (!isDestroyed) {
                        presentDownloadOutcome(outcome)
                    }
                }
            }
        }
    }

    override fun onOpenHistoryUrl(url: String) {
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation()
        loadUrlInActiveTab(url)
    }

    override fun onOpenHistoryUrlInNewTab(url: String, isPrivate: Boolean) {
        openUrlInSession(url, isPrivate = isPrivate)
    }

    private fun openUrlInSession(
        url: String,
        isPrivate: Boolean,
        linkToParent: Boolean = false,
        containerId: String? = null,
    ) {
        if (isPrivate && tabManager.tabStore.privateTabs().isEmpty()) {
            CorsacApplication.from(this).privateLockGate.markUnlocked()
        }
        val currentIsPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
        val parentId = if (linkToParent && isPrivate == currentIsPrivate) {
            activeTabId
        } else {
            null
        }
        tabManager.createTab(
            url = url,
            isPrivate = isPrivate,
            parentTabId = parentId,
            select = true,
            containerId = if (isPrivate) null else containerId,
        )
    }

    private fun installExtensionFromUrl(url: String) {
        ensureExtensionUiObserversBound()
        lifecycleScope.launch {
            val result = CorsacApplication.from(this@BrowserActivity)
                .extensionInstaller
                .installFromUrl(this@BrowserActivity, url)
            if (isDestroyed) return@launch
            when (result) {
                is ExtensionInstaller.InstallResult.Success -> {
                    val label = result.extension.metaData.name?.takeIf { it.isNotBlank() }
                        ?: result.extension.id
                    showSnackbar(getString(R.string.ext_install_success, label))
                }
                is ExtensionInstaller.InstallResult.Failure -> {
                    showSnackbar(result.message)
                }
                is ExtensionInstaller.InstallResult.Cancelled -> {}
            }
        }
    }

    private fun onDownloadImageRequested(url: String) {
        val filename = FilenameSanitizer.resolveFilename(url, null, null)
        confirmDangerousDownloadIfNeeded(filename = filename, mimeType = null) {
            requestNotificationPermissionIfNeeded()
            runWithStoragePermission {
                val referer = activeSession?.state?.url?.takeIf { it.isNotBlank() }
                val userAgent = activeSession?.session?.settings?.userAgentOverride
                val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
                lifecycleScope.launch {
                    val outcome = ensureDownloadManager().enqueueImageDownload(
                        url = url,
                        referer = referer,
                        userAgent = userAgent,
                        isPrivate = isPrivate,
                    )
                    if (!isDestroyed) {
                        presentDownloadOutcome(outcome)
                    }
                }
            }
        }
    }

    private fun confirmDangerousDownloadIfNeeded(
        filename: String,
        mimeType: String?,
        onCancel: () -> Unit = {},
        onProceed: () -> Unit,
    ) {
        if (!CorsacDownloadManager.isDangerousDownload(filename, mimeType)) {
            onProceed()
            return
        }
        if (isFinishing || isDestroyed) {
            onCancel()
            return
        }
        var handled = false
        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.download_dangerous_title)
            .setMessage(getString(R.string.download_dangerous_message, filename))
            .setPositiveButton(R.string.download_dangerous_confirm) { _, _ ->
                handled = true
                onProceed()
            }
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .setOnCancelListener {
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .setOnDismissListener {
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .show()
    }

    private fun confirmDangerousOpenIfNeeded(
        filename: String,
        mimeType: String?,
        onProceed: () -> Unit,
    ) {
        if (!CorsacDownloadManager.isDangerousDownload(filename, mimeType)) {
            onProceed()
            return
        }
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.download_open_dangerous_title)
            .setMessage(getString(R.string.download_open_dangerous_message, filename))
            .setPositiveButton(R.string.download_open_dangerous_confirm) { _, _ ->
                onProceed()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun runWithStoragePermission(
        onCancel: (() -> Unit)? = null,
        action: () -> Unit,
    ) {
        if (!CorsacDownloadManager.needsStoragePermission(this)) {
            action()
            return
        }
        pendingDownloadCancel?.invoke()
        pendingDownloadAction = action
        pendingDownloadCancel = onCancel
        storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            NotificationPermissionHelper.shouldRequest(this)
        ) {
            NotificationPermissionHelper.markRequested(this)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun presentDownloadOutcome(outcome: CorsacDownloadManager.DownloadOutcome) {
        requestNotificationPermissionIfNeeded()
        val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
        when (outcome) {
            is CorsacDownloadManager.DownloadOutcome.Completed -> {
                val snackbar = Snackbar.make(
                    binding.browserRoot,
                    getString(R.string.download_completed, outcome.filename),
                    Snackbar.LENGTH_LONG,
                ).setAction(R.string.action_open) {
                    confirmDangerousOpenIfNeeded(outcome.filename, outcome.mimeType) {
                        val intent = ensureDownloadManager().createOpenIntent(outcome.contentUri, outcome.mimeType)
                        try {
                            startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            showSnackbar(getString(R.string.download_no_app_to_open))
                        }
                    }
                }
                applySharpSnackbarStyle(snackbar, isPrivate)
                toolbarPositionController.anchorSnackbar(snackbar).show()
            }
            is CorsacDownloadManager.DownloadOutcome.Enqueued -> {
                val snackbar = Snackbar.make(
                    binding.browserRoot,
                    getString(R.string.download_started, outcome.filename),
                    Snackbar.LENGTH_LONG,
                ).setAction(R.string.action_view_downloads) {
                    openDownloads()
                }
                applySharpSnackbarStyle(snackbar, isPrivate)
                toolbarPositionController.anchorSnackbar(snackbar).show()
            }
            is CorsacDownloadManager.DownloadOutcome.Paused,
            is CorsacDownloadManager.DownloadOutcome.Cancelled,
            -> Unit
            is CorsacDownloadManager.DownloadOutcome.Failed -> {
                showSnackbar(getString(R.string.download_failed, outcome.filename))
            }
            is CorsacDownloadManager.DownloadOutcome.InsufficientStorage -> {
                showSnackbar(
                    getString(R.string.download_insufficient_storage, outcome.filename),
                    Snackbar.LENGTH_LONG,
                )
            }
        }
    }

    private fun showOverflowMenu() {
        overflowMenuJob?.cancel()
        overflowMenuJob = lifecycleScope.launch {
            val state = currentTabState()
            val url = state.url.trim()
            val canBookmark = url.isNotEmpty() &&
                !HomeView.isHomeUrl(url) &&
                !url.equals("about:blank", ignoreCase = true)
            val isBookmarked = if (canBookmark) {
                CorsacApplication.from(this@BrowserActivity).bookmarkRepository.isBookmarked(url)
            } else {
                false
            }
            if (isDestroyed || isFinishing) return@launch
            val app = CorsacApplication.from(this@BrowserActivity)
            val extActions = if (app.isExtensionManagerInitialized) {
                ensureExtensionUiObserversBound(app)
                app.extensionManager.actionDelegate.actionsForSession(activeSession?.session)
            } else {
                emptyList()
            }
            overflowMenu.show(
                anchor = binding.browserToolbar.binding.btnMenu,
                toolbarPosition = toolbarPositionController.position,
                state = BrowserOverflowMenu.State(
                    canGoBack = state.canGoBack,
                    canGoForward = state.canGoForward,
                    isLoading = state.isLoading,
                    isBookmarked = isBookmarked,
                    canBookmark = canBookmark,
                    isDesktopMode = state.isDesktopMode,
                    isReaderable = state.isReaderable,
                    isReaderActive = state.isReaderActive,
                    canOpenExternalApp = canOpenUrlExternally(state.url),
                    showBurnSession = app.preferences.showBurnSessionAction,
                    showQuit = app.preferences.clearDataOnQuitEnabled,
                ),
                callbacks = object : BrowserOverflowMenu.Callbacks {
                    override fun onBack() {
                        activeSession?.goBack()
                    }
                    override fun onBackLongClick() {
                        showTabHistoryPopup(forward = false)
                    }
                    override fun onForward() {
                        activeSession?.goForward()
                    }
                    override fun onForwardLongClick() {
                        showTabHistoryPopup(forward = true)
                    }
                    override fun onReloadOrStop() {
                        val session = activeSession ?: return
                        if (session.state.isLoading) session.stop() else reloadOrExitReader(session)
                    }
                    override fun onToggleBookmark() = toggleBookmarkForCurrentTab()
                    override fun onShare() = shareCurrentUrl()
                    override fun onSiteInfo() {
                        binding.browserToolbar.binding.btnSecurity.performClick()
                    }
                    override fun onNewTab() = openUrlInSession(configuredHomepageUrl(), isPrivate = false)
                    override fun onNewPrivateTab() = openUrlInSession(DEFAULT_HOME_URL, isPrivate = true)
                    override fun onNewContainerTab() = showNewContainerTabDialog()
                    override fun onBookmarks() = openBookmarks()
                    override fun onHistory() = openHistory()
                    override fun onDownloads() = openDownloads()
                    override fun onExtensions() = openExtensions()
                    override fun onFindInPage() = openFindInPage()
                    override fun onToggleDesktopSite() = toggleDesktopSiteForActiveTab()
                    override fun onToggleReaderMode() = toggleReaderMode()
                    override fun onReaderAppearance() = openReaderAppearanceDialog()
                    override fun onListenToArticle() = openReaderListenDialog()
                    override fun onAddToHomeScreen() = addCurrentPageToHomeScreen()
                    override fun onSavePageOffline() = handleSavePageOffline()
                    override fun onSaveAsPdf() = handleSaveAsPdfOrPrint()
                    override fun onOpenInExternalApp() = openCurrentDocumentInExternalApp()
                    override fun onSettings() = openSettings()
                    override fun onBurnSession() = confirmBurnSession()
                    override fun onQuit() = quitBrowser()
                },
                extensionActions = extActions,
                onExtensionActionClick = { action ->
                    action.rawAction?.click()
                },
                onExtensionActionLongClick = { action ->
                    val pinned = app.preferences.togglePinnedExtension(action.extensionId)
                    updatePinnedExtensionUi(
                        app.extensionManager.actionDelegate.actionsForSession(activeSession?.session),
                    )
                    val msgRes = if (pinned) {
                        R.string.ext_pinned_to_toolbar
                    } else {
                        R.string.ext_unpinned_from_toolbar
                    }
                    showSnackbar(getString(msgRes, action.extensionName))
                },
            )
        }
    }

    private fun showTabHistoryPopup(forward: Boolean) {
        val session = activeSession ?: return
        val snapshot = session.historySnapshot
        val entries = if (forward) snapshot.forwardEntries() else snapshot.backEntries()
        if (entries.isEmpty()) return
        val titleRes = if (forward) R.string.tab_history_forward_title else R.string.tab_history_back_title
        tabHistoryPopup.show(
            anchor = binding.browserToolbar.binding.btnMenu,
            toolbarPosition = toolbarPositionController.position,
            title = getString(titleRes),
            entries = entries,
            onEntrySelected = { entry ->
                activeSession?.takeIf { it.tabId == session.tabId }?.gotoHistoryIndex(entry.index)
            },
        )
    }

    private fun openSettings() {
        hasIntentToolbarPositionOverride = false
        hasIntentDynamicToolbarOverride = false
        startActivity(SettingsActivity.createIntent(this))
        SettingsActivity.applyEnterTransition(this)
    }

    private fun quitBrowser() {
        if (isQuitting) return
        isQuitting = true
        val app = CorsacApplication.from(this)
        if (!app.preferences.clearDataOnQuitEnabled) {
            tabManager.closePrivateTabsImmediately()
            finishAndRemoveTask()
            return
        }
        val options = app.preferences.clearOnQuitOptions()
        lifecycleScope.launch {
            executeClearDataOnQuit(
                options = options,
                closePrivateTabs = { tabManager.closePrivateTabsImmediately() },
                clearAll = { app.siteDataCleaner.clearAll(it) },
                clearSessionFiles = { tabManager.clearSessionFiles() },
                finishAndRemoveTask = { finishAndRemoveTask() },
            )
        }
    }

    private fun confirmBurnSession() {
        if (isFinishing || isDestroyed) return
        val dialog = AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.burn_session_confirm_title)
            .setMessage(R.string.burn_session_confirm_message)
            .setPositiveButton(R.string.burn_session_confirm_action) { _, _ ->
                burnSessionNow()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, this, ThemeController.activeTokens(this))
        dialog.show()
    }

    private fun burnSessionNow() {
        if (isQuitting) return
        isQuitting = true
        val app = CorsacApplication.from(this)
        lifecycleScope.launch {
            executeBurnSession(
                stopMediaAndTts = {
                    app.backgroundMediaController.stopAll()
                    app.stopReaderTtsIfInitialized()
                },
                closePrivateTabs = { tabManager.closePrivateTabsImmediately() },
                clearAll = { app.siteDataCleaner.clearAll(it) },
                clearSessionFiles = { tabManager.clearSessionFiles() },
                finishAndRemoveTask = { finishAndRemoveTask() },
            )
        }
    }

    override fun onExtensionPopupNewSession(uri: String): GeckoResult<GeckoSession> {
        val created = tabManager.openChildTabForNewSession(activeTabId.orEmpty(), uri)
        binding.browserRoot.post {
            if (!isDestroyed && tabManager.tabStore.getTab(created.tab.id) != null) {
                tabManager.selectTab(created.tab.id)
            }
        }
        return GeckoResult.fromValue(created.session.session)
    }

    private fun openExtensionPopup(
        extension: WebExtension,
        isToggle: Boolean,
    ): GeckoResult<GeckoSession> {
        if (isDestroyed || isFinishing || supportFragmentManager.isStateSaved) {
            return GeckoResult.fromValue(null)
        }
        val existing = supportFragmentManager
            .findFragmentByTag(ExtensionPopupDialogFragment.TAG) as? ExtensionPopupDialogFragment
        if (existing != null) {
            val sameExtension = existing.extensionId == extension.id
            existing.dismissAllowingStateLoss()
            if (isToggle && sameExtension) {
                return GeckoResult.fromValue(null)
            }
        }
        val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(isPrivate)
            .build()
        val popupSession = GeckoSession(settings)
        popupSession.open(CorsacApplication.from(this).runtimeManager.getOrCreate())
        val title = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
        ExtensionPopupDialogFragment.newInstance(
            extensionId = extension.id,
            title = title,
            session = popupSession,
        ).show(supportFragmentManager, ExtensionPopupDialogFragment.TAG)
        return GeckoResult.fromValue(popupSession)
    }

    private fun updatePinnedExtensionUi(actions: List<ExtensionActionState>) {
        val pinnedId = CorsacApplication.from(this).preferences.pinnedExtensionId
        val match = if (pinnedId != null) {
            actions.firstOrNull { it.extensionId == pinnedId }
        } else {
            null
        }
        pinnedExtensionAction = match
        binding.browserToolbar.setPinnedExtensionAction(match)
    }

    private fun toggleBookmarkForCurrentTab() {
        val state = currentTabState()
        val url = state.url.trim()
        if (url.isEmpty() || HomeView.isHomeUrl(url) || url.equals("about:blank", ignoreCase = true)) {
            return
        }
        val title = state.title.trim().ifEmpty { UrlClassifier.formatDisplayUrl(url).ifBlank { url } }
        lifecycleScope.launch {
            val repo = CorsacApplication.from(this@BrowserActivity).bookmarkRepository
            val existing = repo.findByUrl(url)
            if (existing != null) {
                repo.deleteByUrl(url)
                if (!isDestroyed) {
                    showSnackbar(getString(R.string.bookmark_removed))
                }
            } else {
                val created = repo.addBookmark(title = title, url = url)
                if (!isDestroyed) {
                    val snackbar = Snackbar.make(
                        binding.browserRoot,
                        R.string.bookmark_added,
                        BOOKMARK_SNACKBAR_DURATION_MS,
                    ).setAction(R.string.action_edit) {
                        openQuickEditBookmark(created)
                    }
                    applySharpSnackbarStyle(snackbar, isPrivate = state.isPrivate)
                    toolbarPositionController.anchorSnackbar(snackbar).show()
                }
            }
        }
    }

    private fun openQuickEditBookmark(item: BookmarkEntity) {
        lifecycleScope.launch {
            val repo = CorsacApplication.from(this@BrowserActivity).bookmarkRepository
            val folders = repo.listAllFolders()
            if (isDestroyed || isFinishing) return@launch
            BookmarksFragment.showEditBookmarkDialog(
                context = this@BrowserActivity,
                item = item,
                folders = folders,
                onSave = { nextTitle, nextUrl, nextParentId ->
                    lifecycleScope.launch {
                        repo.editBookmark(
                            id = item.id,
                            title = nextTitle,
                            url = nextUrl,
                            parentId = nextParentId,
                        )
                    }
                },
            )
        }
    }

    private fun openFindInPage() {
        if (isHomeVisible || activeSession == null) return
        if (awesomeScreenController?.isShowing == true) {
            awesomeScreenController?.dismiss(animate = false)
        }
        ensureFindInPageController().show()
    }

    private fun toggleDesktopSiteForActiveTab() {
        val tabId = activeTabId ?: tabManager.tabStore.activeTabId() ?: return
        val app = CorsacApplication.from(this)
        val reader = app.readerModeController
        val session = activeSession
        val targetUrl = session?.state?.url ?: tabManager.tabStore.getTab(tabId)?.url
        val isPrivate = session?.isPrivate ?: (tabManager.tabStore.getTab(tabId)?.isPrivate == true)
        val hasUaOverride = session?.userAgentOverride() != null ||
            !app.sitePreferencesStore.getUserAgentSelection(targetUrl, isPrivate).isDefault
        if (hasUaOverride) {
            session?.setUserAgentOverride(null)
            lifecycleScope.launch {
                app.sitePreferencesStore.setUserAgentSelection(
                    url = targetUrl,
                    selection = io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentSelection(
                        io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentPreset.DEFAULT,
                    ),
                    isPrivate = isPrivate,
                )
            }
        }
        if (session != null && session.tabId == tabId && reader.isReaderActive(tabId)) {
            tabManager.toggleDesktopMode(tabId, reloadIfWarm = false)
            reader.exitReaderMode(session)
        } else {
            tabManager.toggleDesktopMode(tabId, reloadIfWarm = true)
        }
    }

    private fun toggleReaderMode() {
        val session = activeSession ?: return
        CorsacApplication.from(this).readerModeController.toggleReaderMode(session) {
            if (!isDestroyed) {
                showSnackbar(getString(R.string.reader_mode_unavailable))
            }
        }
    }

    private fun reloadOrExitReader(session: CorsacSession) {
        val reader = CorsacApplication.from(this).readerModeController
        if (!reader.exitReaderMode(session)) {
            session.reload()
        }
    }

    private fun openReaderAppearanceDialog() {
        if (isDestroyed || isFinishing || supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(ReaderAppearanceDialog.TAG) != null) return
        ReaderAppearanceDialog.newInstance()
            .show(supportFragmentManager, ReaderAppearanceDialog.TAG)
    }

    private fun openReaderListenDialog() {
        if (isDestroyed || isFinishing) return
        val session = activeSession ?: return
        val app = CorsacApplication.from(this)
        val article = app.readerModeController.activeArticle(session.tabId) ?: run {
            showSnackbar(getString(R.string.reader_tts_unavailable))
            return
        }
        val tts = app.readerTtsController
        if (tts.state.tabId != session.tabId || !tts.state.isActive) {
            if (!tts.start(session.tabId, article)) {
                showSnackbar(getString(R.string.reader_tts_unavailable))
                return
            }
        }
        val ttsBinding = DialogReaderTtsBinding.inflate(layoutInflater)
        val tokens = ThemeController.activeTokens(this)
        val density = resources.displayMetrics.density
        val strokePx = tokens.strokeWidthPx(density).coerceAtLeast(1)
        ttsBinding.root.setBackgroundColor(tokens.surfaceElevated)
        ttsBinding.readerTtsArticleTitle.setTextColor(tokens.textPrimary)
        ttsBinding.readerTtsStatus.setTextColor(tokens.textSecondary)
        ttsBinding.readerTtsSpeedLabel.setTextColor(tokens.textPrimary)
        ttsBinding.readerTtsSpeedValue.setTextColor(tokens.textPrimary)
        listOf(ttsBinding.readerTtsSpeedSlower, ttsBinding.readerTtsSpeedFaster).forEach { btn ->
            btn.setTextColor(tokens.textPrimary)
            btn.background = CorsacDrawableFactory.surface(
                context = this,
                fillColor = tokens.surface,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
        }
        ttsBinding.readerTtsBtnPlayPause.setTextColor(tokens.accent)
        ttsBinding.readerTtsBtnStop.setTextColor(tokens.textPrimary)

        val dialog = AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.reader_tts_dialog_title)
            .setView(ttsBinding.root)
            .setPositiveButton(R.string.action_close, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, this, tokens)

        fun render(uiState: ReaderTtsController.UiState) {
            ttsBinding.readerTtsArticleTitle.text =
                uiState.articleTitle.ifBlank { article.title.ifBlank { article.originalUrl } }
            ttsBinding.readerTtsSpeedValue.text =
                getString(R.string.reader_tts_speed_value, uiState.speechRate)
            val canSlower = uiState.speechRate > ReaderTtsController.MIN_SPEECH_RATE
            val canFaster = uiState.speechRate < ReaderTtsController.MAX_SPEECH_RATE
            ttsBinding.readerTtsSpeedSlower.isEnabled = canSlower
            ttsBinding.readerTtsSpeedSlower.alpha = if (canSlower) 1f else 0.4f
            ttsBinding.readerTtsSpeedFaster.isEnabled = canFaster
            ttsBinding.readerTtsSpeedFaster.alpha = if (canFaster) 1f else 0.4f

            val chunkNum = (uiState.currentChunkIndex + 1).coerceAtLeast(1)
            val chunkTotal = uiState.totalChunks.coerceAtLeast(1)
            when (uiState.playbackState) {
                ReaderTtsController.PlaybackState.INITIALIZING -> {
                    ttsBinding.readerTtsStatus.setText(R.string.reader_tts_status_loading)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_pause)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.PLAYING -> {
                    ttsBinding.readerTtsStatus.text =
                        getString(R.string.reader_tts_status_playing, chunkNum, chunkTotal)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_pause)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.PAUSED -> {
                    ttsBinding.readerTtsStatus.text =
                        getString(R.string.reader_tts_status_paused, chunkNum, chunkTotal)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_play)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.ERROR -> {
                    ttsBinding.readerTtsStatus.setText(R.string.reader_tts_status_error)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_play)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = false
                }
                ReaderTtsController.PlaybackState.IDLE -> {
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                }
            }
        }

        ttsBinding.readerTtsSpeedSlower.setOnClickListener {
            tts.stepSpeechRate(-ReaderTtsController.SPEECH_RATE_STEP)
        }
        ttsBinding.readerTtsSpeedFaster.setOnClickListener {
            tts.stepSpeechRate(ReaderTtsController.SPEECH_RATE_STEP)
        }
        ttsBinding.readerTtsBtnPlayPause.setOnClickListener {
            tts.togglePlayPause()
        }
        ttsBinding.readerTtsBtnStop.setOnClickListener {
            tts.stop()
            dialog.dismiss()
        }

        val listener: (ReaderTtsController.UiState) -> Unit = { updated ->
            if (!isDestroyed && !isFinishing) {
                render(updated)
            }
        }
        tts.onStateChanged = listener
        dialog.setOnDismissListener {
            if (tts.onStateChanged === listener) {
                tts.onStateChanged = null
            }
        }
        render(tts.state)
        dialog.show()
    }

    override fun onReaderAppearanceChanged(appearance: ReaderAppearance) {
        activeSession?.let { session ->
            CorsacApplication.from(this).readerModeController.rerenderActiveReader(session)
        }
    }

    private fun addCurrentPageToHomeScreen() {
        val state = currentTabState()
        HomeScreenShortcutHelper.showAddDialog(
            activity = this,
            title = state.title,
            url = state.url,
            isPrivate = state.isPrivate,
            faviconCache = CorsacApplication.from(this).faviconCache,
            scope = lifecycleScope,
            onFeedback = { message ->
                if (!isDestroyed) {
                    showSnackbar(message)
                }
            },
        )
    }

    private fun handleSavePageOffline() {
        val session = activeSession
        val state = currentTabState()
        if (isHomeVisible || session == null || !SavePageHelper.isSaveableUrl(state.url)) {
            showSnackbar(getString(R.string.save_page_unavailable))
            return
        }
        requestNotificationPermissionIfNeeded()
        runWithStoragePermission {
            showSnackbar(getString(R.string.save_page_saving))
            val isPrivate = tabManager.tabStore.activeTab()?.isPrivate == true
            lifecycleScope.launch {
                val result = SavePageHelper.saveSessionOffline(
                    session = session.session,
                    url = state.url,
                    title = state.title,
                    downloadManager = ensureDownloadManager(),
                )
                if (isDestroyed) return@launch
                when (result) {
                    is SavePageHelper.SaveResult.Saved -> {
                        val completed = result.outcome
                        val snackbar = Snackbar.make(
                            binding.browserRoot,
                            getString(R.string.save_page_saved, completed.filename),
                            Snackbar.LENGTH_LONG,
                        ).setAction(R.string.action_open) {
                            onOpenDownloadInBrowser(
                                completed.contentUri,
                                completed.filename,
                                completed.mimeType,
                            )
                        }
                        applySharpSnackbarStyle(snackbar, isPrivate)
                        toolbarPositionController.anchorSnackbar(snackbar).show()
                    }
                    is SavePageHelper.SaveResult.InsufficientStorage -> {
                        presentDownloadOutcome(result.outcome)
                    }
                    SavePageHelper.SaveResult.UnsupportedUrl -> {
                        showSnackbar(getString(R.string.save_page_unavailable))
                    }
                    is SavePageHelper.SaveResult.Failed -> {
                        showSnackbar(getString(R.string.save_page_failed))
                    }
                }
            }
        }
    }

    private fun handleSaveAsPdfOrPrint() {
        val session = activeSession
        val state = currentTabState()
        if (isHomeVisible || session == null || !PrintPdfHelper.isExportableUrl(state.url)) {
            showSnackbar(getString(R.string.pdf_unavailable))
            return
        }
        PrintPdfHelper.showPdfOrPrintDialog(
            activity = this,
            onSavePdf = {
                val suggestedName = PrintPdfHelper.suggestPdfFilename(state.title, state.url)
                try {
                    savePdfLauncher.launch(suggestedName)
                } catch (_: ActivityNotFoundException) {
                    showSnackbar(getString(R.string.pdf_export_failed))
                }
            },
            onPrint = {
                showSnackbar(getString(R.string.print_preparing))
                PrintPdfHelper.printSession(
                    activity = this,
                    session = session.session,
                    title = state.title,
                    url = state.url,
                    onError = { message ->
                        if (!isDestroyed) {
                            showSnackbar(message)
                        }
                    },
                )
            },
        )
    }

    private fun handleIncomingFileIntent(intent: Intent) {
        val uri = intent.data ?: return
        handleIncomingUri(
            uri = uri,
            mimeType = intent.type,
            allowInternalStaged = false,
            openInNewTab = true,
        )
    }

    private fun handleIncomingUri(
        uri: Uri,
        mimeType: String?,
        allowInternalStaged: Boolean,
        openInNewTab: Boolean,
    ) {
        lifecycleScope.launch {
            val result = IncomingFileHandler.resolveIncomingUri(
                context = this@BrowserActivity,
                uri = uri,
                intentMimeType = mimeType,
                allowInternalStaged = allowInternalStaged,
            )
            if (isDestroyed) return@launch
            when (result) {
                is IncomingFileHandler.OpenFileResult.Ready -> {
                    hideCrashBanner()
                    currentScrollY = 0
                    dynamicToolbarController.onPageNavigation()
                    val activeTab = tabManager.tabStore.activeTab()
                    if (!openInNewTab || (activeTab != null && !activeTab.isPrivate && HomeView.isHomeUrl(activeTab.url))) {
                        loadUrlInActiveTab(result.fileUri)
                    } else {
                        tabManager.createTab(
                            url = result.fileUri,
                            isPrivate = false,
                            parentTabId = null,
                            select = true,
                        )
                    }
                }
                is IncomingFileHandler.OpenFileResult.NeedsReadPermission -> {
                    pendingFileReadCancel?.invoke()
                    pendingFileReadAction = {
                        handleIncomingUri(uri, mimeType, allowInternalStaged, openInNewTab)
                    }
                    pendingFileReadCancel = null
                    readStoragePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                else -> showFileOpenError(result)
            }
        }
    }

    private fun showFileOpenError(result: IncomingFileHandler.OpenFileResult) {
        val msgRes = when (result) {
            is IncomingFileHandler.OpenFileResult.BlockedPrivateStorage -> R.string.file_open_blocked
            is IncomingFileHandler.OpenFileResult.UnsupportedType -> R.string.file_open_unsupported
            is IncomingFileHandler.OpenFileResult.FileNotFound -> R.string.file_open_not_found
            is IncomingFileHandler.OpenFileResult.TooLarge -> R.string.file_open_too_large
            else -> R.string.file_open_failed
        }
        showSnackbar(getString(msgRes))
    }

    private fun canOpenUrlExternally(url: String): Boolean {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme == "file") return true
        return (scheme == "http" || scheme == "https") &&
            IncomingFileHandler.extractExtension(parsed.path) == "pdf"
    }

    private fun openCurrentDocumentInExternalApp() {
        val url = currentTabState().url
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return
        val intent = when (scheme) {
            "file" -> {
                val path = parsed.path ?: return
                val file = File(path)
                if (!file.isFile) {
                    showSnackbar(getString(R.string.file_open_not_found))
                    return
                }
                val contentUri = runCatching {
                    FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                }.getOrNull()
                if (contentUri == null) {
                    showSnackbar(getString(R.string.file_open_failed))
                    return
                }
                val mime = IncomingFileHandler.mimeForExtension(
                    IncomingFileHandler.extractExtension(file.name),
                ) ?: "*/*"
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            "http", "https" -> Intent(Intent.ACTION_VIEW, parsed).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            else -> return
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.menu_open_external_app)))
        } catch (_: ActivityNotFoundException) {
            showSnackbar(getString(R.string.download_no_app_to_open))
        } catch (_: SecurityException) {
            showSnackbar(getString(R.string.file_open_failed))
        }
    }

    private fun shareCurrentUrl() {
        val state = currentTabState()
        ShareHelper.shareUrl(this, state.title, state.url)
    }

    private fun copyCurrentUrl() {
        val url = currentTabState().url
        if (!ShareHelper.isShareableUrl(url)) return
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        val stripTracking = CorsacApplication.from(this).preferences.stripTrackingOnShareEnabled
        val result = if (stripTracking) {
            UrlTrackingSanitizer.sanitizeWithResult(url)
        } else {
            UrlTrackingSanitizer.SanitizeResult(url.trim(), 0)
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("url", result.url))
        val toastRes = if (result.removedCount > 0) R.string.toast_copied_clean else R.string.toast_copied
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show()
    }

    private fun clearSiteDataForHost(host: String) {
        val currentSession = activeSession
        if (currentSession?.isPrivate == true) return
        val app = CorsacApplication.from(this@BrowserActivity)
        val hostFlags = ClearDataOptions.DEFAULT_HOST_CLEAR_FLAGS or StorageController.ClearFlags.SITE_SETTINGS
        lifecycleScope.launch {
            runCatching {
                app.siteDataCleaner.clearHost(host, hostFlags)
            }.onSuccess {
                if (isDestroyed) return@onSuccess
                activeSession?.let { active ->
                    active.setUserAgentOverride(null)
                    updateToolbarSiteOverrideBadge(
                        url = active.state.url,
                        isPrivate = active.isPrivate,
                        javascriptAllowed = app.preferences.defaultJavascriptEnabled,
                    )
                }
                app.runtimeManager.applySiteZoomPercent(
                    zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
                    prefs = app.preferences,
                    systemFontScale = resources.configuration.fontScale,
                )
                showSnackbar(getString(R.string.security_site_data_cleared, host))
                activeSession?.reload()
            }
        }
    }

    private fun updateToolbarSiteOverrideBadge(
        url: String?,
        isPrivate: Boolean,
        javascriptAllowed: Boolean,
    ) {
        val normalized = url?.trim().orEmpty()
        if (normalized.isEmpty() ||
            HomeView.isHomeUrl(normalized) ||
            normalized.startsWith("about:", ignoreCase = true) ||
            normalized.startsWith("file:", ignoreCase = true)
        ) {
            binding.browserToolbar.setSiteOverrideBadge(
                zoomPercent = io.github.word_sys.corsac.storage.SitePreferencesStore.DEFAULT_ZOOM_PERCENT,
                javascriptAllowed = true,
            )
            return
        }
        val app = CorsacApplication.from(this)
        val zoomPercent = app.sitePreferencesStore.getZoomPercent(normalized, isPrivate)
        binding.browserToolbar.setSiteOverrideBadge(
            zoomPercent = zoomPercent,
            javascriptAllowed = javascriptAllowed,
        )
    }

    private fun updateAutoplayPolicyForSession(
        session: CorsacSession,
        policy: AutoplayPolicy?,
    ) {
        val app = CorsacApplication.from(this)
        val url = session.state.url
        val isPrivate = session.isPrivate
        lifecycleScope.launch {
            app.sitePermissionRepository.setAutoplayPolicy(url, policy, isPrivate)
            if (!isDestroyed && activeSession?.tabId == session.tabId) {
                session.reload()
            }
        }
    }

    private fun updateZoomForSession(session: CorsacSession, zoomPercent: Int) {
        val app = CorsacApplication.from(this)
        val url = session.state.url
        val isPrivate = session.isPrivate
        app.runtimeManager.applySiteZoomPercent(
            zoomPercent = zoomPercent,
            prefs = app.preferences,
            systemFontScale = resources.configuration.fontScale,
        )
        if (activeSession?.tabId == session.tabId) {
            binding.browserToolbar.setSiteOverrideBadge(
                zoomPercent = zoomPercent,
                javascriptAllowed = session.session.settings.allowJavascript,
            )
        }
        lifecycleScope.launch {
            app.sitePreferencesStore.setZoomPercent(
                url = url,
                percent = zoomPercent,
                isPrivate = isPrivate,
            )
        }
    }

    private fun updateUserAgentForSession(
        session: CorsacSession,
        selection: io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentSelection,
    ) {
        val app = CorsacApplication.from(this)
        val url = session.state.url
        val isPrivate = session.isPrivate
        session.setUserAgentOverride(selection.effectiveUserAgent())
        lifecycleScope.launch {
            app.sitePreferencesStore.setUserAgentSelection(
                url = url,
                selection = selection,
                isPrivate = isPrivate,
            )
        }
        session.reload(bypassCache = true)
    }

    private fun toggleJavascriptForSession(session: CorsacSession, enabled: Boolean) {
        session.session.settings.allowJavascript = enabled
        val url = session.state.url
        val isPrivate = session.isPrivate
        val app = CorsacApplication.from(this@BrowserActivity)
        if (activeSession?.tabId == session.tabId) {
            updateToolbarSiteOverrideBadge(url, isPrivate, enabled)
        }
        lifecycleScope.launch {
            app.siteJavaScriptStore.setJavascriptAllowed(
                url = url,
                allowed = enabled,
                isPrivate = isPrivate,
                defaultAllowed = app.preferences.defaultJavascriptEnabled,
            )
        }
        session.reload()
    }

    private fun revokeHttpsOnlyBypassForHost(host: String, session: CorsacSession) {
        val app = CorsacApplication.from(this)
        app.httpsOnlyBypassStore.removeBypass(host, session.isPrivate)
        val activityRef = WeakReference(this)
        val onComplete = {
            val activity = activityRef.get()
            if (activity != null && !activity.isDestroyed) {
                activity.showSnackbar(activity.getString(R.string.security_https_only_reenabled, host))
                session.reload(bypassCache = true)
            }
        }
        runCatching {
            app.runtimeManager.getOrCreate()
                .storageController
                .clearDataFromHost(host, StorageController.ClearFlags.PERMISSIONS)
                .accept(
                    { onComplete() },
                    { onComplete() },
                )
        }.onFailure {
            onComplete()
        }
    }

    private fun configuredHomepageUrl(): String =
        CorsacApplication.from(this).preferences.homepageUrl

    private fun updateSwipeRefreshEnabled() {
        val enabled = pullToRefreshPrefEnabled && !fullscreenManager.isFullscreen && !isHomeVisible
        binding.swipeRefresh.isEnabled = enabled
        if (!enabled && binding.swipeRefresh.isRefreshing) {
            binding.swipeRefresh.isRefreshing = false
        }
    }

    private fun applyAppearancePreferences() {
        val prefs = CorsacApplication.from(this).preferences
        if (!hasIntentToolbarPositionOverride) {
            val desiredPosition = if (prefs.isBottomToolbar) {
                ToolbarPosition.BOTTOM
            } else {
                ToolbarPosition.TOP
            }
            if (toolbarPositionController.position != desiredPosition) {
                toolbarPositionController.apply(desiredPosition)
                dynamicToolbarController.onToolbarPositionChanged()
                findInPageController?.onToolbarPositionChanged()
            }
        }
        if (::tabManager.isInitialized) {
            applySystemBarPrivacyTint(currentTabState().isPrivate)
        }
        if (!hasIntentDynamicToolbarOverride) {
            dynamicToolbarController.isEnabled = prefs.hideToolbarOnScroll
        }
        binding.browserToolbar.swipeToSwitchTabsEnabled = prefs.urlBarSwipeToSwitchTabs
        binding.browserToolbar.pullToTabTrayEnabled = prefs.toolbarPullToTabTrayEnabled
        updateTabStripVisibility()
        homeView?.applyLayoutConfig(prefs.homeLayoutConfig)
        pullToRefreshPrefEnabled = prefs.pullToRefreshEnabled
        updateSwipeRefreshEnabled()
    }

    private fun updateTabStripVisibility(config: Configuration = resources.configuration) {
        val prefs = CorsacApplication.from(this).preferences
        val shouldShow = BrowserToolbarView.shouldShowTabStrip(
            prefEnabled = prefs.tabletTabStripEnabled,
            screenWidthDp = config.screenWidthDp,
            smallestScreenWidthDp = config.smallestScreenWidthDp,
            orientation = config.orientation,
        )
        val wasVisible = binding.browserToolbar.isTabStripVisible
        binding.browserToolbar.setTabStripVisible(shouldShow)
        if (shouldShow && ::tabManager.isInitialized) {
            val snapshot = tabManager.tabStore.snapshot()
            binding.browserToolbar.updateTabStrip(
                tabs = snapshot.tabs,
                activeTabId = snapshot.activeTabId,
                isPrivate = snapshot.activeTab?.isPrivate == true,
            )
        }
        if (wasVisible != shouldShow) {
            binding.browserToolbar.post {
                if (!isDestroyed) {
                    toolbarPositionController.refreshContentMargins()
                    dynamicToolbarController.onToolbarPositionChanged()
                    findInPageController?.onToolbarPositionChanged()
                }
            }
        }
    }

    private fun switchTabBySwipe(direction: Int, wrap: Boolean = false): Boolean {
        if (!::tabManager.isInitialized) return false
        val snapshot = tabManager.tabStore.snapshot()
        val targetId = BrowserToolbarView.resolveAdjacentTabId(
            tabs = snapshot.tabs,
            activeTabId = snapshot.activeTabId,
            direction = direction,
            wrap = wrap,
        ) ?: return false
        tabManager.selectTab(targetId)
        return true
    }

    private fun showTabCounterMenu() {
        if (!::tabManager.isInitialized || isDestroyed || isFinishing) return
        val activeId = tabManager.tabStore.activeTab()?.id
        val closedCount = tabManager.recentlyClosedTabs().size
        val hasUndo = tabManager.pendingUndoBatch() != null
        tabCounterMenuPopup.show(
            anchor = binding.browserToolbar.binding.btnTabs,
            toolbarPosition = toolbarPositionController.position,
            state = TabCounterMenuPopup.State(
                canCloseCurrentTab = activeId != null,
                canReopenClosedTab = hasUndo || closedCount > 0,
                recentlyClosedCount = closedCount,
            ),
            callbacks = object : TabCounterMenuPopup.Callbacks {
                override fun onNewTab() = openUrlInSession(configuredHomepageUrl(), isPrivate = false)
                override fun onNewPrivateTab() = openUrlInSession(DEFAULT_HOME_URL, isPrivate = true)
                override fun onCloseCurrentTab() {
                    tabManager.tabStore.activeTab()?.id?.let { handleCloseTab(it, fromTray = false) }
                }
                override fun onReopenLastClosedTab() {
                    if (tabManager.pendingUndoBatch() != null) {
                        tabManager.undoClose()
                    } else {
                        tabManager.reopenRecentlyClosedTab()
                    }
                }
                override fun onRecentlyClosed() {
                    showRecentlyClosedTabsDialog()
                }
            },
        )
        updateBackCallbackEnabled()
    }

    private fun showRecentlyClosedTabsDialog() {
        if (!::tabManager.isInitialized || isDestroyed || isFinishing) return
        val entries = tabManager.recentlyClosedTabs()
        val tokens = ThemeController.activeTokens(this)
        if (entries.isEmpty()) {
            val emptyDialog = AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.tab_tray_recently_closed)
                .setMessage(R.string.tab_tray_recently_closed_empty)
                .setNegativeButton(R.string.action_close, null)
                .create()
            ThemeApplier.applyDialogChrome(emptyDialog, this, tokens)
            emptyDialog.show()
            return
        }
        val labels = entries.map { entry ->
            entry.title.trim().ifEmpty { UrlClassifier.formatDisplayUrl(entry.url).ifEmpty { entry.url } }
        }.toTypedArray()
        val listDialog = AlertDialog.Builder(this, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.tab_tray_recently_closed)
            .setItems(labels) { _, which ->
                tabManager.reopenRecentlyClosedTab(entries[which].id)
            }
            .setNeutralButton(R.string.tab_tray_recently_closed_clear) { _, _ ->
                tabManager.clearRecentlyClosedTabs()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(listDialog, this, tokens)
        listDialog.show()
    }

    private fun isExternalNavigableIntentAction(action: String?): Boolean =
        action == Intent.ACTION_VIEW ||
            action == Intent.ACTION_WEB_SEARCH ||
            action == Intent.ACTION_SEARCH ||
            action == Intent.ACTION_SEND

    private fun resolveToolbarPositionFromIntent(intent: Intent?): ToolbarPosition? {
        return when (intent?.getStringExtra(EXTRA_TOOLBAR_POSITION)?.lowercase()) {
            "bottom" -> ToolbarPosition.BOTTOM
            "top" -> ToolbarPosition.TOP
            else -> null
        }
    }

    private fun applyToolbarPositionFromIntent(intent: Intent?) {
        val nextPosition = resolveToolbarPositionFromIntent(intent) ?: return
        hasIntentToolbarPositionOverride = true
        if (toolbarPositionController.position != nextPosition) {
            toolbarPositionController.apply(nextPosition)
            dynamicToolbarController.onToolbarPositionChanged()
            findInPageController?.onToolbarPositionChanged()
        }
    }

    private fun applyDynamicToolbarFromIntent(intent: Intent?) {
        if (intent == null || !intent.hasExtra(EXTRA_DYNAMIC_TOOLBAR)) return
        val enabled = intent.getBooleanExtra(EXTRA_DYNAMIC_TOOLBAR, true)
        intent.removeExtra(EXTRA_DYNAMIC_TOOLBAR)
        hasIntentDynamicToolbarOverride = true
        dynamicToolbarController.isEnabled = enabled
    }

    private fun handleSettingsActionExtras(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_EXTENSIONS, false)) {
            intent.removeExtra(EXTRA_OPEN_EXTENSIONS)
            binding.browserRoot.post {
                if (!isDestroyed) openExtensions()
            }
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) {
            intent.removeExtra(EXTRA_OPEN_DOWNLOADS)
            binding.browserRoot.post {
                if (!isDestroyed) openDownloads()
            }
        }
        val amoUrls = intent.getStringArrayListExtra(EXTRA_OPEN_AMO_URLS)
        if (!amoUrls.isNullOrEmpty()) {
            intent.removeExtra(EXTRA_OPEN_AMO_URLS)
            val validUrls = amoUrls.map { it.trim() }.filter { url ->
                url.startsWith("https://addons.mozilla.org/", ignoreCase = true)
            }
            if (validUrls.isNotEmpty()) {
                binding.browserRoot.post {
                    if (isDestroyed) return@post
                    validUrls.forEachIndexed { index, url ->
                        if (index == 0) {
                            openUrlInSession(url, isPrivate = false)
                        } else {
                            tabManager.openBackgroundTab(url = url, parentTabId = activeTabId)
                        }
                    }
                }
            }
        }
        val internalUrl = intent.getStringExtra(EXTRA_OPEN_INTERNAL_URL)
        if (!internalUrl.isNullOrBlank() &&
            internalUrl.startsWith("about:", ignoreCase = true) &&
            !internalUrl.equals("about:blank", ignoreCase = true)
        ) {
            intent.removeExtra(EXTRA_OPEN_INTERNAL_URL)
            val active = tabManager.tabStore.activeTab()
            if (active != null && HomeView.isHomeUrl(active.url)) {
                loadUrlInActiveTab(internalUrl)
            } else {
                tabManager.createTab(url = internalUrl, isPrivate = false, select = true)
            }
        }
    }

    private fun applyThemeModeFromIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_THEME_MODE) ?: return
        val mode = AppThemeMode.fromPrefValue(raw) ?: return
        intent.removeExtra(EXTRA_THEME_MODE)
        ThemeManager.setMode(this, mode, CorsacApplication.from(this).runtimeManager)
    }

    enum class KeyboardShortcut {
        FOCUS_URL_BAR,
        NEW_TAB,
        REOPEN_CLOSED_TAB,
        CLOSE_TAB,
        FIND_IN_PAGE,
        RELOAD,
        RELOAD_BYPASS_CACHE,
        NEXT_TAB,
        PREV_TAB,
        GO_BACK,
        GO_FORWARD,
    }

    companion object {
        fun resolveKeyboardShortcut(event: KeyEvent): KeyboardShortcut? {
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return null
            val ctrl = event.isCtrlPressed
            val alt = event.isAltPressed
            if (!ctrl && !alt) return null
            if (ctrl && alt) return null
            return if (ctrl) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_L -> KeyboardShortcut.FOCUS_URL_BAR
                    KeyEvent.KEYCODE_T -> if (event.isShiftPressed) {
                        KeyboardShortcut.REOPEN_CLOSED_TAB
                    } else {
                        KeyboardShortcut.NEW_TAB
                    }
                    KeyEvent.KEYCODE_W -> KeyboardShortcut.CLOSE_TAB
                    KeyEvent.KEYCODE_F -> KeyboardShortcut.FIND_IN_PAGE
                    KeyEvent.KEYCODE_R -> if (event.isShiftPressed) {
                        KeyboardShortcut.RELOAD_BYPASS_CACHE
                    } else {
                        KeyboardShortcut.RELOAD
                    }
                    KeyEvent.KEYCODE_TAB -> if (event.isShiftPressed) {
                        KeyboardShortcut.PREV_TAB
                    } else {
                        KeyboardShortcut.NEXT_TAB
                    }
                    else -> null
                }
            } else {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> KeyboardShortcut.GO_BACK
                    KeyEvent.KEYCODE_DPAD_RIGHT -> KeyboardShortcut.GO_FORWARD
                    else -> null
                }
            }
        }
        enum class ExternalLinkTarget {
            NEW_TAB,
            ACTIVE_TAB,
        }

        data class ExternalViewIntent(
            val url: String,
            val target: ExternalLinkTarget,
        )

        private const val DEFAULT_HOME_URL = HomeView.URL_ABOUT_HOME
        private const val BOOKMARK_SNACKBAR_DURATION_MS = 4_000
        private const val SESSION_RESTORE_SNACKBAR_DURATION_MS = 8_000
        private const val KEY_ACTIVE_TAB_ID = "active_tab_id"
        private const val EXTRA_TOOLBAR_POSITION = "corsac.toolbar_position"
        private const val EXTRA_DYNAMIC_TOOLBAR = "corsac.dynamic_toolbar"
        private const val EXTRA_THEME_MODE = "corsac.theme_mode"
        const val EXTRA_OPEN_INTERNAL_URL = "corsac.open_internal_url"
        const val EXTRA_OPEN_EXTENSIONS = "corsac.open_extensions"
        const val EXTRA_OPEN_AMO_URLS = "corsac.open_amo_urls"
        const val EXTRA_OPEN_DOWNLOADS = "io.github.word_sys.corsac.OPEN_DOWNLOADS"
        const val EXTRA_OPEN_IN_ACTIVE_TAB = "corsac.open_in_active_tab"
        private val SUPPORTED_SCHEMES = setOf("http", "https", "file", "content")
        private val SUPPORTED_LOCAL_MIME_TYPES = IncomingFileHandler.SUPPORTED_MIME_TYPES
        private val SUPPORTED_TEXT_MIME_TYPES = setOf("text/plain", "text/*")
        private val EMBEDDED_HTTP_URL_REGEX = Regex(
            "https?://[^\\s<>\"'`]+",
            RegexOption.IGNORE_CASE,
        )
        private val WHITESPACE_RUN_REGEX = Regex("\\s+")

        internal suspend fun executeClearDataOnQuit(
            options: ClearDataOptions,
            closePrivateTabs: () -> Unit,
            clearAll: suspend (ClearDataOptions) -> Unit,
            clearSessionFiles: suspend () -> Unit,
            finishAndRemoveTask: () -> Unit,
        ) {
            closePrivateTabs()
            runCatching { clearAll(options) }
            if (options.openTabs) {
                runCatching { clearSessionFiles() }
            }
            finishAndRemoveTask()
        }

        internal suspend fun executeBurnSession(
            stopMediaAndTts: () -> Unit,
            closePrivateTabs: () -> Unit,
            clearAll: suspend (ClearDataOptions) -> Unit,
            clearSessionFiles: suspend () -> Unit,
            finishAndRemoveTask: () -> Unit,
        ) {
            runCatching { stopMediaAndTts() }
            closePrivateTabs()
            runCatching { clearAll(ClearDataOptions.burnSession()) }
            runCatching { clearSessionFiles() }
            finishAndRemoveTask()
        }

        internal fun isColdExternalHttpViewIntent(
            intent: Intent?,
            savedInstanceState: Bundle?,
        ): Boolean {
            if (savedInstanceState != null) return false
            if (intent == null || intent.action != Intent.ACTION_VIEW) return false
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false
            val uri = intent.data ?: return false
            return isValidHttpUrl(uri.toString())
        }

        internal fun parseExternalIntent(
            intent: Intent?,
            activeTab: TabModel?,
            searchTemplate: String = UrlClassifier.DEFAULT_SEARCH_TEMPLATE,
        ): ExternalViewIntent? {
            if (intent == null) return null
            return when (intent.action) {
                Intent.ACTION_VIEW -> parseExternalViewIntent(intent, activeTab)
                Intent.ACTION_SEND -> parseSendIntent(intent, activeTab, searchTemplate)
                Intent.ACTION_PROCESS_TEXT -> parseProcessTextIntent(intent, activeTab, searchTemplate)
                else -> null
            }
        }

        internal fun parseExternalViewIntent(
            intent: Intent?,
            activeTab: TabModel?,
        ): ExternalViewIntent? {
            if (intent == null || intent.action != Intent.ACTION_VIEW) return null
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
            val uri = intent.data ?: return null
            val raw = uri.toString()
            if (raw.isBlank() || raw.contains('\u0000') || raw.contains('\r') || raw.contains('\n')) {
                return null
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme !in SUPPORTED_SCHEMES) return null
            if (scheme == "http" || scheme == "https") {
                if (uri.host.isNullOrBlank()) return null
            } else {
                val mimeType = normalizeMimeType(intent.type)
                if (mimeType != null && mimeType !in SUPPORTED_LOCAL_MIME_TYPES) return null
            }
            return ExternalViewIntent(
                url = raw,
                target = resolveExternalLinkTarget(intent, raw, activeTab),
            )
        }

        private fun parseSendIntent(
            intent: Intent,
            activeTab: TabModel?,
            searchTemplate: String,
        ): ExternalViewIntent? {
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
            val mimeType = normalizeMimeType(intent.type)
            if (mimeType != null && mimeType !in SUPPORTED_TEXT_MIME_TYPES) return null
            val rawText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
            if (rawText.isNullOrBlank()) return null
            val extractedUrl = extractFirstHttpUrl(rawText)
            val resolvedUrl = if (extractedUrl != null) {
                extractedUrl
            } else {
                val cleaned = sanitizeExternalText(rawText) ?: return null
                classifyExternalText(cleaned, searchTemplate)
            }
            return ExternalViewIntent(
                url = resolvedUrl,
                target = resolveExternalLinkTarget(intent, resolvedUrl, activeTab),
            )
        }

        private fun parseProcessTextIntent(
            intent: Intent,
            activeTab: TabModel?,
            searchTemplate: String,
        ): ExternalViewIntent? {
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
            val mimeType = normalizeMimeType(intent.type)
            if (mimeType != null && mimeType !in SUPPORTED_TEXT_MIME_TYPES) return null
            val cleaned = sanitizeExternalText(
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT),
            ) ?: return null
            val resolvedUrl = classifyExternalText(cleaned, searchTemplate)
            return ExternalViewIntent(
                url = resolvedUrl,
                target = resolveExternalLinkTarget(intent, resolvedUrl, activeTab),
            )
        }

        private fun resolveExternalLinkTarget(
            intent: Intent,
            url: String,
            activeTab: TabModel?,
        ): ExternalLinkTarget {
            val forceNewTab = intent.getBooleanExtra(Browser.EXTRA_CREATE_NEW_TAB, false)
            val forceActive = intent.getBooleanExtra(EXTRA_OPEN_IN_ACTIVE_TAB, false)
            return when {
                activeTab == null || activeTab.isPrivate || forceNewTab -> ExternalLinkTarget.NEW_TAB
                forceActive || HomeView.isHomeUrl(activeTab.url) || activeTab.url == url ->
                    ExternalLinkTarget.ACTIVE_TAB
                else -> ExternalLinkTarget.NEW_TAB
            }
        }

        private fun normalizeMimeType(type: String?): String? =
            type?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)

        private fun sanitizeExternalText(raw: CharSequence?): String? {
            val cleaned = raw
                ?.toString()
                ?.replace("\u0000", "")
                ?.replace(WHITESPACE_RUN_REGEX, " ")
                ?.trim()
            return if (cleaned.isNullOrEmpty()) null else cleaned
        }

        private fun classifyExternalText(text: String, searchTemplate: String): String =
            when (val classified = UrlClassifier.classify(text, searchTemplate)) {
                is UrlClassifier.Classification.Url -> {
                    if (isValidHttpUrl(classified.url)) {
                        classified.url
                    } else {
                        UrlClassifier.buildSearchUrl(text, searchTemplate)
                    }
                }
                is UrlClassifier.Classification.Search -> classified.url
            }

        private fun extractFirstHttpUrl(text: String): String? {
            for (match in EMBEDDED_HTTP_URL_REGEX.findAll(text)) {
                var candidate = match.value
                while (candidate.isNotEmpty()) {
                    val last = candidate.last()
                    val shouldTrim = when (last) {
                        '.', ',', ';', ':', '!', '?', '\'', '"' -> true
                        ')' -> candidate.count { it == ')' } > candidate.count { it == '(' }
                        ']' -> candidate.count { it == ']' } > candidate.count { it == '[' }
                        '}' -> candidate.count { it == '}' } > candidate.count { it == '{' }
                        else -> false
                    }
                    if (!shouldTrim) break
                    candidate = candidate.dropLast(1)
                }
                if (isValidHttpUrl(candidate)) {
                    return candidate
                }
            }
            return null
        }

        private fun isValidHttpUrl(url: String): Boolean {
            if (url.isBlank() || url.contains('\u0000') || url.contains('\r') || url.contains('\n')) {
                return false
            }
            val parsed = Uri.parse(url)
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "http" && scheme != "https") return false
            return !parsed.host.isNullOrBlank()
        }
    }
}
