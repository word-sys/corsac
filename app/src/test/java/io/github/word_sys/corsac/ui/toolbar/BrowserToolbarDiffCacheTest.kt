// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.content.Context
import android.view.ContextThemeWrapper
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.TabState
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class BrowserToolbarDiffCacheTest {
    private fun createToolbar(): BrowserToolbarView {
        val base: Context = RuntimeEnvironment.getApplication()
        val themed = ContextThemeWrapper(base, R.style.Theme_Corsac)
        return BrowserToolbarView(themed)
    }

    @Test
    fun renderSkipsUrlReformattingOnProgressTicksAndReformatsOnStateChanges() {
        val toolbar = createToolbar()
        val baseState = TabState(
            tabId = "tab-1",
            url = "https://example.com/",
            isLoading = true,
            isSecure = true,
            isPrivate = false,
            progress = 5,
        )

        for (step in 1..10) {
            toolbar.render(baseState.copy(progress = step * 10))
        }
        assertEquals(1, toolbar.urlFormatCount)
        assertEquals("example.com", toolbar.binding.urlDisplay.text.toString())

        val idnUrl = "https://xn--80ak6aa92e.com/"
        toolbar.render(baseState.copy(url = idnUrl, progress = 50))
        assertEquals(2, toolbar.urlFormatCount)
        assertEquals("xn--80ak6aa92e.com", toolbar.binding.urlDisplay.text.toString())
        assertEquals(
            toolbar.context.getString(R.string.cd_security_idn_warning),
            toolbar.binding.btnSecurity.contentDescription,
        )

        toolbar.render(baseState.copy(url = idnUrl, isSecure = false, progress = 60))
        assertEquals(3, toolbar.urlFormatCount)

        toolbar.render(baseState.copy(url = idnUrl, isSecure = false, isPrivate = true, progress = 70))
        assertEquals(4, toolbar.urlFormatCount)
    }

    @Test
    fun repeatedSamePrivacyModeAndTabCountDoNotInvalidateCaches() {
        val toolbar = createToolbar()
        val state = TabState(
            tabId = "tab-1",
            url = "https://example.com/",
            isLoading = false,
            isSecure = true,
            isPrivate = false,
            progress = 100,
        )

        toolbar.render(state)
        assertEquals(1, toolbar.urlFormatCount)

        toolbar.setPrivateMode(false)
        toolbar.render(state)
        assertEquals(1, toolbar.urlFormatCount)

        toolbar.setTabCount(3)
        toolbar.setTabCount(3)
        assertEquals("3", toolbar.binding.tabCounterText.text.toString())
    }
}
