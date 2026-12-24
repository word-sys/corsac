// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.intent

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class IncomingFileHandlerTest {
    private lateinit var context: Context
    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        tempRoot = File(context.cacheDir, IncomingFileHandler.STAGED_DIR_NAME)
        tempRoot.deleteRecursively()
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun supportsAllGeckoViewMimeTypesAndRejectsWildcardAndExecutables() {
        val allowed = listOf(
            "application/pdf",
            "application/pdf; charset=binary",
            "text/html",
            "application/xhtml+xml",
            "text/plain",
            "text/xml",
            "application/xml",
            "image/svg+xml",
            "image/png",
            "image/jpeg",
            "image/gif",
            "image/webp",
        )
        for (mime in allowed) {
            assertTrue("Expected supported MIME: $mime", IncomingFileHandler.isSupportedFile(mime, null))
        }

        val rejected = listOf(
            "*/*",
            "application/octet-stream",
            "application/vnd.android.package-archive",
            "application/zip",
            "audio/mpeg",
            "application/msword",
        )
        for (mime in rejected) {
            assertFalse("Expected rejected MIME: $mime", IncomingFileHandler.isSupportedFile(mime, "file.pdf"))
        }
    }

    @Test
    fun extensionFallbackHandlesMissingMimeType() {
        assertTrue(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/report.pdf"))
        assertTrue(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/note.txt"))
        assertTrue(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/page.HTM"))
        assertTrue(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/icon.svg"))
        assertTrue(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/pic.webp"))
        assertFalse(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/app.apk"))
        assertFalse(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/archive.zip"))
        assertFalse(IncomingFileHandler.isSupportedFile(null, "/sdcard/Download/noext"))
    }

    @Test
    fun blocksPrivateAppStorageAndTraversalPaths() {
        val pkg = context.packageName
        val roots = listOf(
            "/data/data/$pkg",
            "/data/user/0/$pkg",
            context.filesDir.canonicalPath,
            context.cacheDir.canonicalPath,
        )
        assertTrue(IncomingFileHandler.isPathWithinAnyRoot("/data/data/$pkg/databases/corsac.db", roots))
        assertTrue(IncomingFileHandler.isPathWithinAnyRoot("/data/user/0/$pkg/shared_prefs/a.xml", roots))
        assertFalse(IncomingFileHandler.isPathWithinAnyRoot("/storage/emulated/0/Download/sample.pdf", roots))

        assertTrue(IncomingFileHandler.isPrivateAppStoragePath(context, "/data/data/$pkg/databases/corsac.db"))
        assertTrue(
            IncomingFileHandler.isPrivateAppStoragePath(
                context,
                "/storage/emulated/0/../../../..//data/data/$pkg/shared_prefs/prefs.xml",
            ),
        )
        assertTrue(IncomingFileHandler.isPrivateAppStoragePath(context, File(context.filesDir, "sessions/tabs.json").path))
        assertTrue(IncomingFileHandler.isPrivateAppStoragePath(context, File(context.cacheDir, "secret.html").path))
        assertFalse(IncomingFileHandler.isPrivateAppStoragePath(context, "/storage/emulated/0/Download/doc.pdf"))
    }

    @Test
    fun sanitizesFilenamesAndAppendsMimeExtension() {
        assertEquals(
            "report.pdf",
            IncomingFileHandler.sanitizeFilename("../../dir/report", "application/pdf"),
        )
        assertEquals(
            "note.txt",
            IncomingFileHandler.sanitizeFilename("dir\\..\\note\u0000\n.txt", "text/plain"),
        )
        assertEquals(
            "document.html",
            IncomingFileHandler.sanitizeFilename("  \u0007  ", "text/html"),
        )
        assertEquals(
            "photo.jpg",
            IncomingFileHandler.sanitizeFilename("photo.png", "image/jpeg"),
        )
    }

    @Test
    fun classifiesOnlyFileAndContentIntentsLeavingHttpUntouched() {
        val http = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com/file.pdf"))
        val https = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/doc.html"))
        val file = Intent(Intent.ACTION_VIEW, Uri.parse("file:///sdcard/Download/a.txt"))
        val content = Intent(Intent.ACTION_VIEW, Uri.parse("content://example.provider/1"))
        val historyFile = Intent(Intent.ACTION_VIEW, Uri.parse("file:///sdcard/Download/a.txt"))
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertFalse(IncomingFileHandler.isFileOrContentViewIntent(null))
        assertFalse(IncomingFileHandler.isFileOrContentViewIntent(http))
        assertFalse(IncomingFileHandler.isFileOrContentViewIntent(https))
        assertFalse(IncomingFileHandler.isFileOrContentViewIntent(historyFile))
        assertTrue(IncomingFileHandler.isFileOrContentViewIntent(file))
        assertTrue(IncomingFileHandler.isFileOrContentViewIntent(content))
    }

    @Test
    fun stagesStreamEnforcesSizeLimitAndCleansUp() = runBlocking {
        val payload = "%PDF-1.4\nhello".toByteArray(Charsets.UTF_8)
        val ready = IncomingFileHandler.stageStream(
            context = context,
            input = ByteArrayInputStream(payload),
            rawFilename = "../evil/sample",
            mimeType = "application/pdf",
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertTrue(ready is IncomingFileHandler.OpenFileResult.Ready)
        val ok = ready as IncomingFileHandler.OpenFileResult.Ready
        assertEquals("sample.pdf", ok.displayName)
        assertEquals("sample.pdf", IncomingFileHandler.friendlyDisplayName(context.cacheDir, ok.fileUri))
        assertNotNull(ok.stagedDir)
        assertTrue(ok.stagedDir!!.exists())

        val tooLarge = IncomingFileHandler.stageStream(
            context = context,
            input = ByteArrayInputStream(ByteArray(32)),
            rawFilename = "big.pdf",
            mimeType = "application/pdf",
            ioDispatcher = Dispatchers.Unconfined,
            maxBytes = 16L,
        )
        assertEquals(IncomingFileHandler.OpenFileResult.TooLarge, tooLarge)

        IncomingFileHandler.cleanupStagedFileForUrl(context.cacheDir, ok.fileUri)
        assertFalse(ok.stagedDir!!.exists())

        val staleDir = File(tempRoot, "stale-uuid").apply { mkdirs() }
        File(staleDir, "old.txt").apply {
            writeText("old")
            setLastModified(1_000L)
        }
        staleDir.setLastModified(1_000L)
        val freshDir = File(tempRoot, "fresh-uuid").apply { mkdirs() }
        File(freshDir, "new.txt").writeText("new")

        IncomingFileHandler.cleanupStaleFiles(context.cacheDir, maxAgeMs = 1_000L, nowMs = 100_000L)
        assertFalse(staleDir.exists())
        assertTrue(freshDir.exists())

        assertNull(IncomingFileHandler.friendlyDisplayName(context.cacheDir, "https://example.com/a.pdf"))
    }
}
