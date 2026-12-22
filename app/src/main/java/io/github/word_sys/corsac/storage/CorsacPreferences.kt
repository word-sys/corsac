// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.preference.PreferenceManager

class CorsacPreferences(context: Context) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    var pinnedExtensionId: String?
        get() = prefs.getString(KEY_PINNED_EXTENSION_ID, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) {
                    remove(KEY_PINNED_EXTENSION_ID)
                } else {
                    putString(KEY_PINNED_EXTENSION_ID, value)
                }
            }.apply()
        }

    fun togglePinnedExtension(extensionId: String): Boolean {
        return if (pinnedExtensionId == extensionId) {
            pinnedExtensionId = null
            false
        } else {
            pinnedExtensionId = extensionId
            true
        }
    }

    companion object {
        const val KEY_PINNED_EXTENSION_ID = "pinned_extension_id"
    }
}
