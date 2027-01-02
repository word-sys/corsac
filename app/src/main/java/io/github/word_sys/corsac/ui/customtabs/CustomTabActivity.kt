// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.customtabs

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.provider.Browser
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.PopupWindow
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import io.github.word_sys.corsac.CorsacApplication
import kotlinx.coroutines.launch
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.customtabs.CorsacCustomTabsService
import io.github.word_sys.corsac.databinding.ActivityCustomTabBinding
import io.github.word_sys.corsac.databinding.PopupCustomTabMenuBinding
import io.github.word_sys.corsac.databinding.ViewCrashBannerBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.FullscreenManager
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.engine.SessionNavigationDelegate
import io.github.word_sys.corsac.engine.SessionPermissionDelegate
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.HttpsOnlyBypassStore
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.WebContextMenuDialog
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.toolbar.SecurityInfoDialog
import io.github.word_sys.corsac.util.IdnUrlGuard
import io.github.word_sys.corsac.util.ShareHelper
import io.github.word_sys.corsac.util.UrlTrackingSanitizer
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import io.github.word_sys.corsac.util.WindowSecurityHelper
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.UUID
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate.ContextElement
import org.mozilla.geckoview.StorageController

class CustomTabActivity : AppCompatActivity() {
    private lateinit var binding: ActivityCustomTabBinding
    private lateinit var config: CustomTabConfig
    private lateinit var palette: ToolbarPalette
    private lateinit var corsacSession: CorsacSession
    private lateinit var permissionDelegate: SessionPermissionDelegate
    private lateinit var fullscreenManager: FullscreenManager
    private var backCallback: OnBackPressedCallback? = null
    private var crashBannerBinding: ViewCrashBannerBinding? = null
    private var overflowPopup: PopupWindow? = null
    private var pendingFilePickerCallback: ((Int, Intent?) -> Unit)? = null
    private var isActivityStarted = false
    private var isActivityResumed = false
    private var appliedThemePalette: AppThemePalette = AppThemePalette.LIGHT
    private var appliedThemeSignature: String = ""
    private var wasLoading = false
    private var currentScrollY = 0
    private var trackingProtectionEnabled = true

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = pendingFilePickerCallback
        pendingFilePickerCallback = null
        callback?.invoke(result.resultCode, result.data)
    }

    private val navigationListener = object : SessionNavigationDelegate.Listener {
        override fun onExternalUri(uri: String): Boolean =
            ExternalAppIntentHandler.handleUri(
                activity = this@CustomTabActivity,
                url = uri,
                trustedAutoOpenPackage = resolveCallerPackage(),
            ) { fallbackUrl ->
                corsacSession.loadUrl(fallbackUrl)
            }

        override fun onInternalAboutUri(uri: String): Boolean = false

        override fun onNewSession(openerTabId: String, uri: String): GeckoResult<GeckoSession>? {
            if (isValidHttpUrl(uri)) {
                corsacSession.loadUrl(uri)
            }
            return GeckoResult.fromValue(null)
        }

        override fun onLocationChanged(url: String, hasUserGesture: Boolean) {
            val app = CorsacApplication.from(this@CustomTabActivity)
            if (HttpsOnlyBypassStore.isHttpsOnlyActive(app.preferences.httpsOnlyMode, corsacSession.isPrivate) &&
                HttpsOnlyBypassStore.isHttpUrl(url)
            ) {
                app.httpsOnlyBypassStore.recordBypass(url, corsacSession.isPrivate)
            }
        }

        override fun onResolveAllowJavascript(url: String): Boolean {
            val app = CorsacApplication.from(this@CustomTabActivity)
            return app.siteJavaScriptStore.isJavascriptAllowed(
                url = url,
                isPrivate = corsacSession.isPrivate,
                defaultAllowed = app.preferences.defaultJavascriptEnabled,
            )
        }
    }

    private fun resolveCallerPackage(): String? {
        val ref = referrer ?: return null
        if (ref.scheme != "android-app") return null
        val authority = ref.authority?.takeIf { it.isNotBlank() } ?: return null
        return if (authority == packageName) {
            runCatching { intent?.getStringExtra(EXTRA_CALLER_PACKAGE) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        } else {
            authority
        }
    }

    private val contentListener = object : SessionContentDelegate.Listener {
        override fun onFullScreen(fullScreen: Boolean) {
            binding.swipeRefresh.isEnabled = !fullScreen
            if (fullScreen) {
                binding.swipeRefresh.isRefreshing = false
            }
            fullscreenManager.onFullScreenChanged(fullScreen)
            ViewCompat.requestApplyInsets(binding.customTabRoot)
            updateBackCallbackEnabled()
        }

        override fun onContextMenu(screenX: Int, screenY: Int, element: ContextElement) {
            WebContextMenuDialog.show(
                this@CustomTabActivity,
                element,
                object : WebContextMenuDialog.Callbacks {
                    override fun onOpenInNewTab(url: String, isPrivate: Boolean) {
                        openInCorsac(url, closeAfter = false)
                    }

                    override fun onViewImage(url: String) {
                        corsacSession.loadUrl(url)
                    }

                    override fun onDownloadImage(url: String) {
                        Toast.makeText(
                            this@CustomTabActivity,
                            R.string.toast_download_queued,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }

        override fun onCloseRequest() {
            finish()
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
        appliedThemePalette = ThemeController.applySavedActivityTheme(this)
        appliedThemeSignature = ThemeController.getActiveThemeSignature(this)
        super.onCreate(savedInstanceState)
        val parsed = parseCustomTabIntent(intent, isNightModeActive())
        if (parsed == null) {
            finish()
            return
        }
        config = parsed
        binding = ActivityCustomTabBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val tokens = ThemeController.activeTokens(this)
        binding.customTabRoot.setBackgroundColor(tokens.bg)
        palette = resolveToolbarPalette(
            requestedColor = config.requestedToolbarColor,
            defaultBg = tokens.bg,
            defaultPrimary = tokens.textPrimary,
            defaultSecondary = tokens.textSecondary,
            defaultDivider = tokens.divider,
            defaultSecure = ContextCompat.getColor(this, R.color.chrome_security_secure),
            defaultInsecure = ContextCompat.getColor(this, R.color.chrome_security_insecure),
            contrastDark = ContextCompat.getColor(this, R.color.chrome_contrast_dark),
            contrastLight = ContextCompat.getColor(this, R.color.chrome_contrast_light),
            isDefaultLightBg = !tokens.isDark,
        )
        applyToolbarPalette()
        configureSwipeRefresh()

        permissionDelegate = SessionPermissionDelegate(this)
        fullscreenManager = FullscreenManager(this) { binding.customTabToolbar }
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = window,
            rootView = binding.customTabRoot,
            includeIme = true,
            isFullscreenProvider = { fullscreenManager.isFullscreen },
        )

        corsacSession = CorsacSession(
            tabId = "custom-tab-${UUID.randomUUID()}",
            isPrivate = false,
            useTrackingProtection = trackingProtectionEnabled,
        ).apply {
            navigationListener = this@CustomTabActivity.navigationListener
            contentListener = this@CustomTabActivity.contentListener
            setPromptActivity(this@CustomTabActivity)
            promptDelegate.filePickerLauncher = { pickIntent, callback ->
                pendingFilePickerCallback = callback
                try {
                    filePickerLauncher.launch(pickIntent)
                    true
                } catch (_: ActivityNotFoundException) {
                    pendingFilePickerCallback = null
                    false
                }
            }
            session.permissionDelegate = permissionDelegate
            session.scrollDelegate = object : GeckoSession.ScrollDelegate {
                override fun onScrollChanged(
                    session: GeckoSession,
                    scrollX: Int,
                    scrollY: Int,
                ) {
                    currentScrollY = scrollY
                }
            }
            onStateChanged = { state ->
                runOnUiThread {
                    if (!isDestroyed) {
                        renderState(state)
                    }
                }
            }
        }

        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        corsacSession.open(runtime)
        WindowSecurityHelper.applySecureFlag(
            window,
            WindowSecurityHelper.shouldApplySecureFlag(
                corsacSession.isPrivate,
                CorsacApplication.from(this).preferences.privateFlagSecureEnabled,
            ),
        )
        corsacSession.setClearColor(tokens.bg)
        binding.geckoView.coverUntilFirstPaint(tokens.bg)
        binding.geckoView.setSession(corsacSession.session)

        binding.btnClose.setOnClickListener { finish() }
        binding.btnSecurity.setOnClickListener { showSecurityDialog() }
        binding.btnShare.visibility = if (config.showShareAction) View.VISIBLE else View.GONE
        binding.btnShare.setOnClickListener { shareCurrentUrl() }
        binding.btnMenu.setOnClickListener { showOverflowMenu() }

        binding.customTabDomain.text = formatDomain(config.url)
        binding.customTabTitle.visibility = if (config.showPageTitle) View.VISIBLE else View.GONE
        if (config.showPageTitle) {
            binding.customTabTitle.text = getString(R.string.custom_tab_loading)
        }

        val callback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (fullscreenManager.onBackPressed(corsacSession.session)) {
                    ViewCompat.requestApplyInsets(binding.customTabRoot)
                    updateBackCallbackEnabled()
                    return
                }
                if (overflowPopup?.isShowing == true) {
                    overflowPopup?.dismiss()
                    updateBackCallbackEnabled()
                    return
                }
                if (corsacSession.state.canGoBack) {
                    corsacSession.goBack()
                    updateBackCallbackEnabled()
                    return
                }
                updateBackCallbackEnabled()
                finish()
            }
        }
        backCallback = callback
        onBackPressedDispatcher.addCallback(this, callback)
        updateBackCallbackEnabled()

        corsacSession.loadUrl(config.url)
    }

    override fun onStart() {
        super.onStart()
        isActivityStarted = true
        val current = binding.geckoView.session
        if (current !== corsacSession.session) {
            if (current != null) {
                binding.geckoView.releaseSession()
            }
            binding.geckoView.setSession(corsacSession.session)
        }
        corsacSession.setActive(true)
        notifyNavigationEvent(CorsacCustomTabsService.TAB_SHOWN)
    }

    override fun onStop() {
        isActivityStarted = false
        corsacSession.setActive(false)
        notifyNavigationEvent(CorsacCustomTabsService.TAB_HIDDEN)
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
        if (corsacSession.state.isSuspended) {
            recoverSession()
        }
    }

    override fun onPause() {
        isActivityResumed = false
        super.onPause()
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

    override fun onDestroy() {
        overflowPopup?.dismiss()
        overflowPopup = null
        pendingFilePickerCallback = null
        if (::fullscreenManager.isInitialized) {
            fullscreenManager.detach()
        }
        if (::corsacSession.isInitialized) {
            corsacSession.detachActivityDelegates()
        }
        if (::binding.isInitialized && binding.geckoView.session != null) {
            binding.geckoView.releaseSession()
        }
        if (::corsacSession.isInitialized) {
            corsacSession.close()
        }
        super.onDestroy()
    }

    private fun isNightModeActive(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun applyToolbarPalette() {
        binding.customTabToolbar.setBackgroundColor(palette.background)
        binding.customTabDivider.setBackgroundColor(palette.divider)
        binding.customTabTitle.setTextColor(palette.primaryForeground)
        binding.customTabDomain.setTextColor(palette.secondaryForeground)

        val primaryTint = ColorStateList.valueOf(palette.primaryForeground)
        ImageViewCompat.setImageTintList(binding.btnClose, primaryTint)
        ImageViewCompat.setImageTintList(binding.btnShare, primaryTint)
        ImageViewCompat.setImageTintList(binding.btnMenu, primaryTint)
        ImageViewCompat.setImageTintList(binding.btnSecurity, primaryTint)

        val tokens = ThemeController.activeTokens(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION")
        window.statusBarColor = palette.background
        @Suppress("DEPRECATION")
        window.navigationBarColor = tokens.bg
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = palette.isLightBackground
            isAppearanceLightNavigationBars = !tokens.isDark
        }
    }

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
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ -> currentScrollY > 0 }
        binding.swipeRefresh.setOnRefreshListener {
            corsacSession.reload()
        }
    }

    private fun renderState(state: TabState) {
        val activeUrl = state.url.ifBlank { config.url }
        binding.customTabDomain.text = formatDomain(activeUrl)
        if (config.showPageTitle) {
            val title = state.title.trim()
            binding.customTabTitle.visibility = if (title.isNotEmpty()) View.VISIBLE else View.GONE
            binding.customTabTitle.text = title
        } else {
            binding.customTabTitle.visibility = View.GONE
        }

        val scheme = Uri.parse(activeUrl).scheme?.lowercase(Locale.ROOT)
        val idnInspection = IdnUrlGuard.inspectUrl(activeUrl)
        val isHttps = state.isSecure || scheme == "https"
        val isIdnSuspicious = idnInspection?.isSuspicious == true
        val securityIconRes = if (isHttps && !isIdnSuspicious) R.drawable.ic_lock else R.drawable.ic_warning
        val securityTint = if (isHttps && !isIdnSuspicious) palette.secureIconTint else palette.insecureIconTint
        binding.btnSecurity.setImageResource(securityIconRes)
        ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(securityTint))
        binding.btnSecurity.contentDescription = getString(
            if (isIdnSuspicious) R.string.cd_security_idn_warning else R.string.cd_site_security,
        )

        if (state.isLoading) {
            binding.customTabProgress.visibility = View.VISIBLE
            binding.customTabProgress.progress = state.progress.coerceIn(0, 100)
        } else {
            binding.customTabProgress.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false
        }

        if (state.isLoading && !wasLoading) {
            notifyNavigationEvent(CorsacCustomTabsService.NAVIGATION_STARTED)
        } else if (!state.isLoading && wasLoading) {
            notifyNavigationEvent(CorsacCustomTabsService.NAVIGATION_FINISHED)
        }
        wasLoading = state.isLoading

        if (!state.isCrashed && !state.isSuspended) {
            hideCrashBanner()
        }
        updateBackCallbackEnabled()
    }

    private fun updateBackCallbackEnabled() {
        backCallback?.isEnabled =
            (::fullscreenManager.isInitialized && fullscreenManager.isFullscreen) ||
            overflowPopup?.isShowing == true ||
            (::corsacSession.isInitialized && corsacSession.state.canGoBack)
    }

    private fun showSecurityDialog() {
        val state = corsacSession.state.let {
            if (it.url.isBlank()) it.copy(url = config.url) else it
        }
        SecurityInfoDialog.show(
            activity = this,
            state = state,
            trackingProtectionEnabled = trackingProtectionEnabled,
            onToggleTrackingProtection = { enabled ->
                trackingProtectionEnabled = enabled
                corsacSession.session.settings.useTrackingProtection = enabled
                corsacSession.reload()
            },
            onClearSiteData = ::clearSiteDataForHost,
            httpsOnlyMode = CorsacApplication.from(this).preferences.httpsOnlyMode,
            onRevokeHttpsOnlyBypass = ::revokeHttpsOnlyBypassForHost,
            javascriptEnabled = corsacSession.session.settings.allowJavascript,
            onToggleJavascript = { enabled ->
                corsacSession.session.settings.allowJavascript = enabled
                val targetUrl = corsacSession.state.url.ifBlank { config.url }
                lifecycleScope.launch {
                    val app = CorsacApplication.from(this@CustomTabActivity)
                    app.siteJavaScriptStore.setJavascriptAllowed(
                        url = targetUrl,
                        allowed = enabled,
                        isPrivate = corsacSession.isPrivate,
                        defaultAllowed = app.preferences.defaultJavascriptEnabled,
                    )
                }
                corsacSession.reload()
            },
        )
    }

    private fun clearSiteDataForHost(host: String) {
        val activityRef = WeakReference(this)
        CorsacApplication.from(this).runtimeManager.getOrCreate()
            .storageController
            .clearDataFromHost(host, StorageController.ClearFlags.SITE_DATA)
            .accept(
                {
                    val activity = activityRef.get() ?: return@accept
                    if (activity.isDestroyed) return@accept
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.security_site_data_cleared, host),
                        Toast.LENGTH_SHORT,
                    ).show()
                    activity.corsacSession.reload()
                },
                null,
            )
    }

    private fun revokeHttpsOnlyBypassForHost(host: String) {
        val app = CorsacApplication.from(this)
        app.httpsOnlyBypassStore.removeBypass(host, corsacSession.isPrivate)
        val activityRef = WeakReference(this)
        val onComplete = {
            val activity = activityRef.get()
            if (activity != null && !activity.isDestroyed) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.security_https_only_reenabled, host),
                    Toast.LENGTH_SHORT,
                ).show()
                activity.corsacSession.reload(bypassCache = true)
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

    private fun showOverflowMenu() {
        overflowPopup?.dismiss()
        val menuBinding = PopupCustomTabMenuBinding.inflate(LayoutInflater.from(this))
        val density = resources.displayMetrics.density
        val state = corsacSession.state

        val primaryTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(
                this,
                R.attr.corsacChromeTextPrimary,
                R.color.chrome_text_primary,
            ),
        )
        val disabledTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(
                this,
                R.attr.corsacChromeTextSecondary,
                R.color.chrome_text_secondary,
            ),
        )

        menuBinding.menuBtnForward.isEnabled = state.canGoForward
        menuBinding.menuBtnForward.alpha = if (state.canGoForward) 1f else 0.4f
        ImageViewCompat.setImageTintList(
            menuBinding.menuBtnForward,
            if (state.canGoForward) primaryTint else disabledTint,
        )

        if (state.isLoading) {
            menuBinding.menuBtnReloadStop.setImageResource(R.drawable.ic_stop)
            menuBinding.menuBtnReloadStop.contentDescription = getString(R.string.cd_stop)
        } else {
            menuBinding.menuBtnReloadStop.setImageResource(R.drawable.ic_reload)
            menuBinding.menuBtnReloadStop.contentDescription = getString(R.string.cd_reload)
        }
        ImageViewCompat.setImageTintList(menuBinding.menuBtnReloadStop, primaryTint)
        ImageViewCompat.setImageTintList(menuBinding.menuBtnSiteInfo, primaryTint)

        menuBinding.menuDesktopSiteCheckbox.isChecked = state.isDesktopMode

        fun bindAction(view: View, action: () -> Unit) {
            view.setOnClickListener {
                overflowPopup?.dismiss()
                action()
            }
        }

        bindAction(menuBinding.menuBtnForward) { corsacSession.goForward() }
        bindAction(menuBinding.menuBtnReloadStop) {
            if (corsacSession.state.isLoading) {
                corsacSession.stop()
            } else {
                corsacSession.reload()
            }
        }
        bindAction(menuBinding.menuBtnSiteInfo) { showSecurityDialog() }
        bindAction(menuBinding.menuOpenInBrowser) {
            openInCorsac(currentUrl(), closeAfter = true)
        }
        bindAction(menuBinding.menuCopyLink) { copyToClipboard(currentUrl()) }
        bindAction(menuBinding.menuShare) { shareCurrentUrl() }
        bindAction(menuBinding.menuDesktopSiteRow) {
            corsacSession.setDesktopMode(!corsacSession.state.isDesktopMode)
            corsacSession.reload()
        }

        val widthPx = (232 * density).toInt()
        val displayMetrics = resources.displayMetrics
        val maxHeightPx = (displayMetrics.heightPixels * 0.78f).toInt()
        menuBinding.root.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST),
        )
        val measuredHeight = menuBinding.root.measuredHeight.coerceAtMost(maxHeightPx)

        val popup = PopupWindow(
            menuBinding.root,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = R.style.Animation_Corsac_PopupTop
            setOnDismissListener {
                overflowPopup = null
                updateBackCallbackEnabled()
            }
        }
        ThemeApplier.applyPopupSurface(
            this,
            menuBinding.root,
            popup,
            ThemeController.activeTokens(this),
        )

        val location = IntArray(2)
        binding.btnMenu.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + binding.btnMenu.width - widthPx)
            .coerceIn(marginPx, displayMetrics.widthPixels - widthPx - marginPx)
        val y = (location[1] + binding.btnMenu.height)
            .coerceAtMost(displayMetrics.heightPixels - measuredHeight - marginPx)

        overflowPopup = popup
        popup.showAtLocation(binding.btnMenu, Gravity.TOP or Gravity.START, x, y)
        updateBackCallbackEnabled()
    }

    private fun openInCorsac(url: String, closeAfter: Boolean) {
        val target = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setClass(this@CustomTabActivity, BrowserActivity::class.java)
            putExtra(Browser.EXTRA_CREATE_NEW_TAB, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(target)
        if (closeAfter) {
            finish()
        }
    }

    private fun shareCurrentUrl() {
        ShareHelper.shareUrl(this, corsacSession.state.title, currentUrl())
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val stripTracking = CorsacApplication.from(this).preferences.stripTrackingOnShareEnabled
        val result = if (stripTracking) {
            UrlTrackingSanitizer.sanitizeWithResult(text)
        } else {
            UrlTrackingSanitizer.SanitizeResult(text, 0)
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("url", result.url))
        val toastRes = if (result.removedCount > 0) R.string.toast_copied_clean else R.string.toast_copied
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show()
    }

    private fun showCrashBanner(@StringRes messageRes: Int) {
        val banner = crashBannerBinding ?: ViewCrashBannerBinding.inflate(
            layoutInflater,
            binding.contentContainer,
            false,
        ).also { created ->
            created.crashBannerClose.setOnClickListener {
                hideCrashBanner()
                finish()
            }
            created.crashBannerReload.setOnClickListener {
                hideCrashBanner()
                recoverSession()
            }
            binding.contentContainer.addView(created.root)
            crashBannerBinding = created
        }
        banner.crashBannerMessage.setText(messageRes)
        banner.root.visibility = View.VISIBLE
    }

    private fun hideCrashBanner() {
        crashBannerBinding?.root?.visibility = View.GONE
    }

    private fun recoverSession() {
        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        val bg = ThemeController.activeTokens(this).bg
        corsacSession.setClearColor(bg)
        if (binding.geckoView.session !== corsacSession.session) {
            if (binding.geckoView.session != null) {
                binding.geckoView.releaseSession()
            }
            binding.geckoView.coverUntilFirstPaint(bg)
            binding.geckoView.setSession(corsacSession.session)
        }
        if (!corsacSession.recover(runtime)) {
            corsacSession.loadUrl(config.url)
        }
        if (isActivityStarted) {
            corsacSession.setActive(true)
        }
    }

    private fun currentUrl(): String = corsacSession.state.url.ifBlank { config.url }

    private fun notifyNavigationEvent(event: Int) {
        val token = config.sessionToken ?: return
        CorsacCustomTabsService.notifyNavigationEvent(token, event)
    }

    private fun formatDomain(url: String): String {
        val idnInspection = IdnUrlGuard.inspectUrl(url)
        if (idnInspection?.isSuspicious == true) {
            return idnInspection.asciiHost
        }
        val uri = Uri.parse(url)
        return uri.host?.takeIf { it.isNotBlank() } ?: url
    }

    data class CustomTabConfig(
        val url: String,
        val sessionToken: IBinder?,
        val requestedToolbarColor: Int?,
        val showPageTitle: Boolean,
        val showShareAction: Boolean,
    )

    data class ToolbarPalette(
        val background: Int,
        val primaryForeground: Int,
        val secondaryForeground: Int,
        val divider: Int,
        val secureIconTint: Int,
        val insecureIconTint: Int,
        val isLightBackground: Boolean,
    )

    companion object {
        const val EXTRA_SESSION = CorsacCustomTabsService.EXTRA_SESSION
        const val EXTRA_TOOLBAR_COLOR = "android.support.customtabs.extra.TOOLBAR_COLOR"
        const val EXTRA_COLOR_SCHEME = "androidx.browser.customtabs.extra.COLOR_SCHEME"
        const val EXTRA_COLOR_SCHEME_PARAMS =
            "androidx.browser.customtabs.extra.COLOR_SCHEME_PARAMS"
        const val EXTRA_TITLE_VISIBILITY_STATE =
            "android.support.customtabs.extra.TITLE_VISIBILITY"
        const val EXTRA_SHARE_STATE = "androidx.browser.customtabs.extra.SHARE_STATE"
        internal const val EXTRA_CALLER_PACKAGE = "corsac.custom_tab.caller_package"

        const val COLOR_SCHEME_LIGHT = 1
        const val COLOR_SCHEME_DARK = 2
        const val NO_TITLE = 0
        const val SHOW_PAGE_TITLE = 1
        const val SHARE_STATE_OFF = 2

        private const val SECONDARY_TEXT_ALPHA = 196
        private const val DIVIDER_ALPHA = 48
        private const val MIN_ICON_CONTRAST = 3.0

        internal fun isCustomTabIntent(intent: Intent?): Boolean {
            if (intent == null || intent.action != Intent.ACTION_VIEW) return false
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false
            val hasSession = runCatching { intent.hasExtra(EXTRA_SESSION) }.getOrDefault(false)
            if (!hasSession) return false
            return extractValidHttpUrl(intent) != null
        }

        internal fun parseCustomTabIntent(
            intent: Intent?,
            isDarkMode: Boolean,
        ): CustomTabConfig? {
            if (intent == null || intent.action != Intent.ACTION_VIEW) return null
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
            val url = extractValidHttpUrl(intent) ?: return null
            val extras = runCatching { intent.extras }.getOrNull()
            val sessionToken = if (extras != null) {
                runCatching {
                    @Suppress("DEPRECATION")
                    BundleCompat.getBinder(extras, EXTRA_SESSION)
                }.getOrNull()
            } else {
                null
            }
            val requestedColor = extractToolbarColor(extras, isDarkMode)
            val titleVisibility = readIntExtraSafe(extras, EXTRA_TITLE_VISIBILITY_STATE, NO_TITLE)
            val shareState = readIntExtraSafe(extras, EXTRA_SHARE_STATE, 0)
            return CustomTabConfig(
                url = url,
                sessionToken = sessionToken,
                requestedToolbarColor = requestedColor,
                showPageTitle = titleVisibility == SHOW_PAGE_TITLE,
                showShareAction = shareState != SHARE_STATE_OFF,
            )
        }

        internal fun resolveToolbarPalette(
            requestedColor: Int?,
            defaultBg: Int,
            defaultPrimary: Int,
            defaultSecondary: Int,
            defaultDivider: Int,
            defaultSecure: Int,
            defaultInsecure: Int,
            contrastDark: Int,
            contrastLight: Int,
            isDefaultLightBg: Boolean,
        ): ToolbarPalette {
            if (requestedColor == null) {
                return ToolbarPalette(
                    background = defaultBg,
                    primaryForeground = defaultPrimary,
                    secondaryForeground = defaultSecondary,
                    divider = defaultDivider,
                    secureIconTint = defaultSecure,
                    insecureIconTint = defaultInsecure,
                    isLightBackground = isDefaultLightBg,
                )
            }
            val bg = requestedColor or (0xFF shl 24)
            val darkContrast = ColorUtils.calculateContrast(contrastDark, bg)
            val lightContrast = ColorUtils.calculateContrast(contrastLight, bg)
            val useDarkForeground = darkContrast >= lightContrast
            val primary = if (useDarkForeground) contrastDark else contrastLight
            val secondary = ColorUtils.setAlphaComponent(primary, SECONDARY_TEXT_ALPHA)
            val divider = ColorUtils.setAlphaComponent(primary, DIVIDER_ALPHA)
            val secure = if (ColorUtils.calculateContrast(defaultSecure, bg) >= MIN_ICON_CONTRAST) {
                defaultSecure
            } else {
                primary
            }
            val insecure =
                if (ColorUtils.calculateContrast(defaultInsecure, bg) >= MIN_ICON_CONTRAST) {
                    defaultInsecure
                } else {
                    primary
                }
            return ToolbarPalette(
                background = bg,
                primaryForeground = primary,
                secondaryForeground = secondary,
                divider = divider,
                secureIconTint = secure,
                insecureIconTint = insecure,
                isLightBackground = useDarkForeground,
            )
        }

        private fun extractToolbarColor(extras: Bundle?, isDarkMode: Boolean): Int? {
            if (extras == null) return null
            val requestedScheme = readIntExtraSafe(extras, EXTRA_COLOR_SCHEME, 0)
            val schemeKey = when (requestedScheme) {
                COLOR_SCHEME_LIGHT -> COLOR_SCHEME_LIGHT
                COLOR_SCHEME_DARK -> COLOR_SCHEME_DARK
                else -> if (isDarkMode) COLOR_SCHEME_DARK else COLOR_SCHEME_LIGHT
            }
            val paramsArray = runCatching {
                @Suppress("DEPRECATION")
                extras.getSparseParcelableArray<Bundle>(EXTRA_COLOR_SCHEME_PARAMS)
            }.getOrNull()
            val schemeBundle = runCatching { paramsArray?.get(schemeKey) }.getOrNull()
            val schemeColor = readNullableIntExtraSafe(schemeBundle, EXTRA_TOOLBAR_COLOR)
            if (schemeColor != null) {
                return schemeColor or (0xFF shl 24)
            }
            val baseColor = readNullableIntExtraSafe(extras, EXTRA_TOOLBAR_COLOR)
            return if (baseColor != null) baseColor or (0xFF shl 24) else null
        }

        private fun readIntExtraSafe(extras: Bundle?, key: String, fallback: Int): Int {
            return readNullableIntExtraSafe(extras, key) ?: fallback
        }

        private fun readNullableIntExtraSafe(extras: Bundle?, key: String): Int? {
            if (extras == null) return null
            return runCatching {
                @Suppress("DEPRECATION")
                val raw = extras.get(key)
                raw as? Int
            }.getOrNull()
        }

        private fun extractValidHttpUrl(intent: Intent): String? {
            val uri = intent.data ?: return null
            val raw = uri.toString()
            return if (isValidHttpUrl(raw)) raw else null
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
