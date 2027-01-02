// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.perf

import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.TopSite
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.ui.bookmarks.BookmarksAdapter
import io.github.word_sys.corsac.ui.history.HistoryAdapter
import io.github.word_sys.corsac.ui.history.HistoryRow
import io.github.word_sys.corsac.ui.home.TopSitesAdapter
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.ToolbarDensity
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class ThumbnailDedupeAndAdapterCacheTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class RecordingExecutor : Executor {
        val tasks = mutableListOf<Runnable>()

        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun runAll() {
            val copy = tasks.toList()
            tasks.clear()
            copy.forEach { it.run() }
        }
    }

    @Test
    fun loadThumbnailDeduplicatesConcurrentRequestsAndHitsMemoryCacheAfterward() {
        val thumbsDir = tempFolder.newFolder("thumbs")
        val thumbFile = File(thumbsDir, "thumb_tab-1.jpg")
        val seedBitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.RGB_565)
        FileOutputStream(thumbFile).use { out ->
            assertTrue(seedBitmap.compress(Bitmap.CompressFormat.JPEG, 80, out))
        }
        seedBitmap.recycle()

        val recorder = RecordingExecutor()
        val manager = TabThumbnailManager(thumbsDir)
        manager.loadExecutorForTesting = recorder
        try {
            val results = arrayOfNulls<Bitmap>(4)
            repeat(4) { index ->
                manager.loadThumbnail("tab-1", isPrivate = false) { bitmap ->
                    results[index] = bitmap
                }
            }

            assertEquals(1, recorder.tasks.size)
            assertEquals(0, manager.decodeFileCountForTesting)

            recorder.runAll()
            ShadowLooper.idleMainLooper()

            assertEquals(1, manager.decodeFileCountForTesting)
            val first = results[0]
            assertNotNull(first)
            for (index in 1 until results.size) {
                assertSame(first, results[index])
            }

            var cachedResult: Bitmap? = null
            manager.loadThumbnail("tab-1", isPrivate = false) { bitmap ->
                cachedResult = bitmap
            }
            assertEquals(0, recorder.tasks.size)
            assertEquals(1, manager.decodeFileCountForTesting)
            assertSame(first, cachedResult)
        } finally {
            manager.shutdown()
        }
    }

    @Test
    fun topSitesAdapterUsesFactorySurfaceAndHonorsThemeTokensAcrossBinds() {
        val appContext = RuntimeEnvironment.getApplication()
        val themedContext = ContextThemeWrapper(appContext, R.style.Theme_Corsac)
        val parent = FrameLayout(themedContext)

        ThemeController.setUiSurfaceStyle(
            appContext,
            UiSurfaceStyle(
                shapeStyle = UiShapeStyle.ROUNDED,
                toolbarDensity = ToolbarDensity.STANDARD,
                showBorders = true,
            ),
        )

        val adapter = TopSitesAdapter(
            onSiteClick = {},
            onSiteLongClick = {},
        )
        val sites = listOf(
            TopSite(id = "1", title = "Example", url = "https://example.com"),
            TopSite(id = "2", title = "Docs", url = "https://docs.example.org"),
        )
        adapter.submitList(sites)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)

        val tileView = holder.itemView.findViewById<android.view.View>(R.id.top_site_tile)
        val firstBg = tileView.background as GradientDrawable
        val density = themedContext.resources.displayMetrics.density
        assertEquals(UiShapeStyle.ROUNDED.radiusDp(ShapeSlot.SMALL) * density, firstBg.cornerRadius, 0.01f)

        val darkTokens = ThemeController.activeTokens(themedContext).copy(
            surfaceStyle = UiSurfaceStyle(
                shapeStyle = UiShapeStyle.SHARP,
                toolbarDensity = ToolbarDensity.STANDARD,
                showBorders = false,
            ),
        )
        adapter.setThemeTokens(darkTokens)
        adapter.onBindViewHolder(holder, 1)

        val secondBg = tileView.background as GradientDrawable
        assertEquals(0f, secondBg.cornerRadius, 0.01f)
    }

    @Test
    fun bookmarksAdapterReusesCachedColorStateListsAndRefreshesOnThemeChange() {
        val appContext = RuntimeEnvironment.getApplication()
        ThemeController.setAppThemePalette(appContext, AppThemePalette.LIGHT)
        val themedContext = ContextThemeWrapper(appContext, R.style.Theme_Corsac)
        val parent = FrameLayout(themedContext)

        val adapter = BookmarksAdapter(
            onItemClick = {},
            onItemLongClick = { _, _ -> },
            onMoreClick = { _, _ -> },
        )
        val items = listOf(
            BookmarkEntity(id = 1L, isFolder = true, title = "Folder", createdAt = 1L, updatedAt = 1L),
            BookmarkEntity(id = 2L, isFolder = false, title = "Site", url = "https://example.com", createdAt = 2L, updatedAt = 2L),
        )
        adapter.submitList(items)
        val holder = adapter.onCreateViewHolder(parent, 0)
        val iconView = holder.itemView.findViewById<ImageView>(R.id.bookmark_icon)

        adapter.onBindViewHolder(holder, 0)
        val folderTint1 = ImageViewCompat.getImageTintList(iconView)
        adapter.onBindViewHolder(holder, 1)
        val bookmarkTint1 = ImageViewCompat.getImageTintList(iconView)

        adapter.onBindViewHolder(holder, 0)
        val folderTint2 = ImageViewCompat.getImageTintList(iconView)
        adapter.onBindViewHolder(holder, 1)
        val bookmarkTint2 = ImageViewCompat.getImageTintList(iconView)

        assertNotNull(folderTint1)
        assertNotNull(bookmarkTint1)
        assertSame(folderTint1, folderTint2)
        assertSame(bookmarkTint1, bookmarkTint2)

        ThemeController.setAppThemePalette(appContext, AppThemePalette.NORD)
        adapter.onBindViewHolder(holder, 0)
        val folderTintAfterThemeChange = ImageViewCompat.getImageTintList(iconView)
        assertNotSame(folderTint1, folderTintAfterThemeChange)
    }

    @Test
    fun historyAdapterReusesCachedColorStateListAndRefreshesOnThemeChange() {
        val appContext = RuntimeEnvironment.getApplication()
        ThemeController.setAppThemePalette(appContext, AppThemePalette.LIGHT)
        val themedContext = ContextThemeWrapper(appContext, R.style.Theme_Corsac)
        val parent = FrameLayout(themedContext)

        val adapter = HistoryAdapter(
            onEntryClick = {},
            onEntryLongClick = {},
            onDeleteClick = {},
        )
        val rows = listOf(
            HistoryRow.Entry(
                HistoryEntity(id = 1L, url = "https://example.com", title = "Example", lastVisitedAt = 1L),
            ),
            HistoryRow.Entry(
                HistoryEntity(id = 2L, url = "https://example.org", title = "Org", lastVisitedAt = 2L),
            ),
        )
        adapter.submitList(rows)
        val holder = adapter.onCreateViewHolder(parent, 1)
        val deleteBtn = holder.itemView.findViewById<ImageButton>(R.id.history_btn_delete)

        adapter.onBindViewHolder(holder, 0)
        val tint1 = ImageViewCompat.getImageTintList(deleteBtn)
        adapter.onBindViewHolder(holder, 1)
        val tint2 = ImageViewCompat.getImageTintList(deleteBtn)

        assertNotNull(tint1)
        assertSame(tint1, tint2)

        ThemeController.setAppThemePalette(appContext, AppThemePalette.GRUVBOX_DARK)
        adapter.onBindViewHolder(holder, 0)
        val tintAfterThemeChange = ImageViewCompat.getImageTintList(deleteBtn)
        assertNotSame(tint1, tintAfterThemeChange)
    }
}
