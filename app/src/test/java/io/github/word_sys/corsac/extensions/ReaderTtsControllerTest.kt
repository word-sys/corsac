// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.content.Context
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.extensions.ReaderTtsController.PlaybackState
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ReaderTtsControllerTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private class FakeTtsEngine(
        val onReady: (Boolean) -> Unit,
        val onDone: (String) -> Unit,
        val onError: (String) -> Unit,
    ) : ReaderTtsController.TtsEngine {
        var lastRate: Float = -1f
        var lastLocale: Locale? = null
        val spoken = mutableListOf<Pair<String, String>>()
        var stopCount = 0
        var shutdownCount = 0

        override fun setSpeechRate(rate: Float) {
            lastRate = rate
        }

        override fun setLanguage(locale: Locale): Int {
            lastLocale = locale
            return 0
        }

        override fun speak(text: String, utteranceId: String): Boolean {
            spoken.add(utteranceId to text)
            return true
        }

        override fun stop() {
            stopCount += 1
        }

        override fun shutdown() {
            shutdownCount += 1
        }
    }

    @Test
    fun extractPlainTextAndChunkingHandleHtmlEntitiesParagraphsAndLongSentences() {
        val article = ReaderArticle(
            originalUrl = "https://example.com/article",
            title = "Corsac Reader",
            byline = "Author",
            siteName = "Example",
            excerpt = "",
            contentHtml = "<p>Hello &amp; welcome&nbsp;to <b>Corsac</b>.</p>" +
                "<script>alert(1)</script>" +
                "<div>Second paragraph &mdash; crisp &amp; fast &#33;</div>",
            lang = "en-US",
        )
        val plain = ReaderTtsController.extractPlainText(article)
        assertTrue(plain.startsWith("Corsac Reader\n"))
        assertTrue(plain.contains("Hello & welcome to Corsac ."))
        assertTrue(plain.contains("Second paragraph — crisp & fast !"))
        assertFalse(plain.contains("alert(1)"))

        val longText = List(40) { "Sentence number $it is readable and crisp." }.joinToString(" ")
        val chunks = ReaderTtsController.chunkText(longText, maxChunkChars = 120)
        assertTrue(chunks.size > 5)
        assertTrue(chunks.all { it.length <= 120 })
        assertTrue(ReaderTtsController.chunkText("   ").isEmpty())
    }

    @Test
    fun clampSpeechRateHandlesBoundsNaNAndInfiniteValues() {
        assertEquals(0.5f, ReaderTtsController.clampSpeechRate(0.1f), 0.001f)
        assertEquals(2.0f, ReaderTtsController.clampSpeechRate(5.0f), 0.001f)
        assertEquals(1.0f, ReaderTtsController.clampSpeechRate(Float.NaN), 0.001f)
        assertEquals(1.0f, ReaderTtsController.clampSpeechRate(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(1.25f, ReaderTtsController.clampSpeechRate(1.25f), 0.001f)
    }

    @Test
    fun playPauseResumeRateChangeAndChunkProgressionStateMachine() {
        val context: Context = RuntimeEnvironment.getApplication()
        var fake: FakeTtsEngine? = null
        var createdCount = 0
        val controller = ReaderTtsController(context) { _, onReady, onDone, onError ->
            createdCount += 1
            FakeTtsEngine(onReady, onDone, onError).also { fake = it }
        }
        // Engine must stay lazy until start() is called.
        assertEquals(0, createdCount)

        val firstPara = "Sentence alpha ".repeat(65).trim() + "."
        val secondPara = "Sentence beta ".repeat(65).trim() + "."
        val longArticle = ReaderArticle(
            originalUrl = "https://example.com/long",
            title = "Long Read",
            byline = "",
            siteName = "",
            excerpt = "",
            contentHtml = "<p>$firstPara</p><p>$secondPara</p>",
            lang = "en-GB",
        )

        assertTrue(controller.start("tab-1", longArticle))
        assertEquals(1, createdCount)
        assertEquals(PlaybackState.INITIALIZING, controller.state.playbackState)
        assertEquals(2, controller.state.totalChunks)

        fake!!.onReady(true)
        assertEquals(PlaybackState.PLAYING, controller.state.playbackState)
        assertEquals(Locale.forLanguageTag("en-GB"), fake!!.lastLocale)
        assertEquals(1, fake!!.spoken.size)
        val firstUtteranceId = fake!!.spoken.first().first

        controller.pause()
        assertEquals(PlaybackState.PAUSED, controller.state.playbackState)
        assertEquals(1, fake!!.stopCount)

        controller.resume()
        assertEquals(PlaybackState.PLAYING, controller.state.playbackState)
        val resumedUtteranceId = fake!!.spoken.last().first

        // Stale utterance completion from before pause must be ignored.
        fake!!.onDone(firstUtteranceId)
        assertEquals(0, controller.state.currentChunkIndex)

        assertEquals(1.25f, controller.stepSpeechRate(0.25f), 0.001f)
        assertEquals(1.25f, fake!!.lastRate, 0.001f)
        val ratedUtteranceId = fake!!.spoken.last().first
        assertTrue(ratedUtteranceId != resumedUtteranceId)

        fake!!.onDone(ratedUtteranceId)
        assertEquals(1, controller.state.currentChunkIndex)
        assertEquals(PlaybackState.PLAYING, controller.state.playbackState)

        // Finishing the final chunk stops and shuts down the TTS engine.
        val lastUtteranceId = fake!!.spoken.last().first
        fake!!.onDone(lastUtteranceId)
        assertEquals(PlaybackState.IDLE, controller.state.playbackState)
        assertEquals(1, fake!!.shutdownCount)
    }

    @Test
    fun stopIfMatchingTabAndShutdownReleaseEngineCleanly() {
        val context: Context = RuntimeEnvironment.getApplication()
        var fake: FakeTtsEngine? = null
        val controller = ReaderTtsController(context) { _, onReady, onDone, onError ->
            FakeTtsEngine(onReady, onDone, onError).also { fake = it }
        }
        val article = ReaderArticle(
            originalUrl = "https://example.com/short",
            title = "Short",
            byline = "",
            siteName = "",
            excerpt = "",
            contentHtml = "<p>Hello world.</p>",
        )

        controller.start("tab-A", article)
        fake!!.onReady(true)

        // Non-matching tab close must not interrupt active playback.
        controller.stopIfMatchingTab("tab-B")
        assertEquals(PlaybackState.PLAYING, controller.state.playbackState)
        assertEquals(0, fake!!.shutdownCount)

        controller.stopIfMatchingTab("tab-A")
        assertEquals(PlaybackState.IDLE, controller.state.playbackState)
        assertNull(controller.state.tabId)
        assertEquals(1, fake!!.shutdownCount)

        // Second start handles initialization failure cleanly.
        controller.start("tab-C", article)
        fake!!.onReady(false)
        assertEquals(PlaybackState.ERROR, controller.state.playbackState)
        controller.shutdown()
        assertEquals(PlaybackState.IDLE, controller.state.playbackState)
        assertEquals(1.0f, controller.state.speechRate, 0.001f)
    }

    @Test
    fun readerModeExitAndSessionCloseTriggerTtsCleanupCallback() {
        val context: Context = RuntimeEnvironment.getApplication()
        val installer = ExtensionInstaller(
            ExtensionManager(runtimeProvider = { error("GeckoRuntime not needed in unit test") }),
        )
        val controller = ReaderModeController(
            appContext = context,
            extensionInstaller = installer,
            warmSessionsProvider = { emptyList() },
        )
        val exitedTabs = mutableListOf<String>()
        controller.onReaderExited = { exitedTabs.add(it) }

        val session = CorsacSession(tabId = "tab-reader", isPrivate = false)
        controller.enterReaderMode(
            session,
            ReaderArticle(
                originalUrl = "https://example.com/post",
                title = "Post",
                byline = "",
                siteName = "",
                excerpt = "",
                contentHtml = "<p>Content</p>",
            ),
        )
        assertTrue(controller.isReaderActive("tab-reader"))

        assertTrue(controller.exitReaderMode(session))
        assertEquals(listOf("tab-reader"), exitedTabs)

        controller.enterReaderMode(
            session,
            ReaderArticle(
                originalUrl = "https://example.com/post2",
                title = "Post 2",
                byline = "",
                siteName = "",
                excerpt = "",
                contentHtml = "<p>Content 2</p>",
            ),
        )
        controller.onSessionClosing(session)
        assertEquals(listOf("tab-reader", "tab-reader"), exitedTabs)
    }
}
