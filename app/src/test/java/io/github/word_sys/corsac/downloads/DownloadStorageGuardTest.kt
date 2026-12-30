// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.room.Room
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacDatabase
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class DownloadStorageGuardTest {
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
        outputDir = File(context.cacheDir, "test_storage_guard_out").apply {
            deleteRecursively()
            mkdirs()
        }
        manager = CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
        ).apply {
            legacyOutputDirOverride = outputDir
        }
    }

    @After
    fun tearDown() {
        db.close()
        outputDir.deleteRecursively()
    }

    @Test
    fun evaluateAvailableStorageHandlesSufficientInsufficientUnknownLengthAndUnavailableStats() {
        val mib = 1024L * 1024L

        val sufficient = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = 50L * mib,
            availableBytes = 100L * mib,
        )
        assertTrue(sufficient.hasEnoughSpace)
        assertEquals(66L * mib, sufficient.requiredBytes)

        val insufficient = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = 50L * mib,
            availableBytes = 60L * mib,
        )
        assertFalse(insufficient.hasEnoughSpace)
        assertEquals(66L * mib, insufficient.requiredBytes)

        val unknownEnough = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = -1L,
            availableBytes = 32L * mib,
        )
        assertTrue(unknownEnough.hasEnoughSpace)
        assertEquals(16L * mib, unknownEnough.requiredBytes)

        val unknownLow = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = 0L,
            availableBytes = 8L * mib,
        )
        assertFalse(unknownLow.hasEnoughSpace)
        assertEquals(16L * mib, unknownLow.requiredBytes)

        val unavailable = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = 500L * mib,
            availableBytes = -1L,
        )
        assertTrue(unavailable.hasEnoughSpace)

        val overflow = CorsacDownloadManager.evaluateAvailableStorage(
            contentLengthBytes = Long.MAX_VALUE,
            availableBytes = 100L * mib,
        )
        assertFalse(overflow.hasEnoughSpace)
        assertEquals(Long.MAX_VALUE, overflow.requiredBytes)
    }

    @Test
    fun saveInputStreamBlocksAndClosesStreamWhenStorageIsInsufficient() = runBlocking {
        val mib = 1024L * 1024L
        manager.availableStorageBytesProvider = { 4L * mib }
        val streamClosed = AtomicBoolean(false)
        val input = object : ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) {
            override fun close() {
                streamClosed.set(true)
                super.close()
            }
        }

        val outcome = manager.saveInputStream(
            input = input,
            url = "https://example.com/large.bin",
            filename = "large.bin",
            mimeType = "application/octet-stream",
            totalBytes = 10L * mib,
        )

        assertTrue(outcome is CorsacDownloadManager.DownloadOutcome.InsufficientStorage)
        val err = outcome as CorsacDownloadManager.DownloadOutcome.InsufficientStorage
        assertEquals("large.bin", err.filename)
        assertEquals(26L * mib, err.requiredBytes)
        assertEquals(4L * mib, err.availableBytes)
        assertTrue(streamClosed.get())
        assertTrue(db.downloadDao().listAll().isEmpty())
    }

    @Test
    fun saveInputStreamAllowsUnknownLengthWhenMarginAvailableAndBlocksWhenBelowMargin() = runBlocking {
        val mib = 1024L * 1024L
        val blockedClosed = AtomicBoolean(false)
        val blockedStream = object : ByteArrayInputStream("hello".toByteArray(Charsets.UTF_8)) {
            override fun close() {
                blockedClosed.set(true)
                super.close()
            }
        }

        manager.availableStorageBytesProvider = { 4L * mib }
        val blocked = manager.saveInputStream(
            input = blockedStream,
            url = "https://example.com/unknown.txt",
            filename = "unknown.txt",
            mimeType = "text/plain",
            totalBytes = -1L,
        )
        assertTrue(blocked is CorsacDownloadManager.DownloadOutcome.InsufficientStorage)
        assertTrue(blockedClosed.get())

        manager.availableStorageBytesProvider = { 64L * mib }
        val allowed = manager.saveInputStream(
            input = ByteArrayInputStream("hello".toByteArray(Charsets.UTF_8)),
            url = "https://example.com/ok.txt",
            filename = "ok.txt",
            mimeType = "text/plain",
            totalBytes = -1L,
        )
        assertTrue(allowed is CorsacDownloadManager.DownloadOutcome.Completed)
    }

    @Test
    fun configurationChangedIsSafeNoOpWhenGeckoRuntimeUninitialized() {
        assertFalse(GeckoRuntimeManager.isAnyRuntimeInitialized())
        assertFalse(GeckoRuntimeManager(context).onConfigurationChanged(Configuration()))
        assertFalse(GeckoRuntimeManager.isAnyRuntimeInitialized())
    }
}
