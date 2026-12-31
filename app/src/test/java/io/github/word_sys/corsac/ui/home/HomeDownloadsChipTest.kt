// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.home

import android.os.Looper
import android.view.View
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class HomeDownloadsChipTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun clickingHomeDownloadsChipOpensDownloadsFragment() {
        val controller = Robolectric.buildActivity(BrowserActivity::class.java).setup()
        val activity = controller.get()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val chip = activity.findViewById<View>(R.id.home_chip_downloads)
            chip.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            activity.supportFragmentManager.executePendingTransactions()
            val fragment = activity.supportFragmentManager.findFragmentByTag(DownloadsFragment.TAG)
            assertTrue(fragment is DownloadsFragment)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
