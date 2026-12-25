// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.PopupWindow
import androidx.preference.Preference
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.menu.BrowserOverflowMenu
import io.github.word_sys.corsac.ui.settings.MainSettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CorsacSmokeTest {

    @Test
    fun browserActivityLaunchesWithoutCrash() {
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse("BrowserActivity unexpectedly finishing", activity.isFinishing)
                assertFalse("BrowserActivity unexpectedly destroyed", activity.isDestroyed)
                assertNotNull(activity.findViewById<View>(R.id.browser_root))
                assertNotNull(activity.findViewById<View>(R.id.browser_toolbar))
                assertNotNull(activity.findViewById<View>(R.id.gecko_view))
                assertNotNull(activity.findViewById<View>(R.id.url_display))
                assertNotNull(activity.findViewById<View>(R.id.btn_tabs))
                assertNotNull(activity.findViewById<View>(R.id.btn_menu))
                assertNotNull(
                    "Active tab should be initialized",
                    CorsacApplication.from(activity).tabManager.tabStore.activeTab(),
                )
            }
        }
    }

    @Test
    fun awesomeScreenOpensAndClosesOnBack() {
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.url_display).performClick()
            }

            waitUntil(message = "AwesomeScreen did not become visible") {
                var visible = false
                scenario.onActivity { activity ->
                    visible = activity.findViewById<View>(R.id.awesome_screen).visibility == View.VISIBLE
                }
                visible
            }

            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(R.id.awesome_url_input))
                activity.onBackPressedDispatcher.onBackPressed()
            }

            waitUntil(message = "AwesomeScreen did not close on Back") {
                var gone = false
                scenario.onActivity { activity ->
                    gone = activity.findViewById<View>(R.id.awesome_screen).visibility == View.GONE
                }
                gone
            }

            scenario.onActivity { activity ->
                assertFalse("BrowserActivity unexpectedly finishing", activity.isFinishing)
                assertFalse("BrowserActivity unexpectedly destroyed", activity.isDestroyed)
            }
        }
    }

    @Test
    fun tabTrayCreatesAndClosesTab() {
        val app = CorsacApplication.from(ApplicationProvider.getApplicationContext())
        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            var initialActiveTabId: String? = null
            var beforeNormalIds: Set<String> = emptySet()
            scenario.onActivity {
                val snapshot = app.tabManager.tabStore.snapshot()
                initialActiveTabId = snapshot.activeTabId
                beforeNormalIds = snapshot.tabs.filter { !it.isPrivate }.mapTo(HashSet()) { it.id }
            }

            var createdTabId: String? = null
            try {
                // Open Tab Tray.
                scenario.onActivity { activity ->
                    activity.findViewById<View>(R.id.btn_tabs).performClick()
                }
                waitUntil(message = "TabTrayFragment did not appear") {
                    var showing = false
                    scenario.onActivity { activity ->
                        val tray = activity.supportFragmentManager
                            .findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
                        showing = tray?.dialog?.isShowing == true && tray.view != null
                    }
                    showing
                }

                // Switch to Normal tabs and add a new tab.
                scenario.onActivity { activity ->
                    val tray = activity.supportFragmentManager
                        .findFragmentByTag(TabTrayFragment.TAG) as TabTrayFragment
                    tray.requireView().findViewById<View>(R.id.tab_tray_normal_btn).performClick()
                    tray.requireView().findViewById<View>(R.id.tab_tray_add).performClick()
                }

                waitUntil(message = "TabTrayFragment did not create a new normal tab") {
                    app.tabManager.tabStore.snapshot().tabs.count { !it.isPrivate } ==
                        beforeNormalIds.size + 1
                }

                createdTabId = app.tabManager.tabStore.snapshot().tabs
                    .first { !it.isPrivate && it.id !in beforeNormalIds }
                    .id

                // Wait for first TabTrayFragment instance to finish dismissing.
                waitUntil(message = "TabTrayFragment did not dismiss after creating tab") {
                    var dismissed = false
                    scenario.onActivity { activity ->
                        dismissed = activity.supportFragmentManager
                            .findFragmentByTag(TabTrayFragment.TAG) == null
                    }
                    dismissed
                }

                // Re-open Tab Tray and close the newly created tab via its card close button.
                scenario.onActivity { activity ->
                    activity.findViewById<View>(R.id.btn_tabs).performClick()
                }
                waitUntil(message = "TabTrayFragment did not re-open with updated adapter count") {
                    var ready = false
                    scenario.onActivity { activity ->
                        val tray = activity.supportFragmentManager
                            .findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
                        val recycler = tray?.view?.findViewById<RecyclerView>(R.id.tab_tray_recycler)
                        ready = tray?.dialog?.isShowing == true &&
                            recycler?.adapter?.itemCount == beforeNormalIds.size + 1
                    }
                    ready
                }

                val targetId = createdTabId!!
                val targetIndex = app.tabManager.tabStore.snapshot().tabs
                    .filter { !it.isPrivate }
                    .indexOfFirst { it.id == targetId }
                assertTrue("Newly created tab not found in normal tab list", targetIndex >= 0)

                scenario.onActivity { activity ->
                    val tray = activity.supportFragmentManager
                        .findFragmentByTag(TabTrayFragment.TAG) as TabTrayFragment
                    tray.requireView()
                        .findViewById<RecyclerView>(R.id.tab_tray_recycler)
                        .scrollToPosition(targetIndex)
                }

                waitUntil(message = "ViewHolder for newly created tab not bound") {
                    var bound = false
                    scenario.onActivity { activity ->
                        val tray = activity.supportFragmentManager
                            .findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
                        val recycler = tray?.view?.findViewById<RecyclerView>(R.id.tab_tray_recycler)
                        bound = recycler?.findViewHolderForAdapterPosition(targetIndex) != null
                    }
                    bound
                }

                scenario.onActivity { activity ->
                    val tray = activity.supportFragmentManager
                        .findFragmentByTag(TabTrayFragment.TAG) as TabTrayFragment
                    val recycler = tray.requireView()
                        .findViewById<RecyclerView>(R.id.tab_tray_recycler)
                    val holder = recycler.findViewHolderForAdapterPosition(targetIndex)
                    assertNotNull(holder)
                    holder!!.itemView.findViewById<View>(R.id.tab_card_close).performClick()
                }

                waitUntil(message = "Newly created tab was not closed") {
                    val normalTabs = app.tabManager.tabStore.snapshot().tabs.filter { !it.isPrivate }
                    normalTabs.none { it.id == targetId } && normalTabs.size == beforeNormalIds.size
                }

                scenario.onActivity { activity ->
                    val tray = activity.supportFragmentManager
                        .findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
                    tray?.dismissAllowingStateLoss()
                }
            } finally {
                val idToClose = createdTabId
                val restoreId = initialActiveTabId
                scenario.onActivity {
                    if (idToClose != null &&
                        app.tabManager.tabStore.snapshot().tabs.any { it.id == idToClose }
                    ) {
                        app.tabManager.closeTab(idToClose)
                    }
                    if (restoreId != null &&
                        app.tabManager.tabStore.snapshot().tabs.any { it.id == restoreId }
                    ) {
                        app.tabManager.selectTab(restoreId)
                    }
                }
            }
        }
    }

    @Test
    fun bookmarkToggleWritesToRoom() {
        val app = CorsacApplication.from(ApplicationProvider.getApplicationContext())
        val testUrl = "about:license#corsac-smoke-test"
        runBlocking { app.bookmarkRepository.deleteByUrl(testUrl) }

        var resolvedUrl: String? = null
        var createdTabId: String? = null
        var initialActiveTabId: String? = null

        ActivityScenario.launch(BrowserActivity::class.java).use { scenario ->
            try {
                scenario.onActivity {
                    initialActiveTabId = app.tabManager.tabStore.activeTabId()
                    createdTabId = app.tabManager.createTab(
                        url = testUrl,
                        isPrivate = false,
                        select = true,
                    ).id
                }

                waitUntil(message = "Test tab did not become active") {
                    app.tabManager.tabStore.activeTabId() == createdTabId
                }

                var targetUrl = ""
                waitUntil(
                    timeoutMs = 10_000L,
                    message = "Test tab did not report a bookmarkable URL",
                ) {
                    var ready = false
                    scenario.onActivity { activity ->
                        val url = readCurrentTabUrl(activity).trim()
                        if (url.isNotEmpty() &&
                            !url.equals("about:home", ignoreCase = true) &&
                            !url.equals("about:newtab", ignoreCase = true) &&
                            !url.equals("about:blank", ignoreCase = true)
                        ) {
                            targetUrl = url
                            ready = true
                        }
                    }
                    ready
                }
                resolvedUrl = targetUrl
                runBlocking { app.bookmarkRepository.deleteByUrl(targetUrl) }

                // First toggle: add bookmark.
                clickOverflowBookmark(scenario)
                waitUntil(message = "Bookmark was not persisted to Room") {
                    runBlocking { app.bookmarkRepository.findByUrl(targetUrl) != null }
                }

                val saved = runBlocking { app.bookmarkRepository.findByUrl(targetUrl) }
                assertNotNull(saved)
                assertEquals(targetUrl, saved!!.url)
                assertTrue("Saved bookmark title must not be blank", saved.title.isNotBlank())

                // Second toggle: remove bookmark.
                clickOverflowBookmark(scenario)
                waitUntil(message = "Bookmark was not removed from Room on second toggle") {
                    runBlocking { app.bookmarkRepository.findByUrl(targetUrl) == null }
                }
            } finally {
                runBlocking {
                    app.bookmarkRepository.deleteByUrl(testUrl)
                    resolvedUrl?.takeIf { it != testUrl }?.let { app.bookmarkRepository.deleteByUrl(it) }
                }
                val idToClose = createdTabId
                val restoreId = initialActiveTabId
                scenario.onActivity {
                    if (idToClose != null &&
                        app.tabManager.tabStore.snapshot().tabs.any { it.id == idToClose }
                    ) {
                        app.tabManager.closeTab(idToClose)
                    }
                    if (restoreId != null &&
                        app.tabManager.tabStore.snapshot().tabs.any { it.id == restoreId }
                    ) {
                        app.tabManager.selectTab(restoreId)
                    }
                }
            }
        }
    }

    @Test
    fun settingsActivityInflatesAllRootPreferencesOnApi23() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            waitUntil(message = "MainSettingsFragment did not inflate preferences") {
                var ready = false
                scenario.onActivity { activity ->
                    val fragment = activity.supportFragmentManager
                        .findFragmentById(R.id.settings_container) as? MainSettingsFragment
                    ready = fragment?.preferenceScreen != null && fragment.listView?.adapter != null
                }
                ready
            }

            scenario.onActivity { activity ->
                assertTrue("Expected API 23+", Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                val fragment = activity.supportFragmentManager
                    .findFragmentById(R.id.settings_container) as MainSettingsFragment
                val screen = fragment.preferenceScreen
                assertEquals(5, screen.preferenceCount)

                val expectedKeys = listOf(
                    MainSettingsFragment.KEY_APPEARANCE,
                    MainSettingsFragment.KEY_SEARCH,
                    MainSettingsFragment.KEY_PRIVACY,
                    MainSettingsFragment.KEY_ADVANCED,
                    MainSettingsFragment.KEY_ABOUT,
                )
                for (key in expectedKeys) {
                    val pref = screen.findPreference<Preference>(key)
                    assertNotNull("Missing root preference: $key", pref)
                    assertTrue(
                        "Blank title for root preference: $key",
                        !pref!!.title.isNullOrBlank(),
                    )
                    assertTrue(
                        "Blank summary for root preference: $key",
                        !pref.summary.isNullOrBlank(),
                    )
                    assertTrue(
                        "Blank fragment class for root preference: $key",
                        !pref.fragment.isNullOrBlank(),
                    )
                }

                assertTrue(
                    "Settings RecyclerView adapter has fewer than 5 items",
                    (fragment.listView?.adapter?.itemCount ?: 0) >= 5,
                )
            }
        }
    }

    private fun clickOverflowBookmark(scenario: ActivityScenario<BrowserActivity>) {
        scenario.onActivity { activity ->
            activity.findViewById<View>(R.id.btn_menu).performClick()
        }

        waitUntil(message = "Overflow menu popup did not show") {
            var ready = false
            scenario.onActivity { activity ->
                val popup = readOverflowPopupWindow(activity)
                val btn = popup?.contentView?.findViewById<View>(R.id.menu_btn_bookmark)
                ready = popup?.isShowing == true && btn?.isEnabled == true
            }
            ready
        }

        scenario.onActivity { activity ->
            val popup = readOverflowPopupWindow(activity)
            val btn = popup?.contentView?.findViewById<View>(R.id.menu_btn_bookmark)
            assertNotNull("Bookmark menu button missing from overflow menu", btn)
            btn!!.performClick()
        }
    }

    private fun readCurrentTabUrl(activity: BrowserActivity): String {
        val method = BrowserActivity::class.java.getDeclaredMethod("currentTabState")
        method.isAccessible = true
        val tabState = method.invoke(activity)!!
        return tabState.javaClass.getMethod("getUrl").invoke(tabState) as String
    }

    private fun readOverflowPopupWindow(activity: BrowserActivity): PopupWindow? {
        val delegateField = BrowserActivity::class.java.getDeclaredField("overflowMenu\$delegate")
        delegateField.isAccessible = true
        val lazyDelegate = delegateField.get(activity) as? Lazy<*> ?: return null
        if (!lazyDelegate.isInitialized()) return null
        val menu = lazyDelegate.value as? BrowserOverflowMenu ?: return null
        val popupField = BrowserOverflowMenu::class.java.getDeclaredField("popupWindow")
        popupField.isAccessible = true
        return popupField.get(menu) as? PopupWindow
    }

    private fun waitUntil(
        timeoutMs: Long = 5_000L,
        intervalMs: Long = 50L,
        message: String,
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(intervalMs)
        }
        if (condition()) return
        throw AssertionError("$message (timed out after ${timeoutMs}ms)")
    }
}
