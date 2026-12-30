// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import java.util.concurrent.Executors

class MemoryPressureManager : ComponentCallbacks2 {
    var tabStoreProvider: (() -> TabStore?)? = null
    var sessionPoolProvider: (() -> SessionPool?)? = null
    var serializerProvider: (() -> SessionStateSerializer?)? = null
    var onTrimThumbnailsToHalf: (() -> Unit)? = null
    var onClearThumbnails: (() -> Unit)? = null
    var onTrimFavicons: (() -> Unit)? = null
    var onTrimExtensionIcons: (() -> Unit)? = null
    var isDisposableContainer: (String?) -> Boolean = { it == TabContainer.ID_DISPOSABLE }
    var protectedTabIdsProvider: () -> Set<String> = { emptySet() }

    private val flushExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "corsac-mem-flush").apply { isDaemon = true }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {}

    // onLowMemory remains dispatched on API 23-33 devices.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onLowMemory() {
        handleCriticalPressure()
    }

    // TRIM_MEMORY_RUNNING_* and TRIM_MEMORY_COMPLETE remain active on API 23-33 devices.
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                handleCriticalPressure()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                sessionPoolProvider?.invoke()?.evictToCapacity(
                    targetCapacity = 1,
                    additionalProtectedTabIds = protectedTabIdsProvider(),
                )
                flushSessionStateAsync()
                onTrimThumbnailsToHalf?.invoke()
                onTrimExtensionIcons?.invoke()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                flushSessionStateAsync()
                onTrimThumbnailsToHalf?.invoke()
            }
        }
    }

    fun flushSessionStateAsync() {
        val snapshot = tabStoreProvider?.invoke()?.snapshot() ?: return
        val serializer = serializerProvider?.invoke() ?: return
        val disposableCheck = isDisposableContainer
        flushExecutor.execute {
            serializer.save(snapshot.tabs, snapshot.activeTabId, disposableCheck)
        }
    }

    private fun handleCriticalPressure() {
        sessionPoolProvider?.invoke()?.evictAllExcept(
            additionalProtectedTabIds = protectedTabIdsProvider(),
        )
        flushSessionStateAsync()
        onClearThumbnails?.invoke()
        onTrimFavicons?.invoke()
        onTrimExtensionIcons?.invoke()
    }
}
