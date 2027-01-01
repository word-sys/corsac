// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.downloads

import android.content.Context
import android.net.Uri
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class DownloadsAndBackupV2Test {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createDownloadManager(): Pair<CorsacDownloadManager, File> {
        val outDir = tempFolder.newFolder("downloads_out")
        val manager = CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
        ).apply {
            progressThrottleMs = 0L
            legacyOutputDirOverride = outDir
            availableStorageBytesProvider = { 512L * 1024L * 1024L }
        }
        return manager to outDir
    }

    @Test
    fun retryDownloadRetriesFailedAndCancelledRowsInPlaceAndRejectsNonHttp() = runBlocking {
        val (manager, outDir) = createDownloadManager()
        val dao = db.downloadDao()
        val payload = "hello-retried-download".toByteArray(Charsets.UTF_8)

        manager.httpStreamOpener = { _, rangeStart, _, _, _ ->
            assertEquals(0L, rangeStart)
            CorsacDownloadManager.HttpStreamResponse(
                responseCode = HttpURLConnection.HTTP_OK,
                contentLength = payload.size.toLong(),
                inputStream = ByteArrayInputStream(payload),
                closeable = {},
            )
        }

        val failedId = dao.insert(
            DownloadEntity(
                url = "https://example.com/report.pdf",
                filename = "report.pdf",
                mimeType = "application/pdf",
                totalBytes = payload.size.toLong(),
                downloadedBytes = 5L,
                status = DownloadEntity.STATUS_FAILED,
                createdAt = 100L,
            ),
        )
        manager.stagingFileFor(failedId).writeText("stale-partial")

        val failedOutcome = manager.retryDownload(failedId)
        assertTrue(failedOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        val updatedFailed = dao.getById(failedId)!!
        assertEquals(DownloadEntity.STATUS_COMPLETED, updatedFailed.status)
        assertEquals(payload.size.toLong(), updatedFailed.downloadedBytes)
        assertEquals("hello-retried-download", File(outDir, "report.pdf").readText(Charsets.UTF_8))

        val cancelledId = dao.insert(
            DownloadEntity(
                url = "https://example.com/archive.zip",
                filename = "archive.zip",
                mimeType = "application/zip",
                totalBytes = payload.size.toLong(),
                downloadedBytes = 0L,
                status = DownloadEntity.STATUS_CANCELLED,
                createdAt = 200L,
            ),
        )
        val cancelledOutcome = manager.retryDownload(cancelledId)
        assertTrue(cancelledOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertEquals(DownloadEntity.STATUS_COMPLETED, dao.getById(cancelledId)!!.status)

        val nonHttpId = dao.insert(
            DownloadEntity(
                url = "data:text/plain,abc",
                filename = "note.txt",
                status = DownloadEntity.STATUS_FAILED,
                createdAt = 300L,
            ),
        )
        val nonHttpOutcome = manager.retryDownload(nonHttpId)
        assertTrue(nonHttpOutcome is CorsacDownloadManager.DownloadOutcome.Failed)
        assertEquals(DownloadEntity.STATUS_FAILED, dao.getById(nonHttpId)!!.status)
    }

    @Test
    fun customSafFolderRoutesHttpDownloadThroughCustomPublisherWithFallback() = runBlocking {
        val manager = CorsacDownloadManager(
            context = context,
            database = db,
            ioDispatcher = Dispatchers.Unconfined,
        ).apply {
            progressThrottleMs = 0L
            availableStorageBytesProvider = { 512L * 1024L * 1024L }
            customDownloadTreeUriProvider = { "content://com.example.docs/tree/primary%3ACustom" }
        }
        val payload = "saf-body".toByteArray(Charsets.UTF_8)
        var capturedTree: Uri? = null
        var capturedContent = ""
        manager.httpStreamOpener = { _, _, _, _, _ ->
            CorsacDownloadManager.HttpStreamResponse(
                responseCode = HttpURLConnection.HTTP_OK,
                contentLength = payload.size.toLong(),
                inputStream = ByteArrayInputStream(payload),
                closeable = {},
            )
        }
        manager.customTreePublisher = { treeUri, staging, filename, _ ->
            capturedTree = treeUri
            capturedContent = staging.readText(Charsets.UTF_8)
            filename to "content://com.example.docs/document/saved_$filename"
        }

        val outcome = manager.enqueueUrlDownload("https://example.com/custom.txt")
        assertTrue(outcome is CorsacDownloadManager.DownloadOutcome.Completed)
        val completed = outcome as CorsacDownloadManager.DownloadOutcome.Completed
        assertEquals("content://com.example.docs/tree/primary%3ACustom", capturedTree?.toString())
        assertEquals("saf-body", capturedContent)
        assertEquals("content://com.example.docs/document/saved_custom.txt", completed.contentUri)

        // Fallback to legacyOutputDirOverride when customTreePublisher returns null.
        val fallbackDir = tempFolder.newFolder("fallback_out")
        manager.customTreePublisher = { _, _, _, _ -> null }
        manager.legacyOutputDirOverride = fallbackDir
        val fallbackOutcome = manager.enqueueUrlDownload("https://example.com/fallback.txt")
        assertTrue(fallbackOutcome is CorsacDownloadManager.DownloadOutcome.Completed)
        assertTrue(File(fallbackDir, "fallback.txt").exists())
    }

    @Test
    fun filterDownloadsMatchesQueryAcrossFilenameUrlMimeAndStatusBuckets() {
        val entries = listOf(
            DownloadEntity(
                id = 1,
                url = "https://files.example/a",
                filename = "Budget_2027.pdf",
                mimeType = "application/pdf",
                status = DownloadEntity.STATUS_COMPLETED,
                createdAt = 1L,
            ),
            DownloadEntity(
                id = 2,
                url = "https://cdn.example/clip.mp4",
                filename = "video.mp4",
                mimeType = "video/mp4",
                status = DownloadEntity.STATUS_RUNNING,
                createdAt = 2L,
            ),
            DownloadEntity(
                id = 3,
                url = "https://mirror.example/rom.zip",
                filename = "firmware.zip",
                mimeType = "application/zip",
                status = DownloadEntity.STATUS_FAILED,
                createdAt = 3L,
            ),
            DownloadEntity(
                id = 4,
                url = "https://mirror.example/alt.tar",
                filename = "backup.tar",
                mimeType = "application/x-tar",
                status = DownloadEntity.STATUS_CANCELLED,
                createdAt = 4L,
            ),
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), DownloadsFragment.filterDownloads(entries, "").map { it.id })
        assertEquals(listOf(2L), DownloadsFragment.filterDownloads(entries, "", DownloadsFragment.DownloadFilter.ACTIVE).map { it.id })
        assertEquals(listOf(1L), DownloadsFragment.filterDownloads(entries, "", DownloadsFragment.DownloadFilter.COMPLETED).map { it.id })
        assertEquals(listOf(3L, 4L), DownloadsFragment.filterDownloads(entries, "", DownloadsFragment.DownloadFilter.FAILED).map { it.id })
        assertEquals(listOf(1L), DownloadsFragment.filterDownloads(entries, "BUDGET").map { it.id })
        assertEquals(listOf(2L), DownloadsFragment.filterDownloads(entries, "cdn.example").map { it.id })
        assertEquals(listOf(3L), DownloadsFragment.filterDownloads(entries, "application/zip").map { it.id })
        assertTrue(DownloadsFragment.filterDownloads(entries, "budget", DownloadsFragment.DownloadFilter.FAILED).isEmpty())
    }

    @Test
    fun downloadsFragmentShowsInlineRetryAndFiltersLiveBySearchAndChips() = runBlocking {
        val appDao = CorsacApplication.from(context).database.downloadDao()
        appDao.clearAll()
        appDao.insert(
            DownloadEntity(
                url = "https://example.com/failed.bin",
                filename = "failed.bin",
                status = DownloadEntity.STATUS_FAILED,
                createdAt = 300L,
            ),
        )
        appDao.insert(
            DownloadEntity(
                url = "https://example.com/done.pdf",
                filename = "done.pdf",
                mimeType = "application/pdf",
                totalBytes = 100L,
                downloadedBytes = 100L,
                status = DownloadEntity.STATUS_COMPLETED,
                createdAt = 200L,
            ),
        )

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val fragment = DownloadsFragment.newInstance()
            fragment.showNow(activity.supportFragmentManager, DownloadsFragment.TAG)
            async { appDao.listAll() }.await()
            ShadowLooper.idleMainLooper()

            val root = fragment.requireView()
            val recycler = root.findViewById<RecyclerView>(R.id.downloads_recycler)
            TestStateResetRule.waitForMainLooperCondition { recycler.adapter?.itemCount == 2 }
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY),
            )
            recycler.layout(0, 0, 480, 900)

            val failedRow = recycler.findViewHolderForAdapterPosition(0)!!.itemView
            assertEquals(View.VISIBLE, failedRow.findViewById<View>(R.id.download_active_controls).visibility)
            assertEquals(View.VISIBLE, failedRow.findViewById<View>(R.id.download_btn_retry).visibility)
            assertEquals(View.GONE, failedRow.findViewById<View>(R.id.download_btn_cancel).visibility)

            val doneRow = recycler.findViewHolderForAdapterPosition(1)!!.itemView
            assertEquals(View.GONE, doneRow.findViewById<View>(R.id.download_active_controls).visibility)

            // Search filters live.
            val searchInput = root.findViewById<EditText>(R.id.downloads_search_input)
            searchInput.setText("done")
            TestStateResetRule.waitForMainLooperCondition { recycler.adapter?.itemCount == 1 }
            assertEquals(1, recycler.adapter?.itemCount)

            searchInput.setText("")
            TestStateResetRule.waitForMainLooperCondition { recycler.adapter?.itemCount == 2 }

            // Failed filter chip shows only failed/cancelled entries.
            val filterBar = root.findViewById<LinearLayout>(R.id.downloads_filter_bar)
            val failedChip = (0 until filterBar.childCount)
                .mapNotNull { filterBar.getChildAt(it) as? TextView }
                .first { it.text.toString().equals(context.getString(R.string.downloads_filter_failed), ignoreCase = true) }
            failedChip.performClick()
            TestStateResetRule.waitForMainLooperCondition { recycler.adapter?.itemCount == 1 }
            assertEquals(1, recycler.adapter?.itemCount)

            fragment.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()
        } finally {
            appDao.clearAll()
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun backupV2RoundTripsPinnedTabsAndExtensionManifestWithAmoUrls() = runBlocking {
        val prefs = CorsacPreferences(context)
        val containerStore = ContainerStore(context)
        val workCustom = containerStore.addCustomContainer("Research", colorIndex = 2, isDisposable = false)!!

        val manifestToExport = listOf(
            BackupRepository.ExtensionManifestEntry(
                id = "uBlock0@raymondhill.net",
                name = "uBlock Origin",
                version = "1.62.0",
                enabled = true,
            ),
            BackupRepository.ExtensionManifestEntry(
                id = "addon@darkreader.org",
                name = "Dark Reader",
                version = "4.9.98",
                enabled = true,
            ),
        )
        val pinnedToExport = listOf(
            BackupRepository.PinnedTabBackup(
                url = "https://kotlinlang.org/docs/home.html",
                title = "Kotlin Docs",
                isDesktopMode = true,
                containerId = workCustom.id,
                containerName = workCustom.name,
            ),
            BackupRepository.PinnedTabBackup(
                url = "javascript:alert(1)",
                title = "Bad Scheme",
            ),
        )

        val pass = "backup-v2-pass".toCharArray()
        val exportRepo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = containerStore,
            preferences = prefs,
            themeStore = ThemeStore(context),
            ioDispatcher = Dispatchers.Unconfined,
            pinnedTabsProvider = { pinnedToExport },
            installedExtensionsProvider = { manifestToExport },
        )
        val envelope = exportRepo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

        // Restore into a fresh TabManager with uBlock already installed, Dark Reader missing.
        val store = TabStore()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 5,
            sessionFactory = { tab -> CorsacSession(tab.id, tab.isPrivate, tab.effectiveContextId()) },
            sessionOpener = { _, _ -> },
        )
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(tempFolder.newFolder("sess")),
            thumbnailManager = TabThumbnailManager(tempFolder.newFolder("thumbs")),
            runtimeProvider = { error("No runtime") },
            scheduleUndoExpiry = { _, _ -> {} },
            runIo = { it() },
        )
        store.add(TabModel(id = "existing-unpinned", url = "https://example.org", isPinned = false), select = true)

        val freshContainerStore = ContainerStore(context)
        val importRepo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = freshContainerStore,
            preferences = prefs,
            themeStore = ThemeStore(context),
            ioDispatcher = Dispatchers.Unconfined,
            onRestorePinnedTabs = { entries ->
                val all = freshContainerStore.getAllContainers()
                manager.restorePinnedTabsFromBackup(entries) { id, name ->
                    all.firstOrNull { it.id == id }?.id
                        ?: all.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                }
            },
            installedExtensionIdsProvider = { setOf("uBlock0@raymondhill.net") },
        )

        val summary = importRepo.importEncrypted(envelope, pass)
        assertEquals(2, summary.schemaVersion)
        assertEquals(1, summary.pinnedTabsRestored)
        assertEquals(2, summary.extensionManifest.size)
        assertEquals(listOf("addon@darkreader.org"), summary.missingExtensions.map { it.id })
        assertTrue(
            summary.missingExtensions.first().amoReinstallUrl()
                .startsWith("https://addons.mozilla.org/android/search/?q="),
        )

        val restoredPinned = store.normalTabs().filter { it.isPinned }
        assertEquals(1, restoredPinned.size)
        assertEquals("https://kotlinlang.org/docs/home.html", restoredPinned.first().url)
        assertTrue(restoredPinned.first().isDesktopMode)
        assertTrue(restoredPinned.first().isSuspended)
        assertEquals(workCustom.id, restoredPinned.first().containerId)
        assertEquals(0, pool.size())

        // Re-importing the same pinned tabs deduplicates without adding copies.
        assertEquals(
            0,
            manager.restorePinnedTabsFromBackup(pinnedToExport) { id, _ -> id },
        )
        assertEquals(1, store.normalTabs().count { it.isPinned })
    }

    @Test
    fun backupImportAcceptsLegacyV1ArchivesAndRejectsUnsupportedVersions() = runBlocking {
        val pass = "legacy-v1-pass".toCharArray()
        val legacyJson = JSONObject().apply {
            put("format", "corsac-backup")
            put("schemaVersion", 1)
            put("exportedAt", 1_700_000_000_000L)
            put("preferences", JSONObject().apply {
                put("homepageUrl", "https://legacy.example")
            })
        }
        val legacyEnvelope = EncryptedBackupCodec.encrypt(
            legacyJson.toString(),
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )

        val prefs = CorsacPreferences(context)
        val repo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = ContainerStore(context),
            preferences = prefs,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val summary = repo.importEncrypted(legacyEnvelope, pass)
        assertEquals(1, summary.schemaVersion)
        assertEquals(0, summary.pinnedTabsRestored)
        assertTrue(summary.extensionManifest.isEmpty())
        assertTrue(summary.missingExtensions.isEmpty())
        assertEquals("https://legacy.example", prefs.homepageUrl)

        val futureJson = JSONObject(legacyJson.toString()).put("schemaVersion", 99)
        val futureEnvelope = EncryptedBackupCodec.encrypt(
            futureJson.toString(),
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )
        var threwInvalid = false
        try {
            repo.importEncrypted(futureEnvelope, pass)
        } catch (_: EncryptedBackupCodec.InvalidBackupFormatException) {
            threwInvalid = true
        }
        assertTrue(threwInvalid)
    }
}
