// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.util.Log
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

object LeakWatch {
    const val TAG = "CorsacLeakWatch"
    private const val DEFAULT_CHECK_DELAY_MS = 3_000L
    private const val DEFAULT_GC_SETTLE_MS = 150L

    private class TrackedRef(
        val id: Long,
        val label: String,
        val className: String,
        target: Any,
        queue: ReferenceQueue<Any>,
    ) : WeakReference<Any>(target, queue)

    private val referenceQueue = ReferenceQueue<Any>()
    private val pending = ConcurrentHashMap<Long, TrackedRef>()
    private val nextId = AtomicLong(1L)
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, TAG).apply {
            isDaemon = true
        }
    }

    @Volatile
    internal var checkDelayMs: Long = DEFAULT_CHECK_DELAY_MS

    @Volatile
    internal var gcSettleMs: Long = DEFAULT_GC_SETTLE_MS

    @Volatile
    internal var logSink: (level: Int, tag: String, message: String) -> Unit = { level, tag, msg ->
        Log.println(level, tag, msg)
    }

    fun watch(label: String, target: Any) {
        drainQueue()
        val id = nextId.getAndIncrement()
        val className = target.javaClass.name
        val ref = TrackedRef(id, label, className, target, referenceQueue)
        pending[id] = ref
        log(Log.DEBUG, "WATCH label=$label class=$className id=$id")
        val delay = checkDelayMs.coerceAtLeast(0L)
        executor.schedule(
            {
                runCatching { verifyCollected(id) }
            },
            delay,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun verifyCollected(id: Long) {
        drainQueue()
        val ref = pending[id] ?: return
        if (ref.get() == null) {
            if (pending.remove(id) != null) {
                log(Log.DEBUG, "COLLECTED label=${ref.label} class=${ref.className} id=$id")
            }
            return
        }

        val settle = gcSettleMs.coerceAtLeast(0L)
        Runtime.getRuntime().gc()
        System.runFinalization()
        if (settle > 0L) {
            Thread.sleep(settle)
        }
        Runtime.getRuntime().gc()
        if (settle > 0L) {
            Thread.sleep(settle)
        }

        drainQueue()
        if (!pending.containsKey(id)) return
        if (ref.get() == null) {
            if (pending.remove(id) != null) {
                log(Log.DEBUG, "COLLECTED label=${ref.label} class=${ref.className} id=$id")
            }
            return
        }
        log(
            Log.WARN,
            "LEAK_SUSPECT label=${ref.label} class=${ref.className} id=$id pending=${pending.size}",
        )
    }

    private fun drainQueue() {
        while (true) {
            val polled = referenceQueue.poll() as? TrackedRef ?: break
            if (pending.remove(polled.id) != null) {
                log(
                    Log.DEBUG,
                    "COLLECTED label=${polled.label} class=${polled.className} id=${polled.id}",
                )
            }
        }
    }

    private fun log(level: Int, message: String) {
        runCatching { logSink(level, TAG, message) }
    }

    internal fun resetForTest() {
        pending.clear()
        while (referenceQueue.poll() != null) {
            // Drain stale references.
        }
        checkDelayMs = DEFAULT_CHECK_DELAY_MS
        gcSettleMs = DEFAULT_GC_SETTLE_MS
        logSink = { level, tag, msg -> Log.println(level, tag, msg) }
    }
}
