// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.view.Window
import android.view.WindowManager

object WindowSecurityHelper {
    fun shouldApplySecureFlag(
        isPrivate: Boolean,
        protectPrivateWindows: Boolean,
    ): Boolean = isPrivate && protectPrivateWindows

    fun applySecureFlag(window: Window?, secure: Boolean) {
        if (window == null) return
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
