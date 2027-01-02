// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.content.Context
import androidx.room.Room
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class DownloadExecutorRoutingTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        outputDir = tempFolder.newFolder("gecko_downloads_out")
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createManager(): CorsacDownloadManager =
        CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
            runtimeProvider = { null },
        ).apply {
            progressThrottleMs = 0L
            legacyOutputDirOverride = outputDir
            availableStorageBytesProvider = { 512L * 1024L * 1024L }
        }

    @Test
    fun enqueueUrlDownloadRoutesThroughGeckoWebExecutorForNormalAndPrivateTabs() = runBlocking {
        val manager = createManager()
        val captured = mutableListOf<Pair<WebRequest, Int>>()
        val payload = "gecko-executor-body".toByteArray(Charsets.UTF_8)

        manager.geckoWebFetcher = { request, flags ->
            captured.add(request to flags)
            WebResponse.Builder(request.uri)
                .statusCode(200)
                .header("Content-Type", "application/pdf; charset=utf-8")
                .header("Content-Disposition", "attachment; filename=\"invoice.pdf\"")
                .header("Content-Length", payload.size.toString())
                .body(ByteArrayInputStream(payload))
                .build()
        }

        val normalOutcome = manager.enqueueUrlDownload(
            url = "https://example.com/download?id=1",
            referer = "https://example.com/account",
            userAgent = "CorsacTest/1.0",
            isPrivate = false,
        )
        assertTrue(normalOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        val normalCompleted = normalOutcome as CorsacDownloadManager.DownloadOutcome.Completed
        assertEquals("invoice.pdf", normalCompleted.filename)
        assertEquals("application/pdf", normalCompleted.mimeType)
        assertEquals("gecko-executor-body", File(outputDir, "invoice.pdf").readText(Charsets.UTF_8))

        val (normalReq, normalFlags) = captured[0]
        assertEquals("GET", normalReq.method)
        assertEquals(WebRequest.CACHE_MODE_NO_STORE, normalReq.cacheMode)
        assertEquals("CorsacTest/1.0", normalReq.headers["User-Agent"])
        assertEquals("https://example.com/account", normalReq.referrer)
        assertNull(normalReq.headers["Range"])
        assertEquals(GeckoWebExecutor.FETCH_FLAGS_NONE, normalFlags)

        val privateOutcome = manager.enqueueUrlDownload(
            url = "https://example.com/private.bin",
            referer = "https://example.com/vault",
            userAgent = "CorsacTest/1.0",
            isPrivate = true,
        )
        assertTrue(privateOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals(GeckoWebExecutor.FETCH_FLAGS_PRIVATE, captured[1].second)
    }

    @Test
    fun resumeDownloadSendsRangeHeaderAndHandles206AppendAnd200Restart() = runBlocking {
        val manager = createManager()
        val dao = db.downloadDao()
        val requests = mutableListOf<WebRequest>()

        // 206 Partial Content append
        val partialRowId = dao.insert(
            DownloadEntity(
                url = "https://example.com/archive.tar",
                filename = "archive.tar",
                mimeType = "application/x-tar",
                totalBytes = 10L,
                downloadedBytes = 5L,
                status = DownloadEntity.STATUS_PAUSED,
                createdAt = 100L,
            ),
        )
        manager.stagingFileFor(partialRowId).writeBytes("HELLO".toByteArray(Charsets.UTF_8))

        manager.geckoWebFetcher = { request, _ ->
            requests.add(request)
            WebResponse.Builder(request.uri)
                .statusCode(206)
                .header("Content-Length", "5")
                .body(ByteArrayInputStream("WORLD".toByteArray(Charsets.UTF_8)))
                .build()
        }

        val partialOutcome = manager.resumeDownload(partialRowId)
        assertTrue(partialOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals("bytes=5-", requests.last().headers["Range"])
        assertEquals(
            "HELLOWORLD",
            File(outputDir, (partialOutcome as CorsacDownloadManager.DownloadOutcome.Completed).filename)
                .readText(Charsets.UTF_8),
        )

        // 200 OK full restart fallback
        val restartRowId = dao.insert(
            DownloadEntity(
                url = "https://example.com/restart.txt",
                filename = "restart.txt",
                mimeType = "text/plain",
                totalBytes = 8L,
                downloadedBytes = 3L,
                status = DownloadEntity.STATUS_PAUSED,
                createdAt = 200L,
            ),
        )
        manager.stagingFileFor(restartRowId).writeBytes("OLD".toByteArray(Charsets.UTF_8))

        manager.geckoWebFetcher = { request, _ ->
            requests.add(request)
            WebResponse.Builder(request.uri)
                .statusCode(200)
                .header("Content-Length", "8")
                .body(ByteArrayInputStream("NEW_FILE".toByteArray(Charsets.UTF_8)))
                .build()
        }

        val restartOutcome = manager.resumeDownload(restartRowId)
        assertTrue(restartOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals("bytes=3-", requests.last().headers["Range"])
        assertEquals(
            "NEW_FILE",
            File(outputDir, (restartOutcome as CorsacDownloadManager.DownloadOutcome.Completed).filename)
                .readText(Charsets.UTF_8),
        )
    }

    @Test
    fun retryDownloadClearsStalePartialAndOmitsRangeHeader() = runBlocking {
        val manager = createManager()
        val dao = db.downloadDao()
        var capturedRequest: WebRequest? = null
        val payload = "fresh-retry-data".toByteArray(Charsets.UTF_8)

        val rowId = dao.insert(
            DownloadEntity(
                url = "https://example.com/retry.txt",
                filename = "retry.txt",
                mimeType = "text/plain",
                totalBytes = payload.size.toLong(),
                downloadedBytes = 4L,
                status = DownloadEntity.STATUS_FAILED,
                createdAt = 300L,
            ),
        )
        val stale = manager.stagingFileFor(rowId)
        stale.writeText("junk")

        manager.geckoWebFetcher = { request, _ ->
            capturedRequest = request
            WebResponse.Builder(request.uri)
                .statusCode(200)
                .header("Content-Length", payload.size.toString())
                .body(ByteArrayInputStream(payload))
                .build()
        }

        val outcome = manager.retryDownload(rowId)
        assertTrue(outcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertNull(capturedRequest?.headers?.get("Range"))
        assertFalse(stale.exists())
        assertEquals("fresh-retry-data", File(outputDir, "retry.txt").readText(Charsets.UTF_8))
    }

    @Test
    fun bodylessExternalResponseRoutesThroughGeckoWebExecutorWithCookieAndPrivateFlag() = runBlocking {
        val manager = createManager()
        var capturedRequest: WebRequest? = null
        var capturedFlags = -1
        val payload = "external-stream".toByteArray(Charsets.UTF_8)
        val responseClosed = AtomicBoolean(false)

        manager.geckoWebFetcher = { request, flags ->
            capturedRequest = request
            capturedFlags = flags
            WebResponse.Builder(request.uri)
                .statusCode(200)
                .header("Content-Length", payload.size.toString())
                .header("Content-Type", "application/octet-stream")
                .body(
                    object : ByteArrayInputStream(payload) {
                        override fun close() {
                            responseClosed.set(true)
                            super.close()
                        }
                    },
                )
                .build()
        }

        val externalResponse = WebResponse.Builder("https://example.com/export.csv")
            .statusCode(200)
            .header("Content-Type", "text/csv")
            .header("Cookie", "sid=abc123")
            .build()

        val outcome = manager.handleExternalResponse(
            response = externalResponse,
            referer = "https://example.com/reports",
            userAgent = "CorsacTest/1.0",
            isPrivate = true,
        )
        assertTrue(outcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals("sid=abc123", capturedRequest?.headers?.get("Cookie"))
        assertEquals("https://example.com/reports", capturedRequest?.referrer)
        assertEquals("CorsacTest/1.0", capturedRequest?.headers?.get("User-Agent"))
        assertEquals(GeckoWebExecutor.FETCH_FLAGS_PRIVATE, capturedFlags)
        assertTrue(responseClosed.get())
        assertEquals(-1L, db.downloadDao().listAll().first().systemDownloadId)
    }

    @Test
    fun unavailableRuntimeAndNon2xxStatusFailCleanlyWithoutThrowing() = runBlocking {
        val manager = createManager()

        val unavailableOutcome = manager.enqueueUrlDownload("https://example.com/missing-runtime.bin")
        assertTrue(unavailableOutcome is CorsacDownloadManager.DownloadOutcome.Failed)
        val firstRow = db.downloadDao().listAll().first()
        assertEquals(DownloadEntity.STATUS_FAILED, firstRow.status)

        manager.geckoWebFetcher = { request, _ ->
            WebResponse.Builder(request.uri)
                .statusCode(404)
                .body(ByteArrayInputStream("not found".toByteArray(Charsets.UTF_8)))
                .build()
        }
        val notFoundOutcome = manager.enqueueUrlDownload("https://example.com/not-found.bin")
        assertTrue(notFoundOutcome is CorsacDownloadManager.DownloadOutcome.Failed)
        val rows = db.downloadDao().listAll()
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.status == DownloadEntity.STATUS_FAILED })
    }

    @Test
    fun enqueueImageDownloadRoutesThroughGeckoWebExecutorWithZeroCookieManagerUsage() = runBlocking {
        val manager = createManager()
        val captured = mutableListOf<Pair<WebRequest, Int>>()
        val imageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        manager.geckoWebFetcher = { request, flags ->
            captured.add(request to flags)
            WebResponse.Builder(request.uri)
                .statusCode(200)
                .header("Content-Type", "image/png")
                .header("Content-Length", imageBytes.size.toString())
                .body(ByteArrayInputStream(imageBytes))
                .build()
        }

        val normalOutcome = manager.enqueueImageDownload(
            url = "https://example.com/photo.png",
            referer = "https://example.com/gallery",
            userAgent = "CorsacTest/1.0",
            isPrivate = false,
        )
        assertTrue(normalOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals("https://example.com/gallery", captured[0].first.referrer)
        assertEquals("CorsacTest/1.0", captured[0].first.headers["User-Agent"])
        assertEquals(GeckoWebExecutor.FETCH_FLAGS_NONE, captured[0].second)

        val privateOutcome = manager.enqueueImageDownload(
            url = "https://example.com/private.png",
            referer = "https://example.com/secret",
            userAgent = "CorsacTest/1.0",
            isPrivate = true,
        )
        assertTrue(privateOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals(GeckoWebExecutor.FETCH_FLAGS_PRIVATE, captured[1].second)

        // Zero android.webkit.CookieManager references anywhere in app/src/main/java.
        val mainJavaDir = listOf(File("src/main/java"), File("app/src/main/java")).firstOrNull { it.isDirectory }
        if (mainJavaDir != null) {
            val hits = mainJavaDir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .filter { it.readText(Charsets.UTF_8).contains("android.webkit.CookieManager") }
                .map { it.path }
                .toList()
            assertTrue("Unexpected CookieManager usages: $hits", hits.isEmpty())
        }
    }
}
