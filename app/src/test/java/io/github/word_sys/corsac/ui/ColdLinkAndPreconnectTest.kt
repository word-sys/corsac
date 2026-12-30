// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewStub
import android.widget.FrameLayout
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.ProxyConfig
import io.github.word_sys.corsac.storage.TopSite
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.ui.awesome.AwesomeAdapter
import io.github.word_sys.corsac.ui.awesome.AwesomeItem
import io.github.word_sys.corsac.ui.awesome.AwesomeScreenController
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.home.TopSitesAdapter
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class ColdLinkAndPreconnectTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingCorsacSession(tab: TabModel) : CorsacSession(
        tabId = tab.id,
        isPrivate = tab.isPrivate,
        desktopMode = tab.isDesktopMode,
    ) {
        private var openFlag = false
        val activeChanges = mutableListOf<Boolean>()
        val priorityChanges = mutableListOf<Boolean>()

        override val isOpen: Boolean
            get() = openFlag

        fun simulateOpen() {
            openFlag = true
        }

        override fun setActive(active: Boolean) {
            if (openFlag) {
                activeChanges.add(active)
            }
        }

        override fun setPriorityHint(highPriority: Boolean) {
            if (openFlag) {
                priorityChanges.add(highPriority)
            }
        }

        override fun close() {
            openFlag = false
        }
    }

    @Test
    fun parsesProcSelfCmdlineWithNulTerminationAndHandlesMissingFile() {
        assertEquals(
            "io.github.word_sys.corsac",
            CorsacApplication.parseProcCmdline("io.github.word_sys.corsac\u0000\u0000".toByteArray(Charsets.UTF_8)),
        )
        assertEquals(
            "io.github.word_sys.corsac:tab0",
            CorsacApplication.parseProcCmdline("io.github.word_sys.corsac:tab0\u0000extra".toByteArray(Charsets.UTF_8)),
        )
        assertEquals(
            "io.github.word_sys.corsac",
            CorsacApplication.parseProcCmdline("io.github.word_sys.corsac".toByteArray(Charsets.UTF_8)),
        )
        assertNull(CorsacApplication.parseProcCmdline(ByteArray(0)))
        assertNull(CorsacApplication.parseProcCmdline(byteArrayOf(0, 0, 0)))

        val cmdlineFile = tempFolder.newFile("cmdline")
        cmdlineFile.writeBytes("io.github.word_sys.corsac\u0000\u0000".toByteArray(Charsets.UTF_8))
        assertEquals("io.github.word_sys.corsac", CorsacApplication.readCurrentProcessNameFromProc(cmdlineFile))

        val missingFile = File(tempFolder.root, "does-not-exist")
        assertNull(CorsacApplication.readCurrentProcessNameFromProc(missingFile))
    }

    @Test
    fun classifiesColdExternalHttpViewIntentsAndKeepsHomeViewStubUninflated() {
        val httpsView = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/page"))
        val httpView = Intent(Intent.ACTION_VIEW, Uri.parse("http://127.0.0.1:8766/cold-link"))
        val historyView = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/page"))
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val mainIntent = Intent(Intent.ACTION_MAIN)
        val fileIntent = Intent(Intent.ACTION_VIEW, Uri.parse("file:///sdcard/doc.pdf"))
        val contentIntent = Intent(Intent.ACTION_VIEW, Uri.parse("content://provider/doc.pdf"))
        val jsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("javascript:alert(1)"))
        val blankHost = Intent(Intent.ACTION_VIEW, Uri.parse("https:///nohost"))

        assertTrue(BrowserActivity.isColdExternalHttpViewIntent(httpsView, savedInstanceState = null))
        assertTrue(BrowserActivity.isColdExternalHttpViewIntent(httpView, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(httpsView, savedInstanceState = Bundle()))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(historyView, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(mainIntent, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(fileIntent, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(contentIntent, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(jsIntent, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(blankHost, savedInstanceState = null))
        assertFalse(BrowserActivity.isColdExternalHttpViewIntent(null, savedInstanceState = null))

        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val root = FrameLayout(themed)
        val stub = ViewStub(themed, R.layout.view_home_stub).apply {
            id = R.id.home_view_stub
            inflatedId = R.id.home_view
        }
        root.addView(stub)

        assertNull(root.findViewById<View>(R.id.home_view))
        val inflated = stub.inflate()
        assertTrue(inflated is HomeView)
        assertNotNull(root.findViewById<HomeView>(R.id.home_view))
    }

    @Test
    fun urlTapWarmUpGatingProtectsLowRamDevicesAndEnablesModernDevices() {
        val twoGb = 2L * 1024L * 1024L * 1024L
        val threeGb = 3L * 1024L * 1024L * 1024L
        val sixGb = 6L * 1024L * 1024L * 1024L
        val eightGb = 8L * 1024L * 1024L * 1024L

        assertFalse(GeckoRuntimeManager.shouldWarmUpOnUrlTap(twoGb, isLowRamDevice = false))
        assertFalse(GeckoRuntimeManager.shouldWarmUpOnUrlTap(threeGb, isLowRamDevice = false))
        assertFalse(GeckoRuntimeManager.shouldWarmUpOnUrlTap(sixGb, isLowRamDevice = true))
        assertTrue(GeckoRuntimeManager.shouldWarmUpOnUrlTap(sixGb, isLowRamDevice = false))
        assertTrue(GeckoRuntimeManager.shouldWarmUpOnUrlTap(eightGb, isLowRamDevice = false))
    }

    @Test
    fun tabManagerSyncsForegroundHighPriorityAndDropsBackgroundAndStoppedTabs() {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder("sessions")
        val thumbsDir = tempFolder.newFolder("thumbs")
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> RecordingCorsacSession(tab) },
            sessionOpener = { session, _ -> (session as RecordingCorsacSession).simulateOpen() },
        )
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(sessionsDir),
            thumbnailManager = TabThumbnailManager(thumbsDir),
            runtimeProvider = { error("GeckoRuntime must not be started in JVM unit test") },
            runIo = { task -> task() },
        )

        val t1 = store.add(TabModel(id = "t1", url = "https://one.example/"), select = false)
        val t2 = store.add(TabModel(id = "t2", url = "https://two.example/"), select = true)
        val s1 = pool.acquire(t1, runtime = null, activeTabId = t2.id) as RecordingCorsacSession
        val s2 = pool.acquire(t2, runtime = null, activeTabId = t2.id) as RecordingCorsacSession

        manager.syncTabPriorityHints("t2")
        assertEquals(listOf(false), s1.priorityChanges)
        assertEquals(listOf(true), s2.priorityChanges)

        manager.syncTabPriorityHints("t1")
        assertEquals(listOf(false, true), s1.priorityChanges)
        assertEquals(listOf(true, false), s2.priorityChanges)

        manager.syncTabPriorityHints(null)
        assertEquals(listOf(false, true, false), s1.priorityChanges)
        assertEquals(listOf(true, false, false), s2.priorityChanges)

        s1.setActive(true)
        s2.setActive(true)
        manager.deactivateWarmSessions()
        assertEquals(listOf(true, false), s1.activeChanges)
        assertEquals(listOf(true, false), s2.activeChanges)
        assertEquals(false, s1.priorityChanges.last())
        assertEquals(false, s2.priorityChanges.last())
    }

    @Test
    fun runtimeConfigYamlEmitsAdaptiveBfcacheDepthAndEarlyHintsAndHttp3ZeroRtt() {
        val ultraLow = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.ULTRA_LOW_RAM_TUNING,
        )
        val legacy = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING,
        )
        val balanced = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.BALANCED_TUNING,
        )
        val modern = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            tuning = GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING,
        )

        assertTrue(ultraLow.contains("  browser.sessionhistory.max_total_viewers: 1\n"))
        assertTrue(legacy.contains("  browser.sessionhistory.max_total_viewers: 2\n"))
        assertTrue(balanced.contains("  browser.sessionhistory.max_total_viewers: 3\n"))
        assertTrue(modern.contains("  browser.sessionhistory.max_total_viewers: 5\n"))
        assertTrue(modern.contains("  network.early-hints.enabled: true\n"))
        assertTrue(modern.contains("  network.http.http3.enable_0rtt: true\n"))
    }

    @Test
    fun speculativePreconnectDisabledInPrivateAndProxyModesAndStripsPaths() {
        val direct = ProxyConfig.DIRECT
        val orbot = ProxyConfig(mode = ProxyConfig.MODE_ORBOT)
        val socks5 = ProxyConfig(mode = ProxyConfig.MODE_SOCKS5, host = "127.0.0.1", port = 1080)
        val httpProxy = ProxyConfig(mode = ProxyConfig.MODE_HTTP, host = "127.0.0.1", port = 8118)

        assertEquals(
            "https://example.com/",
            GeckoRuntimeManager.resolveSpeculativePreconnectOrigin(
                "https://example.com/path/to/page?token=secret#frag",
                isPrivate = false,
                proxyConfig = direct,
            ),
        )
        assertEquals(
            "http://127.0.0.1:8080/",
            GeckoRuntimeManager.resolveSpeculativePreconnectOrigin(
                "http://127.0.0.1:8080/foo",
                isPrivate = false,
                proxyConfig = direct,
            ),
        )
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("https://example.com/", true, direct))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("https://example.com/", false, orbot))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("https://example.com/", false, socks5))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("https://example.com/", false, httpProxy))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("about:home", false, direct))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("file:///tmp/a.html", false, direct))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("javascript:alert(1)", false, direct))
        assertNull(GeckoRuntimeManager.resolveSpeculativePreconnectOrigin("   ", false, direct))

        val bookmark = AwesomeItem.BookmarkRow(1L, "Docs", "https://kotlinlang.org/docs/")
        val history = AwesomeItem.HistoryRow(2L, "News", "https://news.ycombinator.com/")
        val search = AwesomeItem.SearchSuggestion("kotlin tutorials")
        val switchTab = AwesomeItem.SwitchToTab("t1", "Tab", "https://example.com/")
        val header = AwesomeItem.Header("Bookmarks")

        assertEquals("https://kotlinlang.org/docs/", AwesomeScreenController.preconnectUrlForItem(bookmark, false))
        assertEquals("https://news.ycombinator.com/", AwesomeScreenController.preconnectUrlForItem(history, false))
        assertNull(AwesomeScreenController.preconnectUrlForItem(bookmark, true))
        assertNull(AwesomeScreenController.preconnectUrlForItem(history, true))
        assertNull(AwesomeScreenController.preconnectUrlForItem(search, false))
        assertNull(AwesomeScreenController.preconnectUrlForItem(switchTab, false))
        assertNull(AwesomeScreenController.preconnectUrlForItem(header, false))

        // Verify AwesomeAdapter clears touch listeners when recycling a Bookmark ViewHolder into SearchSuggestion.
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val parent = FrameLayout(themed)
        val preconnectedUrls = mutableListOf<String>()
        val awesomeAdapter = AwesomeAdapter(
            onNavigateUrl = {},
            onSwitchToTab = {},
            onSearchQuery = {},
            onInsertSuggestion = {},
            onUrlTouchDown = { preconnectedUrls.add(it) },
        )
        awesomeAdapter.submitList(listOf(bookmark, search))
        val holder = awesomeAdapter.onCreateViewHolder(parent, awesomeAdapter.getItemViewType(0))
        awesomeAdapter.onBindViewHolder(holder, 0)
        val downEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 10f, 10f, 0)
        val upEvent = MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 10f, 10f, 0)
        try {
            holder.itemView.dispatchTouchEvent(downEvent)
            holder.itemView.dispatchTouchEvent(upEvent)
            assertEquals(listOf("https://kotlinlang.org/docs/"), preconnectedUrls)

            awesomeAdapter.onBindViewHolder(holder, 1)
            holder.itemView.dispatchTouchEvent(downEvent)
            assertEquals(listOf("https://kotlinlang.org/docs/"), preconnectedUrls)

            // Verify TopSitesAdapter fires onSiteTouchDown strictly on ACTION_DOWN.
            val touchedSites = mutableListOf<String>()
            val topSitesAdapter = TopSitesAdapter(
                onSiteClick = {},
                onSiteLongClick = {},
                onSiteTouchDown = { touchedSites.add(it.url) },
            )
            val site = TopSite(id = "s1", title = "Example", url = "https://example.com/")
            topSitesAdapter.submitList(listOf(site))
            val topHolder = topSitesAdapter.onCreateViewHolder(parent, 0)
            topSitesAdapter.onBindViewHolder(topHolder, 0)
            topHolder.itemView.dispatchTouchEvent(downEvent)
            topHolder.itemView.dispatchTouchEvent(upEvent)
            assertEquals(listOf("https://example.com/"), touchedSites)
        } finally {
            downEvent.recycle()
            upEvent.recycle()
        }
    }

    @Test
    fun cacheDirCleanupPreservesWebRenderAndGlesShaderCacheSubdirectories() {
        val cacheDir = tempFolder.newFolder("cache")
        val wrShader = File(cacheDir, "shader-cache/startup.bin").apply {
            parentFile!!.mkdirs()
            writeText("wr-shader")
        }
        val glShader = File(cacheDir, "com.android.opengl.shaders_cache/driver.bin").apply {
            parentFile!!.mkdirs()
            writeText("gl-shader")
        }
        val geckoShader = File(cacheDir, "mozilla/profile/shader-cache/prog.bin").apply {
            parentFile!!.mkdirs()
            writeText("gecko-shader")
        }
        val nestedShader = File(cacheDir, "opened_files/shader-cache/keep.bin").apply {
            parentFile!!.mkdirs()
            writeText("keep")
        }
        val oldStaged = File(cacheDir, "opened_files/old-dir/doc.pdf").apply {
            parentFile!!.mkdirs()
            writeText("old-pdf")
        }
        val freshStaged = File(cacheDir, "opened_files/new-dir/doc.pdf").apply {
            parentFile!!.mkdirs()
            writeText("fresh-pdf")
        }

        val nowMs = 10_000_000_000L
        val staleMs = nowMs - (48L * 60L * 60L * 1000L)
        oldStaged.parentFile!!.setLastModified(staleMs)
        nestedShader.parentFile!!.setLastModified(staleMs)
        freshStaged.parentFile!!.setLastModified(nowMs - 1_000L)

        assertTrue(IncomingFileHandler.isProtectedShaderCachePath(wrShader))
        assertTrue(IncomingFileHandler.isProtectedShaderCachePath(glShader))
        assertTrue(IncomingFileHandler.isProtectedShaderCachePath(geckoShader))
        assertTrue(IncomingFileHandler.isProtectedShaderCachePath(nestedShader))
        assertFalse(IncomingFileHandler.isProtectedShaderCachePath(oldStaged))

        IncomingFileHandler.cleanupStaleFiles(cacheDir, nowMs = nowMs)
        IncomingFileHandler.cleanupStagedFileForUrl(cacheDir, Uri.fromFile(nestedShader).toString())
        IncomingFileHandler.cleanupStagedFileForUrl(cacheDir, Uri.fromFile(wrShader).toString())

        assertTrue(wrShader.exists())
        assertTrue(glShader.exists())
        assertTrue(geckoShader.exists())
        assertTrue(nestedShader.exists())
        assertFalse(oldStaged.exists())
        assertTrue(freshStaged.exists())
    }
}
