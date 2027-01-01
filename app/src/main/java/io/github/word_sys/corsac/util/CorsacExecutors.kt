// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object CorsacExecutors {
    const val IDLE_KEEP_ALIVE_SECONDS = 30L

    val io: ThreadPoolExecutor by lazy {
        val nextId = AtomicInteger(1)
        ThreadPoolExecutor(
            2,
            3,
            IDLE_KEEP_ALIVE_SECONDS,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(),
            daemonFactory { "CorsacIO-${nextId.getAndIncrement()}" },
        ).apply {
            allowCoreThreadTimeOut(true)
        }
    }

    val serialIo: ThreadPoolExecutor by lazy {
        createTimeoutSingleThreadExecutor("CorsacSerialIO", IDLE_KEEP_ALIVE_SECONDS)
    }

    fun createTimeoutSingleThreadExecutor(
        threadName: String,
        keepAliveSeconds: Long = IDLE_KEEP_ALIVE_SECONDS,
    ): ThreadPoolExecutor =
        ThreadPoolExecutor(
            1,
            1,
            keepAliveSeconds.coerceAtLeast(1L),
            TimeUnit.SECONDS,
            LinkedBlockingQueue(),
            daemonFactory { threadName },
        ).apply {
            allowCoreThreadTimeOut(true)
        }

    private fun daemonFactory(nameProvider: () -> String): ThreadFactory = ThreadFactory { runnable ->
        Thread(runnable, nameProvider()).apply {
            isDaemon = true
        }
    }
}
