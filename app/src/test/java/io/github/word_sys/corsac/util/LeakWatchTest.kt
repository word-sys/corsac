// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.util.Log
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LeakWatchTest {
    private val logs = Collections.synchronizedList(mutableListOf<Pair<Int, String>>())

    @Before
    fun setUp() {
        logs.clear()
        LeakWatch.resetForTest()
        LeakWatch.checkDelayMs = 20L
        LeakWatch.gcSettleMs = 20L
    }

    @After
    fun tearDown() {
        LeakWatch.resetForTest()
    }

    @Test
    fun logsLeakSuspectWhenTargetRemainsStronglyReferenced() {
        val suspectLatch = CountDownLatch(1)
        LeakWatch.logSink = { level, _, message ->
            logs.add(level to message)
            if (level == Log.WARN && message.contains("LEAK_SUSPECT label=RetainedTarget")) {
                suspectLatch.countDown()
            }
        }

        val retained = Any()
        LeakWatch.watch("RetainedTarget", retained)

        assertTrue("Expected LEAK_SUSPECT log for retained object", suspectLatch.await(3, TimeUnit.SECONDS))
        assertNotNull(retained)
        assertTrue(
            logs.any { (level, msg) ->
                level == Log.WARN && msg.contains("LEAK_SUSPECT label=RetainedTarget")
            },
        )
    }

    @Test
    fun doesNotLogLeakSuspectWhenTargetIsCollected() {
        val collectedLatch = CountDownLatch(1)
        LeakWatch.logSink = { level, _, message ->
            logs.add(level to message)
            if (message.contains("COLLECTED label=CollectedTarget")) {
                collectedLatch.countDown()
            }
        }

        watchEphemeralObject("CollectedTarget")
        Runtime.getRuntime().gc()
        System.runFinalization()

        assertTrue("Expected COLLECTED log for ephemeral object", collectedLatch.await(3, TimeUnit.SECONDS))
        assertFalse(
            "Did not expect LEAK_SUSPECT for collected object",
            logs.any { (_, msg) -> msg.contains("LEAK_SUSPECT label=CollectedTarget") },
        )
    }

    private fun watchEphemeralObject(label: String) {
        val ephemeral = Any()
        LeakWatch.watch(label, ephemeral)
    }
}
