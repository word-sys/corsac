// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicToolbarControllerTest {

    private val h = 216

    @Test
    fun topToolbar_shownHalfHidden() {
        val shown = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = 0f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, shown.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, shown.toolbarTranslationY, 0f)
        assertEquals(h.toFloat(), shown.contentTranslationY, 0f)
        assertEquals(h, shown.dynamicToolbarMaxHeight)
        assertEquals(0, shown.verticalClipping)
        assertEquals(false, shown.contentOffsetEnabled)

        val half = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = h / 2f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(108f, half.clampedHiddenOffsetPx, 0f)
        assertEquals(-108f, half.toolbarTranslationY, 0f)
        assertEquals(108f, half.contentTranslationY, 0f)
        assertEquals(h, half.dynamicToolbarMaxHeight)
        assertEquals(-108, half.verticalClipping)
        assertEquals(false, half.contentOffsetEnabled)

        val hidden = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = h.toFloat(),
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(h.toFloat(), hidden.clampedHiddenOffsetPx, 0f)
        assertEquals(-h.toFloat(), hidden.toolbarTranslationY, 0f)
        assertEquals(0f, hidden.contentTranslationY, 0f)
        assertEquals(h, hidden.dynamicToolbarMaxHeight)
        assertEquals(-h, hidden.verticalClipping)
        assertEquals(false, hidden.contentOffsetEnabled)
    }

    @Test
    fun topToolbar_overscrollAndNanClamped() {
        val overHigh = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = 500f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(h.toFloat(), overHigh.clampedHiddenOffsetPx, 0f)
        assertEquals(-h.toFloat(), overHigh.toolbarTranslationY, 0f)
        assertEquals(0f, overHigh.contentTranslationY, 0f)
        assertEquals(-h, overHigh.verticalClipping)

        val overLow = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = -40f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, overLow.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, overLow.toolbarTranslationY, 0f)
        assertEquals(h.toFloat(), overLow.contentTranslationY, 0f)
        assertEquals(0, overLow.verticalClipping)

        val nan = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = Float.NaN,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, nan.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, nan.toolbarTranslationY, 0f)
        assertEquals(h.toFloat(), nan.contentTranslationY, 0f)
        assertEquals(0, nan.verticalClipping)
    }

    @Test
    fun bottomToolbar_shownHalfHiddenAndOverscroll() {
        val shown = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = 0f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, shown.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, shown.toolbarTranslationY, 0f)
        assertEquals(0f, shown.contentTranslationY, 0f)
        assertEquals(h, shown.dynamicToolbarMaxHeight)
        assertEquals(0, shown.verticalClipping)
        assertEquals(false, shown.contentOffsetEnabled)

        val half = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = 108f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(108f, half.clampedHiddenOffsetPx, 0f)
        assertEquals(108f, half.toolbarTranslationY, 0f)
        assertEquals(0f, half.contentTranslationY, 0f)
        assertEquals(-108, half.verticalClipping)

        val hidden = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = h.toFloat(),
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(h.toFloat(), hidden.clampedHiddenOffsetPx, 0f)
        assertEquals(h.toFloat(), hidden.toolbarTranslationY, 0f)
        assertEquals(0f, hidden.contentTranslationY, 0f)
        assertEquals(-h, hidden.verticalClipping)

        val overHigh = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = 500f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(h.toFloat(), overHigh.clampedHiddenOffsetPx, 0f)
        assertEquals(h.toFloat(), overHigh.toolbarTranslationY, 0f)
        assertEquals(-h, overHigh.verticalClipping)

        val overLow = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = -40f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, overLow.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, overLow.toolbarTranslationY, 0f)
        assertEquals(0, overLow.verticalClipping)
    }

    @Test
    fun disabledDynamicToolbar_resetsClippingAndEnablesStaticMargins() {
        for (position in ToolbarPosition.values()) {
            val layout = DynamicToolbarController.computeLayout(
                position = position,
                toolbarHeightPx = h,
                requestedHiddenOffsetPx = 180f,
                isEnabled = false,
                isFullscreen = false,
            )
            assertEquals(0f, layout.clampedHiddenOffsetPx, 0f)
            assertEquals(0f, layout.toolbarTranslationY, 0f)
            assertEquals(0f, layout.contentTranslationY, 0f)
            assertEquals(0, layout.dynamicToolbarMaxHeight)
            assertEquals(0, layout.verticalClipping)
            assertEquals(true, layout.contentOffsetEnabled)
        }
    }

    @Test
    fun fullscreen_resetsAllOffsetsAndDisablesStaticMargins() {
        for (position in ToolbarPosition.values()) {
            val layout = DynamicToolbarController.computeLayout(
                position = position,
                toolbarHeightPx = h,
                requestedHiddenOffsetPx = h.toFloat(),
                isEnabled = true,
                isFullscreen = true,
            )
            assertEquals(0f, layout.clampedHiddenOffsetPx, 0f)
            assertEquals(0f, layout.toolbarTranslationY, 0f)
            assertEquals(0f, layout.contentTranslationY, 0f)
            assertEquals(0, layout.dynamicToolbarMaxHeight)
            assertEquals(0, layout.verticalClipping)
            assertEquals(false, layout.contentOffsetEnabled)
        }
    }

    @Test
    fun lockedVisible_forcesShownState() {
        val top = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = h.toFloat(),
            isEnabled = true,
            isFullscreen = false,
            isLockedVisible = true,
        )
        assertEquals(0f, top.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, top.toolbarTranslationY, 0f)
        assertEquals(h.toFloat(), top.contentTranslationY, 0f)
        assertEquals(0, top.verticalClipping)

        val bottom = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.BOTTOM,
            toolbarHeightPx = h,
            requestedHiddenOffsetPx = h.toFloat(),
            isEnabled = true,
            isFullscreen = false,
            isLockedVisible = true,
        )
        assertEquals(0f, bottom.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, bottom.toolbarTranslationY, 0f)
        assertEquals(0f, bottom.contentTranslationY, 0f)
        assertEquals(0, bottom.verticalClipping)
    }

    @Test
    fun zeroOrNegativeHeight_clampsSafelyToZero() {
        val layout = DynamicToolbarController.computeLayout(
            position = ToolbarPosition.TOP,
            toolbarHeightPx = -10,
            requestedHiddenOffsetPx = 50f,
            isEnabled = true,
            isFullscreen = false,
        )
        assertEquals(0f, layout.clampedHiddenOffsetPx, 0f)
        assertEquals(0f, layout.toolbarTranslationY, 0f)
        assertEquals(0f, layout.contentTranslationY, 0f)
        assertEquals(0, layout.dynamicToolbarMaxHeight)
        assertEquals(0, layout.verticalClipping)
    }

    @Test
    fun scrollSnap_ignoresSmallJitterAndSnapsCleanlyOnceThresholdCrossed() {
        val d1 = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 200,
            deltaY = 20,
            accumulatedDeltaY = 0,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.NONE, d1.action)
        assertEquals(20, d1.nextAccumulatedDeltaY)

        val d2 = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 240,
            deltaY = 40,
            accumulatedDeltaY = d1.nextAccumulatedDeltaY,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.COLLAPSE, d2.action)
        assertEquals(0, d2.nextAccumulatedDeltaY)
    }

    @Test
    fun scrollSnap_reversingDirectionResetsAccumulatorAndExpandsSmoothly() {
        val down = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 300,
            deltaY = 30,
            accumulatedDeltaY = 0,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(30, down.nextAccumulatedDeltaY)

        val reversedWhileShown = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 290,
            deltaY = -10,
            accumulatedDeltaY = down.nextAccumulatedDeltaY,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.NONE, reversedWhileShown.action)
        assertEquals(0, reversedWhileShown.nextAccumulatedDeltaY)

        val smallUp = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 270,
            deltaY = -20,
            accumulatedDeltaY = 0,
            toolbarHeightPx = h,
            isTargetCollapsed = true,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.NONE, smallUp.action)
        assertEquals(-20, smallUp.nextAccumulatedDeltaY)

        val snapUp = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 240,
            deltaY = -30,
            accumulatedDeltaY = smallUp.nextAccumulatedDeltaY,
            toolbarHeightPx = h,
            isTargetCollapsed = true,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.EXPAND, snapUp.action)
        assertEquals(0, snapUp.nextAccumulatedDeltaY)
    }

    @Test
    fun scrollSnap_topOfPageAlwaysExpandsWhenCollapsed() {
        val expand = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 0,
            deltaY = -5,
            accumulatedDeltaY = 0,
            toolbarHeightPx = h,
            isTargetCollapsed = true,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.EXPAND, expand.action)
        assertEquals(0, expand.nextAccumulatedDeltaY)

        val stay = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 0,
            deltaY = 0,
            accumulatedDeltaY = 20,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.NONE, stay.action)
        assertEquals(0, stay.nextAccumulatedDeltaY)
    }

    @Test
    fun scrollSnap_doesNotCollapseNearTopBeforeHalfToolbarHeight() {
        val nearTop = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 80,
            deltaY = 80,
            accumulatedDeltaY = 0,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.NONE, nearTop.action)
        assertEquals(80, nearTop.nextAccumulatedDeltaY)

        val pastHalf = DynamicToolbarController.evaluateScrollSnap(
            scrollY = 120,
            deltaY = 40,
            accumulatedDeltaY = nearTop.nextAccumulatedDeltaY,
            toolbarHeightPx = h,
            isTargetCollapsed = false,
            hideTriggerDeltaPx = 54,
            showTriggerDeltaPx = 42,
        )
        assertEquals(DynamicToolbarController.ScrollSnapAction.COLLAPSE, pastHalf.action)
        assertEquals(0, pastHalf.nextAccumulatedDeltaY)
    }
}
