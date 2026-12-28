// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.TabModel
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ToolbarSwipeGestureTest {
    private lateinit var context: Context
    private lateinit var activityController: ActivityController<AppCompatActivity>
    private lateinit var toolbar: BrowserToolbarView

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = activityController.get()
        activity.setTheme(R.style.Theme_Corsac)
        activityController.setup()
        toolbar = BrowserToolbarView(activity)
        activity.setContentView(toolbar)
        val density = activity.resources.displayMetrics.density
        val widthPx = (360f * density).roundToInt()
        val heightPx = (52f * density).roundToInt()
        toolbar.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        toolbar.layout(0, 0, widthPx, heightPx)
    }

    @After
    fun tearDown() {
        activityController.pause().stop().destroy()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    private fun dispatchDrag(
        target: View,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        steps: Int = 5,
    ) {
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
        target.dispatchTouchEvent(down)
        down.recycle()

        for (i in 1..steps) {
            val fraction = i.toFloat() / steps
            val x = startX + (endX - startX) * fraction
            val y = startY + (endY - startY) * fraction
            val move = MotionEvent.obtain(downTime, downTime + i * 16L, MotionEvent.ACTION_MOVE, x, y, 0)
            target.dispatchTouchEvent(move)
            move.recycle()
        }

        val up = MotionEvent.obtain(downTime, downTime + (steps + 1) * 16L, MotionEvent.ACTION_UP, endX, endY, 0)
        target.dispatchTouchEvent(up)
        up.recycle()
    }

    @Test
    fun horizontalSwipeLeftAndRightExceedingThresholdSwitchesTabsWithoutTriggeringClick() {
        val swipes = mutableListOf<Int>()
        var clicks = 0
        var longClicks = 0
        toolbar.onSwipeTab = { dir ->
            swipes.add(dir)
            true
        }
        toolbar.onUrlClicked = { clicks++ }
        toolbar.onUrlLongClicked = { longClicks++ }

        val target = toolbar.binding.urlDisplay
        dispatchDrag(target, startX = 160f, startY = 16f, endX = 60f, endY = 16f)
        dispatchDrag(target, startX = 60f, startY = 16f, endX = 160f, endY = 16f)

        assertEquals(listOf(1, -1), swipes)
        assertEquals(0, clicks)
        assertEquals(0, longClicks)
    }

    @Test
    fun shortHorizontalDragBelowThresholdSnapsBackWithoutSwitchingOrClicking() {
        var swipes = 0
        var clicks = 0
        toolbar.onSwipeTab = {
            swipes++
            true
        }
        toolbar.onUrlClicked = { clicks++ }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val target = toolbar.binding.urlDisplay
        dispatchDrag(target, startX = 100f, startY = 16f, endX = 100f + touchSlop + 8f, endY = 16f)

        assertEquals(0, swipes)
        assertEquals(0, clicks)
    }

    @Test
    fun tapAndLongPressPassThroughAndDisabledToggleIgnoresSwipe() {
        var swipes = 0
        var clicks = 0
        var longClicks = 0
        toolbar.onSwipeTab = {
            swipes++
            true
        }
        toolbar.onUrlClicked = { clicks++ }
        toolbar.onUrlLongClicked = { longClicks++ }

        val target = toolbar.binding.urlDisplay
        // Simple tap
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 50f, 16f, 0)
        val up = MotionEvent.obtain(t0, t0 + 40L, MotionEvent.ACTION_UP, 50f, 16f, 0)
        target.dispatchTouchEvent(down)
        target.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, clicks)
        assertEquals(0, swipes)

        // Long press
        val t1 = SystemClock.uptimeMillis()
        val lpDown = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, 50f, 16f, 0)
        target.dispatchTouchEvent(lpDown)
        lpDown.recycle()
        shadowOf(Looper.getMainLooper()).idleFor(
            ViewConfiguration.getLongPressTimeout() + 100L,
            TimeUnit.MILLISECONDS,
        )
        val lpUp = MotionEvent.obtain(t1, t1 + ViewConfiguration.getLongPressTimeout() + 100L, MotionEvent.ACTION_UP, 50f, 16f, 0)
        target.dispatchTouchEvent(lpUp)
        lpUp.recycle()
        assertEquals(1, longClicks)
        assertEquals(0, swipes)

        // Disabled toggle ignores horizontal swipe
        toolbar.swipeToSwitchTabsEnabled = false
        dispatchDrag(target, startX = 160f, startY = 16f, endX = 40f, endY = 16f)
        assertEquals(0, swipes)
    }

    @Test
    fun verticalDragDoesNotTriggerHorizontalTabSwipe() {
        var swipes = 0
        toolbar.onSwipeTab = {
            swipes++
            true
        }

        val target = toolbar.binding.urlDisplay
        dispatchDrag(target, startX = 100f, startY = 8f, endX = 115f, endY = 120f)
        assertEquals(0, swipes)
    }

    @Test
    fun resolveAdjacentTabIdRespectsPrivacyModeAndBoundaryVsWrapBehavior() {
        val tabs = listOf(
            TabModel(id = "n1", url = "https://one.example", isPrivate = false),
            TabModel(id = "p1", url = "https://priv1.example", isPrivate = true),
            TabModel(id = "n2", url = "https://two.example", isPrivate = false),
            TabModel(id = "p2", url = "https://priv2.example", isPrivate = true),
            TabModel(id = "n3", url = "https://three.example", isPrivate = false),
        )

        assertEquals("n2", BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = 1))
        assertEquals("n1", BrowserToolbarView.resolveAdjacentTabId(tabs, "n2", direction = -1))
        assertNull(BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = -1, wrap = false))
        assertNull(BrowserToolbarView.resolveAdjacentTabId(tabs, "n3", direction = 1, wrap = false))
        assertEquals("n3", BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = -1, wrap = true))
        assertEquals("n1", BrowserToolbarView.resolveAdjacentTabId(tabs, "n3", direction = 1, wrap = true))

        // Private tabs isolate from normal tabs
        assertEquals("p2", BrowserToolbarView.resolveAdjacentTabId(tabs, "p1", direction = 1))
        assertEquals("p1", BrowserToolbarView.resolveAdjacentTabId(tabs, "p2", direction = -1))
        assertNull(BrowserToolbarView.resolveAdjacentTabId(tabs, "p2", direction = 1, wrap = false))

        // Single tab / missing / zero direction
        assertNull(
            BrowserToolbarView.resolveAdjacentTabId(
                listOf(TabModel(id = "only", url = "https://only.example")),
                "only",
                direction = 1,
                wrap = true,
            ),
        )
        assertNull(BrowserToolbarView.resolveAdjacentTabId(tabs, "missing", direction = 1))
        assertNull(BrowserToolbarView.resolveAdjacentTabId(tabs, "n1", direction = 0))
    }

    @Test
    fun urlBarSwipePreferenceDefaultsTrueAndNotifiesChromeListeners() {
        val prefs = CorsacPreferences(context)
        assertTrue(prefs.urlBarSwipeToSwitchTabs)
        assertTrue(CorsacPreferences.KEY_URL_BAR_SWIPE_TABS in CorsacPreferences.BROWSER_CHROME_KEYS)

        val seen = mutableListOf<String>()
        val listener = CorsacPreferences.ChangeListener { seen.add(it) }
        prefs.registerListener(listener)
        prefs.urlBarSwipeToSwitchTabs = false
        assertFalse(prefs.urlBarSwipeToSwitchTabs)
        assertEquals(listOf(CorsacPreferences.KEY_URL_BAR_SWIPE_TABS), seen)
        prefs.unregisterListener(listener)
    }
}
