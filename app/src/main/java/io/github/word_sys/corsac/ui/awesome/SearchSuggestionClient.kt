// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.os.Handler
import android.os.Looper
import io.github.word_sys.corsac.storage.SearchEngine
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest

class SearchSuggestionClient(
    private val runtimeProvider: () -> GeckoRuntime? = { null },
    private val maxResults: Int = DEFAULT_MAX_RESULTS,
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "corsac-search-suggest").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestGeneration = AtomicInteger(0)
    private var pendingDebounce: Runnable? = null
    private var inFlightFuture: Future<*>? = null

    fun requestSuggestions(
        query: String,
        engine: SearchEngine,
        enabled: Boolean,
        isPrivate: Boolean,
        allowInPrivate: Boolean = false,
        onResult: (List<String>) -> Unit,
    ) {
        cancel()
        val trimmed = query.trim()
        if (!enabled || (isPrivate && !allowInPrivate) || trimmed.isEmpty()) {
            onResult(emptyList())
            return
        }
        val suggestionUrl = engine.buildSuggestionUrl(trimmed)
        if (suggestionUrl.isNullOrBlank()) {
            onResult(emptyList())
            return
        }

        val generation = requestGeneration.get()
        val runnable = Runnable {
            if (requestGeneration.get() != generation) return@Runnable
            inFlightFuture = executor.submit {
                val results = fetchSuggestions(suggestionUrl)
                if (Thread.currentThread().isInterrupted || requestGeneration.get() != generation) {
                    return@submit
                }
                mainHandler.post {
                    if (requestGeneration.get() == generation) {
                        onResult(results)
                    }
                }
            }
        }
        pendingDebounce = runnable
        mainHandler.postDelayed(runnable, DEBOUNCE_MS)
    }

    suspend fun fetch(
        query: String,
        engine: SearchEngine,
        enabled: Boolean,
        isPrivate: Boolean,
        allowInPrivate: Boolean = false,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): List<String> {
        val trimmed = query.trim()
        if (!enabled || (isPrivate && !allowInPrivate) || trimmed.isEmpty()) {
            return emptyList()
        }
        val suggestionUrl = engine.buildSuggestionUrl(trimmed)
        if (suggestionUrl.isNullOrBlank()) {
            return emptyList()
        }
        return withContext(ioDispatcher) {
            if (!isActive) emptyList() else fetchSuggestions(suggestionUrl)
        }
    }

    fun cancel() {
        requestGeneration.incrementAndGet()
        pendingDebounce?.let(mainHandler::removeCallbacks)
        pendingDebounce = null
        inFlightFuture?.cancel(true)
        inFlightFuture = null
    }

    fun shutdown() {
        cancel()
        executor.shutdownNow()
    }

    private fun fetchSuggestions(url: String): List<String> {
        val body = try {
            fetchWithHttpUrlConnection(url)
        } catch (_: SSLException) {
            // Fall back to Gecko's NSS stack when Android 6 lacks modern TLS/root support.
            fetchWithGeckoExecutor(url)
        } catch (_: IOException) {
            null
        }
        if (body.isNullOrBlank()) return emptyList()
        return parseOpenSearchJson(body, maxResults)
    }

    private fun fetchWithHttpUrlConnection(url: String): String? {
        val connection = URL(url).openConnection() as? HttpURLConnection ?: return null
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.useCaches = false
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299) {
                null
            } else {
                connection.inputStream.use { readBoundedUtf8(it) }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchWithGeckoExecutor(url: String): String? {
        val runtime = runtimeProvider() ?: return null
        return try {
            val request = WebRequest.Builder(url)
                .method("GET")
                .cacheMode(WebRequest.CACHE_MODE_NO_STORE)
                .build()
            val response = GeckoWebExecutor(runtime)
                .fetch(request, GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS)
                .poll(TIMEOUT_MS.toLong())
                ?: return null
            if (response.statusCode !in 200..299) {
                response.body?.close()
                null
            } else {
                response.body?.use { readBoundedUtf8(it) }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readBoundedUtf8(stream: InputStream): String {
        val buffer = ByteArray(4096)
        val out = ByteArrayOutputStream()
        var total = 0
        while (total < MAX_RESPONSE_BYTES) {
            if (Thread.currentThread().isInterrupted) break
            val read = stream.read(buffer, 0, minOf(buffer.size, MAX_RESPONSE_BYTES - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toString("UTF-8")
    }

    companion object {
        const val DEFAULT_MAX_RESULTS = 5
        private const val DEBOUNCE_MS = 180L
        private const val TIMEOUT_MS = 3000
        private const val MAX_RESPONSE_BYTES = 65536

        fun parseOpenSearchJson(rawJson: String, limit: Int = DEFAULT_MAX_RESULTS): List<String> {
            return try {
                val root = JSONArray(rawJson)
                val suggestions = root.optJSONArray(1) ?: return emptyList()
                buildList(minOf(suggestions.length(), limit)) {
                    for (i in 0 until suggestions.length()) {
                        if (size >= limit) break
                        val item = suggestions.optString(i).trim()
                        if (item.isNotEmpty()) {
                            add(item)
                        }
                    }
                }
            } catch (_: JSONException) {
                emptyList()
            }
        }
    }
}
