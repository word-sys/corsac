// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ProxyConfig
import io.github.word_sys.corsac.storage.SitePreferencesStore
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.util.CorsacExecutors
import java.io.File
import java.util.Locale
import java.util.concurrent.Executor
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoWebExecutor

class GeckoRuntimeManager(context: Context) {
    data class WebRtcPrefs(
        val enabled: Boolean,
        val defaultAddressOnly: Boolean,
        val proxyOnly: Boolean,
        val proxyOnlyIfBehindProxy: Boolean,
    )

    data class SafeBrowsingConfig(
        val categories: Int,
        val v5Enabled: Boolean,
        val globalCacheEnabled: Boolean,
        val realTimeEnabled: Boolean,
    )

    data class EngineTuningProfile(
        val domIpcProcessCount: Int,
        val memoryCacheCapacityKb: Int,
        val imageSurfaceCacheMaxKb: Int,
        val mediaMemoryCacheMaxKb: Int,
        val webRenderOptimizedShaders: Boolean,
        val webRenderMaxPartialPresentRects: Int,
        val webRenderAllowPartialPresentBufferAge: Boolean,
        val backdropFilterEnabled: Boolean = false,
        val scrollDrivenAnimationsEnabled: Boolean = false,
        val diskCacheSmartSizeEnabled: Boolean = false,
        val diskCacheCapacityKb: Int = 51200,
        val memoryCacheMaxEntrySizeKb: Int = 2048,
        val imageDecodeBytesAtATime: Int = 32768,
        val jsBytecodeCacheStrategy: Int = 1,
        val dnsCacheEntries: Int = 1600,
        val dnsCacheExpirationSeconds: Int = 300,
        val webRenderPrecacheShaders: Boolean = false,
        val initialPaintDelayMs: Int = 5,
        val webContentIsolationStrategy: Int = PREF_WEB_CONTENT_ISOLATION_STRATEGY,
        val processPrelaunchEnabled: Boolean = false,
        val jsGcParallelMarking: Boolean = false,
        val jsGcParallelMarkingThresholdMb: Int = 16,
        val jsGcMaxParallelMarkingThreads: Int = 2,
        val jsNurseryMinKb: Int = 256,
        val jsNurseryMaxKb: Int = 16384,
        val styloThreads: Int = -1,
        val canvasAcceleratedCacheSizeMb: Int = 64,
        val canvasAcceleratedCacheItems: Int = 2048,
        val jsSelfHostedCache: Boolean = false,
        val jsBaselineOffthreadStrategy: Int = 2,
        val bfcacheMaxTotalViewers: Int = 2,
        val scriptNavigationCacheEnabled: Boolean = false,
        val scriptSpeculateAsyncEnabled: Boolean = false,
        val scriptSpeculateNonParserInsertedEnabled: Boolean = false,
        val scriptDiskCacheDelayMs: Int = 10000,
        val networkBufferCacheSize: Int = 16384,
        val jsCompactOnUserInactiveDelayMs: Int = 15000,
        val diskCacheMaxChunksMemoryKb: Int = 8192,
        val diskCacheMaxPriorityChunksMemoryKb: Int = 8192,
        val diskCacheMetadataMemoryLimitKb: Int = 1024,
        val keepWebProcessesAlive: Int = 1,
        val imageSurfaceCacheMinExpirationMs: Int = 30000,
        val imageSurfaceCacheDiscardFactor: Int = 2,
        val backgroundTimeoutThrottlingDelayMs: Int = 10000,
        val suspendBackgroundVideoDelayMs: Int = 5000,
        val jsGcAllocationThresholdMb: Int = 27,
        val scriptDelazificationStrategy: Int = 255,
        val httpMaxConnections: Int = 128,
        val speculativeParallelLimit: Int = 6,
        val httpMaxPersistentConnectionsPerServer: Int = 6,
        val dnsCacheExpirationGracePeriodSeconds: Int = 1800,
        val jsGcBalancedHeapLimits: Boolean = false,
        val jsGcIncrementalSliceMs: Int = 5,
        val jsGcMallocThresholdBaseMb: Int = 32,
        val jsGcHighFrequencySmallHeapGrowth: Int = 250,
        val jsGcLowFrequencyHeapGrowth: Int = 140,
        val jsNurseryEagerCollectionThresholdKb: Int = 256,
        val skiaFontCacheSizeMb: Int = 5,
        val imageSharedUnmapMinExpirationMs: Int = 45000,
        val mediaMemoryCachesCombinedLimitKb: Int = 65536,
        val mediaCacheReadaheadLimitSec: Int = 45,
        val mediaCacheResumeThresholdSec: Int = 25,
        val minBackgroundTimeoutMs: Int = 1000,
        val processPriorityBackgroundGracePeriodMs: Int = 2500,
    )

    data class TrackingProtectionConfig(
        val etpLevel: Int,
        val etpCategory: Int,
        val antiTracking: Int,
        val strictSocialTrackingProtection: Boolean,
        val cookiePurging: Boolean,
    )

    data class RuntimeSettingUpdate(
        val remoteDebuggingEnabled: Boolean? = null,
        val preferredColorScheme: Int? = null,
        val contentBlockingAntiTracking: Int? = null,
        val etpLevel: Int? = null,
        val etpCategory: Int? = null,
        val strictSocialTrackingProtection: Boolean? = null,
        val cookiePurging: Boolean? = null,
        val safeBrowsingCategories: Int? = null,
        val safeBrowsingV5Enabled: Boolean? = null,
        val safeBrowsingGlobalCacheEnabled: Boolean? = null,
        val safeBrowsingRealTimeEnabled: Boolean? = null,
        val cookieBehavior: Int? = null,
        val cookieBehaviorPrivateMode: Int? = null,
        val cookieBannerMode: Int? = null,
        val cookieBannerModePrivateBrowsing: Int? = null,
        val cookieBannerGlobalRulesEnabled: Boolean? = null,
        val cookieBannerGlobalRulesSubFramesEnabled: Boolean? = null,
        val queryParameterStrippingEnabled: Boolean? = null,
        val queryParameterStrippingPrivateBrowsingEnabled: Boolean? = null,
        val bounceTrackingProtectionMode: Int? = null,
        val allowInsecureConnections: Int? = null,
        val trrMode: Int? = null,
        val trrUri: String? = null,
        val trrExcludedDomains: List<String>? = null,
        val fingerprintingProtection: Boolean? = null,
        val fingerprintingProtectionPrivateBrowsing: Boolean? = null,
        val globalPrivacyControl: Boolean? = null,
        val automaticFontSizeAdjustment: Boolean? = null,
        val fontSizeFactor: Float? = null,
    )

    sealed class LiveGeckoPref {
        abstract val name: String

        data class BoolPref(override val name: String, val value: Boolean) : LiveGeckoPref()
        data class IntPref(override val name: String, val value: Int) : LiveGeckoPref()
        data class StringPref(override val name: String, val value: String) : LiveGeckoPref()
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val configFileLock = Any()
    private var attachedPreferences: CorsacPreferences? = null
    private var prefListener: CorsacPreferences.ChangeListener? = null
    @Volatile
    private var cachedConfigYaml: String? = null
    @Volatile
    private var cachedConfigFile: File? = null
    @Volatile
    internal var configWriteExecutorForTesting: Executor? = null
    private val configWriteExecutor: Executor
        get() = configWriteExecutorForTesting ?: CorsacExecutors.serialIo
    @Volatile
    private var webExecutor: GeckoWebExecutor? = null
    @Volatile
    private var lastPreconnectOrigin: String? = null
    @Volatile
    private var lastPreconnectAtMs: Long = 0L

    internal var onApplyRuntimeUpdate: ((RuntimeSettingUpdate) -> Unit)? = null
    internal var onApplyLiveGeckoPrefs: ((List<LiveGeckoPref>, Int) -> Unit)? = null
    internal var onClearGeckoUserPref: ((String) -> Unit)? = null

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    @OptIn(ExperimentalGeckoViewApi::class)
    fun setGeckoPrefs(
        prefs: List<LiveGeckoPref>,
        branch: Int = GeckoPreferenceController.PREF_BRANCH_DEFAULT,
    ): Boolean {
        if (prefs.isEmpty()) return false
        val override = onApplyLiveGeckoPrefs
        if (override != null) {
            override(prefs, branch)
            return true
        }
        if (!isInitialized) return false
        val payload = prefs.map { pref ->
            when (pref) {
                is LiveGeckoPref.BoolPref ->
                    GeckoPreferenceController.SetGeckoPreference.setBoolPref(pref.name, pref.value, branch)
                is LiveGeckoPref.IntPref ->
                    GeckoPreferenceController.SetGeckoPreference.setIntPref(pref.name, pref.value, branch)
                is LiveGeckoPref.StringPref ->
                    GeckoPreferenceController.SetGeckoPreference.setStringPref(pref.name, pref.value, branch)
            }
        }
        runOnMainThread {
            runCatching {
                GeckoPreferenceController.setGeckoPrefs(payload)
            }
        }
        return true
    }

    @OptIn(ExperimentalGeckoViewApi::class)
    fun setGeckoPref(
        pref: LiveGeckoPref,
        branch: Int = GeckoPreferenceController.PREF_BRANCH_DEFAULT,
    ): Boolean = setGeckoPrefs(listOf(pref), branch)

    @OptIn(ExperimentalGeckoViewApi::class)
    fun getGeckoPref(
        prefName: String,
        onResult: (GeckoPreferenceController.GeckoPreference<*>?) -> Unit,
    ) {
        if (!isInitialized) {
            onResult(null)
            return
        }
        runOnMainThread {
            val started = runCatching {
                GeckoPreferenceController.getGeckoPref(prefName).accept(
                    { value -> onResult(value) },
                    { onResult(null) },
                )
            }.isSuccess
            if (!started) {
                onResult(null)
            }
        }
    }

    @OptIn(ExperimentalGeckoViewApi::class)
    fun clearGeckoUserPref(prefName: String): Boolean {
        val override = onClearGeckoUserPref
        if (override != null) {
            override(prefName)
            return true
        }
        if (!isInitialized) return false
        runOnMainThread {
            runCatching {
                GeckoPreferenceController.clearGeckoUserPref(prefName)
            }
        }
        return true
    }

    var onRuntimeCreated: ((GeckoRuntime) -> Unit)? = null

    val isInitialized: Boolean
        get() = runtimeInstance != null

    fun attachPreferences(prefs: CorsacPreferences) {
        detachPreferences()
        val listener = CorsacPreferences.ChangeListener { key ->
            handlePreferenceChange(key, prefs)
        }
        attachedPreferences = prefs
        prefListener = listener
        prefs.registerListener(listener)
    }

    fun detachPreferences() {
        val listener = prefListener
        val prefs = attachedPreferences
        if (listener != null && prefs != null) {
            prefs.unregisterListener(listener)
        }
        prefListener = null
        attachedPreferences = null
    }

    private fun handlePreferenceChange(key: String, prefs: CorsacPreferences) {
        if (key == CorsacPreferences.KEY_AUTOMATIC_FONT_SIZING ||
            key == CorsacPreferences.KEY_FONT_SIZE_PERCENT
        ) {
            resetSiteZoomCache()
        }
        if (key == CorsacPreferences.KEY_AV1_VIDEO_CODEC) {
            persistAv1VideoCodecPolicyPref(prefs.av1VideoCodecPolicy)
            return
        }
        if (key == CorsacPreferences.KEY_SEND_DNT ||
            key == CorsacPreferences.KEY_RESIST_FINGERPRINTING ||
            key == CorsacPreferences.KEY_WEBRTC_POLICY ||
            key == CorsacPreferences.KEY_REFERER_TRIMMING ||
            key == CorsacPreferences.KEY_BLOCK_WEB_FONTS ||
            key == CorsacPreferences.KEY_IMAGE_LOADING_POLICY ||
            key == CorsacPreferences.KEY_REDUCE_VISUAL_EFFECTS ||
            key == CorsacPreferences.KEY_ENGINE_PERFORMANCE_MODE ||
            key == CorsacPreferences.KEY_GRAPHICS_COMPAT_MODE ||
            key == CorsacPreferences.KEY_HARDENED_JS_NO_JIT ||
            key == CorsacPreferences.KEY_PROXY_MODE ||
            key == CorsacPreferences.KEY_PROXY_HOST ||
            key == CorsacPreferences.KEY_PROXY_PORT ||
            key == CorsacPreferences.KEY_PROXY_NO_PROXY ||
            key == CorsacPreferences.KEY_CLEAR_ON_QUIT
        ) {
            persistRuntimeConfigPrefs(prefs)
            val livePrefs = buildLivePrefsForKey(key, prefs, appContext)
            if (livePrefs.isNotEmpty()) {
                setGeckoPrefs(livePrefs)
            }
            return
        }
        if (key == CorsacPreferences.KEY_COOKIE_BANNER_MODE) {
            persistRuntimeConfigPrefs(prefs)
            setGeckoPrefs(buildLiveCookieBannerPrefs(prefs.cookieBannerMode))
        }
        val update = computeRuntimeUpdate(key, prefs, appContext) ?: return
        val override = onApplyRuntimeUpdate
        if (override != null) {
            override(update)
        } else if (isInitialized) {
            updateSettings(
                remoteDebuggingEnabled = update.remoteDebuggingEnabled,
                preferredColorScheme = update.preferredColorScheme,
                contentBlockingAntiTracking = update.contentBlockingAntiTracking,
                etpLevel = update.etpLevel,
                etpCategory = update.etpCategory,
                strictSocialTrackingProtection = update.strictSocialTrackingProtection,
                cookiePurging = update.cookiePurging,
                safeBrowsingCategories = update.safeBrowsingCategories,
                safeBrowsingV5Enabled = update.safeBrowsingV5Enabled,
                safeBrowsingGlobalCacheEnabled = update.safeBrowsingGlobalCacheEnabled,
                safeBrowsingRealTimeEnabled = update.safeBrowsingRealTimeEnabled,
                cookieBehavior = update.cookieBehavior,
                cookieBehaviorPrivateMode = update.cookieBehaviorPrivateMode,
                cookieBannerMode = update.cookieBannerMode,
                cookieBannerModePrivateBrowsing = update.cookieBannerModePrivateBrowsing,
                cookieBannerGlobalRulesEnabled = update.cookieBannerGlobalRulesEnabled,
                cookieBannerGlobalRulesSubFramesEnabled = update.cookieBannerGlobalRulesSubFramesEnabled,
                queryParameterStrippingEnabled = update.queryParameterStrippingEnabled,
                queryParameterStrippingPrivateBrowsingEnabled =
                    update.queryParameterStrippingPrivateBrowsingEnabled,
                bounceTrackingProtectionMode = update.bounceTrackingProtectionMode,
                allowInsecureConnections = update.allowInsecureConnections,
                trrMode = update.trrMode,
                trrUri = update.trrUri,
                trrExcludedDomains = update.trrExcludedDomains,
                fingerprintingProtection = update.fingerprintingProtection,
                fingerprintingProtectionPrivateBrowsing = update.fingerprintingProtectionPrivateBrowsing,
                globalPrivacyControl = update.globalPrivacyControl,
                automaticFontSizeAdjustment = update.automaticFontSizeAdjustment,
                fontSizeFactor = update.fontSizeFactor,
            )
        }
    }

    fun getOrCreate(): GeckoRuntime {
        runtimeInstance?.let { return it }
        var created: GeckoRuntime? = null
        val runtime = synchronized(lock) {
            runtimeInstance?.let { return@synchronized it }
            val prefs = attachedPreferences ?: CorsacPreferences(appContext)
            val (trrMode, trrUri) = resolveEffectiveDohConfig(prefs)
            val configFile = ensureRuntimeConfigFile(
                sendDoNotTrack = prefs.sendDoNotTrackEnabled,
                resistFingerprinting = prefs.resistFingerprintingEnabled,
                webrtcPolicy = prefs.webrtcPolicy,
                refererTrimmingPolicy = prefs.refererTrimmingPolicy,
                blockWebFonts = prefs.blockWebFontsEnabled,
                imageLoadingPolicy = prefs.imageLoadingPolicy,
                reduceVisualEffects = prefs.reduceVisualEffectsEnabled,
                hardenedJsNoJit = prefs.hardenedJsNoJitEnabled,
                proxyConfig = prefs.proxyConfig,
                performanceMode = prefs.enginePerformanceMode,
                graphicsCompatibilityMode = prefs.graphicsCompatibilityMode,
                av1VideoCodecPolicy = prefs.av1VideoCodecPolicy,
                cookieBannerMode = prefs.cookieBannerMode,
                clearDataOnQuit = prefs.clearDataOnQuitEnabled,
            )
            val tuning = resolveDeviceTuningProfile(appContext, prefs.enginePerformanceMode)
            val gpuProfile = GpuCompatibilityDetector.getInMemoryCached()?.profile ?: GpuProfile.MODERN_GPU
            val settings = buildRuntimeSettings(
                prefs = prefs,
                configFile = configFile,
                trrMode = trrMode,
                trrUri = trrUri,
                tuning = tuning,
                gpuProfile = gpuProfile,
            )

            GeckoRuntime.create(appContext, settings).also {
                runtimeInstance = it
                created = it
            }
        }
        created?.let { onRuntimeCreated?.invoke(it) }
        return runtime
    }

    internal fun buildRuntimeSettings(
        prefs: CorsacPreferences,
        configFile: File,
        trrMode: Int = resolveEffectiveDohConfig(prefs).first,
        trrUri: String = resolveEffectiveDohConfig(prefs).second,
        tuning: EngineTuningProfile = resolveDeviceTuningProfile(appContext, prefs.enginePerformanceMode),
        gpuProfile: GpuProfile = GpuCompatibilityDetector.getInMemoryCached()?.profile ?: GpuProfile.MODERN_GPU,
    ): GeckoRuntimeSettings {
        val tp = mapTrackingProtectionConfig(prefs.trackingProtectionLevel)
        val cookieBehavior = mapCookieBehavior(prefs.cookiePolicy)
        val cookieBannerMode = mapCookieBannerMode(prefs.cookieBannerMode)
        val enableCookieBannerGlobalRules =
            cookieBannerMode != ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
        val (qpsNormal, qpsPrivate) = mapQueryParameterStripping(prefs.queryParameterStrippingMode)
        val btpMode = mapBounceTrackingProtectionMode(prefs.bounceTrackingProtectionMode)
        val sb = mapSafeBrowsing(prefs.safeBrowsingEnabled, prefs.safeBrowsingRealTimeEnabled)
        val defaultBlockingSettings = ContentBlocking.Settings.Builder()
            .antiTracking(tp.antiTracking)
            .strictSocialTrackingProtection(tp.strictSocialTrackingProtection)
            .cookiePurging(tp.cookiePurging)
            .safeBrowsing(sb.categories)
            .safeBrowsingGlobalCacheEnabled(sb.globalCacheEnabled)
            .safeBrowsingRealTimeEnabled(sb.realTimeEnabled)
            .cookieBehavior(cookieBehavior)
            .cookieBehaviorPrivateMode(cookieBehavior)
            .cookieBannerHandlingMode(cookieBannerMode)
            .cookieBannerHandlingModePrivateBrowsing(cookieBannerMode)
            .cookieBannerGlobalRulesEnabled(enableCookieBannerGlobalRules)
            .cookieBannerGlobalRulesSubFramesEnabled(enableCookieBannerGlobalRules)
            .queryParameterStrippingEnabled(qpsNormal)
            .queryParameterStrippingPrivateBrowsingEnabled(qpsPrivate)
            .queryParameterStrippingStripList(DEFAULT_QUERY_STRIP_LIST)
            .bounceTrackingProtectionMode(btpMode)
            .enhancedTrackingProtectionLevel(tp.etpLevel)
            .enhancedTrackingProtectionCategory(tp.etpCategory)
            .build()
            .apply {
                setSafeBrowsingV5Enabled(sb.v5Enabled)
            }

        val builder = GeckoRuntimeSettings.Builder()
            .configFilePath(configFile.absolutePath)
            .javaScriptEnabled(true)
            .extensionsProcessEnabled(true)
            .extensionsWebAPIEnabled(true)
            .contentBlocking(defaultBlockingSettings)
            .allowInsecureConnections(mapHttpsOnlyMode(prefs.httpsOnlyMode))
            .trustedRecursiveResolverMode(trrMode)
            .globalPrivacyControlEnabled(prefs.globalPrivacyControlEnabled)
            .automaticFontSizeAdjustment(prefs.automaticFontSizing)
            .consoleOutput(BuildConfig.DEBUG)
            .remoteDebuggingEnabled(prefs.remoteDebuggingEnabled)
            .aboutConfigEnabled(true)
            .glMsaaLevel(computeGlMsaaLevel(gpuProfile, tuning))
            .lowMemoryDetection(true)
        if (trrUri.isNotEmpty()) {
            builder.trustedRecursiveResolverUri(trrUri)
        }
        if (!prefs.automaticFontSizing) {
            builder.fontSizeFactor(prefs.fontSizeFactor)
        }
        val settings = builder.build()
        // Work around upstream GeckoRuntimeSettings.updateSettings() omitting mPreferredColorScheme in Builder.build().
        settings.setPreferredColorScheme(ThemeController.resolveGeckoColorScheme(appContext))
        settings.setFetchPriorityEnabled(true)
        settings.setParallelMarkingEnabled(tuning.jsGcParallelMarking)
        val excludedDomains = prefs.dohExcludedDomains
        if (excludedDomains.isNotEmpty()) {
            settings.setTrustedRecursiveResolverExcludedDomains(excludedDomains)
        }
        val (fppNormal, fppPrivate) = mapFingerprintingProtection(prefs.fingerprintingProtectionMode)
        settings.setFingerprintingProtection(fppNormal)
        settings.setFingerprintingProtectionPrivateBrowsing(fppPrivate)
        return settings
    }

    fun updateSettings(
        javaScriptEnabled: Boolean? = null,
        remoteDebuggingEnabled: Boolean? = null,
        aboutConfigEnabled: Boolean? = null,
        preferredColorScheme: Int? = null,
        contentBlockingAntiTracking: Int? = null,
        etpLevel: Int? = null,
        etpCategory: Int? = null,
        strictSocialTrackingProtection: Boolean? = null,
        cookiePurging: Boolean? = null,
        safeBrowsingCategories: Int? = null,
        safeBrowsingV5Enabled: Boolean? = null,
        safeBrowsingGlobalCacheEnabled: Boolean? = null,
        safeBrowsingRealTimeEnabled: Boolean? = null,
        cookieBehavior: Int? = null,
        cookieBehaviorPrivateMode: Int? = null,
        cookieBannerMode: Int? = null,
        cookieBannerModePrivateBrowsing: Int? = null,
        cookieBannerGlobalRulesEnabled: Boolean? = null,
        cookieBannerGlobalRulesSubFramesEnabled: Boolean? = null,
        queryParameterStrippingEnabled: Boolean? = null,
        queryParameterStrippingPrivateBrowsingEnabled: Boolean? = null,
        bounceTrackingProtectionMode: Int? = null,
        allowInsecureConnections: Int? = null,
        trrMode: Int? = null,
        trrUri: String? = null,
        trrExcludedDomains: List<String>? = null,
        fingerprintingProtection: Boolean? = null,
        fingerprintingProtectionPrivateBrowsing: Boolean? = null,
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
        // Commit URI before mode so Gecko never enters TRR_MODE_ONLY with an empty or stale URI.
        trrUri?.let { settings.setTrustedRecursiveResolverUri(it) }
        trrMode?.let { settings.setTrustedRecursiveResolverMode(it) }
        trrExcludedDomains?.let { settings.setTrustedRecursiveResolverExcludedDomains(it) }
        fingerprintingProtection?.let { settings.setFingerprintingProtection(it) }
        fingerprintingProtectionPrivateBrowsing?.let {
            settings.setFingerprintingProtectionPrivateBrowsing(it)
        }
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
        etpCategory?.let { blocking.setEnhancedTrackingProtectionCategory(it) }
        strictSocialTrackingProtection?.let { blocking.setStrictSocialTrackingProtection(it) }
        cookiePurging?.let { blocking.setCookiePurging(it) }
        safeBrowsingCategories?.let { blocking.setSafeBrowsing(it) }
        safeBrowsingV5Enabled?.let { blocking.setSafeBrowsingV5Enabled(it) }
        safeBrowsingGlobalCacheEnabled?.let { blocking.setSafeBrowsingGlobalCacheEnabled(it) }
        safeBrowsingRealTimeEnabled?.let { blocking.setSafeBrowsingRealTimeEnabled(it) }
        cookieBehavior?.let { blocking.setCookieBehavior(it) }
        cookieBehaviorPrivateMode?.let { blocking.setCookieBehaviorPrivateMode(it) }
        cookieBannerMode?.let { blocking.setCookieBannerMode(it) }
        cookieBannerModePrivateBrowsing?.let { blocking.setCookieBannerModePrivateBrowsing(it) }
        cookieBannerGlobalRulesEnabled?.let { blocking.setCookieBannerGlobalRulesEnabled(it) }
        cookieBannerGlobalRulesSubFramesEnabled?.let {
            blocking.setCookieBannerGlobalRulesSubFramesEnabled(it)
        }
        queryParameterStrippingEnabled?.let { blocking.setQueryParameterStrippingEnabled(it) }
        queryParameterStrippingPrivateBrowsingEnabled?.let {
            blocking.setQueryParameterStrippingPrivateBrowsingEnabled(it)
        }
        if (queryParameterStrippingEnabled == true || queryParameterStrippingPrivateBrowsingEnabled == true) {
            blocking.setQueryParameterStrippingStripList(DEFAULT_QUERY_STRIP_LIST)
        }
        bounceTrackingProtectionMode?.let { blocking.setBounceTrackingProtectionMode(it) }
    }

    @Volatile
    private var lastAppliedSiteZoomPercent: Int = SitePreferencesStore.DEFAULT_ZOOM_PERCENT
    @Volatile
    private var lastAppliedZoomAutoFont: Boolean? = null
    @Volatile
    private var lastAppliedZoomBaseFactor: Float = Float.NaN

    internal fun shouldSkipSiteZoomApply(
        targetZoomPercent: Int,
        prefsAutoFont: Boolean,
        prefsBaseFactor: Float,
    ): Boolean {
        val clamped = SitePreferencesStore.clampZoomPercent(targetZoomPercent)
        if (clamped == SitePreferencesStore.DEFAULT_ZOOM_PERCENT &&
            lastAppliedSiteZoomPercent == SitePreferencesStore.DEFAULT_ZOOM_PERCENT &&
            lastAppliedZoomAutoFont == null
        ) {
            return true
        }
        return lastAppliedSiteZoomPercent == clamped &&
            lastAppliedZoomAutoFont == prefsAutoFont &&
            lastAppliedZoomBaseFactor == prefsBaseFactor
    }

    internal fun recordAppliedSiteZoomForTesting(
        zoomPercent: Int,
        prefsAutoFont: Boolean,
        prefsBaseFactor: Float,
    ) {
        lastAppliedSiteZoomPercent = SitePreferencesStore.clampZoomPercent(zoomPercent)
        lastAppliedZoomAutoFont = prefsAutoFont
        lastAppliedZoomBaseFactor = prefsBaseFactor
    }

    internal fun resetSiteZoomCache() {
        lastAppliedSiteZoomPercent = SitePreferencesStore.DEFAULT_ZOOM_PERCENT
        lastAppliedZoomAutoFont = null
        lastAppliedZoomBaseFactor = Float.NaN
    }

    fun applySiteZoomPercent(
        zoomPercent: Int,
        prefs: CorsacPreferences,
        systemFontScale: Float,
    ) {
        val clampedZoom = SitePreferencesStore.clampZoomPercent(zoomPercent)
        val prefsAutoFont = prefs.automaticFontSizing
        val prefsBaseFactor = prefs.fontSizeFactor
        if (shouldSkipSiteZoomApply(clampedZoom, prefsAutoFont, prefsBaseFactor)) {
            return
        }
        val settings = runtimeInstance?.settings ?: return
        if (clampedZoom == SitePreferencesStore.DEFAULT_ZOOM_PERCENT) {
            settings.setAutomaticFontSizeAdjustment(prefsAutoFont)
            if (!prefsAutoFont) {
                settings.setFontSizeFactor(prefsBaseFactor)
            }
        } else {
            val factor = computeEffectiveFontScale(
                zoomPercent = clampedZoom,
                automaticFontSizing = prefsAutoFont,
                baseFontSizeFactor = prefsBaseFactor,
                systemFontScale = systemFontScale,
            )
            if (settings.getAutomaticFontSizeAdjustment()) {
                settings.setAutomaticFontSizeAdjustment(false)
            }
            settings.setFontSizeFactor(factor)
        }
        lastAppliedSiteZoomPercent = clampedZoom
        lastAppliedZoomAutoFont = prefsAutoFont
        lastAppliedZoomBaseFactor = prefsBaseFactor
    }

    fun applyPrivacyPreferences(prefs: CorsacPreferences) {
        persistRuntimeConfigPrefs(prefs)
        setGeckoPrefs(buildAllLivePrivacyPrefs(prefs))
        if (!isInitialized) return
        val tp = mapTrackingProtectionConfig(prefs.trackingProtectionLevel)
        val cookieBehavior = mapCookieBehavior(prefs.cookiePolicy)
        val cookieBannerMode = mapCookieBannerMode(prefs.cookieBannerMode)
        val enableCookieBannerGlobalRules =
            cookieBannerMode != ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
        val (qpsNormal, qpsPrivate) = mapQueryParameterStripping(prefs.queryParameterStrippingMode)
        val btpMode = mapBounceTrackingProtectionMode(prefs.bounceTrackingProtectionMode)
        val sb = mapSafeBrowsing(prefs.safeBrowsingEnabled, prefs.safeBrowsingRealTimeEnabled)
        val (trrMode, trrUri) = resolveEffectiveDohConfig(prefs)
        val (fppNormal, fppPrivate) = mapFingerprintingProtection(prefs.fingerprintingProtectionMode)
        updateSettings(
            contentBlockingAntiTracking = tp.antiTracking,
            etpLevel = tp.etpLevel,
            etpCategory = tp.etpCategory,
            strictSocialTrackingProtection = tp.strictSocialTrackingProtection,
            cookiePurging = tp.cookiePurging,
            safeBrowsingCategories = sb.categories,
            safeBrowsingV5Enabled = sb.v5Enabled,
            safeBrowsingGlobalCacheEnabled = sb.globalCacheEnabled,
            safeBrowsingRealTimeEnabled = sb.realTimeEnabled,
            cookieBehavior = cookieBehavior,
            cookieBehaviorPrivateMode = cookieBehavior,
            cookieBannerMode = cookieBannerMode,
            cookieBannerModePrivateBrowsing = cookieBannerMode,
            cookieBannerGlobalRulesEnabled = enableCookieBannerGlobalRules,
            cookieBannerGlobalRulesSubFramesEnabled = enableCookieBannerGlobalRules,
            queryParameterStrippingEnabled = qpsNormal,
            queryParameterStrippingPrivateBrowsingEnabled = qpsPrivate,
            bounceTrackingProtectionMode = btpMode,
            allowInsecureConnections = mapHttpsOnlyMode(prefs.httpsOnlyMode),
            trrMode = trrMode,
            trrUri = trrUri,
            trrExcludedDomains = prefs.dohExcludedDomains,
            fingerprintingProtection = fppNormal,
            fingerprintingProtectionPrivateBrowsing = fppPrivate,
            globalPrivacyControl = prefs.globalPrivacyControlEnabled,
        )
    }

    fun onConfigurationChanged(newConfig: Configuration): Boolean {
        val runtime = runtimeInstance ?: return false
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        runCatching { runtime.configurationChanged(newConfig) }
        return true
    }

    fun warmUpForUrlTapIfEligible(context: Context = appContext): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        if (!shouldWarmUpOnUrlTap(memInfo.totalMem, am.isLowRamDevice)) {
            return false
        }
        getOrCreate().warmUp()
        return true
    }

    fun speculativePreconnect(
        url: String?,
        isPrivate: Boolean,
        prefs: CorsacPreferences? = attachedPreferences,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val runtime = runtimeInstance ?: return false
        val effectivePrefs = prefs ?: CorsacPreferences(appContext)
        val origin = resolveSpeculativePreconnectOrigin(
            url = url,
            isPrivate = isPrivate,
            proxyConfig = effectivePrefs.proxyConfig,
        ) ?: return false
        val prevOrigin = lastPreconnectOrigin
        val prevAt = lastPreconnectAtMs
        if (prevOrigin == origin && nowMs >= prevAt && (nowMs - prevAt) < SPECULATIVE_PRECONNECT_COOLDOWN_MS) {
            return false
        }
        lastPreconnectOrigin = origin
        lastPreconnectAtMs = nowMs
        return runCatching {
            val executor = webExecutor ?: GeckoWebExecutor(runtime).also { webExecutor = it }
            executor.speculativeConnect(origin)
            true
        }.getOrDefault(false)
    }

    fun prewarmRuntimeConfigOnIo(prefs: CorsacPreferences) {
        ensureRuntimeConfigFile(
            sendDoNotTrack = prefs.sendDoNotTrackEnabled,
            resistFingerprinting = prefs.resistFingerprintingEnabled,
            webrtcPolicy = prefs.webrtcPolicy,
            refererTrimmingPolicy = prefs.refererTrimmingPolicy,
            blockWebFonts = prefs.blockWebFontsEnabled,
            imageLoadingPolicy = prefs.imageLoadingPolicy,
            reduceVisualEffects = prefs.reduceVisualEffectsEnabled,
            hardenedJsNoJit = prefs.hardenedJsNoJitEnabled,
            proxyConfig = prefs.proxyConfig,
            performanceMode = prefs.enginePerformanceMode,
            graphicsCompatibilityMode = prefs.graphicsCompatibilityMode,
            av1VideoCodecPolicy = prefs.av1VideoCodecPolicy,
            cookieBannerMode = prefs.cookieBannerMode,
            clearDataOnQuit = prefs.clearDataOnQuitEnabled,
        )
    }

    fun prewarmRuntimeConfigAsync(prefs: CorsacPreferences) {
        runCatching {
            runtimeIoExecutor.execute {
                runCatching { prewarmRuntimeConfigOnIo(prefs) }
            }
        }
    }

    fun persistRuntimeConfigPrefs(
        prefs: CorsacPreferences,
        sendDoNotTrack: Boolean = prefs.sendDoNotTrackEnabled,
        resistFingerprinting: Boolean = prefs.resistFingerprintingEnabled,
        webrtcPolicy: String = prefs.webrtcPolicy,
        refererTrimmingPolicy: String = prefs.refererTrimmingPolicy,
        blockWebFonts: Boolean = prefs.blockWebFontsEnabled,
        imageLoadingPolicy: String = prefs.imageLoadingPolicy,
        reduceVisualEffects: Boolean = prefs.reduceVisualEffectsEnabled,
        hardenedJsNoJit: Boolean = prefs.hardenedJsNoJitEnabled,
        proxyConfig: ProxyConfig = prefs.proxyConfig,
        performanceMode: String = prefs.enginePerformanceMode,
        graphicsCompatibilityMode: String = prefs.graphicsCompatibilityMode,
        av1VideoCodecPolicy: String = prefs.av1VideoCodecPolicy,
        cookieBannerMode: String = prefs.cookieBannerMode,
        clearDataOnQuit: Boolean = prefs.clearDataOnQuitEnabled,
    ) {
        runCatching {
            configWriteExecutor.execute {
                runCatching {
                    ensureRuntimeConfigFile(
                        sendDoNotTrack = sendDoNotTrack,
                        resistFingerprinting = resistFingerprinting,
                        webrtcPolicy = webrtcPolicy,
                        refererTrimmingPolicy = refererTrimmingPolicy,
                        blockWebFonts = blockWebFonts,
                        imageLoadingPolicy = imageLoadingPolicy,
                        reduceVisualEffects = reduceVisualEffects,
                        hardenedJsNoJit = hardenedJsNoJit,
                        proxyConfig = proxyConfig,
                        performanceMode = performanceMode,
                        graphicsCompatibilityMode = graphicsCompatibilityMode,
                        av1VideoCodecPolicy = av1VideoCodecPolicy,
                        cookieBannerMode = cookieBannerMode,
                        clearDataOnQuit = clearDataOnQuit,
                    )
                }
            }
        }
    }

    fun persistDoNotTrackPref(enabled: Boolean) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), sendDoNotTrack = enabled)
        setGeckoPref(LiveGeckoPref.BoolPref("privacy.donottrackheader.enabled", enabled))
    }

    fun persistResistFingerprintingPref(enabled: Boolean) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), resistFingerprinting = enabled)
    }

    fun persistWebRtcPolicyPref(policy: String) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), webrtcPolicy = policy)
        setGeckoPrefs(buildLiveWebRtcPrefs(policy))
    }

    fun persistRefererTrimmingPref(policy: String) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), refererTrimmingPolicy = policy)
        setGeckoPref(LiveGeckoPref.IntPref("network.http.referer.XOriginTrimmingPolicy", mapRefererTrimmingPolicy(policy)))
    }

    fun persistBlockWebFontsPref(enabled: Boolean) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), blockWebFonts = enabled)
        setGeckoPref(LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", !enabled))
    }

    fun persistImageLoadingPolicyPref(policy: String) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), imageLoadingPolicy = policy)
        setGeckoPref(LiveGeckoPref.IntPref("permissions.default.image", mapImageLoadingPolicy(policy)))
    }

    fun persistReduceVisualEffectsPref(enabled: Boolean) {
        val prefs = attachedPreferences ?: CorsacPreferences(appContext)
        persistRuntimeConfigPrefs(prefs, reduceVisualEffects = enabled)
        val tuning = resolveDeviceTuningProfile(appContext, prefs.enginePerformanceMode)
        setGeckoPrefs(buildLiveVisualEffectsPrefs(tuning, enabled))
    }

    fun persistEnginePerformanceModePref(mode: String) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), performanceMode = mode)
    }

    fun persistGraphicsCompatibilityModePref(mode: String) {
        persistRuntimeConfigPrefs(
            attachedPreferences ?: CorsacPreferences(appContext),
            graphicsCompatibilityMode = mode,
        )
    }

    fun persistAv1VideoCodecPolicyPref(policy: String) {
        persistRuntimeConfigPrefs(
            attachedPreferences ?: CorsacPreferences(appContext),
            av1VideoCodecPolicy = policy,
        )
        val cachedAv1 = MediaCodecCapabilityDetector.getInMemoryCached()?.hasHardwareAv1Decoder
        if (cachedAv1 != null || onApplyLiveGeckoPrefs != null) {
            val enabled = MediaCodecCapabilityDetector.resolveAv1Enabled(
                policy = policy,
                hasHardwareAv1Decoder = cachedAv1 ?: false,
            )
            setGeckoPref(LiveGeckoPref.BoolPref("media.av1.enabled", enabled))
        } else if (isInitialized) {
            runCatching {
                configWriteExecutor.execute {
                    val hasHardwareAv1 = MediaCodecCapabilityDetector.detectOrLoad(appContext).hasHardwareAv1Decoder
                    val enabled = MediaCodecCapabilityDetector.resolveAv1Enabled(
                        policy = policy,
                        hasHardwareAv1Decoder = hasHardwareAv1,
                    )
                    setGeckoPref(LiveGeckoPref.BoolPref("media.av1.enabled", enabled))
                }
            }
        }
    }

    fun persistHardenedJsNoJitPref(enabled: Boolean) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), hardenedJsNoJit = enabled)
    }

    fun persistProxyConfigPref(proxyConfig: ProxyConfig) {
        persistRuntimeConfigPrefs(attachedPreferences ?: CorsacPreferences(appContext), proxyConfig = proxyConfig)
        setGeckoPrefs(buildLiveProxyPrefs(proxyConfig))
    }

    private fun ensureRuntimeConfigFile(
        sendDoNotTrack: Boolean,
        resistFingerprinting: Boolean,
        webrtcPolicy: String,
        refererTrimmingPolicy: String,
        blockWebFonts: Boolean,
        imageLoadingPolicy: String,
        reduceVisualEffects: Boolean,
        hardenedJsNoJit: Boolean,
        proxyConfig: ProxyConfig,
        performanceMode: String,
        graphicsCompatibilityMode: String = CorsacPreferences.GRAPHICS_MODE_AUTO,
        av1VideoCodecPolicy: String = CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
        cookieBannerMode: String = CorsacPreferences.COOKIE_BANNER_OFF,
        clearDataOnQuit: Boolean = false,
    ): File {
        val tuning = resolveDeviceTuningProfile(appContext, performanceMode)
        val cachedGpu = GpuCompatibilityDetector.getInMemoryCached()
        val cachedMedia = MediaCodecCapabilityDetector.getInMemoryCached()
        if (cachedGpu != null && cachedMedia != null) {
            val fastYaml = buildRuntimeConfigYaml(
                sendDoNotTrack = sendDoNotTrack,
                resistFingerprinting = resistFingerprinting,
                webrtcPolicy = webrtcPolicy,
                refererTrimmingPolicy = refererTrimmingPolicy,
                tuning = tuning,
                blockWebFonts = blockWebFonts,
                imageLoadingPolicy = imageLoadingPolicy,
                reduceVisualEffects = reduceVisualEffects,
                hardenedJsNoJit = hardenedJsNoJit,
                proxyConfig = proxyConfig,
                gpuProfile = cachedGpu.profile,
                graphicsCompatibilityMode = graphicsCompatibilityMode,
                hasHardwareAv1Decoder = cachedMedia.hasHardwareAv1Decoder,
                av1VideoCodecPolicy = av1VideoCodecPolicy,
                cookieBannerMode = cookieBannerMode,
                clearDataOnQuit = clearDataOnQuit,
            )
            val cachedFile = cachedConfigFile
            if (cachedFile != null && cachedConfigYaml == fastYaml) {
                return cachedFile
            }
        }
        val buildAndWrite = {
            val gpuProfile = GpuCompatibilityDetector.detectOrLoad(appContext).profile
            val hasHardwareAv1 = MediaCodecCapabilityDetector.detectOrLoad(appContext).hasHardwareAv1Decoder
            val yaml = buildRuntimeConfigYaml(
                sendDoNotTrack = sendDoNotTrack,
                resistFingerprinting = resistFingerprinting,
                webrtcPolicy = webrtcPolicy,
                refererTrimmingPolicy = refererTrimmingPolicy,
                tuning = tuning,
                blockWebFonts = blockWebFonts,
                imageLoadingPolicy = imageLoadingPolicy,
                reduceVisualEffects = reduceVisualEffects,
                hardenedJsNoJit = hardenedJsNoJit,
                proxyConfig = proxyConfig,
                gpuProfile = gpuProfile,
                graphicsCompatibilityMode = graphicsCompatibilityMode,
                hasHardwareAv1Decoder = hasHardwareAv1,
                av1VideoCodecPolicy = av1VideoCodecPolicy,
                cookieBannerMode = cookieBannerMode,
                clearDataOnQuit = clearDataOnQuit,
            )
            synchronized(configFileLock) {
                val cachedFile = cachedConfigFile
                if (cachedFile != null && cachedConfigYaml == yaml) {
                    cachedFile
                } else {
                    val filesDir = appContext.filesDir
                    val configFile = File(filesDir, RUNTIME_CONFIG_FILENAME)
                    if (!configFile.exists() || configFile.readText(Charsets.UTF_8) != yaml) {
                        filesDir.mkdirs()
                        val tmpFile = File(filesDir, "$RUNTIME_CONFIG_FILENAME.tmp")
                        val renamed = runCatching {
                            tmpFile.writeText(yaml, Charsets.UTF_8)
                            if (tmpFile.renameTo(configFile)) {
                                true
                            } else {
                                if (configFile.exists()) configFile.delete()
                                tmpFile.renameTo(configFile)
                            }
                        }.getOrDefault(false)
                        if (!renamed) {
                            runCatching { tmpFile.delete() }
                            configFile.writeText(yaml, Charsets.UTF_8)
                        }
                    }
                    cachedConfigFile = configFile
                    cachedConfigYaml = yaml
                    configFile
                }
            }
        }
        return if (Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()) {
            runtimeIoExecutor.submit<File> { buildAndWrite() }.get()
        } else {
            buildAndWrite()
        }
    }

    companion object {
        private const val RUNTIME_CONFIG_FILENAME = "corsac-geckoview-config.yaml"
        internal const val SPECULATIVE_PRECONNECT_COOLDOWN_MS = 3_000L

        internal fun resolveSpeculativePreconnectOrigin(
            url: String?,
            isPrivate: Boolean,
            proxyConfig: ProxyConfig,
        ): String? {
            if (isPrivate || proxyConfig.mode != ProxyConfig.MODE_SYSTEM) {
                return null
            }
            val raw = url?.trim().orEmpty()
            if (raw.isEmpty() || raw.contains('\u0000') || raw.contains('\r') || raw.contains('\n')) {
                return null
            }
            val parsed = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") {
                return null
            }
            val host = parsed.host?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val portPart = if (parsed.port > 0) ":${parsed.port}" else ""
            return "$scheme://$host$portPart/"
        }
        private val runtimeIoExecutor
            get() = CorsacExecutors.io

        // Step 162 32-bit / 3 GB RAM tuning profile (mirrored in Patch 0012 geckoview-prefs.js).
        internal const val PREF_DOM_IPC_PROCESS_COUNT = 1
        internal const val PREF_WEB_CONTENT_ISOLATION_STRATEGY =
            GeckoRuntimeSettings.STRATEGY_ISOLATE_HIGH_VALUE
        internal const val PREF_MEMORY_CACHE_CAPACITY_KB = 16384
        internal const val PREF_IMAGE_SURFACE_CACHE_MAX_KB = 32768
        internal const val PREF_MEDIA_MEMORY_CACHE_MAX_KB = 8192
        internal const val DEFAULT_GL_MSAA_LEVEL = 4

        internal fun computeGlMsaaLevel(
            gpuProfile: GpuProfile,
            tuning: EngineTuningProfile,
        ): Int = when {
            gpuProfile == GpuProfile.LEGACY_ADRENO_3XX ||
                gpuProfile == GpuProfile.LEGACY_MALI_MIDGARD ||
                gpuProfile == GpuProfile.SWGL_FALLBACK_GPU -> 0
            tuning == ULTRA_LOW_RAM_TUNING || tuning == LEGACY_LOW_RAM_TUNING -> 0
            else -> DEFAULT_GL_MSAA_LEVEL
        }

        internal val ULTRA_LOW_RAM_TUNING = EngineTuningProfile(
            domIpcProcessCount = 1,
            memoryCacheCapacityKb = 8192,
            imageSurfaceCacheMaxKb = 16384,
            mediaMemoryCacheMaxKb = 4096,
            webRenderOptimizedShaders = false,
            webRenderMaxPartialPresentRects = 0,
            webRenderAllowPartialPresentBufferAge = false,
            backdropFilterEnabled = false,
            scrollDrivenAnimationsEnabled = false,
            diskCacheSmartSizeEnabled = false,
            diskCacheCapacityKb = 32768,
            memoryCacheMaxEntrySizeKb = 1024,
            imageDecodeBytesAtATime = 16384,
            jsBytecodeCacheStrategy = 1,
            dnsCacheEntries = 800,
            dnsCacheExpirationSeconds = 300,
            webRenderPrecacheShaders = false,
            initialPaintDelayMs = 5,
            webContentIsolationStrategy = GeckoRuntimeSettings.STRATEGY_ISOLATE_HIGH_VALUE,
            processPrelaunchEnabled = false,
            jsGcParallelMarking = false,
            jsGcParallelMarkingThresholdMb = 16,
            jsGcMaxParallelMarkingThreads = 1,
            jsNurseryMinKb = 256,
            jsNurseryMaxKb = 8192,
            styloThreads = -1,
            canvasAcceleratedCacheSizeMb = 32,
            canvasAcceleratedCacheItems = 1024,
            jsSelfHostedCache = false,
            jsBaselineOffthreadStrategy = 2,
            bfcacheMaxTotalViewers = 1,
            scriptNavigationCacheEnabled = false,
            scriptSpeculateAsyncEnabled = false,
            scriptSpeculateNonParserInsertedEnabled = false,
            scriptDiskCacheDelayMs = 10000,
            networkBufferCacheSize = 16384,
            jsCompactOnUserInactiveDelayMs = 10000,
            diskCacheMaxChunksMemoryKb = 4096,
            diskCacheMaxPriorityChunksMemoryKb = 4096,
            diskCacheMetadataMemoryLimitKb = 512,
            keepWebProcessesAlive = 0,
            imageSurfaceCacheMinExpirationMs = 15000,
            imageSurfaceCacheDiscardFactor = 2,
            backgroundTimeoutThrottlingDelayMs = 5000,
            suspendBackgroundVideoDelayMs = 5000,
            jsGcAllocationThresholdMb = 12,
            scriptDelazificationStrategy = 0,
            httpMaxConnections = 64,
            speculativeParallelLimit = 0,
            httpMaxPersistentConnectionsPerServer = 6,
            dnsCacheExpirationGracePeriodSeconds = 1800,
            jsGcBalancedHeapLimits = true,
            jsGcIncrementalSliceMs = 5,
            jsGcMallocThresholdBaseMb = 16,
            jsGcHighFrequencySmallHeapGrowth = 150,
            jsGcLowFrequencyHeapGrowth = 120,
            jsNurseryEagerCollectionThresholdKb = 128,
            skiaFontCacheSizeMb = 2,
            imageSharedUnmapMinExpirationMs = 15000,
            mediaMemoryCachesCombinedLimitKb = 16384,
            mediaCacheReadaheadLimitSec = 20,
            mediaCacheResumeThresholdSec = 10,
            minBackgroundTimeoutMs = 2000,
            processPriorityBackgroundGracePeriodMs = 1000,
        )

        internal val LEGACY_LOW_RAM_TUNING = EngineTuningProfile(
            domIpcProcessCount = PREF_DOM_IPC_PROCESS_COUNT,
            memoryCacheCapacityKb = PREF_MEMORY_CACHE_CAPACITY_KB,
            imageSurfaceCacheMaxKb = PREF_IMAGE_SURFACE_CACHE_MAX_KB,
            mediaMemoryCacheMaxKb = PREF_MEDIA_MEMORY_CACHE_MAX_KB,
            webRenderOptimizedShaders = false,
            webRenderMaxPartialPresentRects = 0,
            webRenderAllowPartialPresentBufferAge = false,
            backdropFilterEnabled = false,
            scrollDrivenAnimationsEnabled = false,
            diskCacheSmartSizeEnabled = false,
            diskCacheCapacityKb = 51200,
            memoryCacheMaxEntrySizeKb = 2048,
            imageDecodeBytesAtATime = 32768,
            jsBytecodeCacheStrategy = 1,
            dnsCacheEntries = 1600,
            dnsCacheExpirationSeconds = 300,
            webRenderPrecacheShaders = false,
            initialPaintDelayMs = 5,
            webContentIsolationStrategy = GeckoRuntimeSettings.STRATEGY_ISOLATE_HIGH_VALUE,
            processPrelaunchEnabled = false,
            jsGcParallelMarking = false,
            jsGcParallelMarkingThresholdMb = 16,
            jsGcMaxParallelMarkingThreads = 2,
            jsNurseryMinKb = 256,
            jsNurseryMaxKb = 16384,
            styloThreads = -1,
            canvasAcceleratedCacheSizeMb = 64,
            canvasAcceleratedCacheItems = 2048,
            bfcacheMaxTotalViewers = 2,
            scriptNavigationCacheEnabled = false,
            scriptSpeculateAsyncEnabled = false,
            scriptSpeculateNonParserInsertedEnabled = false,
            scriptDiskCacheDelayMs = 10000,
            networkBufferCacheSize = 16384,
            jsCompactOnUserInactiveDelayMs = 15000,
            diskCacheMaxChunksMemoryKb = 8192,
            diskCacheMaxPriorityChunksMemoryKb = 8192,
            diskCacheMetadataMemoryLimitKb = 512,
            keepWebProcessesAlive = 0,
            imageSurfaceCacheMinExpirationMs = 20000,
            imageSurfaceCacheDiscardFactor = 2,
            backgroundTimeoutThrottlingDelayMs = 5000,
            suspendBackgroundVideoDelayMs = 5000,
            jsGcAllocationThresholdMb = 16,
            scriptDelazificationStrategy = 0,
            httpMaxConnections = 96,
            speculativeParallelLimit = 0,
            httpMaxPersistentConnectionsPerServer = 6,
            dnsCacheExpirationGracePeriodSeconds = 1800,
            jsGcBalancedHeapLimits = true,
            jsGcIncrementalSliceMs = 5,
            jsGcMallocThresholdBaseMb = 24,
            jsGcHighFrequencySmallHeapGrowth = 200,
            jsGcLowFrequencyHeapGrowth = 125,
            jsNurseryEagerCollectionThresholdKb = 192,
            skiaFontCacheSizeMb = 3,
            imageSharedUnmapMinExpirationMs = 25000,
            mediaMemoryCachesCombinedLimitKb = 32768,
            mediaCacheReadaheadLimitSec = 30,
            mediaCacheResumeThresholdSec = 15,
            minBackgroundTimeoutMs = 1500,
            processPriorityBackgroundGracePeriodMs = 1500,
        )

        internal val MODERN_HIGH_RAM_TUNING = EngineTuningProfile(
            domIpcProcessCount = 4,
            memoryCacheCapacityKb = 65536,
            imageSurfaceCacheMaxKb = 131072,
            mediaMemoryCacheMaxKb = 32768,
            webRenderOptimizedShaders = true,
            webRenderMaxPartialPresentRects = 1,
            webRenderAllowPartialPresentBufferAge = true,
            backdropFilterEnabled = true,
            scrollDrivenAnimationsEnabled = true,
            diskCacheSmartSizeEnabled = true,
            diskCacheCapacityKb = 256000,
            memoryCacheMaxEntrySizeKb = 5120,
            imageDecodeBytesAtATime = 65536,
            jsBytecodeCacheStrategy = 1,
            dnsCacheEntries = 2000,
            dnsCacheExpirationSeconds = 300,
            webRenderPrecacheShaders = true,
            initialPaintDelayMs = 5,
            webContentIsolationStrategy = GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING,
            processPrelaunchEnabled = true,
            jsGcParallelMarking = true,
            jsGcParallelMarkingThresholdMb = 8,
            jsGcMaxParallelMarkingThreads = 2,
            jsNurseryMinKb = 1024,
            jsNurseryMaxKb = 131072,
            styloThreads = -1,
            canvasAcceleratedCacheSizeMb = 256,
            canvasAcceleratedCacheItems = 8192,
            jsSelfHostedCache = true,
            jsBaselineOffthreadStrategy = 3,
            bfcacheMaxTotalViewers = 5,
            scriptNavigationCacheEnabled = true,
            scriptSpeculateAsyncEnabled = true,
            scriptSpeculateNonParserInsertedEnabled = true,
            scriptDiskCacheDelayMs = 4000,
            networkBufferCacheSize = 32768,
            jsCompactOnUserInactiveDelayMs = 60000,
            diskCacheMaxChunksMemoryKb = 32768,
            diskCacheMaxPriorityChunksMemoryKb = 32768,
            diskCacheMetadataMemoryLimitKb = 1024,
            keepWebProcessesAlive = 1,
            imageSurfaceCacheMinExpirationMs = 60000,
            imageSurfaceCacheDiscardFactor = 2,
            backgroundTimeoutThrottlingDelayMs = 10000,
            suspendBackgroundVideoDelayMs = 5000,
            jsGcAllocationThresholdMb = 27,
            scriptDelazificationStrategy = 255,
            httpMaxConnections = 128,
            speculativeParallelLimit = 12,
            httpMaxPersistentConnectionsPerServer = 8,
            dnsCacheExpirationGracePeriodSeconds = 1800,
            jsGcBalancedHeapLimits = false,
            jsGcIncrementalSliceMs = 4,
            jsGcMallocThresholdBaseMb = 38,
            jsGcHighFrequencySmallHeapGrowth = 300,
            jsGcLowFrequencyHeapGrowth = 150,
            jsNurseryEagerCollectionThresholdKb = 512,
            skiaFontCacheSizeMb = 8,
            imageSharedUnmapMinExpirationMs = 60000,
            mediaMemoryCachesCombinedLimitKb = 131072,
            mediaCacheReadaheadLimitSec = 60,
            mediaCacheResumeThresholdSec = 30,
            minBackgroundTimeoutMs = 1000,
            processPriorityBackgroundGracePeriodMs = 3000,
        )

        internal val BALANCED_TUNING = EngineTuningProfile(
            domIpcProcessCount = 2,
            memoryCacheCapacityKb = 32768,
            imageSurfaceCacheMaxKb = 65536,
            mediaMemoryCacheMaxKb = 16384,
            webRenderOptimizedShaders = true,
            webRenderMaxPartialPresentRects = 1,
            webRenderAllowPartialPresentBufferAge = true,
            backdropFilterEnabled = true,
            scrollDrivenAnimationsEnabled = false,
            diskCacheSmartSizeEnabled = true,
            diskCacheCapacityKb = 128000,
            memoryCacheMaxEntrySizeKb = 4096,
            imageDecodeBytesAtATime = 32768,
            jsBytecodeCacheStrategy = 1,
            dnsCacheEntries = 1800,
            dnsCacheExpirationSeconds = 300,
            webRenderPrecacheShaders = false,
            initialPaintDelayMs = 5,
            webContentIsolationStrategy = GeckoRuntimeSettings.STRATEGY_ISOLATE_HIGH_VALUE,
            processPrelaunchEnabled = true,
            jsGcParallelMarking = false,
            jsGcParallelMarkingThresholdMb = 16,
            jsGcMaxParallelMarkingThreads = 2,
            jsNurseryMinKb = 512,
            jsNurseryMaxKb = 32768,
            styloThreads = -1,
            canvasAcceleratedCacheSizeMb = 128,
            canvasAcceleratedCacheItems = 4096,
            bfcacheMaxTotalViewers = 3,
            scriptNavigationCacheEnabled = true,
            scriptSpeculateAsyncEnabled = true,
            scriptSpeculateNonParserInsertedEnabled = true,
            scriptDiskCacheDelayMs = 6000,
            networkBufferCacheSize = 16384,
            jsCompactOnUserInactiveDelayMs = 30000,
            diskCacheMaxChunksMemoryKb = 16384,
            diskCacheMaxPriorityChunksMemoryKb = 16384,
            diskCacheMetadataMemoryLimitKb = 1024,
            keepWebProcessesAlive = 1,
            imageSurfaceCacheMinExpirationMs = 30000,
            imageSurfaceCacheDiscardFactor = 2,
            backgroundTimeoutThrottlingDelayMs = 10000,
            suspendBackgroundVideoDelayMs = 5000,
            jsGcAllocationThresholdMb = 24,
            scriptDelazificationStrategy = 255,
            httpMaxConnections = 128,
            speculativeParallelLimit = 6,
            httpMaxPersistentConnectionsPerServer = 6,
            dnsCacheExpirationGracePeriodSeconds = 1800,
            jsGcBalancedHeapLimits = false,
            jsGcIncrementalSliceMs = 5,
            jsGcMallocThresholdBaseMb = 32,
            jsGcHighFrequencySmallHeapGrowth = 250,
            jsGcLowFrequencyHeapGrowth = 140,
            jsNurseryEagerCollectionThresholdKb = 256,
            skiaFontCacheSizeMb = 5,
            imageSharedUnmapMinExpirationMs = 45000,
            mediaMemoryCachesCombinedLimitKb = 65536,
            mediaCacheReadaheadLimitSec = 45,
            mediaCacheResumeThresholdSec = 25,
            minBackgroundTimeoutMs = 1000,
            processPriorityBackgroundGracePeriodMs = 2500,
        )

        internal fun shouldWarmUpOnUrlTap(
            totalMemBytes: Long,
            isLowRamDevice: Boolean,
        ): Boolean = !isLowRamDevice && totalMemBytes > SessionPool.LOW_RAM_THRESHOLD_BYTES

        internal fun computeEngineTuningProfile(
            sdkInt: Int,
            totalMemBytes: Long,
            isLowRamDevice: Boolean,
            targetAbi: String,
        ): EngineTuningProfile {
            if (totalMemBytes in 1L..SessionPool.ULTRA_LOW_RAM_THRESHOLD_BYTES) {
                return ULTRA_LOW_RAM_TUNING
            }
            return if (
                sdkInt >= Build.VERSION_CODES.P &&
                !isLowRamDevice &&
                totalMemBytes > SessionPool.LOW_RAM_THRESHOLD_BYTES &&
                targetAbi == "arm64-v8a"
            ) {
                MODERN_HIGH_RAM_TUNING
            } else {
                LEGACY_LOW_RAM_TUNING
            }
        }

        internal fun computeEffectiveTuningProfile(
            performanceMode: String,
            sdkInt: Int,
            totalMemBytes: Long,
            isLowRamDevice: Boolean,
            targetAbi: String,
        ): EngineTuningProfile = when (CorsacPreferences.normalizeEnginePerformanceMode(performanceMode)) {
            CorsacPreferences.PERF_MODE_MAX_SPEED -> MODERN_HIGH_RAM_TUNING
            CorsacPreferences.PERF_MODE_BALANCED -> BALANCED_TUNING
            CorsacPreferences.PERF_MODE_ULTRA_LOW_MEMORY -> ULTRA_LOW_RAM_TUNING
            CorsacPreferences.PERF_MODE_LOW_MEMORY -> {
                if (totalMemBytes in 1L..SessionPool.ULTRA_LOW_RAM_THRESHOLD_BYTES) {
                    ULTRA_LOW_RAM_TUNING
                } else {
                    LEGACY_LOW_RAM_TUNING
                }
            }
            else -> computeEngineTuningProfile(sdkInt, totalMemBytes, isLowRamDevice, targetAbi)
        }

        internal fun resolveDeviceTuningProfile(
            context: Context,
            performanceMode: String = CorsacPreferences.PERF_MODE_AUTO,
        ): EngineTuningProfile {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return computeEffectiveTuningProfile(
                    performanceMode = performanceMode,
                    sdkInt = Build.VERSION.SDK_INT,
                    totalMemBytes = 0L,
                    isLowRamDevice = true,
                    targetAbi = BuildConfig.TARGET_ABI,
                )
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            return computeEffectiveTuningProfile(
                performanceMode = performanceMode,
                sdkInt = Build.VERSION.SDK_INT,
                totalMemBytes = memInfo.totalMem,
                isLowRamDevice = am.isLowRamDevice,
                targetAbi = BuildConfig.TARGET_ABI,
            )
        }

        // Single space-delimited string: ContentBlocking.listsToPref rejects commas while
        // URLQueryStrippingListService splits privacy.query_stripping.strip_list on spaces.
        internal const val DEFAULT_QUERY_STRIP_LIST =
            "fbclid gclid dclid gbraid wbraid msclkid yclid mc_eid oly_enc_id oly_anon_id " +
                "_hsenc _hsmi mkt_tok igshid twclid ttclid utm_source utm_medium utm_campaign " +
                "utm_term utm_content utm_id vero_id s_cid wickedid rb_clickid"

        // Gecko esr153 attaches kBaselineSystemCSP to Android about:config (config.xhtml),
        // blocking its inline onload/onclick handlers unless baseline CSP is disabled.
        internal fun mapWebRtcPolicy(policy: String): WebRtcPrefs = when (policy) {
            CorsacPreferences.WEBRTC_DISABLED -> WebRtcPrefs(
                enabled = false,
                defaultAddressOnly = true,
                proxyOnly = true,
                proxyOnlyIfBehindProxy = true,
            )
            CorsacPreferences.WEBRTC_NO_NON_PROXIED_UDP -> WebRtcPrefs(
                enabled = true,
                defaultAddressOnly = true,
                proxyOnly = false,
                proxyOnlyIfBehindProxy = true,
            )
            else -> WebRtcPrefs(
                enabled = true,
                defaultAddressOnly = false,
                proxyOnly = false,
                proxyOnlyIfBehindProxy = false,
            )
        }

        internal fun mapRefererTrimmingPolicy(policy: String): Int = when (policy) {
            CorsacPreferences.REFERER_STRIP_QUERY -> 1
            CorsacPreferences.REFERER_ORIGIN_ONLY -> 2
            else -> 0
        }

        internal fun mapImageLoadingPolicy(policy: String): Int = when (policy) {
            CorsacPreferences.IMAGES_BLOCK_ALL -> 2
            CorsacPreferences.IMAGES_FIRST_PARTY -> 3
            else -> 1
        }

        internal fun buildLiveWebRtcPrefs(policy: String): List<LiveGeckoPref> {
            val webrtc = mapWebRtcPolicy(policy)
            return listOf(
                LiveGeckoPref.BoolPref("media.peerconnection.enabled", webrtc.enabled),
                LiveGeckoPref.BoolPref("media.peerconnection.ice.default_address_only", webrtc.defaultAddressOnly),
                LiveGeckoPref.BoolPref("media.peerconnection.ice.proxy_only", webrtc.proxyOnly),
                LiveGeckoPref.BoolPref(
                    "media.peerconnection.ice.proxy_only_if_behind_proxy",
                    webrtc.proxyOnlyIfBehindProxy,
                ),
            )
        }

        internal fun buildLiveProxyPrefs(proxyConfig: ProxyConfig): List<LiveGeckoPref> {
            val endpoint = proxyConfig.effectiveEndpoint()
            val bypass = proxyConfig.effectiveBypassList()
            return if (endpoint != null &&
                (proxyConfig.mode == ProxyConfig.MODE_ORBOT || proxyConfig.mode == ProxyConfig.MODE_SOCKS5)
            ) {
                val (host, port) = endpoint
                listOf(
                    LiveGeckoPref.IntPref("network.proxy.type", 1),
                    LiveGeckoPref.StringPref("network.proxy.socks", host),
                    LiveGeckoPref.IntPref("network.proxy.socks_port", port),
                    LiveGeckoPref.IntPref("network.proxy.socks_version", 5),
                    LiveGeckoPref.BoolPref("network.proxy.socks_remote_dns", true),
                    LiveGeckoPref.BoolPref("network.proxy.socks5_remote_dns", true),
                    LiveGeckoPref.StringPref("network.proxy.http", ""),
                    LiveGeckoPref.IntPref("network.proxy.http_port", 0),
                    LiveGeckoPref.StringPref("network.proxy.ssl", ""),
                    LiveGeckoPref.IntPref("network.proxy.ssl_port", 0),
                    LiveGeckoPref.StringPref("network.proxy.no_proxies_on", bypass),
                )
            } else if (endpoint != null && proxyConfig.mode == ProxyConfig.MODE_HTTP) {
                val (host, port) = endpoint
                listOf(
                    LiveGeckoPref.IntPref("network.proxy.type", 1),
                    LiveGeckoPref.StringPref("network.proxy.http", host),
                    LiveGeckoPref.IntPref("network.proxy.http_port", port),
                    LiveGeckoPref.StringPref("network.proxy.ssl", host),
                    LiveGeckoPref.IntPref("network.proxy.ssl_port", port),
                    LiveGeckoPref.StringPref("network.proxy.socks", ""),
                    LiveGeckoPref.IntPref("network.proxy.socks_port", 0),
                    LiveGeckoPref.BoolPref("network.proxy.socks_remote_dns", false),
                    LiveGeckoPref.BoolPref("network.proxy.socks5_remote_dns", false),
                    LiveGeckoPref.StringPref("network.proxy.no_proxies_on", bypass),
                )
            } else {
                listOf(
                    LiveGeckoPref.IntPref("network.proxy.type", 5),
                    LiveGeckoPref.StringPref("network.proxy.socks", ""),
                    LiveGeckoPref.IntPref("network.proxy.socks_port", 0),
                    LiveGeckoPref.StringPref("network.proxy.http", ""),
                    LiveGeckoPref.IntPref("network.proxy.http_port", 0),
                    LiveGeckoPref.StringPref("network.proxy.ssl", ""),
                    LiveGeckoPref.IntPref("network.proxy.ssl_port", 0),
                    LiveGeckoPref.BoolPref("network.proxy.socks_remote_dns", true),
                    LiveGeckoPref.BoolPref("network.proxy.socks5_remote_dns", true),
                    LiveGeckoPref.StringPref("network.proxy.no_proxies_on", ""),
                )
            }
        }

        internal fun buildLiveCookieBannerPrefs(mode: String): List<LiveGeckoPref> {
            val value = mapCookieBannerMode(mode)
            val enableGlobalRules = value != ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
            return listOf(
                LiveGeckoPref.IntPref("cookiebanners.service.mode", value),
                LiveGeckoPref.IntPref("cookiebanners.service.mode.privateBrowsing", value),
                LiveGeckoPref.BoolPref("cookiebanners.service.enableGlobalRules", enableGlobalRules),
                LiveGeckoPref.BoolPref("cookiebanners.service.enableGlobalRules.subFrames", enableGlobalRules),
            )
        }

        internal fun buildLiveVisualEffectsPrefs(
            tuning: EngineTuningProfile,
            reduceVisualEffects: Boolean,
        ): List<LiveGeckoPref> = listOf(
            LiveGeckoPref.BoolPref(
                "layout.css.backdrop-filter.enabled",
                tuning.backdropFilterEnabled && !reduceVisualEffects,
            ),
            LiveGeckoPref.BoolPref(
                "layout.css.scroll-driven-animations.enabled",
                tuning.scrollDrivenAnimationsEnabled && !reduceVisualEffects,
            ),
        )

        internal fun buildLivePrefsForKey(
            key: String,
            prefs: CorsacPreferences,
            context: Context,
            hasHardwareAv1Decoder: Boolean? = null,
        ): List<LiveGeckoPref> = when (key) {
            CorsacPreferences.KEY_SEND_DNT -> listOf(
                LiveGeckoPref.BoolPref("privacy.donottrackheader.enabled", prefs.sendDoNotTrackEnabled),
            )
            CorsacPreferences.KEY_WEBRTC_POLICY -> buildLiveWebRtcPrefs(prefs.webrtcPolicy)
            CorsacPreferences.KEY_REFERER_TRIMMING -> listOf(
                LiveGeckoPref.IntPref(
                    "network.http.referer.XOriginTrimmingPolicy",
                    mapRefererTrimmingPolicy(prefs.refererTrimmingPolicy),
                ),
            )
            CorsacPreferences.KEY_BLOCK_WEB_FONTS -> listOf(
                LiveGeckoPref.BoolPref("gfx.downloadable_fonts.enabled", !prefs.blockWebFontsEnabled),
            )
            CorsacPreferences.KEY_IMAGE_LOADING_POLICY -> listOf(
                LiveGeckoPref.IntPref(
                    "permissions.default.image",
                    mapImageLoadingPolicy(prefs.imageLoadingPolicy),
                ),
            )
            CorsacPreferences.KEY_AV1_VIDEO_CODEC -> {
                val hasHardwareAv1 = hasHardwareAv1Decoder
                    ?: MediaCodecCapabilityDetector.getInMemoryCached()?.hasHardwareAv1Decoder
                    ?: MediaCodecCapabilityDetector.detectOrLoad(context).hasHardwareAv1Decoder
                listOf(
                    LiveGeckoPref.BoolPref(
                        "media.av1.enabled",
                        MediaCodecCapabilityDetector.resolveAv1Enabled(
                            policy = prefs.av1VideoCodecPolicy,
                            hasHardwareAv1Decoder = hasHardwareAv1,
                        ),
                    ),
                )
            }
            CorsacPreferences.KEY_REDUCE_VISUAL_EFFECTS -> buildLiveVisualEffectsPrefs(
                tuning = resolveDeviceTuningProfile(context, prefs.enginePerformanceMode),
                reduceVisualEffects = prefs.reduceVisualEffectsEnabled,
            )
            CorsacPreferences.KEY_PROXY_MODE,
            CorsacPreferences.KEY_PROXY_HOST,
            CorsacPreferences.KEY_PROXY_PORT,
            CorsacPreferences.KEY_PROXY_NO_PROXY,
            -> buildLiveProxyPrefs(prefs.proxyConfig)
            CorsacPreferences.KEY_COOKIE_BANNER_MODE -> buildLiveCookieBannerPrefs(prefs.cookieBannerMode)
            else -> emptyList()
        }

        internal fun buildAllLivePrivacyPrefs(prefs: CorsacPreferences): List<LiveGeckoPref> = buildList {
            add(LiveGeckoPref.BoolPref("privacy.donottrackheader.enabled", prefs.sendDoNotTrackEnabled))
            addAll(buildLiveWebRtcPrefs(prefs.webrtcPolicy))
            add(
                LiveGeckoPref.IntPref(
                    "network.http.referer.XOriginTrimmingPolicy",
                    mapRefererTrimmingPolicy(prefs.refererTrimmingPolicy),
                ),
            )
            addAll(buildLiveCookieBannerPrefs(prefs.cookieBannerMode))
            addAll(buildLiveProxyPrefs(prefs.proxyConfig))
        }

        internal fun buildRuntimeConfigYaml(
            sendDoNotTrack: Boolean,
            resistFingerprinting: Boolean = false,
            webrtcPolicy: String = CorsacPreferences.WEBRTC_ENABLED,
            refererTrimmingPolicy: String = CorsacPreferences.REFERER_FULL,
            tuning: EngineTuningProfile = LEGACY_LOW_RAM_TUNING,
            blockWebFonts: Boolean = false,
            imageLoadingPolicy: String = CorsacPreferences.IMAGES_ALLOW_ALL,
            reduceVisualEffects: Boolean = false,
            hardenedJsNoJit: Boolean = false,
            proxyConfig: ProxyConfig = ProxyConfig.DIRECT,
            gpuProfile: GpuProfile = GpuProfile.MODERN_GPU,
            graphicsCompatibilityMode: String = CorsacPreferences.GRAPHICS_MODE_AUTO,
            hasHardwareAv1Decoder: Boolean = false,
            av1VideoCodecPolicy: String = CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
            cookieBannerMode: String = CorsacPreferences.COOKIE_BANNER_OFF,
            privateOnly: Boolean = false,
            clearDataOnQuit: Boolean = false,
        ): String {
            val webrtc = mapWebRtcPolicy(webrtcPolicy)
            val refererTrim = mapRefererTrimmingPolicy(refererTrimmingPolicy)
            val imageDefault = mapImageLoadingPolicy(imageLoadingPolicy)
            val enableBackdropFilter = tuning.backdropFilterEnabled && !reduceVisualEffects
            val enableScrollDrivenAnimations = tuning.scrollDrivenAnimationsEnabled && !reduceVisualEffects
            val enableJit = !hardenedJsNoJit
            val effectiveSpeculativeParallelLimit =
                if (privateOnly || resistFingerprinting || proxyConfig.mode != ProxyConfig.MODE_SYSTEM) {
                    0
                } else {
                    tuning.speculativeParallelLimit
                }
            val sslTokensCachePersistence = !privateOnly && !resistFingerprinting && !clearDataOnQuit
            val enableAv1 = MediaCodecCapabilityDetector.resolveAv1Enabled(
                policy = av1VideoCodecPolicy,
                hasHardwareAv1Decoder = hasHardwareAv1Decoder,
            )
            val cookieBannerModeValue = mapCookieBannerMode(cookieBannerMode)
            val cookieBannerGlobalRules =
                cookieBannerModeValue != ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
            val gpuPolicy = GpuCompatibilityDetector.resolvePolicy(
                profile = gpuProfile,
                tuning = tuning,
                graphicsMode = graphicsCompatibilityMode,
            )
            val proxyBlock = buildProxyYamlBlock(proxyConfig)
            val webRenderModeLine = when {
                gpuPolicy.forceHardwareWebRender ->
                    "  gfx.webrender.all: true\n  gfx.webrender.software: false\n"
                gpuPolicy.forceSoftwareWebRender ->
                    "  gfx.webrender.software: true\n"
                else -> ""
            }
            val programBinaryDiskLine = if (gpuPolicy.disableProgramBinaryDisk) {
                "  gfx.webrender.program-binary-disk: false\n"
            } else {
                ""
            }
            return "prefs:\n" +
                "  security.chrome_baseline_csp.enabled: false\n" +
                "  pdfjs.disabled: false\n" +
                "  dom.ipc.processCount: ${tuning.domIpcProcessCount}\n" +
                "  dom.ipc.processPrelaunch.enabled: ${tuning.processPrelaunchEnabled}\n" +
                "  dom.ipc.keepProcessesAlive.web: ${tuning.keepWebProcessesAlive}\n" +
                "  fission.webContentIsolationStrategy: ${tuning.webContentIsolationStrategy}\n" +
                "  browser.cache.disk.smart_size.enabled: ${tuning.diskCacheSmartSizeEnabled}\n" +
                "  browser.cache.disk.capacity: ${tuning.diskCacheCapacityKb}\n" +
                "  browser.cache.disk.max_chunks_memory_usage: ${tuning.diskCacheMaxChunksMemoryKb}\n" +
                "  browser.cache.disk.max_priority_chunks_memory_usage: ${tuning.diskCacheMaxPriorityChunksMemoryKb}\n" +
                "  browser.cache.disk.metadata_memory_limit: ${tuning.diskCacheMetadataMemoryLimitKb}\n" +
                "  browser.cache.memory.capacity: ${tuning.memoryCacheCapacityKb}\n" +
                "  browser.cache.memory.max_entry_size: ${tuning.memoryCacheMaxEntrySizeKb}\n" +
                "  image.mem.decode_bytes_at_a_time: ${tuning.imageDecodeBytesAtATime}\n" +
                "  image.mem.surfacecache.max_size_kb: ${tuning.imageSurfaceCacheMaxKb}\n" +
                "  image.mem.surfacecache.min_expiration_ms: ${tuning.imageSurfaceCacheMinExpirationMs}\n" +
                "  image.mem.surfacecache.discard_factor: ${tuning.imageSurfaceCacheDiscardFactor}\n" +
                "  image.mem.shared.unmap.min_expiration_ms: ${tuning.imageSharedUnmapMinExpirationMs}\n" +
                "  media.memory_cache_max_size: ${tuning.mediaMemoryCacheMaxKb}\n" +
                "  media.memory_caches_combined_limit_kb: ${tuning.mediaMemoryCachesCombinedLimitKb}\n" +
                "  media.cache_readahead_limit: ${tuning.mediaCacheReadaheadLimitSec}\n" +
                "  media.cache_resume_threshold: ${tuning.mediaCacheResumeThresholdSec}\n" +
                "  media.suspend-bkgnd-video.enabled: true\n" +
                "  media.suspend-bkgnd-video.delay-ms: ${tuning.suspendBackgroundVideoDelayMs}\n" +
                "  media.av1.enabled: $enableAv1\n" +
                "  browser.sessionhistory.max_total_viewers: ${tuning.bfcacheMaxTotalViewers}\n" +
                "  dom.timeout.throttling_delay: ${tuning.backgroundTimeoutThrottlingDelayMs}\n" +
                "  dom.min_background_timeout_value: ${tuning.minBackgroundTimeoutMs}\n" +
                "  dom.ipc.processPriorityManager.backgroundGracePeriodMS: ${tuning.processPriorityBackgroundGracePeriodMs}\n" +
                "  dom.script_loader.bytecode_cache.enabled: true\n" +
                "  dom.script_loader.bytecode_cache.strategy: ${tuning.jsBytecodeCacheStrategy}\n" +
                "  dom.script_loader.delazification.strategy: ${tuning.scriptDelazificationStrategy}\n" +
                "  dom.script_loader.experimental.navigation_cache: ${tuning.scriptNavigationCacheEnabled}\n" +
                "  dom.script_loader.experimental.navigation_cache.check_memory_pressure: true\n" +
                "  dom.script_loader.external_scripts.speculate_async.enabled: ${tuning.scriptSpeculateAsyncEnabled}\n" +
                "  dom.script_loader.external_scripts.speculate_non_parser_inserted.enabled: ${tuning.scriptSpeculateNonParserInsertedEnabled}\n" +
                "  dom.script_loader.disk_cache_delay_ms: ${tuning.scriptDiskCacheDelayMs}\n" +
                "  network.buffer.cache.size: ${tuning.networkBufferCacheSize}\n" +
                "  network.http.max-connections: ${tuning.httpMaxConnections}\n" +
                "  network.http.max-persistent-connections-per-server: ${tuning.httpMaxPersistentConnectionsPerServer}\n" +
                "  network.http.speculative-parallel-limit: $effectiveSpeculativeParallelLimit\n" +
                "  network.dnsCacheEntries: ${tuning.dnsCacheEntries}\n" +
                "  network.dnsCacheExpiration: ${tuning.dnsCacheExpirationSeconds}\n" +
                "  network.dnsCacheExpirationGracePeriod: ${tuning.dnsCacheExpirationGracePeriodSeconds}\n" +
                "  network.ssl_tokens_cache_persistence: $sslTokensCachePersistence\n" +
                "  layout.css.backdrop-filter.enabled: $enableBackdropFilter\n" +
                "  layout.css.scroll-driven-animations.enabled: $enableScrollDrivenAnimations\n" +
                "  network.http.http3.enable: true\n" +
                "  network.http.http3.enable_0rtt: true\n" +
                "  network.http.http3.slow_start_algorithm: 1\n" +
                "  network.http.http3.retry_different_ip_family: true\n" +
                "  network.early-hints.enabled: true\n" +
                webRenderModeLine +
                programBinaryDiskLine +
                "  gfx.webrender.use-optimized-shaders: ${gpuPolicy.webRenderOptimizedShaders}\n" +
                "  gfx.webrender.precache-shaders: ${gpuPolicy.webRenderPrecacheShaders}\n" +
                "  gfx.webrender.max-partial-present-rects: ${gpuPolicy.webRenderMaxPartialPresentRects}\n" +
                "  gfx.webrender.allow-partial-present-buffer-age: ${gpuPolicy.webRenderAllowPartialPresentBufferAge}\n" +
                "  gfx.webrender.pbo-uploads: ${gpuPolicy.webRenderPboUploads}\n" +
                "  gfx.content.skia-font-cache-size: ${tuning.skiaFontCacheSizeMb}\n" +
                "  nglayout.initialpaint.delay: ${tuning.initialPaintDelayMs}\n" +
                "  nglayout.initialpaint.delay_in_oopif: ${tuning.initialPaintDelayMs}\n" +
                "  apz.overscroll.enabled: true\n" +
                "  gfx.downloadable_fonts.enabled: ${!blockWebFonts}\n" +
                "  permissions.default.image: $imageDefault\n" +
                "  javascript.options.ion: $enableJit\n" +
                "  javascript.options.baselinejit: $enableJit\n" +
                "  javascript.options.blinterp: $enableJit\n" +
                "  javascript.options.wasm: $enableJit\n" +
                "  javascript.options.spectre.disable_for_isolated_content: $enableJit\n" +
                "  javascript.options.experimental.self_hosted_cache: ${enableJit && tuning.jsSelfHostedCache}\n" +
                "  javascript.options.baselinejit.offthread_compilation_strategy: ${if (enableJit) tuning.jsBaselineOffthreadStrategy else 0}\n" +
                "  javascript.options.mem.gc_parallel_marking: ${tuning.jsGcParallelMarking}\n" +
                "  javascript.options.mem.gc_parallel_marking_threshold_mb: ${tuning.jsGcParallelMarkingThresholdMb}\n" +
                "  javascript.options.mem.gc_max_parallel_marking_threads: ${tuning.jsGcMaxParallelMarkingThreads}\n" +
                "  javascript.options.mem.gc_balanced_heap_limits: ${tuning.jsGcBalancedHeapLimits}\n" +
                "  javascript.options.mem.gc_incremental_slice_ms: ${tuning.jsGcIncrementalSliceMs}\n" +
                "  javascript.options.mem.gc_malloc_threshold_base_mb: ${tuning.jsGcMallocThresholdBaseMb}\n" +
                "  javascript.options.mem.gc_high_frequency_small_heap_growth: ${tuning.jsGcHighFrequencySmallHeapGrowth}\n" +
                "  javascript.options.mem.gc_low_frequency_heap_growth: ${tuning.jsGcLowFrequencyHeapGrowth}\n" +
                "  javascript.options.mem.nursery_eager_collection_threshold_kb: ${tuning.jsNurseryEagerCollectionThresholdKb}\n" +
                "  javascript.options.mem.nursery.min_kb: ${tuning.jsNurseryMinKb}\n" +
                "  javascript.options.mem.nursery.max_kb: ${tuning.jsNurseryMaxKb}\n" +
                "  javascript.options.mem.gc_allocation_threshold_mb: ${tuning.jsGcAllocationThresholdMb}\n" +
                "  javascript.options.compact_on_user_inactive_delay: ${tuning.jsCompactOnUserInactiveDelayMs}\n" +
                "  layout.css.stylo-threads: ${tuning.styloThreads}\n" +
                "  gfx.canvas.accelerated: ${gpuPolicy.canvasAccelerated}\n" +
                "  gfx.canvas.accelerated.async-present: ${gpuPolicy.canvasAcceleratedAsyncPresent}\n" +
                "  gfx.canvas.accelerated.cache-size: ${tuning.canvasAcceleratedCacheSizeMb}\n" +
                "  gfx.canvas.accelerated.cache-items: ${tuning.canvasAcceleratedCacheItems}\n" +
                proxyBlock +
                "  security.webauth.webauthn: false\n" +
                "  security.webauth.webauthn_enable_android_fido2: false\n" +
                "  security.webauth.webauthn_enable_android_fido2.residentkey: false\n" +
                "  security.webauth.enable_conditional_mediation: false\n" +
                "  browser.safebrowsing.downloads.remote.enabled: false\n" +
                "  media.peerconnection.enabled: ${webrtc.enabled}\n" +
                "  media.peerconnection.ice.default_address_only: ${webrtc.defaultAddressOnly}\n" +
                "  media.peerconnection.ice.proxy_only: ${webrtc.proxyOnly}\n" +
                "  media.peerconnection.ice.proxy_only_if_behind_proxy: ${webrtc.proxyOnlyIfBehindProxy}\n" +
                "  network.http.referer.XOriginTrimmingPolicy: $refererTrim\n" +
                "  privacy.donottrackheader.enabled: $sendDoNotTrack\n" +
                "  privacy.resistFingerprinting: $resistFingerprinting\n" +
                "  cookiebanners.service.mode: $cookieBannerModeValue\n" +
                "  cookiebanners.service.mode.privateBrowsing: $cookieBannerModeValue\n" +
                "  cookiebanners.service.enableGlobalRules: $cookieBannerGlobalRules\n" +
                "  cookiebanners.service.enableGlobalRules.subFrames: $cookieBannerGlobalRules\n"
        }

        private fun buildProxyYamlBlock(proxyConfig: ProxyConfig): String {
            val endpoint = proxyConfig.effectiveEndpoint()
            val bypass = proxyConfig.effectiveBypassList()
            return if (endpoint != null && (proxyConfig.mode == ProxyConfig.MODE_ORBOT || proxyConfig.mode == ProxyConfig.MODE_SOCKS5)) {
                val (host, port) = endpoint
                "  network.proxy.type: 1\n" +
                    "  network.proxy.socks: \"$host\"\n" +
                    "  network.proxy.socks_port: $port\n" +
                    "  network.proxy.socks_version: 5\n" +
                    "  network.proxy.socks_remote_dns: true\n" +
                    "  network.proxy.socks5_remote_dns: true\n" +
                    "  network.proxy.http: \"\"\n" +
                    "  network.proxy.http_port: 0\n" +
                    "  network.proxy.ssl: \"\"\n" +
                    "  network.proxy.ssl_port: 0\n" +
                    "  network.proxy.no_proxies_on: \"$bypass\"\n"
            } else if (endpoint != null && proxyConfig.mode == ProxyConfig.MODE_HTTP) {
                val (host, port) = endpoint
                "  network.proxy.type: 1\n" +
                    "  network.proxy.http: \"$host\"\n" +
                    "  network.proxy.http_port: $port\n" +
                    "  network.proxy.ssl: \"$host\"\n" +
                    "  network.proxy.ssl_port: $port\n" +
                    "  network.proxy.socks: \"\"\n" +
                    "  network.proxy.socks_port: 0\n" +
                    "  network.proxy.socks_remote_dns: false\n" +
                    "  network.proxy.socks5_remote_dns: false\n" +
                    "  network.proxy.no_proxies_on: \"$bypass\"\n"
            } else {
                "  network.proxy.type: 5\n" +
                    "  network.proxy.socks: \"\"\n" +
                    "  network.proxy.socks_port: 0\n" +
                    "  network.proxy.http: \"\"\n" +
                    "  network.proxy.http_port: 0\n" +
                    "  network.proxy.ssl: \"\"\n" +
                    "  network.proxy.ssl_port: 0\n" +
                    "  network.proxy.socks_remote_dns: true\n" +
                    "  network.proxy.socks5_remote_dns: true\n" +
                    "  network.proxy.no_proxies_on: \"\"\n"
            }
        }

        // Matches Firefox Android ETP presets; omits AntiTracking.CONTENT (content-track-digest256)
        // which blocks third-party CDN/WebGL2 assets on Strict.
        const val ANTI_TRACKING_STANDARD =
            ContentBlocking.AntiTracking.DEFAULT or
                ContentBlocking.AntiTracking.STP or
                ContentBlocking.AntiTracking.CRYPTOMINING or
                ContentBlocking.AntiTracking.FINGERPRINTING

        const val ANTI_TRACKING_STRICT =
            ANTI_TRACKING_STANDARD or ContentBlocking.AntiTracking.EMAIL

        fun mapTrackingProtectionConfig(level: String): TrackingProtectionConfig = when (level) {
            CorsacPreferences.TRACKING_OFF -> TrackingProtectionConfig(
                etpLevel = ContentBlocking.EtpLevel.NONE,
                etpCategory = ContentBlocking.EtpCategory.CUSTOM,
                antiTracking = ContentBlocking.AntiTracking.NONE,
                strictSocialTrackingProtection = false,
                cookiePurging = false,
            )
            CorsacPreferences.TRACKING_STRICT -> TrackingProtectionConfig(
                etpLevel = ContentBlocking.EtpLevel.STRICT,
                etpCategory = ContentBlocking.EtpCategory.STRICT,
                antiTracking = ANTI_TRACKING_STRICT,
                strictSocialTrackingProtection = true,
                cookiePurging = true,
            )
            else -> TrackingProtectionConfig(
                etpLevel = ContentBlocking.EtpLevel.DEFAULT,
                etpCategory = ContentBlocking.EtpCategory.STANDARD,
                antiTracking = ANTI_TRACKING_STANDARD,
                strictSocialTrackingProtection = false,
                cookiePurging = false,
            )
        }

        fun mapTrackingProtection(level: String): Pair<Int, Int> {
            val tp = mapTrackingProtectionConfig(level)
            return tp.etpLevel to tp.antiTracking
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

        fun mapCookieBannerMode(mode: String): Int = when (mode) {
            CorsacPreferences.COOKIE_BANNER_REJECT ->
                ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT
            CorsacPreferences.COOKIE_BANNER_REJECT_OR_ACCEPT ->
                ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT_OR_ACCEPT
            else ->
                ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
        }

        fun mapHttpsOnlyMode(mode: String): Int = when (mode) {
            CorsacPreferences.HTTPS_ONLY_PRIVATE -> GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE
            CorsacPreferences.HTTPS_ONLY_ALWAYS -> GeckoRuntimeSettings.HTTPS_ONLY
            else -> GeckoRuntimeSettings.ALLOW_ALL
        }

        fun mapQueryParameterStripping(mode: String): Pair<Boolean, Boolean> = when (mode) {
            CorsacPreferences.QUERY_STRIPPING_ALWAYS -> true to true
            CorsacPreferences.QUERY_STRIPPING_PRIVATE -> false to true
            else -> false to false
        }

        fun mapBounceTrackingProtectionMode(mode: String): Int = when (mode) {
            CorsacPreferences.BOUNCE_TRACKING_ENABLED ->
                ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED
            CorsacPreferences.BOUNCE_TRACKING_STANDBY ->
                ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED_STANDBY
            else ->
                ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED
        }

        fun mapFingerprintingProtection(mode: String): Pair<Boolean, Boolean> = when (mode) {
            CorsacPreferences.FPP_ALWAYS -> true to true
            CorsacPreferences.FPP_PRIVATE -> false to true
            else -> false to false
        }

        fun mapSafeBrowsing(
            enabled: Boolean,
            realTimeEnabled: Boolean,
        ): SafeBrowsingConfig = if (enabled) {
            SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.DEFAULT,
                v5Enabled = true,
                globalCacheEnabled = true,
                realTimeEnabled = realTimeEnabled,
            )
        } else {
            SafeBrowsingConfig(
                categories = ContentBlocking.SafeBrowsing.NONE,
                v5Enabled = false,
                globalCacheEnabled = false,
                realTimeEnabled = false,
            )
        }

        fun mapDohMode(mode: String): Int = when (mode) {
            CorsacPreferences.DOH_MODE_FIRST -> GeckoRuntimeSettings.TRR_MODE_FIRST
            CorsacPreferences.DOH_MODE_ONLY -> GeckoRuntimeSettings.TRR_MODE_ONLY
            CorsacPreferences.DOH_MODE_DISABLED -> GeckoRuntimeSettings.TRR_MODE_DISABLED
            else -> GeckoRuntimeSettings.TRR_MODE_OFF
        }

        fun resolveEffectiveDohConfig(
            mode: String,
            provider: String,
            customUri: String?,
        ): Pair<Int, String> {
            val uri = CorsacPreferences.resolveDohUri(provider, customUri)
            val mappedMode = mapDohMode(mode)
            return if (
                (mappedMode == GeckoRuntimeSettings.TRR_MODE_FIRST ||
                    mappedMode == GeckoRuntimeSettings.TRR_MODE_ONLY) &&
                uri.isEmpty()
            ) {
                GeckoRuntimeSettings.TRR_MODE_OFF to ""
            } else {
                mappedMode to uri
            }
        }

        fun resolveEffectiveDohConfig(prefs: CorsacPreferences): Pair<Int, String> =
            resolveEffectiveDohConfig(
                mode = prefs.dohMode,
                provider = prefs.dohProvider,
                customUri = prefs.dohCustomUri,
            )

        fun computeRuntimeUpdate(
            key: String,
            prefs: CorsacPreferences,
            context: Context,
        ): RuntimeSettingUpdate? = when (key) {
            CorsacPreferences.KEY_TRACKING_PROTECTION -> {
                val tp = mapTrackingProtectionConfig(prefs.trackingProtectionLevel)
                RuntimeSettingUpdate(
                    contentBlockingAntiTracking = tp.antiTracking,
                    etpLevel = tp.etpLevel,
                    etpCategory = tp.etpCategory,
                    strictSocialTrackingProtection = tp.strictSocialTrackingProtection,
                    cookiePurging = tp.cookiePurging,
                )
            }
            CorsacPreferences.KEY_COOKIE_POLICY -> {
                val behavior = mapCookieBehavior(prefs.cookiePolicy)
                RuntimeSettingUpdate(
                    cookieBehavior = behavior,
                    cookieBehaviorPrivateMode = behavior,
                )
            }
            CorsacPreferences.KEY_COOKIE_BANNER_MODE -> {
                val cbMode = mapCookieBannerMode(prefs.cookieBannerMode)
                val cbGlobal =
                    cbMode != ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_DISABLED
                RuntimeSettingUpdate(
                    cookieBannerMode = cbMode,
                    cookieBannerModePrivateBrowsing = cbMode,
                    cookieBannerGlobalRulesEnabled = cbGlobal,
                    cookieBannerGlobalRulesSubFramesEnabled = cbGlobal,
                )
            }
            CorsacPreferences.KEY_QUERY_PARAM_STRIPPING -> {
                val (qpsNormal, qpsPrivate) = mapQueryParameterStripping(prefs.queryParameterStrippingMode)
                RuntimeSettingUpdate(
                    queryParameterStrippingEnabled = qpsNormal,
                    queryParameterStrippingPrivateBrowsingEnabled = qpsPrivate,
                )
            }
            CorsacPreferences.KEY_BOUNCE_TRACKING_PROTECTION -> RuntimeSettingUpdate(
                bounceTrackingProtectionMode = mapBounceTrackingProtectionMode(
                    prefs.bounceTrackingProtectionMode,
                ),
            )
            CorsacPreferences.KEY_FINGERPRINTING_PROTECTION -> {
                val (fppNormal, fppPrivate) = mapFingerprintingProtection(
                    prefs.fingerprintingProtectionMode,
                )
                RuntimeSettingUpdate(
                    fingerprintingProtection = fppNormal,
                    fingerprintingProtectionPrivateBrowsing = fppPrivate,
                )
            }
            CorsacPreferences.KEY_HTTPS_ONLY_MODE -> RuntimeSettingUpdate(
                allowInsecureConnections = mapHttpsOnlyMode(prefs.httpsOnlyMode),
            )
            CorsacPreferences.KEY_SAFE_BROWSING,
            CorsacPreferences.KEY_SAFE_BROWSING_REALTIME,
            -> {
                val sb = mapSafeBrowsing(
                    enabled = prefs.safeBrowsingEnabled,
                    realTimeEnabled = prefs.safeBrowsingRealTimeEnabled,
                )
                RuntimeSettingUpdate(
                    safeBrowsingCategories = sb.categories,
                    safeBrowsingV5Enabled = sb.v5Enabled,
                    safeBrowsingGlobalCacheEnabled = sb.globalCacheEnabled,
                    safeBrowsingRealTimeEnabled = sb.realTimeEnabled,
                )
            }
            CorsacPreferences.KEY_DOH_MODE,
            CorsacPreferences.KEY_DOH_PROVIDER,
            CorsacPreferences.KEY_DOH_CUSTOM_URI,
            -> {
                val (mode, uri) = resolveEffectiveDohConfig(prefs)
                RuntimeSettingUpdate(trrMode = mode, trrUri = uri)
            }
            CorsacPreferences.KEY_DOH_EXCLUDED_DOMAINS -> RuntimeSettingUpdate(
                trrExcludedDomains = prefs.dohExcludedDomains,
            )
            CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL -> RuntimeSettingUpdate(
                globalPrivacyControl = prefs.globalPrivacyControlEnabled,
            )
            CorsacPreferences.KEY_WEB_COLOR_SCHEME -> RuntimeSettingUpdate(
                preferredColorScheme = ThemeController.resolveGeckoColorScheme(context),
            )
            CorsacPreferences.KEY_AUTOMATIC_FONT_SIZING -> RuntimeSettingUpdate(
                automaticFontSizeAdjustment = prefs.automaticFontSizing,
                fontSizeFactor = if (prefs.automaticFontSizing) null else prefs.fontSizeFactor,
            )
            CorsacPreferences.KEY_FONT_SIZE_PERCENT -> {
                if (prefs.automaticFontSizing) {
                    null
                } else {
                    RuntimeSettingUpdate(fontSizeFactor = prefs.fontSizeFactor)
                }
            }
            CorsacPreferences.KEY_REMOTE_DEBUGGING -> RuntimeSettingUpdate(
                remoteDebuggingEnabled = prefs.remoteDebuggingEnabled,
            )
            else -> null
        }

        private val lock = Any()

        @Volatile
        private var runtimeInstance: GeckoRuntime? = null

        fun isAnyRuntimeInitialized(): Boolean = runtimeInstance != null

        fun computeEffectiveFontScale(
            zoomPercent: Int,
            automaticFontSizing: Boolean,
            baseFontSizeFactor: Float,
            systemFontScale: Float,
        ): Float {
            val clampedZoom = SitePreferencesStore.clampZoomPercent(zoomPercent)
            if (clampedZoom == SitePreferencesStore.DEFAULT_ZOOM_PERCENT) {
                return baseFontSizeFactor
            }
            val base = if (automaticFontSizing) {
                systemFontScale.coerceIn(0.5f, 2.0f)
            } else {
                baseFontSizeFactor
            }
            return (base * (clampedZoom / 100f)).coerceIn(0.5f, 3.0f)
        }
    }
}
