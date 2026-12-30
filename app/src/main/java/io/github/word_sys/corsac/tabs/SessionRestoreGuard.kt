// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.Context
import android.content.SharedPreferences

class SessionRestoreGuard(
    private val prefs: SharedPreferences,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    data class LaunchDecision(
        val shouldSkipAutoRestore: Boolean,
        val consecutiveEarlyCrashes: Int,
    )

    fun onColdLaunchStart(restoreTabsEnabled: Boolean): LaunchDecision {
        if (!restoreTabsEnabled) {
            reset()
            return LaunchDecision(shouldSkipAutoRestore = false, consecutiveEarlyCrashes = 0)
        }
        val wasPending = prefs.getBoolean(KEY_PENDING_LAUNCH, false)
        val prevCrashes = prefs.getInt(KEY_CONSECUTIVE_CRASHES, 0).coerceAtLeast(0)
        if (wasPending) {
            val nextCount = prevCrashes + 1
            return if (nextCount >= MAX_CONSECUTIVE_CRASHES) {
                prefs.edit()
                    .putBoolean(KEY_PENDING_LAUNCH, false)
                    .putInt(KEY_CONSECUTIVE_CRASHES, 0)
                    .commit()
                LaunchDecision(
                    shouldSkipAutoRestore = true,
                    consecutiveEarlyCrashes = nextCount,
                )
            } else {
                prefs.edit()
                    .putBoolean(KEY_PENDING_LAUNCH, true)
                    .putLong(KEY_LAUNCH_TIMESTAMP_MS, clockMs())
                    .putInt(KEY_CONSECUTIVE_CRASHES, nextCount)
                    .commit()
                LaunchDecision(
                    shouldSkipAutoRestore = false,
                    consecutiveEarlyCrashes = nextCount,
                )
            }
        }
        prefs.edit()
            .putBoolean(KEY_PENDING_LAUNCH, true)
            .putLong(KEY_LAUNCH_TIMESTAMP_MS, clockMs())
            .putInt(KEY_CONSECUTIVE_CRASHES, 0)
            .commit()
        return LaunchDecision(shouldSkipAutoRestore = false, consecutiveEarlyCrashes = 0)
    }

    fun markLaunchStable() {
        prefs.edit()
            .putBoolean(KEY_PENDING_LAUNCH, false)
            .putInt(KEY_CONSECUTIVE_CRASHES, 0)
            .apply()
    }

    fun markCleanExit() {
        prefs.edit()
            .putBoolean(KEY_PENDING_LAUNCH, false)
            .putInt(KEY_CONSECUTIVE_CRASHES, 0)
            .commit()
    }

    fun reset() {
        prefs.edit()
            .remove(KEY_PENDING_LAUNCH)
            .remove(KEY_LAUNCH_TIMESTAMP_MS)
            .remove(KEY_CONSECUTIVE_CRASHES)
            .commit()
    }

    companion object {
        const val PREFS_NAME = "corsac_session_restore_guard"
        const val CRASH_WINDOW_MS = 10_000L
        const val MAX_CONSECUTIVE_CRASHES = 2

        private const val KEY_PENDING_LAUNCH = "pending_launch"
        private const val KEY_LAUNCH_TIMESTAMP_MS = "launch_timestamp_ms"
        private const val KEY_CONSECUTIVE_CRASHES = "consecutive_crashes"
    }
}
