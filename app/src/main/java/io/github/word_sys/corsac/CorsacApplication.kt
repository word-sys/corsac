// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import java.util.concurrent.atomic.AtomicBoolean
import io.github.word_sys.corsac.extensions.CorsacExtensionTabDelegate
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.extensions.ExtensionManager
import io.github.word_sys.corsac.extensions.ReaderModeController
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.FaviconCache
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.SiteDataCleaner
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.tabs.MemoryPressureManager
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.ui.settings.ThemeController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CorsacApplication : Application() {
    private val appIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val preferences: CorsacPreferences by lazy { CorsacPreferences(this) }
    val database: CorsacDatabase by lazy { CorsacDatabase.getInstance(this) }
    val bookmarkRepository: BookmarkRepository by lazy {
        BookmarkRepository(database.bookmarkDao())
    }
    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database.historyDao())
    }
    val sitePermissionRepository: SitePermissionRepository by lazy {
        SitePermissionRepository(database.sitePermissionDao())
    }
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
    val tabManager: TabManager by lazy {
        TabManager(this) {
            runtimeManager.getOrCreate().also { extensionManager.ensureInitialized(it) }
        }.also { manager ->
            tabManagerInitialized = true
            memoryPressureManager.tabStoreProvider = { manager.tabStore }
            memoryPressureManager.sessionPoolProvider = { manager.sessionPool }
            memoryPressureManager.serializerProvider = { manager.serializer }
            memoryPressureManager.onTrimThumbnailsToHalf = { manager.thumbnailManager.trimToHalf() }
            memoryPressureManager.onClearThumbnails = { manager.thumbnailManager.clearMemoryCache() }
            manager.onSessionCreated = { session ->
                extensionManager.bindSessionDelegates(session)
                readerModeController.bindSession(session)
            }
            manager.onSessionClosing = { session ->
                val closingUrl = session.state.url
                extensionManager.onSessionClosing(session)
                readerModeController.onSessionClosing(session)
                appIoScope.launch {
                    IncomingFileHandler.cleanupStagedFileForUrl(cacheDir, closingUrl)
                }
            }
            extensionManager.addListener(
                ExtensionManager.Listener { list ->
                    val activeUserExtensions = list.count { !it.isBuiltIn && it.metaData.enabled }
                    val calibratedCap = SessionPool.defaultMaxWarmSessions(this, activeUserExtensions)
                    manager.sessionPool.updateMaxWarmSessions(calibratedCap)
                },
            )
        }
    }
    val extensionManager: ExtensionManager by lazy {
        ExtensionManager { runtimeManager.getOrCreate() }.also { manager ->
            manager.setTabManagerProvider(
                provider = { tabManager },
                warmSessionsProvider = {
                    if (tabManagerInitialized) tabManager.warmSessions() else emptyList()
                },
            )
            manager.setTabDelegate(
                CorsacExtensionTabDelegate(tabManagerProvider = { tabManager }),
            )
        }
    }
    val extensionInstaller: ExtensionInstaller by lazy {
        ExtensionInstaller(extensionManager)
    }
    val readerModeController: ReaderModeController by lazy {
        ReaderModeController(
            appContext = this,
            extensionInstaller = extensionInstaller,
            warmSessionsProvider = {
                if (tabManagerInitialized) tabManager.warmSessions() else emptyList()
            },
            appearanceProvider = { preferences.readerAppearance },
        )
    }

    override fun onCreate() {
        super.onCreate()
        ThemeController.applySavedAppTheme(this)
        registerComponentCallbacks(memoryPressureManager)
        scheduleDeferredStartupWork()
    }

    private fun scheduleDeferredStartupWork() {
        if (!deferredStartupScheduled.compareAndSet(false, true)) return
        val registerIdle = {
            Looper.myQueue().addIdleHandler {
                appIoScope.launch {
                    runCatching { IncomingFileHandler.cleanupStaleFiles(cacheDir) }
                    runCatching { database.openHelper.readableDatabase }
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
            sitePermissionRepository.clearAll()
        } else {
            sitePermissionRepository.deleteForHost(host)
        }
    }

    companion object {
        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
