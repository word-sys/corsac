// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class ReaderTtsController(
    context: Context,
    private val engineFactory: (
        Context,
        onReady: (Boolean) -> Unit,
        onDone: (String) -> Unit,
        onError: (String) -> Unit,
    ) -> TtsEngine = defaultEngineFactory(),
) {
    interface TtsEngine {
        fun setSpeechRate(rate: Float)
        fun setLanguage(locale: Locale): Int
        fun speak(text: String, utteranceId: String): Boolean
        fun stop()
        fun shutdown()
    }

    enum class PlaybackState {
        IDLE,
        INITIALIZING,
        PLAYING,
        PAUSED,
        ERROR,
    }

    data class UiState(
        val tabId: String? = null,
        val articleTitle: String = "",
        val playbackState: PlaybackState = PlaybackState.IDLE,
        val speechRate: Float = DEFAULT_SPEECH_RATE,
        val currentChunkIndex: Int = 0,
        val totalChunks: Int = 0,
    ) {
        val isActive: Boolean
            get() = playbackState == PlaybackState.INITIALIZING ||
                playbackState == PlaybackState.PLAYING ||
                playbackState == PlaybackState.PAUSED
    }

    private val appContext = context.applicationContext ?: context
    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: TtsEngine? = null
    private var engineReady = false
    private var pendingLocale: Locale = Locale.getDefault()
    private var chunks: List<String> = emptyList()
    private var currentChunkIndex = 0
    private var utteranceSequence = 0L
    private var activeUtteranceId: String? = null

    var onStateChanged: ((UiState) -> Unit)? = null

    var state: UiState = UiState()
        private set

    fun start(tabId: String, article: ReaderArticle): Boolean {
        val plainText = extractPlainText(article)
        val parsedChunks = chunkText(plainText)
        if (parsedChunks.isEmpty()) {
            return false
        }
        chunks = parsedChunks
        currentChunkIndex = 0
        pendingLocale = resolveLocale(article.lang)
        activeUtteranceId = null

        val rate = clampSpeechRate(state.speechRate)
        if (engine == null) {
            updateState(
                UiState(
                    tabId = tabId,
                    articleTitle = article.title.ifBlank { article.originalUrl },
                    playbackState = PlaybackState.INITIALIZING,
                    speechRate = rate,
                    currentChunkIndex = 0,
                    totalChunks = parsedChunks.size,
                ),
            )
            engineReady = false
            engine = engineFactory(
                appContext,
                { success -> handleEngineReady(success) },
                { utteranceId -> handleUtteranceDone(utteranceId) },
                { utteranceId -> handleUtteranceError(utteranceId) },
            )
        } else if (engineReady) {
            engine?.setSpeechRate(rate)
            engine?.setLanguage(pendingLocale)
            updateState(
                UiState(
                    tabId = tabId,
                    articleTitle = article.title.ifBlank { article.originalUrl },
                    playbackState = PlaybackState.PLAYING,
                    speechRate = rate,
                    currentChunkIndex = 0,
                    totalChunks = parsedChunks.size,
                ),
            )
            speakCurrentChunk()
        } else {
            updateState(
                UiState(
                    tabId = tabId,
                    articleTitle = article.title.ifBlank { article.originalUrl },
                    playbackState = PlaybackState.INITIALIZING,
                    speechRate = rate,
                    currentChunkIndex = 0,
                    totalChunks = parsedChunks.size,
                ),
            )
        }
        return true
    }

    fun pause() {
        if (state.playbackState != PlaybackState.PLAYING &&
            state.playbackState != PlaybackState.INITIALIZING
        ) {
            return
        }
        activeUtteranceId = null
        runCatching { engine?.stop() }
        updateState(state.copy(playbackState = PlaybackState.PAUSED))
    }

    fun resume() {
        if (state.playbackState != PlaybackState.PAUSED || chunks.isEmpty()) return
        if (!engineReady) {
            updateState(state.copy(playbackState = PlaybackState.INITIALIZING))
            return
        }
        updateState(state.copy(playbackState = PlaybackState.PLAYING))
        speakCurrentChunk()
    }

    fun togglePlayPause() {
        when (state.playbackState) {
            PlaybackState.PLAYING,
            PlaybackState.INITIALIZING,
            -> pause()
            PlaybackState.PAUSED -> resume()
            PlaybackState.IDLE,
            PlaybackState.ERROR,
            -> Unit
        }
    }

    fun setSpeechRate(rate: Float): Float {
        val clamped = clampSpeechRate(rate)
        engine?.setSpeechRate(clamped)
        updateState(state.copy(speechRate = clamped))
        if (state.playbackState == PlaybackState.PLAYING && engineReady && chunks.isNotEmpty()) {
            speakCurrentChunk()
        }
        return clamped
    }

    fun stepSpeechRate(delta: Float): Float = setSpeechRate(state.speechRate + delta)

    fun stop() {
        shutdownInternal(resetRate = false)
    }

    fun stopIfMatchingTab(tabId: String) {
        if (state.tabId == tabId) {
            shutdownInternal(resetRate = false)
        }
    }

    fun shutdown() {
        shutdownInternal(resetRate = true)
    }

    private fun shutdownInternal(resetRate: Boolean) {
        activeUtteranceId = null
        chunks = emptyList()
        currentChunkIndex = 0
        engineReady = false
        val currentEngine = engine
        engine = null
        if (currentEngine != null) {
            runCatching { currentEngine.stop() }
            runCatching { currentEngine.shutdown() }
        }
        val nextRate = if (resetRate) DEFAULT_SPEECH_RATE else state.speechRate
        updateState(UiState(speechRate = nextRate))
    }

    private fun handleEngineReady(success: Boolean) {
        if (engine == null) return
        if (!success) {
            activeUtteranceId = null
            updateState(state.copy(playbackState = PlaybackState.ERROR))
            return
        }
        engineReady = true
        engine?.setSpeechRate(clampSpeechRate(state.speechRate))
        engine?.setLanguage(pendingLocale)
        if (state.playbackState == PlaybackState.INITIALIZING && chunks.isNotEmpty()) {
            updateState(state.copy(playbackState = PlaybackState.PLAYING))
            speakCurrentChunk()
        }
    }

    private fun handleUtteranceDone(utteranceId: String) {
        if (utteranceId != activeUtteranceId) return
        if (state.playbackState != PlaybackState.PLAYING) return
        val nextIndex = currentChunkIndex + 1
        if (nextIndex >= chunks.size) {
            shutdownInternal(resetRate = false)
            return
        }
        currentChunkIndex = nextIndex
        updateState(state.copy(currentChunkIndex = currentChunkIndex))
        speakCurrentChunk()
    }

    private fun handleUtteranceError(utteranceId: String) {
        if (utteranceId != activeUtteranceId) return
        activeUtteranceId = null
        updateState(state.copy(playbackState = PlaybackState.ERROR))
    }

    private fun speakCurrentChunk() {
        val currentEngine = engine ?: return
        val text = chunks.getOrNull(currentChunkIndex) ?: run {
            shutdownInternal(resetRate = false)
            return
        }
        utteranceSequence += 1L
        val utteranceId = "corsac-reader-tts-$utteranceSequence"
        activeUtteranceId = utteranceId
        val started = runCatching { currentEngine.speak(text, utteranceId) }.getOrDefault(false)
        if (!started) {
            activeUtteranceId = null
            updateState(state.copy(playbackState = PlaybackState.ERROR))
        }
    }

    private fun updateState(next: UiState) {
        state = next
        if (Looper.myLooper() == Looper.getMainLooper()) {
            onStateChanged?.invoke(next)
        } else {
            mainHandler.post { onStateChanged?.invoke(next) }
        }
    }

    private class AndroidTtsEngine(
        context: Context,
        onReady: (Boolean) -> Unit,
        onDone: (String) -> Unit,
        onError: (String) -> Unit,
    ) : TtsEngine {
        private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
            onReady(status == TextToSpeech.SUCCESS)
        }.apply {
            setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId != null) {
                            onDone(utteranceId)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId != null) {
                            onError(utteranceId)
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId != null) {
                            onError(utteranceId)
                        }
                    }
                },
            )
        }

        override fun setSpeechRate(rate: Float) {
            runCatching { tts.setSpeechRate(clampSpeechRate(rate)) }
        }

        override fun setLanguage(locale: Locale): Int =
            runCatching { tts.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)

        override fun speak(text: String, utteranceId: String): Boolean =
            runCatching {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.SUCCESS
            }.getOrDefault(false)

        override fun stop() {
            runCatching { tts.stop() }
        }

        override fun shutdown() {
            runCatching { tts.shutdown() }
        }
    }

    companion object {
        const val MIN_SPEECH_RATE = 0.5f
        const val MAX_SPEECH_RATE = 2.0f
        const val DEFAULT_SPEECH_RATE = 1.0f
        const val SPEECH_RATE_STEP = 0.25f
        const val MAX_CHUNK_CHARS = 1_500

        private val BLOCK_BREAK_REGEX = Regex(
            "</?(?:p|div|br|li|ul|ol|h[1-6]|blockquote|tr|section|article|header|footer|hr)\\b[^>]*>",
            RegexOption.IGNORE_CASE,
        )
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val NUMERIC_ENTITY_REGEX = Regex("&#(\\d+);")
        private val HEX_ENTITY_REGEX = Regex("&#x([0-9a-fA-F]+);")
        private val INLINE_WHITESPACE_REGEX = Regex("[\\t ]+")
        private val MULTI_NEWLINE_REGEX = Regex("\\n{2,}")
        private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
        private val WORD_SPLIT_REGEX = Regex("\\s+")

        private fun defaultEngineFactory(): (
            Context,
            (Boolean) -> Unit,
            (String) -> Unit,
            (String) -> Unit,
        ) -> TtsEngine = { ctx, onReady, onDone, onError ->
            AndroidTtsEngine(ctx, onReady, onDone, onError)
        }

        fun clampSpeechRate(rate: Float): Float {
            if (!rate.isFinite()) return DEFAULT_SPEECH_RATE
            return rate.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)
        }

        fun resolveLocale(langTag: String): Locale {
            val trimmed = langTag.trim()
            if (trimmed.isEmpty()) return Locale.getDefault()
            val candidate = Locale.forLanguageTag(trimmed)
            return if (candidate.language.isNullOrBlank()) Locale.getDefault() else candidate
        }

        fun extractPlainText(article: ReaderArticle): String {
            val sanitized = ReaderModeController.sanitizeArticleHtml(article.contentHtml)
            val withBreaks = BLOCK_BREAK_REGEX.replace(sanitized, "\n")
            val stripped = HTML_TAG_REGEX.replace(withBreaks, " ")
            val decoded = decodeHtmlEntities(stripped)
            val normalizedLines = decoded
                .lineSequence()
                .map { INLINE_WHITESPACE_REGEX.replace(it, " ").trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            val body = MULTI_NEWLINE_REGEX.replace(normalizedLines, "\n").trim()
            val title = article.title.trim()
            return when {
                title.isEmpty() -> body
                body.isEmpty() -> title
                body.startsWith(title, ignoreCase = true) -> body
                else -> "$title\n$body"
            }
        }

        fun chunkText(plainText: String, maxChunkChars: Int = MAX_CHUNK_CHARS): List<String> {
            val limit = maxChunkChars.coerceAtLeast(1)
            val trimmed = plainText.trim()
            if (trimmed.isEmpty()) return emptyList()

            val result = ArrayList<String>()
            val current = StringBuilder()

            fun flush() {
                val value = current.toString().trim()
                if (value.isNotEmpty()) {
                    result.add(value)
                }
                current.setLength(0)
            }

            fun appendSegment(segment: String) {
                val piece = segment.trim()
                if (piece.isEmpty()) return
                if (piece.length > limit) {
                    flush()
                    var start = 0
                    while (start < piece.length) {
                        val end = (start + limit).coerceAtMost(piece.length)
                        result.add(piece.substring(start, end))
                        start = end
                    }
                    return
                }
                if (current.isEmpty()) {
                    current.append(piece)
                } else if (current.length + 1 + piece.length <= limit) {
                    current.append(' ').append(piece)
                } else {
                    flush()
                    current.append(piece)
                }
            }

            for (paragraph in trimmed.split('\n')) {
                val cleanPara = paragraph.trim()
                if (cleanPara.isEmpty()) continue
                if (cleanPara.length <= limit) {
                    appendSegment(cleanPara)
                    continue
                }
                for (sentence in SENTENCE_SPLIT_REGEX.split(cleanPara)) {
                    val cleanSentence = sentence.trim()
                    if (cleanSentence.isEmpty()) continue
                    if (cleanSentence.length <= limit) {
                        appendSegment(cleanSentence)
                    } else {
                        for (word in WORD_SPLIT_REGEX.split(cleanSentence)) {
                            appendSegment(word)
                        }
                    }
                }
            }
            flush()
            return result
        }

        private fun decodeHtmlEntities(text: String): String {
            var out = text
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&mdash;", "—")
                .replace("&ndash;", "–")
                .replace("&hellip;", "…")
            out = NUMERIC_ENTITY_REGEX.replace(out) { match ->
                val code = match.groupValues[1].toIntOrNull()
                if (code != null && code in 1..0x10FFFF) {
                    String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            out = HEX_ENTITY_REGEX.replace(out) { match ->
                val code = match.groupValues[1].toIntOrNull(16)
                if (code != null && code in 1..0x10FFFF) {
                    String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            return out
        }
    }
}
