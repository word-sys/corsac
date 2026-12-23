// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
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
import io.github.word_sys.corsac.tabs.MemoryPressureManager
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.ui.settings.ThemeController

class CorsacApplication : Application() {
    val preferences: CorsacPreferences by lazy { CorsacPreferences(this) }
    val database: CorsacDatabase by lazy { CorsacDatabase.getInstance(this) }
    val bookmarkRepository: BookmarkRepository by lazy {
        BookmarkRepository(database.bookmarkDao())
    }
    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database.historyDao())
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

    val runtimeManager: GeckoRuntimeManager by lazy {
        GeckoRuntimeManager(this).also { manager ->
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
                extensionManager.onSessionClosing(session)
                readerModeController.onSessionClosing(session)
            }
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
    }

    private fun clearSitePermissionsInDb(host: String?) {
        val db = database.openHelper.writableDatabase
        if (host == null) {
            db.execSQL("DELETE FROM site_permissions")
        } else {
            val escaped = host
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            db.execSQL(
                "DELETE FROM site_permissions WHERE origin = ? OR origin LIKE ? ESCAPE '\\' " +
                    "OR origin LIKE ? ESCAPE '\\'",
                arrayOf<Any>(host, "%://$escaped", "%://$escaped:%"),
            )
        }
    }

    companion object {
        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
