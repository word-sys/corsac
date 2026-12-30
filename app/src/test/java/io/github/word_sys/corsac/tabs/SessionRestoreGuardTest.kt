// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewTabCrashOverlayBinding
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.engine.TabState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SessionRestoreGuardTest {
    private lateinit var context: Context
    private lateinit var guard: SessionRestoreGuard

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        guard = SessionRestoreGuard(context)
        guard.reset()
    }

    @After
    fun tearDown() {
        guard.reset()
    }

    @Test
    fun skipsAutoRestoreAfterTwoConsecutiveEarlyCrashesAndResetsCounter() {
        val launch1 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch1.shouldSkipAutoRestore)
        assertEquals(0, launch1.consecutiveEarlyCrashes)

        // Launch 1 dies before markLaunchStable().
        val launch2 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch2.shouldSkipAutoRestore)
        assertEquals(1, launch2.consecutiveEarlyCrashes)

        // Launch 2 also dies early -> Launch 3 skips auto-restore and resets counter.
        val launch3 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertTrue(launch3.shouldSkipAutoRestore)
        assertEquals(2, launch3.consecutiveEarlyCrashes)

        // Fresh launch after fallback starts clean.
        val launch4 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch4.shouldSkipAutoRestore)
        assertEquals(0, launch4.consecutiveEarlyCrashes)
    }

    @Test
    fun cleanStableLaunchResetsCrashCounterAndPreventsFalsePositive() {
        guard.onColdLaunchStart(restoreTabsEnabled = true)
        val launch2 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertEquals(1, launch2.consecutiveEarlyCrashes)
        assertFalse(launch2.shouldSkipAutoRestore)

        guard.markLaunchStable()

        val launch3 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertEquals(0, launch3.consecutiveEarlyCrashes)
        assertFalse(launch3.shouldSkipAutoRestore)

        val launch4 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertEquals(1, launch4.consecutiveEarlyCrashes)
        assertFalse(launch4.shouldSkipAutoRestore)
    }

    @Test
    fun cleanQuickExitDoesNotCountAsCrash() {
        val launch1 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch1.shouldSkipAutoRestore)
        guard.markCleanExit()

        val launch2 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch2.shouldSkipAutoRestore)
        assertEquals(0, launch2.consecutiveEarlyCrashes)
        guard.markCleanExit()

        val launch3 = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(launch3.shouldSkipAutoRestore)
        assertEquals(0, launch3.consecutiveEarlyCrashes)
    }

    @Test
    fun disabledRestorePreferenceResetsGuardAndNeverSkips() {
        guard.onColdLaunchStart(restoreTabsEnabled = true)
        val disabled = guard.onColdLaunchStart(restoreTabsEnabled = false)
        assertFalse(disabled.shouldSkipAutoRestore)
        assertEquals(0, disabled.consecutiveEarlyCrashes)

        val reEnabled = guard.onColdLaunchStart(restoreTabsEnabled = true)
        assertFalse(reEnabled.shouldSkipAutoRestore)
        assertEquals(0, reEnabled.consecutiveEarlyCrashes)
    }

    @Test
    fun contentDelegateMarksBackgroundKillForAutoReloadAndForegroundCrashForOverlay() {
        var state = TabState(tabId = "t1", url = "https://example.com/", isLoading = true)
        val delegate = SessionContentDelegate(updateState = { transform -> state = transform(state) })
        val session = GeckoSession()

        delegate.onKill(session)
        assertFalse(state.isLoading)
        assertTrue(state.isSuspended)
        assertFalse(state.isCrashed)
        assertTrue(SessionContentDelegate.shouldAutoReloadOnSelect(state))
        assertFalse(SessionContentDelegate.shouldShowCrashOverlayOnSelect(state))

        delegate.onCrash(session)
        assertFalse(state.isLoading)
        assertFalse(state.isSuspended)
        assertTrue(state.isCrashed)
        assertFalse(SessionContentDelegate.shouldAutoReloadOnSelect(state))
        assertTrue(SessionContentDelegate.shouldShowCrashOverlayOnSelect(state))
    }

    @Test
    fun tabCrashOverlayInflatesCleanlyWithAllExpectedViews() {
        val themed = ContextThemeWrapper(context, R.style.Theme_Corsac)
        val view = LayoutInflater.from(themed).inflate(R.layout.view_tab_crash_overlay, null, false)
        val binding = ViewTabCrashOverlayBinding.bind(view)

        assertNotNull(binding.tabCrashOverlayRoot)
        assertNotNull(binding.tabCrashCard)
        assertNotNull(binding.tabCrashTitle)
        assertNotNull(binding.tabCrashMessage)
        assertNotNull(binding.tabCrashBtnClose)
        assertNotNull(binding.tabCrashBtnReload)
    }
}
