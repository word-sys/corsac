// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.databinding.ActivityBrowserBinding
import io.github.word_sys.corsac.engine.CorsacSession
import java.util.UUID

class BrowserActivity : AppCompatActivity() {
    private lateinit var binding: ActivityBrowserBinding
    private lateinit var activeSession: CorsacSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val runtime = CorsacApplication.from(this).runtimeManager.getOrCreate()
        activeSession = CorsacSession(tabId = UUID.randomUUID().toString())
        activeSession.open(runtime)
        binding.geckoView.setSession(activeSession.session)

        val initialUrl = extractSupportedUrl(intent) ?: DEFAULT_HOME_URL
        activeSession.loadUrl(initialUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = extractSupportedUrl(intent) ?: return
        activeSession.loadUrl(url)
    }

    override fun onDestroy() {
        binding.geckoView.releaseSession()
        if (isFinishing) {
            activeSession.close()
        }
        super.onDestroy()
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
