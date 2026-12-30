// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.insets

import android.app.Application
import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentDialog
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.ui.bookmarks.BookmarksFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.toolbar.BrowserToolbarView
import io.github.word_sys.corsac.ui.toolbar.DynamicToolbarController
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.ui.toolbar.ToolbarPositionController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class EdgeToEdgeHelperTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun computePaddingCombinesSystemBarsDisplayCutoutAndImeAndZeroesInFullscreen() {
        val sys = Insets.of(0, 72, 0, 48)
        val cutout = Insets.of(40, 88, 12, 24)
        val ime = Insets.of(0, 0, 0, 620)

        val normal = EdgeToEdgeHelper.computePadding(
            systemBars = sys,
            displayCutout = cutout,
            ime = ime,
            isFullscreen = false,
            includeIme = true,
        )
        assertEquals(40, normal.left)
        assertEquals(88, normal.top)
        assertEquals(12, normal.right)
        assertEquals(620, normal.bottom)
        assertEquals(620, normal.imeBottom)
        assertEquals(48, normal.navBottom)

        val noIme = EdgeToEdgeHelper.computePadding(
            systemBars = sys,
            displayCutout = cutout,
            ime = ime,
            isFullscreen = false,
            includeIme = false,
        )
        assertEquals(48, noIme.bottom)

        val fullscreen = EdgeToEdgeHelper.computePadding(
            systemBars = sys,
            displayCutout = cutout,
            ime = ime,
            isFullscreen = true,
            includeIme = true,
        )
        assertEquals(0, fullscreen.left)
        assertEquals(0, fullscreen.top)
        assertEquals(0, fullscreen.right)
        assertEquals(620, fullscreen.bottom)
        assertEquals(0, fullscreen.navBottom)

        val fullscreenNoIme = EdgeToEdgeHelper.computePadding(
            systemBars = sys,
            displayCutout = cutout,
            ime = ime,
            isFullscreen = true,
            includeIme = false,
        )
        assertEquals(0, fullscreenNoIme.bottom)
    }

    @Test
    fun computeImeGlideTranslationYTracksOpeningClosingAndIgnoresTopToolbar() {
        // Top toolbar never glides with the IME.
        assertEquals(0f, EdgeToEdgeHelper.computeImeGlideTranslationY(600, 200, isBottomDocked = false), 0f)
        // Bottom toolbar opening: end=600, current=200 -> pushed down +400px until keyboard settles.
        assertEquals(400f, EdgeToEdgeHelper.computeImeGlideTranslationY(600, 200, isBottomDocked = true), 0f)
        // Bottom toolbar settled: end=600, current=600 -> 0px.
        assertEquals(0f, EdgeToEdgeHelper.computeImeGlideTranslationY(600, 600, isBottomDocked = true), 0f)
        // Bottom toolbar closing: end=48, current=300 -> moves up -252px relative to end padding.
        assertEquals(-252f, EdgeToEdgeHelper.computeImeGlideTranslationY(48, 300, isBottomDocked = true), 0f)
    }

    @Test
    fun applyEdgeToEdgeInsetsPreservesInitialPaddingIdempotently() {
        val context: Context = RuntimeEnvironment.getApplication()
        assertEdgeToEdgeInsetsIdempotent(context, supportsCutoutAndIme = false)
    }

    @Test
    @Config(sdk = [35], application = Application::class)
    fun applyEdgeToEdgeInsetsPreservesInitialPaddingIdempotentlyApi35() {
        val context: Context = RuntimeEnvironment.getApplication()
        assertEdgeToEdgeInsetsIdempotent(context, supportsCutoutAndIme = true)
    }

    private fun assertEdgeToEdgeInsetsIdempotent(
        context: Context,
        supportsCutoutAndIme: Boolean,
    ) {
        val root = FrameLayout(context).apply {
            setPadding(4, 6, 8, 10)
        }
        val recorded = mutableListOf<EdgeToEdgeHelper.ResolvedSystemPadding>()
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = null,
            rootView = root,
            includeIme = true,
            isFullscreenProvider = { false },
            onPaddingApplied = { recorded.add(it) },
        )

        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 64, 0, 48))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(12, 80, 16, 0))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 320))
            .build()

        val expectedLeft = if (supportsCutoutAndIme) 4 + 12 else 4
        val expectedTop = if (supportsCutoutAndIme) 6 + 80 else 6 + 64
        val expectedRight = if (supportsCutoutAndIme) 8 + 16 else 8
        val expectedBottomInset = if (supportsCutoutAndIme) 320 else 48
        val expectedBottom = 10 + expectedBottomInset

        ViewCompat.dispatchApplyWindowInsets(root, insets)
        assertEquals(expectedLeft, root.paddingLeft)
        assertEquals(expectedTop, root.paddingTop)
        assertEquals(expectedRight, root.paddingRight)
        assertEquals(expectedBottom, root.paddingBottom)

        // Dispatch a second time to verify initial padding is never accumulated.
        ViewCompat.dispatchApplyWindowInsets(root, insets)
        assertEquals(expectedLeft, root.paddingLeft)
        assertEquals(expectedTop, root.paddingTop)
        assertEquals(expectedRight, root.paddingRight)
        assertEquals(expectedBottom, root.paddingBottom)
        assertEquals(2, recorded.size)
        assertEquals(expectedBottomInset, recorded.last().bottom)
    }

    @Test
    fun dynamicToolbarControllerComposesImeGlideOffsetWithoutClobbering() {
        val themed = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val toolbar = BrowserToolbarView(themed).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
                CoordinatorLayout.LayoutParams.WRAP_CONTENT,
            )
            layout(0, 0, 1080, 144)
        }
        val contentContainer = FrameLayout(themed).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
                CoordinatorLayout.LayoutParams.MATCH_PARENT,
            )
        }
        val geckoView = GeckoView(themed)
        val posController = ToolbarPositionController(toolbar, contentContainer).apply {
            apply(ToolbarPosition.BOTTOM)
        }
        val controller = DynamicToolbarController(toolbar, contentContainer, geckoView, posController)
        controller.onToolbarPositionChanged()

        controller.setImeGlideOffset(120f)
        assertEquals(120f, toolbar.translationY, 0.01f)

        // Collapsing while IME offset is active must compose base + imeGlideOffset.
        controller.collapse(animate = false)
        assertEquals(144f + 120f, toolbar.translationY, 0.01f)

        // Expanding keeps IME glide offset intact.
        controller.expand(animate = false)
        assertEquals(120f, toolbar.translationY, 0.01f)

        // Clearing IME glide returns toolbar to base translation.
        controller.setImeGlideOffset(0f)
        assertEquals(0f, toolbar.translationY, 0.01f)

        controller.detach()
    }

    @Test
    fun settingsActivityDisablesBackCallbackAtRootForPredictiveBackAndEnablesOnSubScreen() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            // At root, no custom intercepting callback should be enabled (allows API 33+ predictive back).
            assertFalse(activity.onBackPressedDispatcher.hasEnabledCallbacks())

            activity.openSubScreen(SettingsActivityTestDummyFragment(), "Sub")
            activity.supportFragmentManager.executePendingTransactions()
            assertEquals(1, activity.supportFragmentManager.backStackEntryCount)
            assertTrue(activity.onBackPressedDispatcher.hasEnabledCallbacks())

            activity.onBackPressedDispatcher.onBackPressed()
            activity.supportFragmentManager.executePendingTransactions()
            assertEquals(0, activity.supportFragmentManager.backStackEntryCount)
            assertFalse(activity.isFinishing)
            assertFalse(activity.onBackPressedDispatcher.hasEnabledCallbacks())
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    @Test
    fun bookmarksFragmentHandlesSubfolderBackViaComponentDialogDispatcher() {
        val app = CorsacApplication.from(RuntimeEnvironment.getApplication())
        runBlocking {
            val repo = app.bookmarkRepository
            repo.ensureRootFolder()
            repo.createFolder(title = "Work", parentId = 1L)
        }

        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val fragment = BookmarksFragment.newInstance()
            fragment.showNow(activity.supportFragmentManager, BookmarksFragment.TAG)
            ShadowLooper.idleMainLooper()
            Thread.sleep(50)
            ShadowLooper.idleMainLooper()

            val componentDialog = fragment.dialog as? ComponentDialog
            assertNotNull("Expected ComponentDialog for predictive back support", componentDialog)
            // At root folder with empty query and no popup, back callback should be disabled.
            assertFalse(componentDialog!!.onBackPressedDispatcher.hasEnabledCallbacks())

            val recycler = fragment.view!!.findViewById<RecyclerView>(R.id.bookmarks_recycler)
            val widthPx = 1080
            val heightPx = 1920
            fragment.view!!.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
            )
            fragment.view!!.layout(0, 0, widthPx, heightPx)
            ShadowLooper.idleMainLooper()

            val folderHolder = recycler.findViewHolderForAdapterPosition(0)
            if (folderHolder != null) {
                folderHolder.itemView.performClick()
                ShadowLooper.idleMainLooper()
                Thread.sleep(50)
                ShadowLooper.idleMainLooper()

                // Inside subfolder, ComponentDialog back callback must be enabled.
                assertTrue(componentDialog.onBackPressedDispatcher.hasEnabledCallbacks())
                val breadcrumbs = fragment.view!!.findViewById<LinearLayout>(R.id.bookmarks_breadcrumbs_container)
                assertTrue("Expected breadcrumb trail inside subfolder", breadcrumbs.childCount >= 3)

                // Back returns to root folder without dismissing the dialog.
                componentDialog.onBackPressedDispatcher.onBackPressed()
                ShadowLooper.idleMainLooper()
                Thread.sleep(50)
                ShadowLooper.idleMainLooper()

                assertTrue(componentDialog.isShowing)
                assertFalse(componentDialog.onBackPressedDispatcher.hasEnabledCallbacks())
            } else {
                // Fallback: verify search query also toggles ComponentDialog back callback.
                val searchInput = fragment.view!!.findViewById<android.widget.EditText>(R.id.bookmarks_search_input)
                searchInput.setText("work")
                ShadowLooper.idleMainLooper()
                assertTrue(componentDialog.onBackPressedDispatcher.hasEnabledCallbacks())
                componentDialog.onBackPressedDispatcher.onBackPressed()
                ShadowLooper.idleMainLooper()
                assertEquals("", searchInput.text.toString())
                assertFalse(componentDialog.onBackPressedDispatcher.hasEnabledCallbacks())
                assertTrue(componentDialog.isShowing)
            }

            fragment.dismissAllowingStateLoss()
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }

    class SettingsActivityTestDummyFragment : androidx.fragment.app.Fragment()
}
