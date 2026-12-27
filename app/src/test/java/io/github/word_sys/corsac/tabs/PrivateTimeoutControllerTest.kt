// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.util.DeviceLockHelper
import io.github.word_sys.corsac.util.PrivateLockGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateTimeoutControllerTest {
    private class FakeScheduler {
        var nextDelayMs: Long? = null
        var cancelledCount: Int = 0
        private var task: (() -> Unit)? = null

        val schedule: (Long, () -> Unit) -> () -> Unit = { delayMs, runnable ->
            nextDelayMs = delayMs
            task = runnable
            val cancel: () -> Unit = {
                cancelledCount++
                task = null
            }
            cancel
        }

        fun fire() {
            val pending = task ?: return
            task = null
            pending()
        }

        fun hasPending(): Boolean = task != null
    }

    private class FakeScreenOffRegistry {
        var registeredCount = 0
        var unregisteredCount = 0
        var active = false
        private var callback: (() -> Unit)? = null

        val registrar: ((() -> Unit) -> () -> Unit) = { onScreenOff ->
            registeredCount++
            active = true
            callback = onScreenOff
            val unregister: () -> Unit = {
                if (active) {
                    unregisteredCount++
                    active = false
                    callback = null
                }
            }
            unregister
        }

        fun emitScreenOff() {
            callback?.invoke()
        }
    }

    @Test
    fun fiveMinuteBackgroundTimeoutSchedulesAndNukes() {
        var nowMs = 1_000L
        var nukes = 0
        var locks = 0
        val scheduler = FakeScheduler()
        val controller = PrivateTimeoutController(
            modeProvider = { CorsacPreferences.PRIVATE_AUTO_CLOSE_5M },
            onNukePrivateTabs = { nukes++ },
            onLockRequired = { locks++ },
            clockMs = { nowMs },
            scheduleTask = scheduler.schedule,
        )

        controller.onPrivateTabCountChanged(2)
        controller.onAppBackgrounded()
        assertEquals(1, locks)
        assertEquals(5L * 60_000L, scheduler.nextDelayMs)
        assertTrue(scheduler.hasPending())
        assertEquals(0, nukes)

        scheduler.fire()
        assertEquals(1, nukes)
    }

    @Test
    fun fifteenMinuteModeCancelsWhenForegroundedEarly() {
        var nowMs = 10_000L
        var nukes = 0
        val scheduler = FakeScheduler()
        val controller = PrivateTimeoutController(
            modeProvider = { CorsacPreferences.PRIVATE_AUTO_CLOSE_15M },
            onNukePrivateTabs = { nukes++ },
            clockMs = { nowMs },
            scheduleTask = scheduler.schedule,
        )

        controller.onPrivateTabCountChanged(1)
        controller.onAppBackgrounded()
        assertEquals(15L * 60_000L, scheduler.nextDelayMs)

        nowMs += 5L * 60_000L
        controller.onAppForegrounded()
        assertFalse(scheduler.hasPending())
        assertEquals(0, nukes)
    }

    @Test
    fun foregroundAfterElapsedTimeoutNukesEvenIfTimerDidNotFire() {
        var nowMs = 1_000L
        var nukes = 0
        val scheduler = FakeScheduler()
        val controller = PrivateTimeoutController(
            modeProvider = { CorsacPreferences.PRIVATE_AUTO_CLOSE_5M },
            onNukePrivateTabs = { nukes++ },
            clockMs = { nowMs },
            scheduleTask = scheduler.schedule,
        )

        controller.onPrivateTabCountChanged(1)
        controller.onAppBackgrounded()
        // Simulate Doze holding the delayed Handler runnable past expiry.
        nowMs += 6L * 60_000L
        controller.onAppForegrounded()

        assertEquals(1, nukes)
        assertFalse(scheduler.hasPending())
    }

    @Test
    fun offModeAndZeroTabsNeverScheduleOrNuke() {
        var nukes = 0
        val scheduler = FakeScheduler()
        var mode = CorsacPreferences.PRIVATE_AUTO_CLOSE_OFF
        val controller = PrivateTimeoutController(
            modeProvider = { mode },
            onNukePrivateTabs = { nukes++ },
            scheduleTask = scheduler.schedule,
        )

        controller.onPrivateTabCountChanged(3)
        controller.onAppBackgrounded()
        assertFalse(scheduler.hasPending())
        assertEquals(0, nukes)

        controller.onAppForegrounded()
        mode = CorsacPreferences.PRIVATE_AUTO_CLOSE_5M
        controller.onPrivateTabCountChanged(0)
        controller.onModeChanged()
        controller.onAppBackgrounded()
        assertFalse(scheduler.hasPending())
        assertEquals(0, nukes)
    }

    @Test
    fun screenOffReceiverRegistersOnlyWhenNeededAndNukesOnScreenOff() {
        var mode = CorsacPreferences.PRIVATE_AUTO_CLOSE_SCREEN_OFF
        var nukes = 0
        var locks = 0
        val registry = FakeScreenOffRegistry()
        val controller = PrivateTimeoutController(
            modeProvider = { mode },
            onNukePrivateTabs = { nukes++ },
            onLockRequired = { locks++ },
            scheduleTask = FakeScheduler().schedule,
            registerScreenOffReceiver = registry.registrar,
        )

        // Zero private tabs -> never registered.
        assertFalse(registry.active)
        assertEquals(0, registry.registeredCount)

        // Opening first private tab registers receiver.
        controller.onPrivateTabCountChanged(1)
        assertTrue(registry.active)
        assertEquals(1, registry.registeredCount)

        // Screen off triggers lock and nuke.
        registry.emitScreenOff()
        assertEquals(1, locks)
        assertEquals(1, nukes)

        // Dropping back to 0 tabs unregisters receiver.
        controller.onPrivateTabCountChanged(0)
        assertFalse(registry.active)
        assertEquals(1, registry.unregisteredCount)

        // Re-opening registers again; changing mode away unregisters immediately.
        controller.onPrivateTabCountChanged(2)
        assertTrue(registry.active)
        mode = CorsacPreferences.PRIVATE_AUTO_CLOSE_5M
        controller.onModeChanged()
        assertFalse(registry.active)
        assertEquals(2, registry.unregisteredCount)
    }

    @Test
    fun deviceLockHelperAndGateRespectPrefSecureStateAndBackgroundRelock() {
        assertFalse(DeviceLockHelper.shouldRequireUnlock(lockPrefEnabled = false, isDeviceSecure = true, isUnlockedInSession = false))
        assertFalse(DeviceLockHelper.shouldRequireUnlock(lockPrefEnabled = true, isDeviceSecure = false, isUnlockedInSession = false))
        assertFalse(DeviceLockHelper.shouldRequireUnlock(lockPrefEnabled = true, isDeviceSecure = true, isUnlockedInSession = true))
        assertTrue(DeviceLockHelper.shouldRequireUnlock(lockPrefEnabled = true, isDeviceSecure = true, isUnlockedInSession = false))

        var lockEnabled = true
        var deviceSecure = true
        val gate = PrivateLockGate(
            lockEnabledProvider = { lockEnabled },
            isDeviceSecureProvider = { deviceSecure },
        )
        val controller = PrivateTimeoutController(
            modeProvider = { CorsacPreferences.PRIVATE_AUTO_CLOSE_OFF },
            onNukePrivateTabs = {},
            onLockRequired = { gate.lock() },
            scheduleTask = FakeScheduler().schedule,
        )

        assertTrue(gate.needsUnlock())
        gate.markUnlocked()
        assertFalse(gate.needsUnlock())

        // Backgrounding relocks the gate even when auto-close is Off.
        controller.onAppBackgrounded()
        assertTrue(gate.needsUnlock())

        // Screen off also relocks the gate.
        gate.markUnlocked()
        controller.onScreenOff()
        assertTrue(gate.needsUnlock())

        // No device screen lock -> graceful fallback (never blocks user).
        deviceSecure = false
        assertFalse(gate.needsUnlock())
        deviceSecure = true
        lockEnabled = false
        assertFalse(gate.needsUnlock())
    }
}
