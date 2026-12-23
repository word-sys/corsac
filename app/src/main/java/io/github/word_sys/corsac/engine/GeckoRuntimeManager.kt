// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.content.Context
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.storage.CorsacPreferences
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
            val prefs = CorsacPreferences(appContext)
            val (etpLevel, antiTracking) = mapTrackingProtection(prefs.trackingProtectionLevel)
            val cookieBehavior = mapCookieBehavior(prefs.cookiePolicy)
            val defaultBlockingSettings = ContentBlocking.Settings.Builder()
                .antiTracking(antiTracking)
                .safeBrowsing(ContentBlocking.SafeBrowsing.DEFAULT)
                .cookieBehavior(cookieBehavior)
                .cookieBehaviorPrivateMode(cookieBehavior)
                .enhancedTrackingProtectionLevel(etpLevel)
                .build()

            val configFile = ensureRuntimeConfigFile(appContext.filesDir, prefs.sendDoNotTrackEnabled)
            val builder = GeckoRuntimeSettings.Builder()
                .configFilePath(configFile.absolutePath)
                .javaScriptEnabled(true)
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .contentBlocking(defaultBlockingSettings)
                .allowInsecureConnections(mapHttpsOnlyMode(prefs.httpsOnlyMode))
                .globalPrivacyControlEnabled(prefs.globalPrivacyControlEnabled)
                .preferredColorScheme(ThemeController.resolveGeckoColorScheme(appContext))
                .automaticFontSizeAdjustment(prefs.automaticFontSizing)
                .consoleOutput(BuildConfig.DEBUG)
                .remoteDebuggingEnabled(prefs.remoteDebuggingEnabled)
                .aboutConfigEnabled(true)
            if (!prefs.automaticFontSizing) {
                builder.fontSizeFactor(prefs.fontSizeFactor)
            }
            val settings = builder.build()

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
        cookieBehaviorPrivateMode: Int? = null,
        allowInsecureConnections: Int? = null,
        globalPrivacyControl: Boolean? = null,
        automaticFontSizeAdjustment: Boolean? = null,
        fontSizeFactor: Float? = null,
    ) {
        val settings = getOrCreate().settings
        javaScriptEnabled?.let { settings.setJavaScriptEnabled(it) }
        remoteDebuggingEnabled?.let { settings.setRemoteDebuggingEnabled(it) }
        aboutConfigEnabled?.let { settings.setAboutConfigEnabled(it) }
        preferredColorScheme?.let { settings.setPreferredColorScheme(it) }
        allowInsecureConnections?.let { settings.setAllowInsecureConnections(it) }
        globalPrivacyControl?.let { settings.setGlobalPrivacyControl(it) }
        automaticFontSizeAdjustment?.let { settings.setAutomaticFontSizeAdjustment(it) }
        fontSizeFactor?.let { factor ->
            if (!settings.getAutomaticFontSizeAdjustment()) {
                settings.setFontSizeFactor(factor)
            }
        }

        val blocking = settings.contentBlocking
        contentBlockingAntiTracking?.let { blocking.setAntiTracking(it) }
        etpLevel?.let { blocking.setEnhancedTrackingProtectionLevel(it) }
        cookieBehavior?.let { blocking.setCookieBehavior(it) }
        cookieBehaviorPrivateMode?.let { blocking.setCookieBehaviorPrivateMode(it) }
    }

    fun applyPrivacyPreferences(prefs: CorsacPreferences) {
        ensureRuntimeConfigFile(appContext.filesDir, prefs.sendDoNotTrackEnabled)
        if (!isInitialized) return
        val (etpLevel, antiTracking) = mapTrackingProtection(prefs.trackingProtectionLevel)
        val cookieBehavior = mapCookieBehavior(prefs.cookiePolicy)
        updateSettings(
            contentBlockingAntiTracking = antiTracking,
            etpLevel = etpLevel,
            cookieBehavior = cookieBehavior,
            cookieBehaviorPrivateMode = cookieBehavior,
            allowInsecureConnections = mapHttpsOnlyMode(prefs.httpsOnlyMode),
            globalPrivacyControl = prefs.globalPrivacyControlEnabled,
        )
    }

    fun persistDoNotTrackPref(enabled: Boolean) {
        ensureRuntimeConfigFile(appContext.filesDir, enabled)
    }

    private fun ensureRuntimeConfigFile(filesDir: File, sendDoNotTrack: Boolean): File {
        val configFile = File(filesDir, RUNTIME_CONFIG_FILENAME)
        val yaml = buildRuntimeConfigYaml(sendDoNotTrack)
        if (!configFile.exists() || configFile.readText(Charsets.UTF_8) != yaml) {
            filesDir.mkdirs()
            configFile.writeText(yaml, Charsets.UTF_8)
        }
        return configFile
    }

    companion object {
        private const val RUNTIME_CONFIG_FILENAME = "corsac-geckoview-config.yaml"

        private fun buildRuntimeConfigYaml(sendDoNotTrack: Boolean): String =
            "prefs:\n" +
                "  security.webauth.webauthn: false\n" +
                "  security.webauth.webauthn_enable_android_fido2: false\n" +
                "  security.webauth.webauthn_enable_android_fido2.residentkey: false\n" +
                "  security.webauth.enable_conditional_mediation: false\n" +
                "  privacy.donottrackheader.enabled: $sendDoNotTrack\n"

        fun mapTrackingProtection(level: String): Pair<Int, Int> = when (level) {
            CorsacPreferences.TRACKING_OFF ->
                ContentBlocking.EtpLevel.NONE to ContentBlocking.AntiTracking.NONE
            CorsacPreferences.TRACKING_STRICT ->
                ContentBlocking.EtpLevel.STRICT to ContentBlocking.AntiTracking.STRICT
            else ->
                ContentBlocking.EtpLevel.DEFAULT to ContentBlocking.AntiTracking.DEFAULT
        }

        fun mapCookieBehavior(policy: String): Int = when (policy) {
            CorsacPreferences.COOKIE_ACCEPT_ALL ->
                ContentBlocking.CookieBehavior.ACCEPT_ALL
            CorsacPreferences.COOKIE_BLOCK_THIRD_PARTY ->
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
            CorsacPreferences.COOKIE_BLOCK_ALL ->
                ContentBlocking.CookieBehavior.ACCEPT_NONE
            else ->
                ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
        }

        fun mapHttpsOnlyMode(mode: String): Int = when (mode) {
            CorsacPreferences.HTTPS_ONLY_PRIVATE -> GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE
            CorsacPreferences.HTTPS_ONLY_ALWAYS -> GeckoRuntimeSettings.HTTPS_ONLY
            else -> GeckoRuntimeSettings.ALLOW_ALL
        }

        private val lock = Any()

        @Volatile
        private var runtimeInstance: GeckoRuntime? = null
    }
}
