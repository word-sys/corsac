// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import io.github.word_sys.corsac.storage.dao.DownloadDao
import io.github.word_sys.corsac.tabs.TabManager
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.StorageController

data class ClearDataOptions(
    val openTabs: Boolean = false,
    val closedTabs: Boolean = false,
    val browsingHistory: Boolean = false,
    val cookies: Boolean = false,
    val domStorages: Boolean = false,
    val authSessions: Boolean = false,
    val cache: Boolean = false,
    val imageCache: Boolean = false,
    val siteSettings: Boolean = false,
    val downloads: Boolean = false,
    val favicons: Boolean = false,
) {
    fun toStorageFlags(): Long {
        var flags = 0L
        if (cookies) flags = flags or StorageController.ClearFlags.COOKIES
        if (cache) flags = flags or StorageController.ClearFlags.NETWORK_CACHE
        if (imageCache) flags = flags or StorageController.ClearFlags.IMAGE_CACHE
        if (domStorages) flags = flags or StorageController.ClearFlags.DOM_STORAGES
        if (authSessions) flags = flags or StorageController.ClearFlags.AUTH_SESSIONS
        if (siteSettings) flags = flags or StorageController.ClearFlags.SITE_SETTINGS
        return flags
    }

    companion object {
        const val DEFAULT_HOST_CLEAR_FLAGS: Long =
            StorageController.ClearFlags.SITE_DATA or StorageController.ClearFlags.AUTH_SESSIONS

        fun all(): ClearDataOptions = ClearDataOptions(
            openTabs = true,
            closedTabs = true,
            browsingHistory = true,
            cookies = true,
            domStorages = true,
            authSessions = true,
            cache = true,
            imageCache = true,
            siteSettings = true,
            downloads = true,
            favicons = true,
        )

        fun burnSession(): ClearDataOptions = ClearDataOptions(
            openTabs = true,
            closedTabs = true,
            browsingHistory = true,
            cookies = true,
            domStorages = true,
            authSessions = true,
            cache = true,
            imageCache = true,
            siteSettings = false,
            downloads = false,
            favicons = true,
        )
    }
}

class SiteDataCleaner(
    private val storageControllerProvider: () -> StorageController,
    private val historyRepository: HistoryRepository,
    private val downloadDao: DownloadDao,
    private val tabManager: TabManager,
    private val clearSitePermissions: suspend (host: String?) -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    var onClearFavicons: (suspend (host: String?) -> Unit)? = null

    suspend fun clearAll(options: ClearDataOptions) {
        if (options.openTabs) {
            withContext(mainDispatcher) {
                tabManager.closeAllTabs(isPrivate = false, includePinned = true)
                tabManager.commitPendingUndo()
                tabManager.clearRecentlyClosedTabs()
                tabManager.closePrivateTabsImmediately()
            }
            tabManager.clearSessionFiles()
        } else if (options.closedTabs) {
            withContext(mainDispatcher) {
                tabManager.commitPendingUndo()
                tabManager.clearRecentlyClosedTabs()
            }
        }

        val flags = options.toStorageFlags()
        if (flags != 0L) {
            val result = withContext(mainDispatcher) {
                storageControllerProvider().clearData(flags)
            }
            awaitGeckoResult(result)
        }

        withContext(ioDispatcher) {
            if (options.browsingHistory) {
                historyRepository.clearAll()
            }
            if (options.downloads) {
                downloadDao.clearAll()
            }
            if (options.siteSettings) {
                clearSitePermissions(null)
            }
            if (options.favicons || options.cache || options.imageCache) {
                onClearFavicons?.invoke(null)
            }
        }
    }

    suspend fun clearHost(
        host: String,
        flags: Long = ClearDataOptions.DEFAULT_HOST_CLEAR_FLAGS,
    ) {
        val normalized = host.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return

        if (flags != 0L) {
            val result = withContext(mainDispatcher) {
                storageControllerProvider().clearDataFromHost(normalized, flags)
            }
            awaitGeckoResult(result)
        }

        withContext(ioDispatcher) {
            if ((flags and StorageController.ClearFlags.SITE_SETTINGS) != 0L ||
                (flags and StorageController.ClearFlags.PERMISSIONS) != 0L
            ) {
                clearSitePermissions(normalized)
            }
            onClearFavicons?.invoke(normalized)
        }
    }

    private suspend fun awaitGeckoResult(result: GeckoResult<Void>) {
        suspendCancellableCoroutine<Unit> { cont ->
            result.accept(
                {
                    if (cont.isActive) {
                        cont.resume(Unit)
                    }
                },
                { error ->
                    if (cont.isActive) {
                        cont.resumeWithException(error ?: RuntimeException("clearData failed"))
                    }
                },
            )
        }
    }
}
