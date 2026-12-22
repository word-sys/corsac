// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ActivityBrowserBinding
import io.github.word_sys.corsac.databinding.ViewCrashBannerBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.FullscreenManager
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.engine.SessionNavigationDelegate
import io.github.word_sys.corsac.engine.SessionPermissionDelegate
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.TopSitesStore
import io.github.word_sys.corsac.ui.awesome.AwesomeAdapter
import io.github.word_sys.corsac.ui.awesome.AwesomeItem
import io.github.word_sys.corsac.ui.awesome.AwesomeScreenController
import io.github.word_sys.corsac.ui.awesome.SearchSuggestionClient
import io.github.word_sys.corsac.ui.home.TopSitesAdapter
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.theme.AppThemeMode
import io.github.word_sys.corsac.ui.theme.ThemeManager
import io.github.word_sys.corsac.ui.toolbar.DynamicToolbarController
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.ui.toolbar.ToolbarPositionController
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import java.util.UUID
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.StorageController

class BrowserActivity : AppCompatActivity() {
    private lateinit var binding: ActivityBrowserBinding
    private lateinit var activeSession: CorsacSession
    private lateinit var permissionDelegate: SessionPermissionDelegate
    private lateinit var fullscreenManager: FullscreenManager
    private lateinit var toolbarPositionController: ToolbarPositionController
    private lateinit var dynamicToolbarController: DynamicToolbarController
    private lateinit var awesomeScreenController: AwesomeScreenController
    private lateinit var overflowMenu: BrowserOverflowMenu
    private lateinit var topSitesStore: TopSitesStore
    private lateinit var topSitesAdapter: TopSitesAdapter
    private lateinit var awesomeAdapter: AwesomeAdapter
    private lateinit var searchEngineStore: SearchEngineStore
    private lateinit var searchSuggestionClient: SearchSuggestionClient
    private var crashBannerBinding: ViewCrashBannerBinding? = null
    private var isActivityResumed = false
    private var currentScrollY: Int = 0
    private var allowSwipeToRefresh: Boolean = true
    private var pendingFilePickerCallback: ((Int, Intent?) -> Unit)? = null
    private var onCloseFindInPage: (() -> Boolean)? = null
    private var onOpenFindInPage: (() -> Unit)? = null
    private var onCloseChildTabToParent: (() -> Boolean)? = null

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFilePickerCallback
        pendingFilePickerCallback = null
        callback?.invoke(result.resultCode, result.data)
    }

    private val contextMenuCallbacks = object : WebContextMenuDialog.Callbacks {
        override fun onOpenInNewTab(url: String, isPrivate: Boolean) {
            openUrlInSession(url, isPrivate)
        }

        override fun onViewImage(url: String) {
            activeSession.loadUrl(url)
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
        }

        override fun onExternalUri(uri: String): Boolean =
            ExternalAppIntentHandler.handleUri(this@BrowserActivity, uri) { fallbackUrl ->
                activeSession.loadUrl(fallbackUrl)
            }
    }

    private val contentListener = object : SessionContentDelegate.Listener {
        override fun onFullScreen(fullScreen: Boolean) {
            binding.swipeRefresh.isEnabled = !fullScreen
            if (fullScreen) {
                binding.swipeRefresh.isRefreshing = false
            }
            dynamicToolbarController.setFullscreen(fullScreen)
            fullscreenManager.onFullScreenChanged(fullScreen)
        }

        override fun onContextMenu(screenX: Int, screenY: Int, element: ContextElement) {
            WebContextMenuDialog.show(this@BrowserActivity, element, contextMenuCallbacks)
        }

        override fun onCrash() {
            showCrashBanner(R.string.crash_banner_crashed)
        }

        override fun onKill() {
            if (isActivityResumed) {
                showCrashBanner(R.string.crash_banner_killed)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)

        permissionDelegate = SessionPermissionDelegate(this)
        fullscreenManager = FullscreenManager(this) { binding.browserToolbar }
        toolbarPositionController = ToolbarPositionController(
            toolbar = binding.browserToolbar,
            contentContainer = binding.contentContainer,
        )
        toolbarPositionController.apply(ToolbarPosition.TOP)
        dynamicToolbarController = DynamicToolbarController(
            toolbar = binding.browserToolbar,
            contentContainer = binding.contentContainer,
            geckoView = binding.geckoView,
            positionController = toolbarPositionController,
        )
        binding.browserToolbar.post { dynamicToolbarController.onToolbarPositionChanged() }
        configureSwipeRefresh()
        topSitesStore = TopSitesStore(this)
        searchEngineStore = SearchEngineStore(this)
        searchSuggestionClient = SearchSuggestionClient(
            runtimeProvider = { CorsacApplication.from(this).runtimeManager.getOrCreate() },
        )
        awesomeScreenController = AwesomeScreenController(
            binding = binding.awesomeScreen,
            searchTemplateProvider = { searchEngineStore.getActiveEngine().searchUrlTemplate },
            onNavigate = { url -> activeSession.loadUrl(url) },
            onQueryChanged = ::handleAwesomeQueryChanged,
            onVisibilityChanged = { visible ->
                dynamicToolbarController.setLockedVisible(visible)
            },
        )
        topSitesAdapter = TopSitesAdapter(
            onSiteClick = { site ->
                awesomeScreenController.dismiss()
                activeSession.loadUrl(site.url)
            },
            onSiteLongClick = { site ->
                TopSitesAdapter.showItemActionsDialog(
                    activity = this,
                    site = site,
                    onTogglePin = { toggled ->
                        topSitesAdapter.submitList(topSitesStore.togglePin(toggled.id))
                    },
                    onRemove = { removed ->
                        topSitesAdapter.submitList(topSitesStore.remove(removed.id))
                    },
                )
            },
        )
        awesomeScreenController.topSitesBinding.topSitesRecycler.apply {
            layoutManager = TopSitesAdapter.createListLayoutManager(this@BrowserActivity)
            adapter = topSitesAdapter
        }
        topSitesAdapter.submitList(topSitesStore.getAll())

        awesomeAdapter = AwesomeAdapter(
            onNavigateUrl = { url ->
                awesomeScreenController.dismiss()
                activeSession.loadUrl(url)
            },
            onSwitchToTab = { awesomeScreenController.dismiss() },
            onSearchQuery = { query ->
                val searchUrl = searchEngineStore.getActiveEngine().buildSearchUrl(query)
                awesomeScreenController.dismiss()
                activeSession.loadUrl(searchUrl)
            },
            onInsertSuggestion = { query -> awesomeScreenController.setInputText(query) },
        )
        awesomeScreenController.recyclerView.adapter = awesomeAdapter
        applyToolbarPositionFromIntent(intent)
        binding.browserToolbar.setTabCount(1)
        binding.browserToolbar.onUrlClicked = {
            awesomeScreenController.show(activeSession.state.url)
        }
        overflowMenu = BrowserOverflowMenu(this)
        binding.browserToolbar.onMenuClicked = { showOverflowMenu() }
        binding.browserToolbar.onSecurityClicked = {
            SecurityInfoDialog.show(
                activity = this,
                state = activeSession.state,
                trackingProtectionEnabled = activeSession.session.settings.useTrackingProtection,
                onToggleTrackingProtection = { enabled ->
                    activeSession.session.settings.useTrackingProtection = enabled
                    activeSession.reload()
                },
                onClearSiteData = ::clearSiteDataForHost,
            )
        }
        binding.browserToolbar.onReloadOrStopClicked = {
            if (activeSession.state.isLoading) {
                activeSession.stop()
            } else {
                activeSession.reload()
            }
        }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    handleBackNavigation(this)
                }
            },
        )
        val app = CorsacApplication.from(this)
        val runtime = app.runtimeManager.getOrCreate()
        val existingSession = app.retainedSession
        if (existingSession != null && existingSession.isOpen) {
            activeSession = existingSession
            attachSession(activeSession)
            extractSupportedUrl(intent)?.let { activeSession.loadUrl(it) }
        } else {
            activeSession = CorsacSession(tabId = UUID.randomUUID().toString())
            activeSession.open(runtime)
            app.retainedSession = activeSession
            attachSession(activeSession)
            val initialUrl = extractSupportedUrl(intent) ?: DEFAULT_HOME_URL
            activeSession.loadUrl(initialUrl)
        }
        applyThemeModeFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        if (activeSession.state.isSuspended) {
            recoverActiveSession()
        }
    }

    override fun onPause() {
        isActivityResumed = false
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (overflowMenu.isShowing) {
            overflowMenu.dismiss()
        }
        if (awesomeScreenController.isShowing) {
            awesomeScreenController.dismiss()
        }
        applyToolbarPositionFromIntent(intent)
        applyThemeModeFromIntent(intent)
        val url = extractSupportedUrl(intent) ?: return
        hideCrashBanner()
        currentScrollY = 0
        dynamicToolbarController.onPageNavigation()
        activeSession.loadUrl(url)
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
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.isCtrlPressed) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_L -> {
                        awesomeScreenController.show(activeSession.state.url)
                        return true
                    }
                    KeyEvent.KEYCODE_T -> {
                        openUrlInSession(DEFAULT_HOME_URL, isPrivate = false)
                        return true
                    }
                    KeyEvent.KEYCODE_W -> {
                        replaceCrashedSession()
                        return true
                    }
                    KeyEvent.KEYCODE_F -> {
                        onOpenFindInPage?.invoke()
                        return true
                    }
                    KeyEvent.KEYCODE_R -> {
                        activeSession.reload(bypassCache = event.isShiftPressed)
                        return true
                    }
                }
            } else if (event.isAltPressed) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (activeSession.state.canGoBack) {
                            activeSession.goBack()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (activeSession.state.canGoForward) {
                            activeSession.goForward()
                        }
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleBackNavigation(callback: OnBackPressedCallback) {
        if (fullscreenManager.onBackPressed(activeSession.session)) {
            binding.swipeRefresh.isEnabled = true
            dynamicToolbarController.setFullscreen(false)
            return
        }
        if (onCloseFindInPage?.invoke() == true) {
            return
        }
        if (awesomeScreenController.isShowing) {
            awesomeScreenController.dismiss()
            return
        }
        if (overflowMenu.isShowing) {
            overflowMenu.dismiss()
            return
        }
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
            return
        }
        if (activeSession.state.canGoBack) {
            activeSession.goBack()
            return
        }
        if (onCloseChildTabToParent?.invoke() == true) {
            return
        }
        if (!moveTaskToBack(true)) {
            callback.isEnabled = false
            onBackPressedDispatcher.onBackPressed()
            callback.isEnabled = true
        }
    }

    override fun onDestroy() {
        searchSuggestionClient.shutdown()
        overflowMenu.dismiss()
        pendingFilePickerCallback = null
        dynamicToolbarController.detach()
        fullscreenManager.detach()
        activeSession.onStateChanged = null
        activeSession.navigationListener = null
        activeSession.contentListener = null
        activeSession.session.scrollDelegate = null
        activeSession.setPromptActivity(null)
        activeSession.promptDelegate.filePickerLauncher = null
        activeSession.session.permissionDelegate = null
        permissionDelegate.detach()
        binding.geckoView.releaseSession()
        if (isFinishing) {
            activeSession.close()
            CorsacApplication.from(this).retainedSession = null
        }
        crashBannerBinding = null
        super.onDestroy()
    }

    private fun attachSession(session: CorsacSession) {
        session.onStateChanged = { state ->
            binding.browserToolbar.render(state)
            if (!state.isLoading && binding.swipeRefresh.isRefreshing) {
                binding.swipeRefresh.isRefreshing = false
            }
        }
        session.navigationListener = navigationListener
        session.contentListener = contentListener
        session.session.scrollDelegate = sessionScrollDelegate
        session.setPromptActivity(this)
        session.promptDelegate.filePickerLauncher = ::launchFilePicker
        session.session.permissionDelegate = permissionDelegate
        binding.geckoView.setSession(session.session)
        binding.browserToolbar.render(session.state)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun configureSwipeRefresh() {
        binding.swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.chrome_surface_elevated)
        binding.swipeRefresh.setColorSchemeResources(R.color.chrome_accent)
        binding.swipeRefresh.setOnRefreshListener {
            activeSession.reload()
        }
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            currentScrollY > 0 || !allowSwipeToRefresh || fullscreenManager.isFullscreen
        }
        binding.geckoView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                allowSwipeToRefresh = false
                // Dispatch ACTION_DOWN once through onTouchEventForDetailResult to avoid double-handling.
                binding.geckoView.onTouchEventForDetailResult(event).accept(
                    { detail ->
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
        toolbarPositionController.anchorSnackbar(
            Snackbar.make(binding.browserRoot, message, duration),
        ).show()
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

    private fun showCrashBanner(@StringRes messageRes: Int) {
        val banner = crashBannerBinding ?: run {
            val view = layoutInflater.inflate(
                R.layout.view_crash_banner,
                binding.contentContainer,
                false,
            )
            binding.contentContainer.addView(view)
            ViewCrashBannerBinding.bind(view).also {
                it.crashBannerReload.setOnClickListener { recoverActiveSession() }
                it.crashBannerClose.setOnClickListener { replaceCrashedSession() }
                crashBannerBinding = it
            }
        }
        banner.crashBannerMessage.setText(messageRes)
        banner.root.visibility = View.VISIBLE
    }

    private fun hideCrashBanner() {
        crashBannerBinding?.root?.visibility = View.GONE
    }

    private fun recoverActiveSession() {
        hideCrashBanner()
        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        val restored = activeSession.recover(runtime)
        if (binding.geckoView.session !== activeSession.session) {
            binding.geckoView.setSession(activeSession.session)
        }
        if (!restored) {
            activeSession.loadUrl(DEFAULT_HOME_URL)
        }
    }

    private fun replaceCrashedSession() {
        hideCrashBanner()
        activeSession.onStateChanged = null
        activeSession.navigationListener = null
        activeSession.contentListener = null
        activeSession.session.scrollDelegate = null
        activeSession.setPromptActivity(null)
        activeSession.promptDelegate.filePickerLauncher = null
        activeSession.session.permissionDelegate = null
        binding.geckoView.releaseSession()
        activeSession.close()

        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        activeSession = CorsacSession(tabId = UUID.randomUUID().toString())
        activeSession.open(runtime)
        CorsacApplication.from(this).retainedSession = activeSession
        attachSession(activeSession)
        activeSession.loadUrl(DEFAULT_HOME_URL)
    }

    private fun openUrlInSession(url: String, isPrivate: Boolean) {
        if (isPrivate == activeSession.isPrivate) {
            activeSession.loadUrl(url)
            return
        }
        hideCrashBanner()
        activeSession.onStateChanged = null
        activeSession.navigationListener = null
        activeSession.contentListener = null
        activeSession.session.scrollDelegate = null
        activeSession.setPromptActivity(null)
        activeSession.promptDelegate.filePickerLauncher = null
        activeSession.session.permissionDelegate = null
        binding.geckoView.releaseSession()
        activeSession.close()

        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        activeSession = CorsacSession(tabId = UUID.randomUUID().toString(), isPrivate = isPrivate)
        activeSession.open(runtime)
        CorsacApplication.from(this).retainedSession = activeSession
        attachSession(activeSession)
        activeSession.loadUrl(url)
    }

    private fun onDownloadImageRequested(@Suppress("UNUSED_PARAMETER") url: String) {
        Toast.makeText(this, R.string.toast_download_queued, Toast.LENGTH_SHORT).show()
    }

    private fun showOverflowMenu() {
        val state = activeSession.state
        overflowMenu.show(
            anchor = binding.browserToolbar.binding.btnMenu,
            toolbarPosition = toolbarPositionController.position,
            state = BrowserOverflowMenu.State(
                canGoForward = state.canGoForward,
                isLoading = state.isLoading,
                isBookmarked = false,
                isDesktopMode = state.isDesktopMode,
                isReaderable = state.isReaderable,
                isReaderActive = state.isReaderActive,
                showQuit = false,
            ),
            callbacks = object : BrowserOverflowMenu.Callbacks {
                override fun onForward() = activeSession.goForward()
                override fun onReloadOrStop() {
                    if (activeSession.state.isLoading) activeSession.stop() else activeSession.reload()
                }
                override fun onShare() = shareCurrentUrl()
                override fun onSiteInfo() {
                    binding.browserToolbar.binding.btnSecurity.performClick()
                }
                override fun onNewTab() = openUrlInSession(DEFAULT_HOME_URL, isPrivate = false)
                override fun onNewPrivateTab() = openUrlInSession(DEFAULT_HOME_URL, isPrivate = true)
                override fun onToggleDesktopSite() {
                    activeSession.setDesktopMode(!activeSession.state.isDesktopMode)
                    activeSession.reload()
                }
                override fun onQuit() = finish()
            },
        )
    }

    private fun shareCurrentUrl() {
        val url = activeSession.state.url
        if (url.isBlank()) return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        try {
            startActivity(Intent.createChooser(sendIntent, null))
        } catch (_: ActivityNotFoundException) {
        }
    }

    private fun clearSiteDataForHost(host: String) {
        CorsacApplication.from(this).runtimeManager.getOrCreate()
            .storageController
            .clearDataFromHost(host, StorageController.ClearFlags.SITE_DATA)
            .accept(
                {
                    showSnackbar(getString(R.string.security_site_data_cleared, host))
                    activeSession.reload()
                },
                null,
            )
    }

    private fun handleAwesomeQueryChanged(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchSuggestionClient.cancel()
            awesomeAdapter.submitList(emptyList())
            awesomeScreenController.setShowingTopSites(true)
            return
        }
        val engine = searchEngineStore.getActiveEngine()
        searchSuggestionClient.requestSuggestions(
            query = trimmed,
            engine = engine,
            enabled = true,
            isPrivate = activeSession.isPrivate,
        ) { suggestions ->
            if (!awesomeScreenController.isShowing) return@requestSuggestions
            val items = mutableListOf<AwesomeItem>()
            if (suggestions.isNotEmpty()) {
                items.add(AwesomeItem.Header("Search with ${engine.name}"))
                suggestions.forEach { items.add(AwesomeItem.SearchSuggestion(it)) }
            }
            awesomeAdapter.submitList(items)
            awesomeScreenController.setShowingTopSites(items.isEmpty())
        }
    }

    private fun applyToolbarPositionFromIntent(intent: Intent?) {
        val extra = intent?.getStringExtra(EXTRA_TOOLBAR_POSITION)?.lowercase() ?: return
        val nextPosition = when (extra) {
            "bottom" -> ToolbarPosition.BOTTOM
            "top" -> ToolbarPosition.TOP
            else -> return
        }
        if (toolbarPositionController.position != nextPosition) {
            toolbarPositionController.apply(nextPosition)
            dynamicToolbarController.onToolbarPositionChanged()
        }
    }

    private fun applyThemeModeFromIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_THEME_MODE) ?: return
        val mode = AppThemeMode.fromPrefValue(raw) ?: return
        intent.removeExtra(EXTRA_THEME_MODE)
        ThemeManager.setMode(this, mode, CorsacApplication.from(this).runtimeManager)
    }

    private fun extractSupportedUrl(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        return if (scheme in SUPPORTED_SCHEMES) uri.toString() else null
    }

    companion object {
        private const val DEFAULT_HOME_URL = "https://example.com"
        private const val EXTRA_TOOLBAR_POSITION = "corsac.toolbar_position"
        private const val EXTRA_THEME_MODE = "corsac.theme_mode"
        private val SUPPORTED_SCHEMES = setOf("http", "https", "file", "content")
    }
}
