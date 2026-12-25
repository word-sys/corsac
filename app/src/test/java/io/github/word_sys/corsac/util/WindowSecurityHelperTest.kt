// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Application
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class WindowSecurityHelperTest {
    @Test
    fun shouldApplySecureFlagOnlyWhenPrivateAndEnabled() {
        assertTrue(WindowSecurityHelper.shouldApplySecureFlag(isPrivate = true, protectPrivateWindows = true))
        assertFalse(WindowSecurityHelper.shouldApplySecureFlag(isPrivate = true, protectPrivateWindows = false))
        assertFalse(WindowSecurityHelper.shouldApplySecureFlag(isPrivate = false, protectPrivateWindows = true))
        assertFalse(WindowSecurityHelper.shouldApplySecureFlag(isPrivate = false, protectPrivateWindows = false))
    }

    @Test
    fun applySecureFlagSetsAndClearsFlagSecureWithoutLeaking() {
        val controller = Robolectric.buildActivity(TestHostActivity::class.java).setup()
        val window = controller.get().window

        WindowSecurityHelper.applySecureFlag(null, secure = true)

        WindowSecurityHelper.applySecureFlag(window, secure = true)
        assertEquals(
            WindowManager.LayoutParams.FLAG_SECURE,
            window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        WindowSecurityHelper.applySecureFlag(window, secure = false)
        assertEquals(
            0,
            window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE,
        )

        controller.pause().stop().destroy()
    }

    class TestHostActivity : AppCompatActivity()
}
