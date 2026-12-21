// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context
import io.github.word_sys.corsac.engine.GeckoRuntimeManager

class CorsacApplication : Application() {
    var preferences: Any? = null
    var database: Any? = null
    val runtimeManager: GeckoRuntimeManager by lazy { GeckoRuntimeManager(this) }
    var tabManager: Any? = null
    var extensionManager: Any? = null

    companion object {
        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
