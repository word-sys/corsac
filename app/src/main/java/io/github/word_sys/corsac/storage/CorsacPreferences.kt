// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.content.Context
import androidx.preference.PreferenceManager

enum class ReaderTheme(val prefValue: String, val cssClass: String) {
    LIGHT("light", "theme-light"),
    SEPIA("sepia", "theme-sepia"),
    DARK("dark", "theme-dark"),
    ;

    companion object {
        fun fromPrefValue(value: String?): ReaderTheme =
            values().firstOrNull { it.prefValue == value } ?: LIGHT
    }
}

enum class ReaderFont(val prefValue: String, val cssClass: String) {
    SANS_SERIF("sans", "font-sans"),
    SERIF("serif", "font-serif"),
    ;

    companion object {
        fun fromPrefValue(value: String?): ReaderFont =
            values().firstOrNull { it.prefValue == value } ?: SANS_SERIF
    }
}

data class ReaderAppearance(
    val theme: ReaderTheme = ReaderTheme.LIGHT,
    val font: ReaderFont = ReaderFont.SANS_SERIF,
    val fontSizePx: Int = CorsacPreferences.DEFAULT_READER_FONT_SIZE_PX,
)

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

    var readerTheme: ReaderTheme
        get() = ReaderTheme.fromPrefValue(prefs.getString(KEY_READER_THEME, ReaderTheme.LIGHT.prefValue))
        set(value) {
            prefs.edit().putString(KEY_READER_THEME, value.prefValue).apply()
        }

    var readerFont: ReaderFont
        get() = ReaderFont.fromPrefValue(prefs.getString(KEY_READER_FONT, ReaderFont.SANS_SERIF.prefValue))
        set(value) {
            prefs.edit().putString(KEY_READER_FONT, value.prefValue).apply()
        }

    var readerFontSizePx: Int
        get() = prefs.getInt(KEY_READER_FONT_SIZE_PX, DEFAULT_READER_FONT_SIZE_PX)
            .coerceIn(MIN_READER_FONT_SIZE_PX, MAX_READER_FONT_SIZE_PX)
        set(value) {
            val clamped = value.coerceIn(MIN_READER_FONT_SIZE_PX, MAX_READER_FONT_SIZE_PX)
            prefs.edit().putInt(KEY_READER_FONT_SIZE_PX, clamped).apply()
        }

    val readerAppearance: ReaderAppearance
        get() = ReaderAppearance(
            theme = readerTheme,
            font = readerFont,
            fontSizePx = readerFontSizePx,
        )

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
        const val KEY_READER_THEME = "reader_theme"
        const val KEY_READER_FONT = "reader_font"
        const val KEY_READER_FONT_SIZE_PX = "reader_font_size_px"
        const val KEY_APP_THEME = "pref_app_theme"
        const val KEY_WEB_COLOR_SCHEME = "pref_web_color_scheme"
        const val MIN_READER_FONT_SIZE_PX = 12
        const val MAX_READER_FONT_SIZE_PX = 28
        const val DEFAULT_READER_FONT_SIZE_PX = 18
        const val READER_FONT_STEP_PX = 2
    }
}
