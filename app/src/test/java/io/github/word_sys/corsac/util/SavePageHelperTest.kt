// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Application
import android.content.Context
import androidx.room.Room
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SavePageHelperTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var outputDir: File
    private lateinit var manager: CorsacDownloadManager

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        outputDir = File(context.cacheDir, "test_save_page_out").apply {
            deleteRecursively()
            mkdirs()
        }
        manager = CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
        ).apply {
            legacyOutputDirOverride = outputDir
            availableStorageBytesProvider = { 128L * 1024L * 1024L }
        }
    }

    @After
    fun tearDown() {
        db.close()
        outputDir.deleteRecursively()
    }

    @Test
    fun isSaveableUrlAllowsHttpHttpsAndRejectsInternalSchemes() {
        assertTrue(SavePageHelper.isSaveableUrl("https://example.org/article"))
        assertTrue(SavePageHelper.isSaveableUrl("http://example.org:8080/page?a=1"))
        assertTrue(SavePageHelper.isSaveableUrl("  HTTPS://EXAMPLE.ORG  "))

        assertFalse(SavePageHelper.isSaveableUrl(null))
        assertFalse(SavePageHelper.isSaveableUrl(""))
        assertFalse(SavePageHelper.isSaveableUrl("   "))
        assertFalse(SavePageHelper.isSaveableUrl("about:home"))
        assertFalse(SavePageHelper.isSaveableUrl("about:blank"))
        assertFalse(SavePageHelper.isSaveableUrl("file:///sdcard/test.html"))
        assertFalse(SavePageHelper.isSaveableUrl("content://media/external/file/1"))
        assertFalse(SavePageHelper.isSaveableUrl("javascript:alert(1)"))
        assertFalse(SavePageHelper.isSaveableUrl("data:text/html,<h1>Hi</h1>"))
        assertFalse(SavePageHelper.isSaveableUrl("moz-extension://abc/options.html"))
        assertFalse(SavePageHelper.isSaveableUrl("blob:https://example.org/123"))
        assertFalse(SavePageHelper.isSaveableUrl("https://"))
    }

    @Test
    fun suggestSnapshotFilenameSanitizesTraversalInvalidCharsAndFallsBackCleanly() {
        val sanitized = SavePageHelper.suggestSnapshotFilename(
            title = "../../My: Unsafe* Article?\nTitle",
            url = "https://example.org/post",
        )
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains("\\"))
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains(":"))
        assertFalse(sanitized.contains("*"))
        assertFalse(sanitized.contains("?"))
        assertTrue(sanitized.endsWith("-offline.pdf"))

        val existingPdf = SavePageHelper.suggestSnapshotFilename(
            title = "Annual Report.PDF",
            url = "https://example.org/report",
        )
        assertEquals("Annual_Report.pdf", existingPdf)

        val fallbackUrl = SavePageHelper.suggestSnapshotFilename(
            title = "   ",
            url = "https://example.org/docs/guide",
        )
        assertTrue(fallbackUrl.endsWith("-offline.pdf"))
        assertTrue(fallbackUrl.contains("example.org"))

        val fallbackDefault = SavePageHelper.suggestSnapshotFilename(
            title = "///..",
            url = null,
        )
        assertEquals("corsac-snapshot-offline.pdf", fallbackDefault)

        val veryLong = SavePageHelper.suggestSnapshotFilename(
            title = "a".repeat(200),
            url = "https://example.org",
        )
        assertTrue(veryLong.length <= 64 + "-offline.pdf".length)
    }

    @Test
    fun saveStreamToDownloadsCreatesDownloadRowReopenableByIncomingFileHandler() = runBlocking {
        val fakePdf = "%PDF-1.4\n%offline snapshot\n".toByteArray(Charsets.UTF_8)
        val result = SavePageHelper.saveStreamToDownloads(
            downloadManager = manager,
            input = ByteArrayInputStream(fakePdf),
            url = "https://example.org/guide",
            title = "Corsac Guide",
        )

        assertTrue(result is SavePageHelper.SaveResult.Saved)
        val saved = (result as SavePageHelper.SaveResult.Saved).outcome
        assertEquals("Corsac_Guide-offline.pdf", saved.filename)
        assertEquals(SavePageHelper.SNAPSHOT_MIME_TYPE, saved.mimeType)
        assertTrue(IncomingFileHandler.isSupportedFile(saved.mimeType, saved.filename))

        val rows = db.downloadDao().listAll()
        assertEquals(1, rows.size)
        assertEquals(DownloadEntity.STATUS_COMPLETED, rows[0].status)
        assertEquals("Corsac_Guide-offline.pdf", rows[0].filename)
        assertEquals(SavePageHelper.SNAPSHOT_MIME_TYPE, rows[0].mimeType)
        assertEquals(fakePdf.size.toLong(), rows[0].downloadedBytes)
    }

    @Test
    fun saveStreamToDownloadsRejectsInternalUrlAndClosesStream() = runBlocking {
        val closed = AtomicBoolean(false)
        val input = object : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
            override fun close() {
                closed.set(true)
                super.close()
            }
        }
        val result = SavePageHelper.saveStreamToDownloads(
            downloadManager = manager,
            input = input,
            url = "about:home",
            title = "Home",
        )
        assertTrue(result is SavePageHelper.SaveResult.UnsupportedUrl)
        assertTrue(closed.get())
        assertTrue(db.downloadDao().listAll().isEmpty())
    }

    @Test
    fun saveStreamToDownloadsPropagatesInsufficientStorage() = runBlocking {
        manager.availableStorageBytesProvider = { 1024L }
        val result = SavePageHelper.saveStreamToDownloads(
            downloadManager = manager,
            input = ByteArrayInputStream("%PDF-1.4".toByteArray(Charsets.UTF_8)),
            url = "https://example.org/big-article",
            title = "Big Article",
        )
        assertTrue(result is SavePageHelper.SaveResult.InsufficientStorage)
        assertTrue(db.downloadDao().listAll().isEmpty())
    }
}
