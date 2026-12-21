// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ActivityBrowserBinding
import io.github.word_sys.corsac.databinding.ViewCrashBannerBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.FullscreenManager
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.engine.SessionPermissionDelegate
import java.util.UUID

class BrowserActivity : AppCompatActivity() {
    private lateinit var binding: ActivityBrowserBinding
    private lateinit var activeSession: CorsacSession
    private lateinit var permissionDelegate: SessionPermissionDelegate
    private lateinit var fullscreenManager: FullscreenManager
    private var crashBannerBinding: ViewCrashBannerBinding? = null
    private var isActivityResumed = false

    private val contentListener = object : SessionContentDelegate.Listener {
        override fun onFullScreen(fullScreen: Boolean) {
            fullscreenManager.onFullScreenChanged(fullScreen)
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
        fullscreenManager = FullscreenManager(this)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (fullscreenManager.onBackPressed(activeSession.session)) {
                        return
                    }
                    if (activeSession.state.canGoBack) {
                        activeSession.goBack()
                        return
                    }
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            },
        )
        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        activeSession = CorsacSession(tabId = UUID.randomUUID().toString())
        activeSession.open(runtime)
        attachSession(activeSession)

        val initialUrl = extractSupportedUrl(intent) ?: DEFAULT_HOME_URL
        activeSession.loadUrl(initialUrl)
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
        val url = extractSupportedUrl(intent) ?: return
        hideCrashBanner()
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

    override fun onDestroy() {
        fullscreenManager.detach()
        activeSession.contentListener = null
        activeSession.session.permissionDelegate = null
        permissionDelegate.detach()
        binding.geckoView.releaseSession()
        if (isFinishing) {
            activeSession.close()
        }
        crashBannerBinding = null
        super.onDestroy()
    }

    private fun attachSession(session: CorsacSession) {
        session.contentListener = contentListener
        session.session.permissionDelegate = permissionDelegate
        binding.geckoView.setSession(session.session)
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
        activeSession.contentListener = null
        activeSession.session.permissionDelegate = null
        binding.geckoView.releaseSession()
        activeSession.close()

        permissionDelegate = SessionPermissionDelegate(this)
        fullscreenManager = FullscreenManager(this)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (fullscreenManager.onBackPressed(activeSession.session)) {
                        return
                    }
                    if (activeSession.state.canGoBack) {
                        activeSession.goBack()
                        return
                    }
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            },
        )
        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        activeSession = CorsacSession(tabId = UUID.randomUUID().toString())
        activeSession.open(runtime)
        attachSession(activeSession)
        activeSession.loadUrl(DEFAULT_HOME_URL)
    }

    private fun extractSupportedUrl(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        return if (scheme in SUPPORTED_SCHEMES) uri.toString() else null
    }

    companion object {
        private const val DEFAULT_HOME_URL = "https://example.com"
        private val SUPPORTED_SCHEMES = setOf("http", "https", "file", "content")
    }
}
