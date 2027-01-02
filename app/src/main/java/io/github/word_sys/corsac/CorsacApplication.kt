// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.StrictMode
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.word_sys.corsac.diagnostics.LocalCrashInspector
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import io.github.word_sys.corsac.extensions.CorsacExtensionTabDelegate
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.extensions.ExtensionManager
import io.github.word_sys.corsac.extensions.ReaderModeController
import io.github.word_sys.corsac.extensions.ReaderTtsController
import io.github.word_sys.corsac.media.BackgroundMediaController
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.FaviconCache
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.HttpsOnlyBypassStore
import io.github.word_sys.corsac.storage.SiteDataCleaner
import io.github.word_sys.corsac.storage.SiteJavaScriptStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePreferencesStore
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.tabs.MemoryPressureManager
import io.github.word_sys.corsac.tabs.PrivateTimeoutController
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.util.DeviceLockHelper
import io.github.word_sys.corsac.util.PrivateLockGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CorsacApplication : Application() {
    private val appIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val containerStore: ContainerStore by lazy { ContainerStore(this) }
    val themeStore: ThemeStore by lazy { ThemeStore(this) }
    val preferences: CorsacPreferences by lazy { CorsacPreferences(this) }
    val database: CorsacDatabase by lazy {
        databaseInitialized = true
        CorsacDatabase.getInstance(this)
    }
    val downloadManager: CorsacDownloadManager by lazy {
        downloadManagerInitialized = true
        CorsacDownloadManager(
            context = this,
            database = database,
            runtimeProvider = { runtimeManager.getOrCreate() },
        )
    }
    val bookmarkRepository: BookmarkRepository by lazy {
        BookmarkRepository(database.bookmarkDao())
    }
    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database.historyDao())
    }
    val sitePermissionRepository: SitePermissionRepository by lazy {
        SitePermissionRepository(database.sitePermissionDao())
    }
    val siteJavaScriptStore: SiteJavaScriptStore by lazy {
        SiteJavaScriptStore(sitePermissionRepository)
    }
    val sitePreferencesStore: SitePreferencesStore by lazy {
        SitePreferencesStore(sitePermissionRepository)
    }
    val httpsOnlyBypassStore: HttpsOnlyBypassStore = HttpsOnlyBypassStore()
    val faviconCache: FaviconCache by lazy {
        FaviconCache(
            context = this,
            runtimeProvider = { runtimeManager.getOrCreate() },
        ).also { cache ->
            memoryPressureManager.onTrimFavicons = { cache.trim() }
        }
    }
    val siteDataCleaner: SiteDataCleaner by lazy {
        SiteDataCleaner(
            storageControllerProvider = { runtimeManager.getOrCreate().storageController },
            historyRepository = historyRepository,
            downloadDao = database.downloadDao(),
            tabManager = tabManager,
            clearSitePermissions = ::clearSitePermissionsInDb,
        ).also { cleaner ->
            cleaner.onClearFavicons = { host ->
                if (host == null) faviconCache.clear() else faviconCache.evictHost(host)
            }
        }
    }
    @Volatile
    private var tabManagerInitialized = false
    @Volatile
    private var databaseInitialized = false
    @Volatile
    private var downloadManagerInitialized = false
    @Volatile
    private var extensionManagerInitialized = false
    internal val isTabManagerInitialized: Boolean
        get() = tabManagerInitialized
    internal val isDatabaseInitialized: Boolean
        get() = databaseInitialized
    internal val isDownloadManagerInitialized: Boolean
        get() = downloadManagerInitialized
    internal val isExtensionManagerInitialized: Boolean
        get() = extensionManagerInitialized
    private val deferredStartupScheduled = AtomicBoolean(false)

    val runtimeManager: GeckoRuntimeManager by lazy {
        GeckoRuntimeManager(this).also { manager ->
            manager.attachPreferences(preferences)
            manager.onRuntimeCreated = { runtime ->
                extensionManager.ensureInitialized(runtime)
                readerModeController.ensureInstalled()
            }
        }
    }
    val memoryPressureManager: MemoryPressureManager = MemoryPressureManager()
    val backgroundMediaController: BackgroundMediaController by lazy {
        BackgroundMediaController(this) { preferences.backgroundMediaPlaybackEnabled }
    }
    val privateLockGate: PrivateLockGate by lazy {
        PrivateLockGate(
            lockEnabledProvider = { preferences.lockPrivateAndBackupEnabled },
            isDeviceSecureProvider = { DeviceLockHelper.isDeviceSecure(this) },
        )
    }
    val privateTimeoutController: PrivateTimeoutController by lazy {
        PrivateTimeoutController(
            modeProvider = { preferences.privateAutoCloseMode },
            onNukePrivateTabs = ::nukePrivateTabsFromTimeout,
            onLockRequired = { privateLockGate.lock() },
            registerScreenOffReceiver = PrivateTimeoutController.createScreenOffRegistrar(this),
        )
    }
    val tabManager: TabManager by lazy {
        TabManager(
            context = this,
            runtimeProvider = {
                runtimeManager.getOrCreate().also { extensionManager.ensureInitialized(it) }
            },
            isDisposableContainer = { containerStore.isDisposable(it) },
        ).also { manager ->
            tabManagerInitialized = true
            manager.onPrivateTabCountListener = { count ->
                privateTimeoutController.onPrivateTabCountChanged(count)
            }
            manager.onPrivateContextCleared = {
                httpsOnlyBypassStore.clearPrivate()
                siteJavaScriptStore.clearPrivate()
                sitePreferencesStore.clearPrivate()
                sitePermissionRepository.clearPrivateAutoplayPolicies()
            }
            memoryPressureManager.tabStoreProvider = { manager.tabStore }
            memoryPressureManager.sessionPoolProvider = { manager.sessionPool }
            memoryPressureManager.serializerProvider = { manager.serializer }
            memoryPressureManager.isDisposableContainer = { containerStore.isDisposable(it) }
            memoryPressureManager.protectedTabIdsProvider = {
                setOfNotNull(
                    backgroundMediaController.keepAliveTabIdForBackground(
                        preferences.backgroundMediaPlaybackEnabled,
                    ),
                )
            }
            memoryPressureManager.onTrimThumbnailsToHalf = { manager.thumbnailManager.trimToHalf() }
            memoryPressureManager.onClearThumbnails = { manager.thumbnailManager.clearMemoryCache() }
            manager.onSessionCreated = { session ->
                extensionManager.bindSessionDelegates(session)
                readerModeController.bindSession(session)
                session.mediaSessionListener = backgroundMediaController.createSessionListener()
            }
            manager.onSessionClosing = { session ->
                val closingUrl = session.state.url
                backgroundMediaController.onTabClosed(session.tabId)
                stopReaderTtsForTabIfInitialized(session.tabId)
                extensionManager.onSessionClosing(session)
                readerModeController.onSessionClosing(session)
                if (closingUrl.startsWith("file://", ignoreCase = true)) {
                    appIoScope.launch {
                        IncomingFileHandler.cleanupStagedFileForUrl(cacheDir, closingUrl)
                    }
                }
            }
            val existingActiveCount = if (extensionManagerInitialized) {
                extensionManager.activeUserExtensionCount()
            } else {
                0
            }
            if (existingActiveCount != 0) {
                manager.sessionPool.updateMaxWarmSessions(
                    SessionPool.defaultMaxWarmSessions(this, existingActiveCount),
                )
            }
        }
    }
    val extensionManager: ExtensionManager by lazy {
        extensionManagerInitialized = true
        ExtensionManager { runtimeManager.getOrCreate() }.also { manager ->
            memoryPressureManager.onTrimExtensionIcons = { manager.trimIconCaches() }
            manager.setTabManagerProvider(
                provider = { tabManager },
                warmSessionsProvider = {
                    if (tabManagerInitialized) tabManager.warmSessions() else emptyList()
                },
            )
            manager.setTabDelegate(
                CorsacExtensionTabDelegate(tabManagerProvider = { tabManager }),
            )
            var lastActiveUserExtensions = 0
            manager.addListener(
                ExtensionManager.Listener {
                    val userManifest = manager.userExtensions()
                        .filter { it.id != "corsac-reader@corsac.local" }
                        .map { ext ->
                            io.github.word_sys.corsac.storage.BackupRepository.ExtensionManifestEntry(
                                id = ext.id,
                                name = ext.metaData.name?.takeIf { it.isNotBlank() } ?: ext.id,
                                version = ext.metaData.version?.takeIf { it.isNotBlank() }.orEmpty(),
                                enabled = ext.metaData.enabled,
                            )
                        }
                    preferences.cachedInstalledExtensionsJson =
                        io.github.word_sys.corsac.storage.BackupRepository.encodeExtensionManifestJson(userManifest)
                    if (!tabManagerInitialized) return@Listener
                    val activeUserExtensions = manager.activeUserExtensionCount()
                    if (activeUserExtensions == lastActiveUserExtensions) return@Listener
                    lastActiveUserExtensions = activeUserExtensions
                    val calibratedCap = SessionPool.defaultMaxWarmSessions(this, activeUserExtensions)
                    tabManager.sessionPool.updateMaxWarmSessions(calibratedCap)
                },
                notifyImmediately = false,
            )
        }
    }
    val extensionInstaller: ExtensionInstaller by lazy {
        ExtensionInstaller(extensionManager)
    }
    private var readerTtsInitialized = false
    val readerTtsController: ReaderTtsController by lazy {
        readerTtsInitialized = true
        ReaderTtsController(this)
    }

    fun stopReaderTtsForTabIfInitialized(tabId: String) {
        if (readerTtsInitialized) {
            readerTtsController.stopIfMatchingTab(tabId)
        }
    }

    fun stopReaderTtsIfInitialized() {
        if (readerTtsInitialized) {
            readerTtsController.stop()
        }
    }

    val readerModeController: ReaderModeController by lazy {
        ReaderModeController(
            appContext = this,
            extensionInstaller = extensionInstaller,
            warmSessionsProvider = {
                if (tabManagerInitialized) tabManager.warmSessions() else emptyList()
            },
            appearanceProvider = {
                preferences.effectiveReaderAppearance(
                    isAppPaletteDark = ThemeController.activeTokens(this).isDark,
                )
            },
        ).also { controller ->
            controller.onReaderExited = { tabId ->
                stopReaderTtsForTabIfInitialized(tabId)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (GeckoRuntimeManager.isAnyRuntimeInitialized()) {
            runtimeManager.onConfigurationChanged(newConfig)
        }
    }

    override fun onCreate() {
        super.onCreate()
        enableStrictModeIfDebug()
        if (!isMainProcess()) return
        LocalCrashInspector.installUncaughtExceptionHandler(this)
        CorsacPreferences.preloadDefaultPrefsOnIo(this)
        val oldPolicy = StrictMode.allowThreadDiskReads()
        try {
            ThemeController.applySavedAppTheme(this)
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
        registerComponentCallbacks(memoryPressureManager)
        ProcessLifecycleOwner.get().lifecycle.addObserver(privateTimeoutController)
        scheduleDeferredStartupWork()
    }

    private fun nukePrivateTabsFromTimeout() {
        if (!tabManagerInitialized) return
        val runClose = {
            if (tabManagerInitialized) {
                tabManager.closePrivateTabsImmediately()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runClose()
        } else {
            Handler(Looper.getMainLooper()).post(runClose)
        }
    }

    fun prewarmForColdExternalLink() {
        runtimeManager.prewarmRuntimeConfigAsync(preferences)
    }

    private fun isMainProcess(): Boolean {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            val oldPolicy = StrictMode.allowThreadDiskReads()
            try {
                readCurrentProcessNameFromProc()
            } finally {
                StrictMode.setThreadPolicy(oldPolicy)
            } ?: run {
                val myPid = Process.myPid()
                val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.runningAppProcesses?.firstOrNull { it.pid == myPid }?.processName
            }
        }
        return processName == null || processName == packageName
    }

    private fun enableStrictModeIfDebug() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .penaltyLog()
                .build(),
        )
    }

    private fun scheduleDeferredStartupWork() {
        if (!deferredStartupScheduled.compareAndSet(false, true)) return
        val registerIdle = {
            Looper.myQueue().addIdleHandler {
                appIoScope.launch {
                    runCatching { runtimeManager.prewarmRuntimeConfigOnIo(preferences) }
                    runCatching { IncomingFileHandler.cleanupStaleFiles(cacheDir) }
                    runCatching { database.openHelper.readableDatabase }
                    val allSitePerms = runCatching { sitePermissionRepository.listAll() }
                        .getOrDefault(emptyList())
                    runCatching { siteJavaScriptStore.preloadFrom(allSitePerms) }
                    runCatching { sitePreferencesStore.preloadFrom(allSitePerms) }
                    runCatching { sitePermissionRepository.preloadAutoplayFrom(allSitePerms) }
                    runCatching { faviconCache.sweepDiskCache() }
                    runCatching {
                        if (tabManagerInitialized) {
                            tabManager.pruneOrphanThumbnails()
                        }
                    }
                }
                false
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            registerIdle()
        } else {
            Handler(Looper.getMainLooper()).post(registerIdle)
        }
    }

    private suspend fun clearSitePermissionsInDb(host: String?) {
        if (host == null) {
            httpsOnlyBypassStore.clearAll()
            siteJavaScriptStore.clearAll()
            sitePreferencesStore.clearAll()
            sitePermissionRepository.clearAll()
        } else {
            httpsOnlyBypassStore.clearHost(host)
            siteJavaScriptStore.clearHost(host)
            sitePreferencesStore.clearHost(host)
            sitePermissionRepository.deleteForHost(host)
        }
    }

    companion object {
        internal fun parseProcCmdline(rawBytes: ByteArray): String? {
            val nulIndex = rawBytes.indexOf(0.toByte())
            val length = if (nulIndex >= 0) nulIndex else rawBytes.size
            if (length <= 0) return null
            val decoded = String(rawBytes, 0, length, Charsets.UTF_8).trim()
            return decoded.ifEmpty { null }
        }

        internal fun readCurrentProcessNameFromProc(
            cmdlineFile: File = File("/proc/self/cmdline"),
        ): String? = try {
            parseProcCmdline(cmdlineFile.readBytes())
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }

        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
