// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.SessionProgressDelegate
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ReaderAppearance
import io.github.word_sys.corsac.storage.ReaderTheme
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ReaderModeEnhancementTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun autoThemeMatchesDarkAndLightAppPalettesUnlessExplicitlyPinned() {
        assertEquals(ReaderTheme.DARK, ReaderModeController.resolveEffectiveReaderTheme(null, true))
        assertEquals(ReaderTheme.LIGHT, ReaderModeController.resolveEffectiveReaderTheme(null, false))
        assertEquals(ReaderTheme.SEPIA, ReaderModeController.resolveEffectiveReaderTheme(ReaderTheme.SEPIA, true))
        assertEquals(ReaderTheme.LIGHT, ReaderModeController.resolveEffectiveReaderTheme(ReaderTheme.LIGHT, true))
        assertEquals(ReaderTheme.DARK, ReaderModeController.resolveEffectiveReaderTheme(ReaderTheme.DARK, false))

        val prefs = CorsacPreferences(context)
        assertNull(prefs.explicitReaderTheme)

        val darkPalettes = listOf(
            AppThemePalette.AMOLED,
            AppThemePalette.DARK,
            AppThemePalette.NORD,
            AppThemePalette.CATPPUCCIN_MOCHA,
        )
        for (palette in darkPalettes) {
            ThemeController.setAppThemePalette(context, palette)
            val tokens = ThemeController.activeTokens(context)
            assertTrue(tokens.isDark)
            assertEquals(ReaderTheme.DARK, prefs.effectiveReaderAppearance(tokens.isDark).theme)
        }

        ThemeController.setAppThemePalette(context, AppThemePalette.LIGHT)
        val lightTokens = ThemeController.activeTokens(context)
        assertFalse(lightTokens.isDark)
        assertEquals(ReaderTheme.LIGHT, prefs.effectiveReaderAppearance(lightTokens.isDark).theme)

        // Pinning an explicit theme overrides dark palettes until cleared.
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        prefs.readerTheme = ReaderTheme.SEPIA
        assertEquals(ReaderTheme.SEPIA, prefs.effectiveReaderAppearance(isAppPaletteDark = true).theme)

        prefs.clearExplicitReaderTheme()
        assertNull(prefs.explicitReaderTheme)
        assertEquals(ReaderTheme.DARK, prefs.effectiveReaderAppearance(isAppPaletteDark = true).theme)
    }

    @Test
    fun readingTimeMathAndHtmlWordCountingFollow220Wpm() {
        assertEquals(0, ReaderModeController.estimateReadingTimeMinutes(0))
        assertEquals(0, ReaderModeController.estimateReadingTimeMinutes(-5))
        assertEquals(1, ReaderModeController.estimateReadingTimeMinutes(50))
        assertEquals(1, ReaderModeController.estimateReadingTimeMinutes(220))
        assertEquals(2, ReaderModeController.estimateReadingTimeMinutes(330))
        assertEquals(2, ReaderModeController.estimateReadingTimeMinutes(440))
        assertEquals(3, ReaderModeController.estimateReadingTimeMinutes(660))
        assertEquals(5, ReaderModeController.estimateReadingTimeMinutes(1100))

        assertEquals("", ReaderModeController.formatReadingTimeBadge(0))
        assertEquals("~4 min read", ReaderModeController.formatReadingTimeBadge(4))

        assertEquals(3, ReaderModeController.countWordsFromHtml("<p>One <b>two</b> &amp; three</p>"))
        assertEquals(0, ReaderModeController.countWordsFromHtml("   "))
        assertEquals(0, ReaderModeController.countWordsFromHtml("<div><br/></div>"))
    }

    @Test
    fun buildReaderHtmlRendersDarkRootClassAndSharpReadingTimeBadge() {
        val palette = ReaderPalette(
            background = "#000000",
            surface = "#111111",
            divider = "#222222",
            textPrimary = "#FFFFFF",
            textSecondary = "#AAAAAA",
            accent = "#E8923A",
        )
        val explicitArticle = ReaderArticle(
            originalUrl = "https://example.org/post",
            title = "Sample Article",
            byline = "Ada Lovelace",
            siteName = "Example",
            excerpt = "",
            contentHtml = "<p>Short body.</p>",
            wordCount = 660,
        )
        val darkHtml = ReaderModeController.buildReaderHtml(
            article = explicitArticle,
            palette = palette,
            appearance = ReaderAppearance(theme = ReaderTheme.DARK),
        )
        assertTrue(darkHtml.contains("<html class=\"theme-dark\">"))
        assertTrue(darkHtml.contains("<body class=\"theme-dark "))
        assertTrue(darkHtml.contains("<span class=\"corsac-reader-reading-time\">~3 min read</span>"))
        assertTrue(darkHtml.contains("<p class=\"corsac-reader-meta\">Example · Ada Lovelace</p>"))

        // Fallback word count from contentHtml when wordCount is 0.
        val body440 = "<p>${List(440) { "word" }.joinToString(" ")}</p>"
        val fallbackArticle = explicitArticle.copy(contentHtml = body440, wordCount = 0)
        val fallbackHtml = ReaderModeController.buildReaderHtml(
            article = fallbackArticle,
            palette = palette,
            appearance = ReaderAppearance(theme = ReaderTheme.LIGHT),
        )
        assertTrue(fallbackHtml.contains("<html class=\"theme-light\">"))
        assertTrue(fallbackHtml.contains("<span class=\"corsac-reader-reading-time\">~2 min read</span>"))

        // Zero-word body omits the badge completely.
        val emptyArticle = explicitArticle.copy(contentHtml = "", wordCount = 0)
        val emptyHtml = ReaderModeController.buildReaderHtml(
            article = emptyArticle,
            palette = palette,
        )
        assertFalse(emptyHtml.contains("<span class=\"corsac-reader-reading-time\">"))

        val css = context.assets.open(ReaderModeController.READER_CSS_ASSET_PATH)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        assertTrue(css.contains("html.theme-dark"))
        assertTrue(css.contains(".corsac-reader-reading-time"))
        assertTrue(css.contains("border-radius: 0;"))
        assertTrue(css.contains("box-shadow: none;"))
    }

    @Test
    fun readerModePreservesOriginalUrlSecurityAndHidesDataWarningInToolbar() {
        var state = TabState(
            tabId = "tab-reader",
            url = "https://en.wikipedia.org/wiki/Corsac_fox",
            isSecure = true,
            isReaderable = true,
            isReaderActive = true,
        )
        val delegate = SessionProgressDelegate { transform -> state = transform(state) }
        val dummySession = GeckoSession()

        delegate.onPageStart(dummySession, "data:text/html;charset=utf-8;base64,PGh0bWw+")
        assertEquals("https://en.wikipedia.org/wiki/Corsac_fox", state.url)
        assertTrue(state.isLoading)
        assertTrue(SessionProgressDelegate.shouldPreserveSecurityInReader(state, null))
        assertTrue(SessionProgressDelegate.shouldPreserveSecurityInReader(state, ""))
        assertFalse(SessionProgressDelegate.shouldPreserveSecurityInReader(state, "en.wikipedia.org"))

        delegate.onPageStart(dummySession, "https://example.org/next")
        assertEquals("https://example.org/next", state.url)

        val themedContext = ThemeController.wrapWithActiveTheme(context)
        val toolbar = BrowserToolbarView(themedContext)
        val activeReaderState = TabState(
            tabId = "tab-reader",
            url = "https://en.wikipedia.org/wiki/Corsac_fox",
            isSecure = true,
            isReaderable = true,
            isReaderActive = true,
        )
        toolbar.render(activeReaderState)
        val urlText = toolbar.findViewById<TextView>(R.id.url_display).text.toString()
        val securityIcon = toolbar.findViewById<ImageView>(R.id.btn_security)
        val readerBtn = toolbar.findViewById<ImageView>(R.id.btn_reader)
        assertTrue(urlText.contains("en.wikipedia.org"))
        assertFalse(urlText.contains("data:text/html"))
        assertEquals(View.VISIBLE, securityIcon.visibility)
        assertEquals(R.drawable.ic_lock, shadowOf(securityIcon.drawable).createdFromResId)
        assertTrue(readerBtn.isSelected)

        // Defensive fallback: if a data: URI ever arrives while Reader is active, hide warning triangle.
        toolbar.render(
            activeReaderState.copy(
                url = "data:text/html;charset=utf-8;base64,PGh0bWw+",
                isSecure = false,
            ),
        )
        assertEquals(View.GONE, securityIcon.visibility)
    }
}
