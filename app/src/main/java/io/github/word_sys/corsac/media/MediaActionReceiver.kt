// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.word_sys.corsac.CorsacApplication

class MediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val override = actionHandlerOverride
        if (override != null) {
            override(action)
            return
        }
        val app = context.applicationContext as? CorsacApplication ?: return
        app.backgroundMediaController.handleAction(action)
    }

    companion object {
        const val ACTION_PLAY = "io.github.word_sys.corsac.action.MEDIA_PLAY"
        const val ACTION_PAUSE = "io.github.word_sys.corsac.action.MEDIA_PAUSE"
        const val ACTION_TOGGLE = "io.github.word_sys.corsac.action.MEDIA_TOGGLE"
        const val ACTION_NEXT = "io.github.word_sys.corsac.action.MEDIA_NEXT"
        const val ACTION_CLOSE = "io.github.word_sys.corsac.action.MEDIA_CLOSE"

        internal var actionHandlerOverride: ((String) -> Boolean)? = null
    }
}
