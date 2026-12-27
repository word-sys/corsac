// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.word_sys.corsac.storage.CorsacPreferences

class PrivateTimeoutController(
    private val modeProvider: () -> String,
    private val onNukePrivateTabs: () -> Unit,
    private val onLockRequired: () -> Unit = {},
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val scheduleTask: (Long, () -> Unit) -> () -> Unit = defaultScheduler(),
    private val registerScreenOffReceiver: ((() -> Unit) -> () -> Unit) = { {} },
) : DefaultLifecycleObserver {

    private var privateTabCount: Int = 0
    private var isAppInBackground: Boolean = false
    private var backgroundedAtMs: Long? = null
    private var cancelScheduledNuke: (() -> Unit)? = null
    private var unregisterScreenOff: (() -> Unit)? = null
    private var overrideMode: String? = null

    private fun currentMode(): String = overrideMode ?: modeProvider()

    fun onPrivateTabCountChanged(count: Int) {
        privateTabCount = count.coerceAtLeast(0)
        syncScreenOffReceiver()
        if (privateTabCount == 0) {
            cancelTimer()
            backgroundedAtMs = null
            return
        }
        if (isAppInBackground && cancelScheduledNuke == null) {
            val timeoutMs = timeoutMsForMode(currentMode())
            if (timeoutMs > 0L) {
                val baseTime = backgroundedAtMs ?: clockMs().also { backgroundedAtMs = it }
                val elapsed = (clockMs() - baseTime).coerceAtLeast(0L)
                if (elapsed >= timeoutMs) {
                    executeNuke()
                } else {
                    scheduleTimer(timeoutMs - elapsed)
                }
            }
        }
    }

    fun onModeChanged(newMode: String? = null) {
        overrideMode = newMode
        try {
            syncScreenOffReceiver()
            val timeoutMs = timeoutMsForMode(currentMode())
            cancelTimer()
            if (!isAppInBackground || privateTabCount == 0 || timeoutMs <= 0L) {
                return
            }
            val baseTime = backgroundedAtMs ?: clockMs().also { backgroundedAtMs = it }
            val elapsed = (clockMs() - baseTime).coerceAtLeast(0L)
            if (elapsed >= timeoutMs) {
                executeNuke()
            } else {
                scheduleTimer(timeoutMs - elapsed)
            }
        } finally {
            overrideMode = null
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        onAppBackgrounded()
    }

    override fun onStart(owner: LifecycleOwner) {
        onAppForegrounded()
    }

    fun onAppBackgrounded() {
        isAppInBackground = true
        onLockRequired()
        if (privateTabCount <= 0) return
        val timeoutMs = timeoutMsForMode(currentMode())
        if (timeoutMs > 0L) {
            backgroundedAtMs = clockMs()
            scheduleTimer(timeoutMs)
        }
    }

    fun onAppForegrounded() {
        isAppInBackground = false
        cancelTimer()
        val bgAt = backgroundedAtMs
        backgroundedAtMs = null
        val timeoutMs = timeoutMsForMode(currentMode())
        if (privateTabCount > 0 && bgAt != null && timeoutMs > 0L) {
            val elapsed = (clockMs() - bgAt).coerceAtLeast(0L)
            if (elapsed >= timeoutMs) {
                onNukePrivateTabs()
            }
        }
    }

    fun onScreenOff() {
        onLockRequired()
        if (privateTabCount > 0 && currentMode() == CorsacPreferences.PRIVATE_AUTO_CLOSE_SCREEN_OFF) {
            executeNuke()
        }
    }

    fun release() {
        cancelTimer()
        unregisterScreenOff?.invoke()
        unregisterScreenOff = null
        backgroundedAtMs = null
    }

    private fun executeNuke() {
        cancelTimer()
        backgroundedAtMs = null
        onNukePrivateTabs()
    }

    private fun scheduleTimer(delayMs: Long) {
        cancelTimer()
        cancelScheduledNuke = scheduleTask(delayMs.coerceAtLeast(0L)) {
            cancelScheduledNuke = null
            if (privateTabCount > 0 && isAppInBackground && timeoutMsForMode(currentMode()) > 0L) {
                backgroundedAtMs = null
                onNukePrivateTabs()
            }
        }
    }

    private fun cancelTimer() {
        cancelScheduledNuke?.invoke()
        cancelScheduledNuke = null
    }

    private fun syncScreenOffReceiver() {
        val shouldListen = privateTabCount > 0 &&
            currentMode() == CorsacPreferences.PRIVATE_AUTO_CLOSE_SCREEN_OFF
        if (shouldListen && unregisterScreenOff == null) {
            unregisterScreenOff = registerScreenOffReceiver(::onScreenOff)
        } else if (!shouldListen && unregisterScreenOff != null) {
            unregisterScreenOff?.invoke()
            unregisterScreenOff = null
        }
    }

    companion object {
        fun timeoutMsForMode(mode: String): Long = when (mode) {
            CorsacPreferences.PRIVATE_AUTO_CLOSE_5M -> 5L * 60_000L
            CorsacPreferences.PRIVATE_AUTO_CLOSE_15M -> 15L * 60_000L
            else -> 0L
        }

        private fun defaultScheduler(): (Long, () -> Unit) -> () -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { delayMs, task ->
                val runnable = Runnable { task() }
                handler.postDelayed(runnable, delayMs)
                val cancel: () -> Unit = { handler.removeCallbacks(runnable) }
                cancel
            }
        }

        fun createScreenOffRegistrar(context: Context): ((() -> Unit) -> () -> Unit) {
            val appContext = context.applicationContext
            return { onScreenOff ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                            onScreenOff()
                        }
                    }
                }
                val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                val unregister: () -> Unit = {
                    runCatching { appContext.unregisterReceiver(receiver) }
                }
                unregister
            }
        }
    }
}
