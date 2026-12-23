// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.content.Context
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.ui.settings.ThemeController
import java.io.File
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

class GeckoRuntimeManager(context: Context) {
    private val appContext = context.applicationContext

    var onRuntimeCreated: ((GeckoRuntime) -> Unit)? = null

    val isInitialized: Boolean
        get() = runtimeInstance != null

    fun getOrCreate(): GeckoRuntime {
        runtimeInstance?.let { return it }
        var created: GeckoRuntime? = null
        val runtime = synchronized(lock) {
            runtimeInstance?.let { return@synchronized it }
            val defaultBlockingSettings = ContentBlocking.Settings.Builder()
                .antiTracking(ContentBlocking.AntiTracking.DEFAULT)
                .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                .build()

            val configFile = ensureRuntimeConfigFile(appContext.filesDir)
            val settings = GeckoRuntimeSettings.Builder()
                .configFilePath(configFile.absolutePath)
                .javaScriptEnabled(true)
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .contentBlocking(defaultBlockingSettings)
                .preferredColorScheme(ThemeController.resolveGeckoColorScheme(appContext))
                .consoleOutput(BuildConfig.DEBUG)
                .remoteDebuggingEnabled(false)
                .aboutConfigEnabled(true)
                .build()

            GeckoRuntime.create(appContext, settings).also {
                runtimeInstance = it
                created = it
            }
        }
        created?.let { onRuntimeCreated?.invoke(it) }
        return runtime
    }

    fun updateSettings(
        javaScriptEnabled: Boolean? = null,
        remoteDebuggingEnabled: Boolean? = null,
        aboutConfigEnabled: Boolean? = null,
        preferredColorScheme: Int? = null,
        contentBlockingAntiTracking: Int? = null,
        etpLevel: Int? = null,
        cookieBehavior: Int? = null,
    ) {
        val settings = getOrCreate().settings
        javaScriptEnabled?.let { settings.setJavaScriptEnabled(it) }
        remoteDebuggingEnabled?.let { settings.setRemoteDebuggingEnabled(it) }
        aboutConfigEnabled?.let { settings.setAboutConfigEnabled(it) }
        preferredColorScheme?.let { settings.setPreferredColorScheme(it) }

        val blocking = settings.contentBlocking
        contentBlockingAntiTracking?.let { blocking.setAntiTracking(it) }
        etpLevel?.let { blocking.setEnhancedTrackingProtectionLevel(it) }
        cookieBehavior?.let { blocking.setCookieBehavior(it) }
    }

    private fun ensureRuntimeConfigFile(filesDir: File): File {
        val configFile = File(filesDir, RUNTIME_CONFIG_FILENAME)
        if (!configFile.exists() || configFile.readText(Charsets.UTF_8) != RUNTIME_CONFIG_YAML) {
            filesDir.mkdirs()
            configFile.writeText(RUNTIME_CONFIG_YAML, Charsets.UTF_8)
        }
        return configFile
    }

    companion object {
        private const val RUNTIME_CONFIG_FILENAME = "corsac-geckoview-config.yaml"
        private const val RUNTIME_CONFIG_YAML =
            "prefs:\n" +
                "  security.webauth.webauthn: false\n" +
                "  security.webauth.webauthn_enable_android_fido2: false\n" +
                "  security.webauth.webauthn_enable_android_fido2.residentkey: false\n" +
                "  security.webauth.enable_conditional_mediation: false\n"

        private val lock = Any()

        @Volatile
        private var runtimeInstance: GeckoRuntime? = null
    }
}
