// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewStub
import androidx.coordinatorlayout.widget.CoordinatorLayout
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.databinding.ViewFindInPageBinding
import io.github.word_sys.corsac.ui.home.HomeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class BrowserOverlayViewStubTest {
    @Test
    fun findInPageAndAwesomeScreenStubsInflateAndBindWithPreservedIds() {
        val base: Context = RuntimeEnvironment.getApplication()
        val themed = ContextThemeWrapper(base, R.style.Theme_Corsac)
        val root = CoordinatorLayout(themed)

        val findStub = ViewStub(themed, R.layout.view_find_in_page).apply {
            id = R.id.find_in_page_stub
            inflatedId = R.id.find_in_page
        }
        val awesomeStub = ViewStub(themed, R.layout.view_awesome_screen).apply {
            id = R.id.awesome_screen_stub
            inflatedId = R.id.awesome_screen
        }
        root.addView(findStub)
        root.addView(awesomeStub)

        // Neither overlay exists before first invocation.
        assertNull(root.findViewById<View>(R.id.find_in_page))
        assertNull(root.findViewById<View>(R.id.awesome_screen))

        val findInflated = findStub.inflate()
        assertEquals(R.id.find_in_page, findInflated.id)
        val findBinding = ViewFindInPageBinding.bind(findInflated)
        assertNotNull(findBinding.findInput)
        assertNotNull(findBinding.findBtnClose)
        assertNotNull(root.findViewById<View>(R.id.find_in_page))

        val awesomeInflated = awesomeStub.inflate()
        assertEquals(R.id.awesome_screen, awesomeInflated.id)
        val awesomeBinding = ViewAwesomeScreenBinding.bind(awesomeInflated)
        assertNotNull(awesomeBinding.awesomeUrlInput)
        assertNotNull(awesomeBinding.awesomeRecycler)
        assertNotNull(awesomeBinding.awesomeTopSites.topSitesRecycler)
        assertNotNull(root.findViewById<View>(R.id.awesome_screen))
    }

    @Test
    fun homeViewStubInflatesLazilyWithPreservedId() {
        val base: Context = RuntimeEnvironment.getApplication()
        val themed = ContextThemeWrapper(base, R.style.Theme_Corsac)
        val root = CoordinatorLayout(themed)

        val homeStub = ViewStub(themed, R.layout.view_home_stub).apply {
            id = R.id.home_view_stub
            inflatedId = R.id.home_view
        }
        root.addView(homeStub)

        assertNull(root.findViewById<View>(R.id.home_view))

        val inflated = homeStub.inflate()
        assertEquals(R.id.home_view, inflated.id)
        assertNotNull(inflated as? HomeView)
        assertNotNull(root.findViewById<HomeView>(R.id.home_view))
    }
}
