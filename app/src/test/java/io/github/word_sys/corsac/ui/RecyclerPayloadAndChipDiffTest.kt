// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.graphics.Bitmap
import android.graphics.Typeface
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.downloads.DownloadsAdapter
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.history.HistoryFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.tabs.TabStripAdapter
import io.github.word_sys.corsac.ui.tabs.TabTrayAdapter
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class RecyclerPayloadAndChipDiffTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun tabTrayAdapterActiveAndPinPayloadsNotifyTargetedIndicesAndPreserveThumbnail() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.RGB_565)
            var thumbnailLoadCount = 0
            val adapter = TabTrayAdapter(
                onSelectTab = {},
                onCloseTab = {},
                loadThumbnail = { _, onResult ->
                    thumbnailLoadCount++
                    onResult(bitmap)
                },
            )
            val tabs = listOf(
                TabModel(id = "t1", url = "https://one.example", title = "One"),
                TabModel(id = "t2", url = "https://two.example", title = "Two"),
                TabModel(id = "t3", url = "https://three.example", title = "Three"),
            )
            adapter.submitList(tabs)
            ShadowLooper.idleMainLooper()

            val changed = mutableListOf<Triple<Int, Int, Any?>>()
            adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                    changed.add(Triple(positionStart, itemCount, payload))
                }
            })

            adapter.setActiveTabId("t1")
            adapter.setActiveTabId("t3")
            assertEquals(
                listOf(
                    Triple(0, 1, TabTrayAdapter.PAYLOAD_ACTIVE),
                    Triple(0, 1, TabTrayAdapter.PAYLOAD_ACTIVE),
                    Triple(2, 1, TabTrayAdapter.PAYLOAD_ACTIVE),
                ),
                changed,
            )

            val parent = FrameLayout(activity)
            val holder = adapter.onCreateViewHolder(parent, 0)
            adapter.onBindViewHolder(holder, 0)
            assertEquals(1, thumbnailLoadCount)
            val thumbView = holder.itemView.findViewById<ImageView>(R.id.tab_card_thumbnail)
            assertEquals(View.VISIBLE, thumbView.visibility)

            // Partial active and pin binds must NOT re-request thumbnail decoding.
            adapter.onBindViewHolder(holder, 0, mutableListOf(TabTrayAdapter.PAYLOAD_ACTIVE))
            adapter.onBindViewHolder(holder, 0, mutableListOf(TabTrayAdapter.PAYLOAD_PIN))
            assertEquals(1, thumbnailLoadCount)
            assertEquals(View.VISIBLE, thumbView.visibility)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun tabStripAdapterActivePayloadTargetsOnlyOldAndNewIndices() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val adapter = TabStripAdapter(onSelectTab = {}, onCloseTab = {})
            val tabs = listOf(
                TabModel(id = "s1", url = "https://one.example", title = "One"),
                TabModel(id = "s2", url = "https://two.example", title = "Two"),
                TabModel(id = "s3", url = "https://three.example", title = "Three"),
            )
            adapter.submitList(tabs)
            ShadowLooper.idleMainLooper()
            adapter.setActiveTabId("s1")

            val changed = mutableListOf<Triple<Int, Int, Any?>>()
            adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                    changed.add(Triple(positionStart, itemCount, payload))
                }
            })

            adapter.setActiveTabId("s2")
            assertEquals(
                listOf(
                    Triple(0, 1, TabStripAdapter.PAYLOAD_ACTIVE),
                    Triple(1, 1, TabStripAdapter.PAYLOAD_ACTIVE),
                ),
                changed,
            )

            val holder = adapter.onCreateViewHolder(FrameLayout(activity), 0)
            adapter.onBindViewHolder(holder, 0)
            adapter.onBindViewHolder(holder, 0, mutableListOf(TabStripAdapter.PAYLOAD_ACTIVE))
            val title = holder.itemView.findViewById<TextView>(R.id.tab_strip_title)
            assertEquals(Typeface.NORMAL, title.typeface?.style ?: Typeface.NORMAL)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun downloadsAdapterProgressPayloadUpdatesProgressWithoutRebindingButtons() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val initial = DownloadEntity(
                id = 1L,
                url = "https://example.com/file.bin",
                filename = "file.bin",
                mimeType = "application/octet-stream",
                totalBytes = 1000L,
                downloadedBytes = 200L,
                status = DownloadEntity.STATUS_RUNNING,
                createdAt = 100L,
            )
            val progressed = initial.copy(downloadedBytes = 600L)
            val completed = initial.copy(
                downloadedBytes = 1000L,
                status = DownloadEntity.STATUS_COMPLETED,
                contentUri = "content://example/file.bin",
            )

            assertEquals(
                DownloadsAdapter.PAYLOAD_PROGRESS,
                DownloadsAdapter.diffChangePayloadForTesting(initial, progressed),
            )
            assertNull(DownloadsAdapter.diffChangePayloadForTesting(progressed, completed))

            val adapter = DownloadsAdapter(
                onItemClick = {},
                onItemOptionsClick = {},
                speedProvider = { 1024L },
            )
            adapter.submitList(listOf(initial))
            ShadowLooper.idleMainLooper()

            val holder = adapter.onCreateViewHolder(FrameLayout(activity), 0)
            adapter.onBindViewHolder(holder, 0)
            val cancelBtn = holder.itemView.findViewById<TextView>(R.id.download_btn_cancel)
            val originalBg = cancelBtn.background
            val progressBar = holder.itemView.findViewById<ProgressBar>(R.id.download_item_progress)
            assertEquals(20, progressBar.progress)

            adapter.submitList(listOf(progressed))
            TestStateResetRule.waitForMainLooperCondition {
                adapter.currentList.firstOrNull()?.downloadedBytes == 600L
            }
            adapter.onBindViewHolder(holder, 0, mutableListOf(DownloadsAdapter.PAYLOAD_PROGRESS))
            assertEquals(60, progressBar.progress)
            assertSame(originalBg, cancelBtn.background)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    class TrayHostFragment : Fragment(), TabTrayFragment.Callbacks {
        var store: TabStore = TabStore()
        override fun getTabsSnapshot(): TabStore.Snapshot = store.snapshot()
        override fun addTabsListener(listener: TabStore.Listener) = store.addListener(listener)
        override fun removeTabsListener(listener: TabStore.Listener) = store.removeListener(listener)
        override fun onSelectTab(tab: TabModel) {}
        override fun onCloseTab(tab: TabModel) {}
        override fun onNewTab(isPrivate: Boolean) {}
        override fun onCloseAllTabs(isPrivate: Boolean) {}
        override fun loadTabThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit) = onResult(null)
        override fun onUndoCloseTab() {}
    }

    @Test
    fun tabTraySkipsChipRebuildsDuringSearchAndListFragmentsSetHasFixedSize() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val store = TabStore()
            store.addAll(
                listOf(
                    TabModel(id = "t1", url = "https://alpha.example", title = "Alpha"),
                    TabModel(id = "t2", url = "https://beta.example", title = "Beta", containerId = TabContainer.ID_WORK),
                    TabModel(id = "t3", url = "https://gamma.example", title = "Gamma"),
                    TabModel(id = "t4", url = "https://delta.example", title = "Delta"),
                ),
                activeId = "t1",
            )
            val host = TrayHostFragment().apply { this.store = store }
            activity.supportFragmentManager.beginTransaction().add(host, "host").commitNow()
            val tray = TabTrayFragment.newInstance(initialPrivate = false)
            tray.showNow(host.childFragmentManager, TabTrayFragment.TAG)
            ShadowLooper.idleMainLooper()

            val initialRebuilds = tray.containerChipRebuildCountForTesting
            assertEquals(1, initialRebuilds)

            val searchInput = tray.dialog!!.findViewById<EditText>(R.id.tab_tray_search_input)
            assertNotNull(searchInput)
            searchInput.setText("alpha")
            ShadowLooper.idleMainLooper()
            searchInput.setText("al")
            ShadowLooper.idleMainLooper()
            searchInput.setText("")
            ShadowLooper.idleMainLooper()
            assertEquals(1, tray.containerChipRebuildCountForTesting)

            // Selecting a container chip changes selection state and triggers a rebuild.
            val chipBar = tray.dialog!!.findViewById<LinearLayout>(R.id.tab_tray_container_bar)
            assertTrue(chipBar.childCount >= 2)
            chipBar.getChildAt(1).performClick()
            ShadowLooper.idleMainLooper()
            assertEquals(2, tray.containerChipRebuildCountForTesting)
            tray.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()

            val downloads = DownloadsFragment()
            downloads.show(activity.supportFragmentManager, "dl_v74")
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()
            assertTrue(downloads.dialog!!.findViewById<RecyclerView>(R.id.downloads_recycler).hasFixedSize())
            downloads.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()

            val history = HistoryFragment()
            history.show(activity.supportFragmentManager, "hist_v74")
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()
            assertTrue(history.dialog!!.findViewById<RecyclerView>(R.id.history_recycler).hasFixedSize())
            history.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
