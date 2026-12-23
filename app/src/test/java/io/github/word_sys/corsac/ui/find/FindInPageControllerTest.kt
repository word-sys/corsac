// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.find

import org.junit.Assert.assertEquals
import org.junit.Test

class FindInPageControllerTest {

    @Test
    fun formatMatchCount_emptyQuery_returnsEmptyString() {
        assertEquals("", FindInPageController.formatMatchCount("", found = false, current = 0, total = 0))
        assertEquals("", FindInPageController.formatMatchCount("", found = true, current = 1, total = 3))
    }

    @Test
    fun formatMatchCount_noMatches_returnsZeroOverZero() {
        assertEquals("0/0", FindInPageController.formatMatchCount("fox", found = false, current = 0, total = 0))
        assertEquals("0/0", FindInPageController.formatMatchCount("fox", found = true, current = 0, total = 0))
    }

    @Test
    fun formatMatchCount_knownTotal_returnsCurrentOverTotal() {
        assertEquals("2/7", FindInPageController.formatMatchCount("fox", found = true, current = 2, total = 7))
        assertEquals("0/5", FindInPageController.formatMatchCount("fox", found = true, current = -1, total = 5))
    }

    @Test
    fun formatMatchCount_unknownTotal_returnsCurrentOrOne() {
        assertEquals("3", FindInPageController.formatMatchCount("fox", found = true, current = 3, total = -1))
        assertEquals("1", FindInPageController.formatMatchCount("fox", found = true, current = 0, total = -1))
    }
}
