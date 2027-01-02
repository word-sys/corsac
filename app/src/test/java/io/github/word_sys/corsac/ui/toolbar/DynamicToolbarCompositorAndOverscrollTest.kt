// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.util.TypedValue
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.SessionContentDelegate
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.ThemeController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoView
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class DynamicToolbarCompositorAndOverscrollTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    @Test
    fun sessionContentDelegateForwardsDynamicToolbarCallbacks() {
        var showCount = 0
        var hideCount = 0
        val delegate = SessionContentDelegate(
            updateState = {},
            listenerProvider = {
                object : SessionContentDelegate.Listener {
                    override fun onShowDynamicToolbar() {
                        showCount++
                    }

                    override fun onHideDynamicToolbar() {
                        hideCount++
                    }
                }
            },
        )
        val session = CorsacSession(tabId = "dyn-toolbar", isPrivate = false)

        delegate.onShowDynamicToolbar(session.session)
        delegate.onHideDynamicToolbar(session.session)

        assertEquals(1, showCount)
        assertEquals(1, hideCount)
    }

    @Test
    fun dynamicToolbarControllerIsNullSafeBeforeInflationAndSyncsAfterAttachAndHeightChange() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Corsac)
        val toolbar = BrowserToolbarView(context).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val content = FrameLayout(context).apply {
            layoutParams = CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val posController = ToolbarPositionController(toolbar, content)
        val controller = DynamicToolbarController(toolbar, content, null, posController)

        // All calls must be safe before lazy GeckoView inflation.
        controller.onShowDynamicToolbar()
        controller.onHideDynamicToolbar()
        controller.onToolbarHeightChanged()
        controller.expand(animate = false)
        controller.collapse(animate = false)
        controller.setFullscreen(true)
        controller.setFullscreen(false)
        controller.isEnabled = false
        controller.isEnabled = true

        val gv = GeckoView(context)
        controller.attachGeckoView(gv)
        val initialHeight = posController.toolbarHeightPx()
        assertEquals(initialHeight, controller.lastAppliedMaxHeightForTesting)
        assertEquals(0, controller.lastAppliedVerticalClippingForTesting)

        val measuredHeight = initialHeight + 24
        toolbar.layout(0, 0, 1080, measuredHeight)
        controller.onToolbarHeightChanged()
        assertEquals(measuredHeight, controller.lastAppliedMaxHeightForTesting)
        assertEquals(0, controller.lastAppliedVerticalClippingForTesting)
    }

    @Test
    fun overscrollEdgeEffectTracksAccentAndPrivateAccentAcrossPalettes() {
        val app = RuntimeEnvironment.getApplication()
        for (palette in listOf(
            AppThemePalette.LIGHT,
            AppThemePalette.DARK,
            AppThemePalette.AMOLED,
            AppThemePalette.NORD,
        )) {
            ThemeController.setAppThemePalette(app, palette)
            val controller = Robolectric.buildActivity(BrowserActivity::class.java).setup()
            val activity = controller.get()
            try {
                val expectedAccent = ThemeController.activeTokens(activity).accent
                val edgeTv = TypedValue()
                assertTrue(
                    "colorEdgeEffect missing for $palette",
                    activity.theme.resolveAttribute(android.R.attr.colorEdgeEffect, edgeTv, true),
                )
                val resolvedColor = if (edgeTv.resourceId != 0) {
                    ContextCompat.getColor(activity, edgeTv.resourceId)
                } else {
                    edgeTv.data
                }
                assertEquals("palette=$palette", expectedAccent, resolvedColor)

                val privateCtx = activity.resolveOverscrollThemeContext(isPrivate = true)
                val privateTv = TypedValue()
                assertTrue(privateCtx.theme.resolveAttribute(android.R.attr.colorEdgeEffect, privateTv, true))
                val resolvedPrivate = if (privateTv.resourceId != 0) {
                    ContextCompat.getColor(privateCtx, privateTv.resourceId)
                } else {
                    privateTv.data
                }
                assertEquals(
                    "private palette=$palette",
                    ContextCompat.getColor(privateCtx, R.color.private_accent),
                    resolvedPrivate,
                )

                val session = CorsacSession(tabId = "os-$palette", isPrivate = true)
                session.session.overscrollEdgeEffect.setTheme(privateCtx)
            } finally {
                TestStateResetRule.finishActivity(controller)
            }
        }
    }
}
