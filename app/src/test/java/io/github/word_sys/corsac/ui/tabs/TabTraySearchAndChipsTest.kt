// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.tabs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class TabTraySearchAndChipsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        clearPrefs()
        CorsacDrawableFactory.clearCache()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(ThemeController.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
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

    private fun cornerRadiusOf(drawable: GradientDrawable): Float {
        val stateField = GradientDrawable::class.java.getDeclaredField("mGradientState").apply {
            isAccessible = true
        }
        val state = stateField.get(drawable)!!
        val radiusField = state.javaClass.getDeclaredField("mRadius").apply {
            isAccessible = true
        }
        return radiusField.getFloat(state)
    }

    private fun strokeWidthOf(drawable: GradientDrawable): Int {
        val stateField = GradientDrawable::class.java.getDeclaredField("mGradientState").apply {
            isAccessible = true
        }
        val state = stateField.get(drawable)!!
        val strokeField = state.javaClass.getDeclaredField("mStrokeWidth").apply {
            isAccessible = true
        }
        return strokeField.getInt(state)
    }

    class HostFragment :
        Fragment(),
        TabTrayFragment.Callbacks {
        var snapshot: TabStore.Snapshot = TabStore.Snapshot(emptyList(), null)
        var containerList: List<TabContainer> = TabContainer.DEFAULT_CONTAINERS

        override fun getTabsSnapshot(): TabStore.Snapshot = snapshot
        override fun addTabsListener(listener: TabStore.Listener) = Unit
        override fun removeTabsListener(listener: TabStore.Listener) = Unit
        override fun onSelectTab(tab: TabModel) = Unit
        override fun onCloseTab(tab: TabModel) = Unit
        override fun onNewTab(isPrivate: Boolean) = Unit
        override fun onCloseAllTabs(isPrivate: Boolean) = Unit
        override fun loadTabThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit) = onResult(null)
        override fun onUndoCloseTab() = Unit
        override fun getContainers(): List<TabContainer> = containerList
    }

    private fun showHostedTray(
        activity: SettingsActivity,
        tabs: List<TabModel>,
        activeTabId: String? = tabs.firstOrNull()?.id,
    ): TabTrayFragment {
        val host = HostFragment().apply {
            snapshot = TabStore.Snapshot(tabs = tabs, activeTabId = activeTabId)
        }
        activity.supportFragmentManager.beginTransaction()
            .add(host, "host")
            .commitNow()
        val tray = TabTrayFragment.newInstance(initialPrivate = false)
        tray.showNow(host.childFragmentManager, TabTrayFragment.TAG)
        ShadowLooper.idleMainLooper()
        return tray
    }

    @Test
    fun filterTabsMatchesTitleUrlContainerAndPrivacyMode() {
        val tabs = listOf(
            TabModel(id = "n1", url = "https://kotlinlang.org", title = "Kotlin Docs", containerId = "work"),
            TabModel(id = "n2", url = "https://news.ycombinator.com", title = "Hacker News", containerId = "personal"),
            TabModel(id = "n3", url = "https://github.com/word-sys/corsac", title = "Corsac Repo", containerId = "work"),
            TabModel(id = "p1", url = "https://kotlinlang.org/private", title = "Private Kotlin", isPrivate = true),
        )

        assertEquals(listOf("n1", "n2", "n3"), TabTrayFragment.filterTabs(tabs, false, null, "").map { it.id })
        assertEquals(listOf("n1", "n3"), TabTrayFragment.filterTabs(tabs, false, "work", "  ").map { it.id })
        assertEquals(listOf("n1"), TabTrayFragment.filterTabs(tabs, false, null, "KOTLIN").map { it.id })
        assertEquals(listOf("n3"), TabTrayFragment.filterTabs(tabs, false, "work", "word-sys").map { it.id })
        assertTrue(TabTrayFragment.filterTabs(tabs, false, "personal", "kotlin").isEmpty())
        assertEquals(listOf("p1"), TabTrayFragment.filterTabs(tabs, true, "work", "kotlin").map { it.id })
    }

    @Test
    fun searchBarAutoShowsAtFourTabsAndTogglesCleanlyBelowFourTabs() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val twoTabs = listOf(
                TabModel(id = "t1", url = "https://alpha.example", title = "Alpha"),
                TabModel(id = "t2", url = "https://beta.example", title = "Beta"),
            )
            val traySmall = showHostedTray(activity, twoTabs)
            val smallRoot = traySmall.requireView()
            assertEquals(View.GONE, smallRoot.findViewById<View>(R.id.tab_tray_search_bar).visibility)

            smallRoot.findViewById<View>(R.id.tab_tray_search_toggle).performClick()
            assertEquals(View.VISIBLE, smallRoot.findViewById<View>(R.id.tab_tray_search_bar).visibility)

            val input = smallRoot.findViewById<EditText>(R.id.tab_tray_search_input)
            input.setText("nonexistent-query")
            assertEquals(View.VISIBLE, smallRoot.findViewById<View>(R.id.tab_tray_search_clear).visibility)
            assertEquals(View.VISIBLE, smallRoot.findViewById<View>(R.id.tab_tray_empty).visibility)
            assertEquals(
                activity.getString(R.string.tab_tray_empty_search),
                smallRoot.findViewById<TextView>(R.id.tab_tray_empty).text.toString(),
            )

            smallRoot.findViewById<View>(R.id.tab_tray_search_clear).performClick()
            assertEquals(View.GONE, smallRoot.findViewById<View>(R.id.tab_tray_search_clear).visibility)
            assertEquals(View.VISIBLE, smallRoot.findViewById<View>(R.id.tab_tray_recycler).visibility)
            val smallRecycler = smallRoot.findViewById<RecyclerView>(R.id.tab_tray_recycler)
            waitForMainLooperCondition { smallRecycler.adapter?.itemCount == 2 }
            assertEquals(2, smallRecycler.adapter!!.itemCount)

            traySmall.dismissAllowingStateLoss()
            ShadowLooper.idleMainLooper()

            val fourTabs = (1..4).map { idx ->
                TabModel(id = "f$idx", url = "https://site$idx.example", title = "Site $idx")
            }
            val trayLarge = showHostedTray(activity, fourTabs)
            val largeRoot = trayLarge.requireView()
            assertEquals(View.VISIBLE, largeRoot.findViewById<View>(R.id.tab_tray_search_bar).visibility)

            largeRoot.findViewById<View>(R.id.tab_tray_search_toggle).performClick()
            assertEquals(View.GONE, largeRoot.findViewById<View>(R.id.tab_tray_search_bar).visibility)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun containerChipsShowCountBadgesAndRespectActiveThemeShape() {
        ThemeController.setAppThemePalette(context, AppThemePalette.NORD)
        ThemeController.setUiSurfaceStyle(context, UiSurfaceStyle(shapeStyle = UiShapeStyle.PILL))
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val tabs = listOf(
                TabModel(id = "t1", url = "https://one.example", title = "One", containerId = "personal"),
                TabModel(id = "t2", url = "https://two.example", title = "Two", containerId = "work"),
                TabModel(id = "t3", url = "https://three.example", title = "Three", containerId = "work"),
            )
            val tray = showHostedTray(activity, tabs)
            val root = tray.requireView()
            val bar = root.findViewById<LinearLayout>(R.id.tab_tray_container_bar)
            val allChip = bar.getChildAt(0) as TextView
            assertEquals("ALL (3)", allChip.text.toString())

            val density = root.resources.displayMetrics.density
            val ripple = allChip.background as RippleDrawable
            val content = ripple.getDrawable(0) as GradientDrawable
            assertEquals(UiShapeStyle.PILL.pillRadiusDp * density, cornerRadiusOf(content), 0.5f)

            val workChip = (0 until bar.childCount)
                .map { bar.getChildAt(it) as TextView }
                .first { it.text.toString().contains("(2)") }
            workChip.performClick()
            val recycler = root.findViewById<RecyclerView>(R.id.tab_tray_recycler)
            waitForMainLooperCondition { recycler.adapter?.itemCount == 2 }
            assertEquals(2, recycler.adapter!!.itemCount)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun activeAndSleepingTabCardsStayCrispUnderAmoledBorderlessTheme() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        ThemeController.setUiSurfaceStyle(
            context,
            UiSurfaceStyle(shapeStyle = UiShapeStyle.ROUNDED, showBorders = false),
        )
        val tokens = ThemeController.activeTokens(context)
        val themed = ThemeController.wrapWithActiveTheme(context)
        val parent = FrameLayout(themed)
        val adapter = TabTrayAdapter(
            onSelectTab = {},
            onCloseTab = {},
            loadThumbnail = { _, cb -> cb(null) },
        )
        adapter.setThemeTokens(tokens)
        adapter.setActiveTabId("active-1")
        adapter.submitList(
            listOf(
                TabModel(id = "active-1", url = "https://active.example", title = "Active Tab"),
                TabModel(id = "sleep-1", url = "https://sleep.example", title = "Sleeping Tab", isSuspended = true),
            ),
        )

        val activeHolder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(activeHolder, 0)
        val activeInitial = activeHolder.itemView.findViewById<TextView>(R.id.tab_card_initial)
        assertEquals(tokens.onAccent, activeInitial.currentTextColor)
        assertTrue(strokeWidthOf(activeHolder.itemView.findViewById<View>(R.id.tab_card_root).background as GradientDrawable) > 0)

        val sleepHolder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(sleepHolder, 1)
        val sleepBadge = sleepHolder.itemView.findViewById<TextView>(R.id.tab_card_sleep_badge)
        assertEquals(View.VISIBLE, sleepBadge.visibility)
        assertEquals(tokens.textPrimary, sleepBadge.currentTextColor)
        assertTrue(strokeWidthOf(sleepBadge.background as GradientDrawable) > 0)
    }
}
