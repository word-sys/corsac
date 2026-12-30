// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.app.NotificationManager
import android.content.Context
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class LiveDownloadProgressTest {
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
        outputDir = File(context.cacheDir, "test_downloads_out").apply {
            deleteRecursively()
            mkdirs()
        }
        File(context.cacheDir, "downloads_part").deleteRecursively()
        manager = CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
        ).apply {
            progressThrottleMs = 0L
            legacyOutputDirOverride = outputDir
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()
    }

    @After
    fun tearDown() {
        db.close()
        outputDir.deleteRecursively()
        File(context.cacheDir, "downloads_part").deleteRecursively()
    }

    private class ControlledChunkStream(
        private val chunks: List<ByteArray>,
        private val onChunkRead: (chunkIndex: Int) -> Unit = {},
    ) : InputStream() {
        private var chunkIndex = 0
        private var pos = 0

        override fun read(): Int {
            val single = ByteArray(1)
            val n = read(single, 0, 1)
            return if (n < 0) -1 else single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (chunkIndex >= chunks.size) return -1
            val current = chunks[chunkIndex]
            val toCopy = minOf(len, current.size - pos)
            System.arraycopy(current, pos, b, off, toCopy)
            pos += toCopy
            if (pos >= current.size) {
                val finishedIdx = chunkIndex
                chunkIndex++
                pos = 0
                onChunkRead(finishedIdx)
            }
            return toCopy
        }
    }

    @Test
    fun streamedDownloadInsertsRunningRowUpdatesProgressAndCompletesWithNotifications() = runBlocking {
        val part1 = ByteArray(1024) { 0x11 }
        val part2 = ByteArray(1024) { 0x22 }
        val part3 = ByteArray(512) { 0x33 }
        val expected = part1 + part2 + part3
        val observedSnapshots = mutableListOf<Pair<String, Long>>()

        val stream = ControlledChunkStream(listOf(part1, part2, part3)) { _ ->
            runBlocking {
                db.downloadDao().listAll().firstOrNull()?.let { row ->
                    observedSnapshots.add(row.status to row.downloadedBytes)
                }
            }
        }

        val outcome = manager.saveInputStream(
            input = stream,
            url = "https://example.com/archive.bin",
            filename = "archive.bin",
            mimeType = "application/octet-stream",
            totalBytes = expected.size.toLong(),
        )
        assertTrue(outcome is CorsacDownloadManager.DownloadOutcome.Completed)
        val completed = outcome as CorsacDownloadManager.DownloadOutcome.Completed

        assertTrue(observedSnapshots.any { it.first == DownloadEntity.STATUS_RUNNING && it.second > 0L })
        val finalRow = db.downloadDao().getById(completed.rowId)!!
        assertEquals(DownloadEntity.STATUS_COMPLETED, finalRow.status)
        assertEquals(expected.size.toLong(), finalRow.downloadedBytes)
        assertEquals(expected.size.toLong(), finalRow.totalBytes)

        val savedFile = File(outputDir, completed.filename)
        assertArrayEquals(expected, savedFile.readBytes())

        val nm = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        val notif = nm.getNotification(DownloadNotificationController.notificationId(completed.rowId))
        assertNotNull(notif)
        assertEquals(
            context.getString(R.string.download_notification_completed_title),
            notif.extras.getString("android.title"),
        )
    }

    @Test
    fun pauseAndResumeWithHttpRange206And200FallbackProducesExactFile() = runBlocking {
        val part1 = ByteArray(1024) { 0x41 }
        val part2 = ByteArray(1024) { 0x42 }
        val fullPayload = part1 + part2

        // Case 1: Pause after chunk 0, resume with HTTP 206 Partial Content.
        var createdRowId = -1L
        val pauseStream = ControlledChunkStream(listOf(part1, part2)) { idx ->
            if (idx == 0) {
                runBlocking {
                    createdRowId = db.downloadDao().listAll().first().id
                    assertTrue(manager.pauseDownload(createdRowId))
                }
            }
        }
        val pausedOutcome = manager.saveInputStream(
            input = pauseStream,
            url = "https://example.com/big.bin",
            filename = "big.bin",
            mimeType = "application/octet-stream",
            totalBytes = fullPayload.size.toLong(),
        )
        assertTrue(pausedOutcome is CorsacDownloadManager.DownloadOutcome.Paused)
        val rowId = (pausedOutcome as CorsacDownloadManager.DownloadOutcome.Paused).rowId
        assertEquals(DownloadEntity.STATUS_PAUSED, db.downloadDao().getById(rowId)!!.status)
        assertEquals(part1.size.toLong(), db.downloadDao().getById(rowId)!!.downloadedBytes)

        val nm = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        val pausedNotif = nm.getNotification(DownloadNotificationController.notificationId(rowId))
        assertNotNull(pausedNotif)
        assertEquals(2, pausedNotif.actions.size)
        assertEquals(context.getString(R.string.downloads_action_resume), pausedNotif.actions[0].title.toString())
        assertEquals(context.getString(R.string.downloads_action_cancel), pausedNotif.actions[1].title.toString())

        var requestedRange = -1L
        manager.httpStreamOpener = { _, rangeStart, _, _, _ ->
            requestedRange = rangeStart
            CorsacDownloadManager.HttpStreamResponse(
                responseCode = HttpURLConnection.HTTP_PARTIAL,
                contentLength = part2.size.toLong(),
                inputStream = ByteArrayInputStream(part2),
                closeable = {},
            )
        }
        val resumed206 = manager.resumeDownload(rowId)
        assertTrue(resumed206 is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals(part1.size.toLong(), requestedRange)
        val file206 = File(outputDir, (resumed206 as CorsacDownloadManager.DownloadOutcome.Completed).filename)
        assertArrayEquals(fullPayload, file206.readBytes())

        // Case 2: Pause again, resume with HTTP 200 OK (server ignores Range) -> clean overwrite, no duplication.
        val pauseStream2 = ControlledChunkStream(listOf(part1, part2)) { idx ->
            if (idx == 0) {
                runBlocking {
                    val newestId = db.downloadDao().listAll().first().id
                    manager.pauseDownload(newestId)
                }
            }
        }
        val paused2 = manager.saveInputStream(
            input = pauseStream2,
            url = "https://example.com/fallback.bin",
            filename = "fallback.bin",
            mimeType = "application/octet-stream",
            totalBytes = fullPayload.size.toLong(),
        ) as CorsacDownloadManager.DownloadOutcome.Paused
        manager.httpStreamOpener = { _, _, _, _, _ ->
            CorsacDownloadManager.HttpStreamResponse(
                responseCode = HttpURLConnection.HTTP_OK,
                contentLength = fullPayload.size.toLong(),
                inputStream = ByteArrayInputStream(fullPayload),
                closeable = {},
            )
        }
        val resumed200 = manager.resumeDownload(paused2.rowId)
        assertTrue(resumed200 is CorsacDownloadManager.DownloadOutcome.Completed)
        val file200 = File(outputDir, (resumed200 as CorsacDownloadManager.DownloadOutcome.Completed).filename)
        assertArrayEquals(fullPayload, file200.readBytes())
    }

    @Test
    fun cancelActiveAndPausedDownloadsDeletesStagingFileAndClearsNotification() = runBlocking {
        val part1 = ByteArray(1024) { 0x55 }
        val part2 = ByteArray(1024) { 0x66 }

        // Cancel active download mid-stream
        var activeRowId = -1L
        val cancelStream = ControlledChunkStream(listOf(part1, part2)) { idx ->
            if (idx == 0) {
                runBlocking {
                    activeRowId = db.downloadDao().listAll().first().id
                    assertTrue(manager.cancelDownload(activeRowId))
                }
            }
        }
        val cancelOutcome = manager.saveInputStream(
            input = cancelStream,
            url = "https://example.com/cancel.bin",
            filename = "cancel.bin",
            mimeType = "application/octet-stream",
            totalBytes = (part1.size + part2.size).toLong(),
        )
        assertTrue(cancelOutcome is CorsacDownloadManager.DownloadOutcome.Cancelled)
        assertEquals(DownloadEntity.STATUS_CANCELLED, db.downloadDao().getById(activeRowId)!!.status)
        assertFalse(manager.stagingFileFor(activeRowId).exists())

        // Pause then cancel paused download
        var pausedRowId = -1L
        val pauseThenCancelStream = ControlledChunkStream(listOf(part1, part2)) { idx ->
            if (idx == 0) {
                runBlocking {
                    pausedRowId = db.downloadDao().listAll().first().id
                    manager.pauseDownload(pausedRowId)
                }
            }
        }
        val paused = manager.saveInputStream(
            input = pauseThenCancelStream,
            url = "https://example.com/paused-cancel.bin",
            filename = "paused-cancel.bin",
            mimeType = "application/octet-stream",
            totalBytes = (part1.size + part2.size).toLong(),
        ) as CorsacDownloadManager.DownloadOutcome.Paused
        assertTrue(manager.stagingFileFor(paused.rowId).exists())
        assertTrue(manager.cancelDownload(paused.rowId))
        assertEquals(DownloadEntity.STATUS_CANCELLED, db.downloadDao().getById(paused.rowId)!!.status)
        assertFalse(manager.stagingFileFor(paused.rowId).exists())
    }

    @Test
    fun downloadActionReceiverRoutesPauseResumeCancelIntentsAndIgnoresInvalidIds() = runBlocking {
        val intent = DownloadActionReceiver.createActionIntent(context, DownloadActionReceiver.ACTION_PAUSE, 42L)
        assertEquals(DownloadActionReceiver.ACTION_PAUSE, intent.action)
        assertEquals(42L, intent.getLongExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ROW_ID, -1L))
        assertFalse(DownloadActionReceiver.handleAction(manager, DownloadActionReceiver.ACTION_PAUSE, 0L))
        assertFalse(DownloadActionReceiver.handleAction(manager, DownloadActionReceiver.ACTION_CANCEL, -5L))

        val rowId = db.downloadDao().insert(
            DownloadEntity(
                url = "https://example.com/act.bin",
                filename = "act.bin",
                totalBytes = 100L,
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_PAUSED,
                createdAt = System.currentTimeMillis(),
            ),
        )
        assertTrue(DownloadActionReceiver.handleAction(manager, DownloadActionReceiver.ACTION_CANCEL, rowId))
        assertEquals(DownloadEntity.STATUS_CANCELLED, db.downloadDao().getById(rowId)!!.status)

        val resumeRow = db.downloadDao().insert(
            DownloadEntity(
                url = "https://example.com/res.bin",
                filename = "res.bin",
                totalBytes = 4L,
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_PAUSED,
                createdAt = System.currentTimeMillis(),
            ),
        )
        manager.httpStreamOpener = { _, _, _, _, _ ->
            CorsacDownloadManager.HttpStreamResponse(
                responseCode = HttpURLConnection.HTTP_OK,
                contentLength = 4L,
                inputStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
                closeable = {},
            )
        }
        assertTrue(DownloadActionReceiver.handleAction(manager, DownloadActionReceiver.ACTION_RESUME, resumeRow))
        assertEquals(DownloadEntity.STATUS_COMPLETED, db.downloadDao().getById(resumeRow)!!.status)
    }

    private fun waitForMainLooperCondition(
        timeoutMs: Long = 2_000L,
        condition: () -> Boolean,
    ) {
        val deadlineNs = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadlineNs) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10L)
        }
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun downloadsFragmentRendersLiveProgressAndPauseResumeCancelControls() = runBlocking {
        val appDao = CorsacApplication.from(context).database.downloadDao()
        appDao.clearAll()
        val now = System.currentTimeMillis()
        appDao.insert(
            DownloadEntity(
                url = "https://example.com/running.zip",
                filename = "running.zip",
                totalBytes = 1000L,
                downloadedBytes = 500L,
                status = DownloadEntity.STATUS_RUNNING,
                createdAt = now + 2,
            ),
        )
        appDao.insert(
            DownloadEntity(
                url = "https://example.com/paused.zip",
                filename = "paused.zip",
                totalBytes = 1000L,
                downloadedBytes = 400L,
                status = DownloadEntity.STATUS_PAUSED,
                createdAt = now + 1,
            ),
        )
        appDao.insert(
            DownloadEntity(
                url = "https://example.com/done.zip",
                filename = "done.zip",
                totalBytes = 1000L,
                downloadedBytes = 1000L,
                status = DownloadEntity.STATUS_COMPLETED,
                createdAt = now,
            ),
        )

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val fragment = DownloadsFragment.newInstance()
            fragment.showNow(activity.supportFragmentManager, DownloadsFragment.TAG)
            val waitJob = async { appDao.listAll() }
            waitJob.await()
            ShadowLooper.idleMainLooper()

            val root = fragment.requireView()
            val recycler = root.findViewById<RecyclerView>(R.id.downloads_recycler)
            waitForMainLooperCondition { recycler.adapter?.itemCount == 3 }
            val widthPx = 360
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            )
            recycler.layout(0, 0, widthPx, 800)

            assertEquals(3, recycler.adapter!!.itemCount)

            val runningRow = recycler.findViewHolderForAdapterPosition(0)!!.itemView
            assertEquals(View.VISIBLE, runningRow.findViewById<ProgressBar>(R.id.download_item_progress).visibility)
            assertEquals(50, runningRow.findViewById<ProgressBar>(R.id.download_item_progress).progress)
            assertEquals(View.VISIBLE, runningRow.findViewById<View>(R.id.download_active_controls).visibility)
            assertEquals(
                context.getString(R.string.downloads_action_pause),
                runningRow.findViewById<TextView>(R.id.download_btn_pause_resume).text.toString(),
            )

            val pausedRow = recycler.findViewHolderForAdapterPosition(1)!!.itemView
            assertEquals(View.VISIBLE, pausedRow.findViewById<ProgressBar>(R.id.download_item_progress).visibility)
            assertEquals(40, pausedRow.findViewById<ProgressBar>(R.id.download_item_progress).progress)
            assertEquals(
                context.getString(R.string.downloads_action_resume),
                pausedRow.findViewById<TextView>(R.id.download_btn_pause_resume).text.toString(),
            )

            val doneRow = recycler.findViewHolderForAdapterPosition(2)!!.itemView
            assertEquals(View.GONE, doneRow.findViewById<ProgressBar>(R.id.download_item_progress).visibility)
            assertEquals(View.GONE, doneRow.findViewById<View>(R.id.download_active_controls).visibility)

            fragment.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()
        } finally {
            appDao.clearAll()
            controller.pause().stop().destroy()
        }
    }
}
