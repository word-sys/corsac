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

    var homepageUrl: String
        get() = normalizeHomepageUrl(prefs.getString(KEY_HOMEPAGE_URL, DEFAULT_HOMEPAGE_URL))
        set(value) {
            prefs.edit().putString(KEY_HOMEPAGE_URL, normalizeHomepageUrl(value)).apply()
        }

    var restoreTabsOnStartup: Boolean
        get() = prefs.getBoolean(KEY_RESTORE_TABS_ON_STARTUP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_RESTORE_TABS_ON_STARTUP, value).apply()
        }

    var toolbarPositionValue: String
        get() = when (prefs.getString(KEY_TOOLBAR_POSITION, TOOLBAR_POSITION_TOP)) {
            TOOLBAR_POSITION_BOTTOM -> TOOLBAR_POSITION_BOTTOM
            else -> TOOLBAR_POSITION_TOP
        }
        set(value) {
            val normalized = if (value == TOOLBAR_POSITION_BOTTOM) {
                TOOLBAR_POSITION_BOTTOM
            } else {
                TOOLBAR_POSITION_TOP
            }
            prefs.edit().putString(KEY_TOOLBAR_POSITION, normalized).apply()
        }

    val isBottomToolbar: Boolean
        get() = toolbarPositionValue == TOOLBAR_POSITION_BOTTOM

    var hideToolbarOnScroll: Boolean
        get() = prefs.getBoolean(KEY_HIDE_TOOLBAR_ON_SCROLL, true)
        set(value) {
            prefs.edit().putBoolean(KEY_HIDE_TOOLBAR_ON_SCROLL, value).apply()
        }

    var pullToRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_PULL_TO_REFRESH, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PULL_TO_REFRESH, value).apply()
        }

    var searchSuggestionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_SUGGESTIONS, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SEARCH_SUGGESTIONS, value).apply()
        }

    var privateSearchSuggestionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_SUGGESTIONS_PRIVATE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SEARCH_SUGGESTIONS_PRIVATE, value).apply()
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
        const val KEY_HOMEPAGE_URL = "pref_homepage_url"
        const val KEY_RESTORE_TABS_ON_STARTUP = "pref_restore_tabs_on_startup"
        const val KEY_TOOLBAR_POSITION = "pref_toolbar_position"
        const val KEY_HIDE_TOOLBAR_ON_SCROLL = "pref_hide_toolbar_on_scroll"
        const val KEY_PULL_TO_REFRESH = "pref_pull_to_refresh"
        const val KEY_SEARCH_SUGGESTIONS = "pref_search_suggestions"
        const val KEY_SEARCH_SUGGESTIONS_PRIVATE = "pref_search_suggestions_private"
        const val DEFAULT_HOMEPAGE_URL = "about:home"
        const val TOOLBAR_POSITION_TOP = "top"
        const val TOOLBAR_POSITION_BOTTOM = "bottom"
        const val MIN_READER_FONT_SIZE_PX = 12
        const val MAX_READER_FONT_SIZE_PX = 28
        const val DEFAULT_READER_FONT_SIZE_PX = 18
        const val READER_FONT_STEP_PX = 2

        fun normalizeHomepageUrl(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.equals(DEFAULT_HOMEPAGE_URL, ignoreCase = true)) {
                return DEFAULT_HOMEPAGE_URL
            }
            val lower = trimmed.lowercase(java.util.Locale.ROOT)
            if (lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("about:")
            ) {
                return trimmed
            }
            if (trimmed.contains("://")) {
                return DEFAULT_HOMEPAGE_URL
            }
            val schemeIndex = trimmed.indexOf(':')
            if (schemeIndex > 0) {
                val prefix = lower.substring(0, schemeIndex)
                val looksLikeScheme = prefix.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
                val remainder = trimmed.substring(schemeIndex + 1)
                val looksLikePort = remainder.takeWhile { it != '/' && it != '?' && it != '#' }.all { it.isDigit() } &&
                    remainder.isNotEmpty() && remainder[0].isDigit()
                if (looksLikeScheme && !looksLikePort) {
                    return DEFAULT_HOMEPAGE_URL
                }
            }
            return "https://$trimmed"
        }
    }
}
