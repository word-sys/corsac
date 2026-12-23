// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.anim

import org.junit.Assert.assertEquals
import org.junit.Test

class CorsacMotionTest {

    @Test
    fun computeEnterTranslation_returnsExpectedEdgeVectors() {
        assertEquals(0f to -24f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.TOP, 24f))
        assertEquals(0f to 24f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.BOTTOM, 24f))
        assertEquals(-24f to 0f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.START, 24f))
        assertEquals(24f to 0f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.END, 24f))
    }

    @Test
    fun computeEnterTranslation_clampsNegativeAndNanToZero() {
        assertEquals(0f to 0f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.TOP, -10f))
        assertEquals(0f to 0f, CorsacMotion.computeEnterTranslation(CorsacMotion.EdgeDirection.BOTTOM, Float.NaN))
    }

    @Test
    fun clampedDuration_enforcesMotionBounds() {
        assertEquals(CorsacMotion.FAST_MS, CorsacMotion.clampedDuration(10L))
        assertEquals(CorsacMotion.NORMAL_MS, CorsacMotion.clampedDuration(CorsacMotion.NORMAL_MS))
        assertEquals(CorsacMotion.SHEET_MS, CorsacMotion.clampedDuration(500L))
    }
}
