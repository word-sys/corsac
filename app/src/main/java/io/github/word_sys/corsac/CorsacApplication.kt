// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.tabs.MemoryPressureManager
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.ui.theme.ThemeManager

class CorsacApplication : Application() {
    var preferences: Any? = null
    var database: Any? = null
    val runtimeManager: GeckoRuntimeManager by lazy { GeckoRuntimeManager(this) }
    val memoryPressureManager: MemoryPressureManager = MemoryPressureManager()
    val tabManager: TabManager by lazy {
        TabManager(this) { runtimeManager.getOrCreate() }.also { manager ->
            memoryPressureManager.tabStoreProvider = { manager.tabStore }
            memoryPressureManager.sessionPoolProvider = { manager.sessionPool }
            memoryPressureManager.serializerProvider = { manager.serializer }
            memoryPressureManager.onTrimThumbnailsToHalf = { manager.thumbnailManager.trimToHalf() }
            memoryPressureManager.onClearThumbnails = { manager.thumbnailManager.clearMemoryCache() }
        }
    }
    var extensionManager: Any? = null

    override fun onCreate() {
        super.onCreate()
        ThemeManager.applySavedTheme(this)
        registerComponentCallbacks(memoryPressureManager)
    }

    companion object {
        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
