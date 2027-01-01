// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ReaderAppearance
import io.github.word_sys.corsac.storage.ReaderTheme
import io.github.word_sys.corsac.ui.settings.ThemeController
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

data class ReaderArticle(
    val originalUrl: String,
    val title: String,
    val byline: String,
    val siteName: String,
    val excerpt: String,
    val contentHtml: String,
    val dir: String = "",
    val lang: String = "",
    val wordCount: Int = 0,
)

data class ReaderPalette(
    val background: String,
    val surface: String,
    val divider: String,
    val textPrimary: String,
    val textSecondary: String,
    val accent: String,
)

class ReaderModeController(
    private val appContext: Context,
    private val extensionInstaller: ExtensionInstaller,
    private val warmSessionsProvider: () -> List<CorsacSession>,
    private val appearanceProvider: () -> ReaderAppearance = { ReaderAppearance() },
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val lock = Any()
    private var installStarted = false
    @Volatile
    private var readerExtension: WebExtension? = null
    @Volatile
    private var backgroundPort: WebExtension.Port? = null

    private val sessionPorts = ConcurrentHashMap<String, WebExtension.Port>()
    private val activeArticles = ConcurrentHashMap<String, ReaderArticle>()
    private val lastReportedUrls = ConcurrentHashMap<String, String>()
    private val pendingParseCallbacks = ConcurrentHashMap<String, PendingParse>()
    private val sessionByGecko = ConcurrentHashMap<GeckoSession, CorsacSession>()

    private data class PendingParse(
        val callback: (ReaderArticle?) -> Unit,
        val timeoutRunnable: Runnable,
    )

    var customCssProvider: (() -> String)? = null
    var onReaderExited: ((String) -> Unit)? = null

    private val readerCssText: String? by lazy {
        runCatching {
            appContext.assets.open(READER_CSS_ASSET_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }.getOrNull()
    }

    private val backgroundMessageDelegate = object : WebExtension.MessageDelegate {
        override fun onMessage(
            nativeApp: String,
            message: Any,
            sender: WebExtension.MessageSender,
        ): GeckoResult<Any>? {
            if (nativeApp != NATIVE_APP) return null
            handleIncomingMessage(message, sender.session)
            return null
        }

        override fun onConnect(port: WebExtension.Port) {
            if (port.name != NATIVE_APP) return
            backgroundPort = port
            port.setDelegate(
                object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handleIncomingMessage(message, port.sender.session)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        if (backgroundPort === port) {
                            backgroundPort = null
                        }
                    }
                },
            )
        }
    }

    private val sessionMessageDelegate = object : WebExtension.MessageDelegate {
        override fun onMessage(
            nativeApp: String,
            message: Any,
            sender: WebExtension.MessageSender,
        ): GeckoResult<Any>? {
            if (nativeApp != NATIVE_APP) return null
            handleIncomingMessage(message, sender.session)
            return null
        }

        override fun onConnect(port: WebExtension.Port) {
            if (port.name != NATIVE_APP) return
            val session = resolveSession(port.sender.session)
            if (session != null) {
                sessionPorts[session.tabId] = port
            }
            port.setDelegate(
                object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handleIncomingMessage(message, port.sender.session ?: session?.session)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        if (session != null && sessionPorts[session.tabId] === port) {
                            sessionPorts.remove(session.tabId)
                        }
                    }
                },
            )
        }
    }

    fun ensureInstalled() {
        synchronized(lock) {
            if (installStarted) return
            installStarted = true
        }
        scope.launch {
            val result = extensionInstaller.installBuiltIn(appContext, ASSET_PATH)
            when (result) {
                is ExtensionInstaller.InstallResult.Success -> {
                    val ext = result.extension
                    readerExtension = ext
                    ext.setMessageDelegate(backgroundMessageDelegate, NATIVE_APP)
                    for (session in warmSessionsProvider()) {
                        bindSession(session)
                    }
                }
                else -> {
                    synchronized(lock) {
                        installStarted = false
                    }
                }
            }
        }
    }

    fun bindSession(session: CorsacSession) {
        sessionByGecko[session.session] = session
        val ext = readerExtension ?: return
        runOnMain {
            session.setExtensionMessageDelegate(ext, sessionMessageDelegate, NATIVE_APP)
        }
    }

    fun onSessionClosing(session: CorsacSession) {
        sessionByGecko.remove(session.session)
        sessionPorts.remove(session.tabId)
        val wasReaderActive = activeArticles.remove(session.tabId) != null
        lastReportedUrls.remove(session.tabId)
        cancelPendingParse(session.tabId, deliverNull = false)
        if (wasReaderActive) {
            onReaderExited?.invoke(session.tabId)
        }
        val ext = readerExtension ?: return
        runOnMain {
            session.setExtensionMessageDelegate(ext, null, NATIVE_APP)
        }
    }

    fun onSessionNavigated(session: CorsacSession, url: String) {
        if (url.startsWith("data:", ignoreCase = true) && isReaderActive(session.tabId)) {
            return
        }
        if (activeArticles.remove(session.tabId) != null || session.state.isReaderActive) {
            session.updateState { it.copy(isReaderActive = false, isReaderable = false) }
            onReaderExited?.invoke(session.tabId)
            return
        }
        val prevReportedUrl = lastReportedUrls[session.tabId]
        if (session.state.isReaderable && prevReportedUrl != null && prevReportedUrl != url) {
            session.updateState { it.copy(isReaderable = false) }
        }
    }

    fun isReaderActive(tabId: String): Boolean = activeArticles.containsKey(tabId)

    fun activeArticle(tabId: String): ReaderArticle? = activeArticles[tabId]

    fun toggleReaderMode(session: CorsacSession, onUnavailable: (() -> Unit)? = null) {
        if (isReaderActive(session.tabId) || session.state.isReaderActive) {
            exitReaderMode(session)
            return
        }
        requestParse(session) { article ->
            if (article == null) {
                onUnavailable?.invoke()
            } else {
                enterReaderMode(session, article)
            }
        }
    }

    fun requestParse(session: CorsacSession, callback: (ReaderArticle?) -> Unit) {
        ensureInstalled()
        cancelPendingParse(session.tabId, deliverNull = false)

        val tabPort = sessionPorts[session.tabId]
        val bgPort = backgroundPort
        val commandType: String
        val targetPort: WebExtension.Port
        if (tabPort != null) {
            targetPort = tabPort
            commandType = "parse"
        } else if (bgPort != null) {
            targetPort = bgPort
            commandType = "parseActiveTab"
        } else {
            runOnMain { callback(null) }
            return
        }

        val timeoutRunnable = Runnable {
            val expired = pendingParseCallbacks.remove(session.tabId)
            expired?.callback?.invoke(null)
        }
        pendingParseCallbacks[session.tabId] = PendingParse(callback, timeoutRunnable)
        mainHandler.postDelayed(timeoutRunnable, PARSE_TIMEOUT_MS)

        try {
            targetPort.postMessage(JSONObject().put("type", commandType))
        } catch (_: Throwable) {
            cancelPendingParse(session.tabId, deliverNull = true)
        }
    }

    fun enterReaderMode(session: CorsacSession, article: ReaderArticle) {
        activeArticles[session.tabId] = article
        session.updateState {
            it.copy(
                url = article.originalUrl.ifBlank { it.url },
                title = article.title.ifBlank { it.title },
                isReaderable = true,
                isReaderActive = true,
            )
        }
        renderArticle(session, article)
    }

    fun rerenderActiveReader(session: CorsacSession): Boolean {
        val article = activeArticles[session.tabId] ?: return false
        renderArticle(session, article)
        return true
    }

    fun exitReaderMode(session: CorsacSession): Boolean {
        val article = activeArticles.remove(session.tabId)
        if (article == null && !session.state.isReaderActive) {
            return false
        }
        val originalUrl = article?.originalUrl?.takeIf { it.isNotBlank() }
            ?: session.state.url.takeIf {
                it.isNotBlank() && !it.startsWith("data:", ignoreCase = true)
            }
        session.updateState { it.copy(isReaderActive = false) }
        onReaderExited?.invoke(session.tabId)
        if (originalUrl != null) {
            session.loadUrl(originalUrl)
        } else if (session.state.canGoBack) {
            session.goBack()
        }
        return true
    }

    private fun renderArticle(session: CorsacSession, article: ReaderArticle) {
        val html = buildReaderHtml(
            article = article,
            palette = readThemePalette(),
            customCss = customCssProvider?.invoke(),
            appearance = appearanceProvider(),
            baseStylesheet = readerCssText,
        )
        runOnMain {
            session.session.load(
                GeckoSession.Loader().data(
                    html.toByteArray(Charsets.UTF_8),
                    "text/html;charset=utf-8",
                ),
            )
        }
    }

    private fun handleIncomingMessage(message: Any, geckoSession: GeckoSession?) {
        val json = toJsonObject(message) ?: return
        val type = json.optString("type")
        val url = json.optString("url")
        val session = resolveTargetSession(geckoSession, url, type == "article") ?: return

        when (type) {
            "readerable" -> {
                if (isReaderActive(session.tabId)) return
                val readerable = json.optBoolean("readerable", false)
                if (url.isNotBlank()) {
                    lastReportedUrls[session.tabId] = url
                }
                runOnMain {
                    if (session.state.isReaderable != readerable) {
                        session.updateState { it.copy(isReaderable = readerable) }
                    }
                }
            }
            "article" -> {
                val ok = json.optBoolean("ok", false)
                val rawContent = json.optString("content")
                val article = if (ok && rawContent.isNotBlank()) {
                    ReaderArticle(
                        originalUrl = url.ifBlank { session.state.url },
                        title = json.optString("title"),
                        byline = json.optString("byline"),
                        siteName = json.optString("siteName"),
                        excerpt = json.optString("excerpt"),
                        contentHtml = rawContent,
                        dir = json.optString("dir"),
                        lang = json.optString("lang"),
                        wordCount = json.optInt("wordCount", 0),
                    )
                } else {
                    null
                }
                val pending = pendingParseCallbacks.remove(session.tabId) ?: return
                mainHandler.removeCallbacks(pending.timeoutRunnable)
                runOnMain { pending.callback(article) }
            }
        }
    }

    private fun resolveSession(geckoSession: GeckoSession?): CorsacSession? {
        if (geckoSession == null) return null
        sessionByGecko[geckoSession]?.let { return it }
        return warmSessionsProvider().firstOrNull { it.session === geckoSession }?.also {
            sessionByGecko[geckoSession] = it
        }
    }

    private fun resolveTargetSession(
        geckoSession: GeckoSession?,
        url: String,
        isArticleResponse: Boolean,
    ): CorsacSession? {
        resolveSession(geckoSession)?.let { return it }
        val sessions = warmSessionsProvider()
        if (url.isNotBlank()) {
            sessions.firstOrNull { it.state.url == url }?.let { return it }
        }
        if (isArticleResponse && pendingParseCallbacks.size == 1) {
            val soleTabId = pendingParseCallbacks.keys().nextElement()
            sessions.firstOrNull { it.tabId == soleTabId }?.let { return it }
        }
        return null
    }

    private fun cancelPendingParse(tabId: String, deliverNull: Boolean) {
        val pending = pendingParseCallbacks.remove(tabId) ?: return
        mainHandler.removeCallbacks(pending.timeoutRunnable)
        if (deliverNull) {
            runOnMain { pending.callback(null) }
        }
    }

    private fun readThemePalette(): ReaderPalette {
        val tokens = ThemeController.activeTokens(appContext)
        fun colorHex(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        return ReaderPalette(
            background = colorHex(tokens.bg),
            surface = colorHex(tokens.surface),
            divider = colorHex(tokens.divider),
            textPrimary = colorHex(tokens.textPrimary),
            textSecondary = colorHex(tokens.textSecondary),
            accent = colorHex(tokens.accent),
        )
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        const val EXTENSION_ID = "corsac-reader@corsac.local"
        const val ASSET_PATH = "extensions/corsac-reader"
        const val READER_CSS_ASSET_PATH = "extensions/corsac-reader/reader.css"
        const val NATIVE_APP = "corsacReader"
        const val READING_WORDS_PER_MINUTE = 220
        const val READER_CSP =
            "default-src 'none'; img-src https: http: data:; style-src 'unsafe-inline'; " +
                "font-src 'none'; script-src 'none'; object-src 'none'; frame-src 'none'; " +
                "base-uri 'none';"
        private const val PARSE_TIMEOUT_MS = 4_000L
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val HTML_ENTITY_REGEX = Regex("&(?:#\\d+|#x[0-9a-fA-F]+|[a-zA-Z]+);")
        private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")

        fun resolveEffectiveReaderTheme(
            explicitTheme: ReaderTheme?,
            isAppPaletteDark: Boolean,
        ): ReaderTheme = explicitTheme ?: if (isAppPaletteDark) ReaderTheme.DARK else ReaderTheme.LIGHT

        fun countWordsFromHtml(html: String): Int {
            if (html.isBlank()) return 0
            val withoutTags = HTML_TAG_REGEX.replace(html, " ")
            val plain = HTML_ENTITY_REGEX.replace(withoutTags, " ").trim()
            if (plain.isEmpty()) return 0
            return plain.split(WHITESPACE_SPLIT_REGEX).count { it.isNotEmpty() }
        }

        fun estimateReadingTimeMinutes(
            wordCount: Int,
            wordsPerMinute: Int = READING_WORDS_PER_MINUTE,
        ): Int {
            if (wordCount <= 0 || wordsPerMinute <= 0) return 0
            return round(wordCount.toDouble() / wordsPerMinute.toDouble()).toInt().coerceAtLeast(1)
        }

        fun formatReadingTimeBadge(minutes: Int): String =
            if (minutes <= 0) "" else "~$minutes min read"

        private val BLOCKED_CONTAINER_REGEX = Regex(
            "<(script|style|iframe|frame|frameset|object|embed|applet|noscript|template|svg|math)\\b[^>]*>[\\s\\S]*?</\\1\\s*>",
            RegexOption.IGNORE_CASE,
        )
        private val BLOCKED_VOID_TAG_REGEX = Regex(
            "<(script|style|iframe|frame|object|embed|applet|meta|link|base|input|button|select|textarea)\\b[^>]*/?>",
            RegexOption.IGNORE_CASE,
        )
        private val EVENT_HANDLER_ATTR_REGEX = Regex(
            "\\s+on[a-z]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)",
            RegexOption.IGNORE_CASE,
        )
        private val STYLE_ATTR_REGEX = Regex(
            "\\s+(style|srcdoc|formaction|xlink:href)\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)",
            RegexOption.IGNORE_CASE,
        )
        private val URL_ATTR_REGEX = Regex(
            "(\\s+(?:href|src)\\s*=\\s*)(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
            RegexOption.IGNORE_CASE,
        )

        private fun toJsonObject(message: Any): JSONObject? = when (message) {
            is JSONObject -> message
            is Map<*, *> -> runCatching { JSONObject(message) }.getOrNull()
            is String -> runCatching { JSONObject(message) }.getOrNull()
            else -> null
        }

        fun escapeHtml(text: String): String = buildString(text.length) {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }

        fun sanitizeArticleHtml(rawHtml: String): String {
            var cleaned = rawHtml
            // Loop to guard against nested blocked containers like <scr<script>ipt>.
            var previous: String
            do {
                previous = cleaned
                cleaned = BLOCKED_CONTAINER_REGEX.replace(cleaned, "")
            } while (cleaned != previous)
            cleaned = BLOCKED_VOID_TAG_REGEX.replace(cleaned, "")
            cleaned = EVENT_HANDLER_ATTR_REGEX.replace(cleaned, "")
            cleaned = STYLE_ATTR_REGEX.replace(cleaned, "")
            cleaned = URL_ATTR_REGEX.replace(cleaned) { match ->
                val prefix = match.groupValues[1]
                val rawValue = match.groupValues[2]
                    .ifEmpty { match.groupValues[3] }
                    .ifEmpty { match.groupValues[4] }
                val trimmed = rawValue.trim()
                val lower = trimmed.lowercase(Locale.ROOT)
                val attrName = prefix.trim().lowercase(Locale.ROOT)
                val allowed = when {
                    attrName.startsWith("src") ->
                        lower.startsWith("https://") ||
                            lower.startsWith("http://") ||
                            lower.startsWith("data:image/")
                    else ->
                        lower.startsWith("https://") ||
                            lower.startsWith("http://") ||
                            lower.startsWith("mailto:") ||
                            lower.startsWith("#") ||
                            lower.startsWith("/")
                }
                if (allowed) {
                    "$prefix\"${escapeHtml(trimmed)}\""
                } else {
                    ""
                }
            }
            return cleaned
        }

        fun buildReaderHtml(
            article: ReaderArticle,
            palette: ReaderPalette,
            customCss: String? = null,
            appearance: ReaderAppearance = ReaderAppearance(),
            baseStylesheet: String? = null,
        ): String {
            val langAttr = if (article.lang.isNotBlank()) {
                " lang=\"${escapeHtml(article.lang)}\""
            } else {
                ""
            }
            val dirAttr = when (article.dir.lowercase(Locale.ROOT)) {
                "rtl" -> " dir=\"rtl\""
                "ltr" -> " dir=\"ltr\""
                else -> ""
            }
            val titleText = escapeHtml(article.title.ifBlank { article.originalUrl })
            val metaParts = buildList {
                if (article.siteName.isNotBlank()) add(escapeHtml(article.siteName))
                if (article.byline.isNotBlank()) add(escapeHtml(article.byline))
            }
            val sanitizedBody = sanitizeArticleHtml(article.contentHtml)
            val effectiveWordCount = if (article.wordCount > 0) {
                article.wordCount
            } else {
                countWordsFromHtml(sanitizedBody)
            }
            val readingMinutes = estimateReadingTimeMinutes(effectiveWordCount)
            val readingBadge = formatReadingTimeBadge(readingMinutes)
            val metaRowHtml = if (readingBadge.isNotEmpty() || metaParts.isNotEmpty()) {
                buildString {
                    append("<div class=\"corsac-reader-meta-row\">")
                    if (readingBadge.isNotEmpty()) {
                        append("<span class=\"corsac-reader-reading-time\">")
                        append(escapeHtml(readingBadge))
                        append("</span>")
                    }
                    if (metaParts.isNotEmpty()) {
                        append("<p class=\"corsac-reader-meta\">")
                        append(metaParts.joinToString(" · "))
                        append("</p>")
                    }
                    append("</div>")
                }
            } else {
                ""
            }
            val clampedFontSize = appearance.fontSizePx.coerceIn(
                CorsacPreferences.MIN_READER_FONT_SIZE_PX,
                CorsacPreferences.MAX_READER_FONT_SIZE_PX,
            )
            val fallbackCss = """
                :root,
                html.theme-dark,
                body.theme-dark {
                    --reader-bg: ${palette.background};
                    --reader-surface: ${palette.surface};
                    --reader-divider: ${palette.divider};
                    --reader-text: ${palette.textPrimary};
                    --reader-muted: ${palette.textSecondary};
                    --reader-accent: ${palette.accent};
                }
                * { box-sizing: border-box; border-radius: 0; box-shadow: none; }
                html, body {
                    margin: 0;
                    padding: 0;
                    background: var(--reader-bg);
                    color: var(--reader-text);
                    font-family: sans-serif;
                    font-size: var(--reader-font-size, 18px);
                    line-height: 1.65;
                    -webkit-text-size-adjust: 100%;
                }
                .corsac-reader-main {
                    max-width: 720px;
                    margin: 0 auto;
                    padding: 20px 18px 56px;
                }
                .corsac-reader-header {
                    border-bottom: 1px solid var(--reader-divider);
                    margin-bottom: 20px;
                    padding-bottom: 14px;
                }
                .corsac-reader-title {
                    margin: 0 0 8px;
                    font-size: 1.55em;
                    line-height: 1.25;
                    font-weight: 700;
                }
                .corsac-reader-meta-row {
                    display: flex;
                    flex-wrap: wrap;
                    align-items: center;
                    gap: 8px;
                }
                .corsac-reader-reading-time {
                    display: inline-block;
                    padding: 2px 6px;
                    border: 1px solid var(--reader-divider);
                    background: var(--reader-surface);
                    color: var(--reader-text);
                    font-size: 0.78em;
                    font-weight: 700;
                    line-height: 1.3;
                    border-radius: 0;
                    box-shadow: none;
                }
                .corsac-reader-meta {
                    margin: 0;
                    font-size: 0.85em;
                    color: var(--reader-muted);
                }
                a { color: var(--reader-accent); text-decoration: underline; }
                img, video { max-width: 100%; height: auto; display: block; margin: 14px 0; }
                blockquote {
                    margin: 16px 0;
                    padding: 10px 14px;
                    border-left: 3px solid var(--reader-accent);
                    background: var(--reader-surface);
                }
                pre, code {
                    font-family: monospace;
                    background: var(--reader-surface);
                }
                pre { padding: 12px; overflow-x: auto; border: 1px solid var(--reader-divider); }
                table { width: 100%; border-collapse: collapse; margin: 16px 0; }
                th, td { border: 1px solid var(--reader-divider); padding: 6px 8px; text-align: left; }
                hr { border: 0; border-top: 1px solid var(--reader-divider); margin: 22px 0; }
            """.trimIndent()
            val resolvedCss = baseStylesheet?.takeIf { it.isNotBlank() } ?: fallbackCss
            val sizeOverrideCss = ":root { --reader-font-size: ${clampedFontSize}px; }"
            val extraCss = customCss?.takeIf { it.isNotBlank() }.orEmpty()
            val htmlClassAttr = " class=\"${appearance.theme.cssClass}\""
            val bodyClass = "${appearance.theme.cssClass} ${appearance.font.cssClass}"
            return buildString(sanitizedBody.length + resolvedCss.length + extraCss.length + 512) {
                append("<!DOCTYPE html>")
                append("<html").append(htmlClassAttr).append(langAttr).append(dirAttr).append(">")
                append("<head>")
                append("<meta charset=\"utf-8\">")
                append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                append("<meta http-equiv=\"Content-Security-Policy\" content=\"")
                append(READER_CSP)
                append("\">")
                append("<title>").append(titleText).append("</title>")
                append("<style>").append(resolvedCss)
                append('\n').append(sizeOverrideCss)
                if (extraCss.isNotEmpty()) {
                    append('\n').append(extraCss)
                }
                append("</style>")
                append("</head>")
                append("<body class=\"").append(bodyClass).append("\"><main class=\"corsac-reader-main\">")
                append("<header class=\"corsac-reader-header\">")
                append("<h1 class=\"corsac-reader-title\">").append(titleText).append("</h1>")
                append(metaRowHtml)
                append("</header>")
                append("<article class=\"corsac-reader-body\">")
                append(sanitizedBody)
                append("</article>")
                append("</main></body></html>")
            }
        }
    }
}
