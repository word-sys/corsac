// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context

class CorsacApplication : Application() {
    var preferences: Any? = null
    var database: Any? = null
    var runtimeManager: Any? = null
    var tabManager: Any? = null
    var extensionManager: Any? = null

    companion object {
        @JvmStatic
        fun from(context: Context): CorsacApplication {
            return context.applicationContext as CorsacApplication
        }
    }
}
