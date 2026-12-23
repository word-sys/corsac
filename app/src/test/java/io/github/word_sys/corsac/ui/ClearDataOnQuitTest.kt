// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.app.Application
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.ClearDataOptions
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class ClearDataOnQuitTest {

    @Test
    fun overflowMenuShowsQuitOnlyWhenEnabledAndTriggersCallback() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        val anchor = FrameLayout(activity)
        activity.setContentView(anchor)

        val menu = BrowserOverflowMenu(activity)
        var quitClicked = false
        val callbacks = object : BrowserOverflowMenu.Callbacks {
            override fun onQuit() {
                quitClicked = true
            }
        }

        menu.show(
            anchor = anchor,
            toolbarPosition = ToolbarPosition.TOP,
            state = BrowserOverflowMenu.State(
                canGoForward = false,
                isLoading = false,
                isBookmarked = false,
                isDesktopMode = false,
                isReaderable = false,
                isReaderActive = false,
                showQuit = false,
            ),
            callbacks = callbacks,
        )
        assertEquals(View.GONE, menu.popupContentView?.findViewById<View>(R.id.menu_quit)?.visibility)
        menu.dismiss()

        menu.show(
            anchor = anchor,
            toolbarPosition = ToolbarPosition.TOP,
            state = BrowserOverflowMenu.State(
                canGoForward = false,
                isLoading = false,
                isBookmarked = false,
                isDesktopMode = false,
                isReaderable = false,
                isReaderActive = false,
                showQuit = true,
            ),
            callbacks = callbacks,
        )
        val quitRow = menu.popupContentView?.findViewById<View>(R.id.menu_quit)
        assertNotNull(quitRow)
        assertEquals(View.VISIBLE, quitRow?.visibility)
        quitRow!!.performClick()

        assertTrue(quitClicked)
        assertFalse(menu.isShowing)

        controller.pause().stop().destroy()
    }

    @Test
    fun executeClearDataOnQuitRunsStepsInOrderWithOpenTabs(): Unit = runBlocking {
        val events = mutableListOf<String>()
        BrowserActivity.executeClearDataOnQuit(
            options = ClearDataOptions(openTabs = true, browsingHistory = true),
            closePrivateTabs = { events.add("closePrivate") },
            clearAll = { events.add("clearAll:${it.browsingHistory}") },
            clearSessionFiles = { events.add("clearSessions") },
            finishAndRemoveTask = { events.add("finishTask") },
        )
        assertEquals(
            listOf("closePrivate", "clearAll:true", "clearSessions", "finishTask"),
            events,
        )
    }

    @Test
    fun executeClearDataOnQuitSkipsSessionFilesWhenOpenTabsUnchecked(): Unit = runBlocking {
        val events = mutableListOf<String>()
        BrowserActivity.executeClearDataOnQuit(
            options = ClearDataOptions(openTabs = false, cookies = true),
            closePrivateTabs = { events.add("closePrivate") },
            clearAll = { events.add("clearAll") },
            clearSessionFiles = { events.add("clearSessions") },
            finishAndRemoveTask = { events.add("finishTask") },
        )
        assertEquals(
            listOf("closePrivate", "clearAll", "finishTask"),
            events,
        )
    }

    @Test
    fun executeClearDataOnQuitFinishesEvenIfClearAllThrows(): Unit = runBlocking {
        val events = mutableListOf<String>()
        BrowserActivity.executeClearDataOnQuit(
            options = ClearDataOptions(openTabs = true),
            closePrivateTabs = { events.add("closePrivate") },
            clearAll = { throw IllegalStateException("boom") },
            clearSessionFiles = { events.add("clearSessions") },
            finishAndRemoveTask = { events.add("finishTask") },
        )
        assertEquals(
            listOf("closePrivate", "clearSessions", "finishTask"),
            events,
        )
    }

    @Test
    fun tabManagerClearSessionFilesRemovesPersistedTabsAndStateFiles(): Unit = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val sessionsDir = File(context.cacheDir, "test_sessions_quit_${System.nanoTime()}")
        try {
            val serializer = SessionStateSerializer(sessionsDir)
            val store = TabStore()
            val manager = TabManager(
                tabStore = store,
                sessionPool = SessionPool(context, store),
                serializer = serializer,
                thumbnailManager = TabThumbnailManager(context),
                runtimeProvider = { error("GeckoRuntime not needed") },
                scheduleUndoExpiry = { _, _ -> {} },
                runIo = { it() },
            )
            store.add(
                TabModel(
                    id = "tab-1",
                    url = "https://example.com",
                    serializedState = """{"history":[]}""",
                ),
                select = true,
            )
            manager.persistNow()
            assertTrue(File(sessionsDir, SessionStateSerializer.TABS_FILE_NAME).exists())
            assertTrue(File(sessionsDir, "state_tab-1.json").exists())

            manager.clearSessionFiles()
            assertFalse(File(sessionsDir, SessionStateSerializer.TABS_FILE_NAME).exists())
            assertFalse(File(sessionsDir, "state_tab-1.json").exists())
            assertTrue(serializer.load().tabs.isEmpty())
        } finally {
            sessionsDir.deleteRecursively()
        }
    }

    class TestHostActivity : AppCompatActivity()
}
