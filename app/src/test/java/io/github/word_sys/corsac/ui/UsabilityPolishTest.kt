// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.SitePreferencesStore.UserAgentPreset
import io.github.word_sys.corsac.tabs.SessionPool
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.tabs.TabThumbnailManager
import io.github.word_sys.corsac.ui.awesome.AwesomeScreenController
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class UsabilityPolishTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun tabTraySwipeCloseProtectsPinnedNormalTabsAndAllowsUnpinnedAndPrivate() {
        assertFalse(TabTrayFragment.canSwipeCloseTab(null))
        assertFalse(TabTrayFragment.canSwipeCloseTab(TabModel(id = "p", url = "https://pin.example", isPinned = true)))
        assertTrue(TabTrayFragment.canSwipeCloseTab(TabModel(id = "u", url = "https://norm.example", isPinned = false)))
        assertTrue(TabTrayFragment.canSwipeCloseTab(TabModel(id = "priv", url = "https://priv.example", isPrivate = true)))
    }

    @Test
    fun awesomeScreenEngineChipsShowOnQueryAndRouteOneOffSearchWithoutChangingDefault() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val engineStore = SearchEngineStore(activity)
            val navigated = mutableListOf<String>()
            val binding = ViewAwesomeScreenBinding.inflate(LayoutInflater.from(activity))
            activity.setContentView(binding.root)

            val awesome = AwesomeScreenController(
                binding = binding,
                searchTemplateProvider = { engineStore.getActiveEngine().searchUrlTemplate },
                searchEnginesProvider = { engineStore.getAllEngines() },
                onNavigate = { navigated.add(it) },
            )

            assertFalse(AwesomeScreenController.shouldShowEngineChips("", 4))
            assertFalse(AwesomeScreenController.shouldShowEngineChips("  ", 4))
            assertFalse(AwesomeScreenController.shouldShowEngineChips("corsac", 1))
            assertTrue(AwesomeScreenController.shouldShowEngineChips("corsac", 4))

            awesome.show("about:home")
            assertEquals(View.GONE, binding.awesomeEngineStripScroll.visibility)

            awesome.setInputText("corsac")
            assertEquals(View.VISIBLE, binding.awesomeEngineStripScroll.visibility)
            assertEquals(SearchEngineStore.BUNDLED_ENGINES.size, binding.awesomeEngineStrip.childCount)

            val wikiChip = (0 until binding.awesomeEngineStrip.childCount)
                .map { binding.awesomeEngineStrip.getChildAt(it) as TextView }
                .first { it.text.toString() == "Wikipedia" }
            wikiChip.performClick()

            assertEquals(
                listOf("https://en.wikipedia.org/w/index.php?search=corsac"),
                navigated,
            )
            assertEquals(SearchEngineStore.DEFAULT_ENGINE_ID, engineStore.getActiveEngine().id)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun toolbarSiteOverrideBadgeFormatsZoomAndJsStatesAndOpensSecurityDialog() {
        assertNull(BrowserToolbarView.formatSiteOverrideBadge(100, true))
        assertEquals("120%", BrowserToolbarView.formatSiteOverrideBadge(120, true))
        assertEquals("JS OFF", BrowserToolbarView.formatSiteOverrideBadge(100, false))
        assertEquals("130% · JS OFF", BrowserToolbarView.formatSiteOverrideBadge(130, false))

        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Corsac)
        controller.setup()
        try {
            val toolbar = BrowserToolbarView(activity)
            activity.setContentView(toolbar)
            var securityClicks = 0
            toolbar.onSecurityClicked = { securityClicks++ }

            toolbar.setSiteOverrideBadge(100, true)
            assertEquals(View.GONE, toolbar.binding.toolbarOverrideBadge.visibility)

            toolbar.setSiteOverrideBadge(120, false)
            assertEquals(View.VISIBLE, toolbar.binding.toolbarOverrideBadge.visibility)
            assertEquals("120% · JS OFF", toolbar.binding.toolbarOverrideBadge.text.toString())

            toolbar.binding.toolbarOverrideBadge.performClick()
            assertEquals(1, securityClicks)

            toolbar.setSiteOverrideBadge(100, true)
            assertEquals(View.GONE, toolbar.binding.toolbarOverrideBadge.visibility)
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun togglingDesktopModeClearsConflictingCustomUserAgentOverride() {
        val store = TabStore()
        val sessionsDir = tempFolder.newFolder("sessions")
        val thumbsDir = tempFolder.newFolder("thumbs")
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 3,
            sessionFactory = { tab -> CorsacSession(tabId = tab.id, isPrivate = tab.isPrivate) },
            sessionOpener = { _, _ -> },
        )
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = SessionStateSerializer(sessionsDir),
            thumbnailManager = TabThumbnailManager(thumbsDir),
            runtimeProvider = { error("GeckoRuntime not needed") },
            scheduleUndoExpiry = { _, _ -> {} },
            runIo = { it() },
        )
        val tab = store.add(TabModel(id = "ua1", url = "https://example.com/"), select = true)
        val session = pool.acquire(tab)
        session.setUserAgentOverride(UserAgentPreset.CHROME_ANDROID.userAgent)
        assertEquals(UserAgentPreset.CHROME_ANDROID.userAgent, session.userAgentOverride())

        val updated = manager.toggleDesktopMode(tab.id, reloadIfWarm = false)
        assertEquals(true, updated?.isDesktopMode)
        assertTrue(session.state.isDesktopMode)
        assertNull(session.userAgentOverride())
    }
}
