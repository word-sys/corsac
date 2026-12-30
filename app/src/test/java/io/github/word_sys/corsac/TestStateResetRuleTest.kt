// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.diagnostics.LocalCrashInspector
import io.github.word_sys.corsac.engine.GpuCompatibilityDetector
import io.github.word_sys.corsac.engine.MediaCodecCapabilities
import io.github.word_sys.corsac.engine.MediaCodecCapabilityDetector
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.ui.extensions.ExtensionsFragment
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class TestStateResetRuleTest {

    @Test
    fun resetAllClearsNightModeCachesPrefsAndStaticFlags() {
        val context: Context = RuntimeEnvironment.getApplication()

        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        ExtensionsFragment.skipRuntimeSyncForTesting = true

        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(ThemeController.KEY_APP_THEME, "nord")
            .commit()
        context.getSharedPreferences(ThemeController.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(ThemeController.LEGACY_KEY_THEME_MODE, "dark")
            .commit()
        context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("themes", "[{\"id\":\"custom\"}]")
            .commit()

        CorsacDrawableFactory.surface(context, 0xFF112233.toInt(), 0xFF445566.toInt(), UiShapeStyle.ROUNDED, ShapeSlot.SMALL)
        CorsacDrawableFactory.surface(context, 0xFF112233.toInt(), 0xFF445566.toInt(), UiShapeStyle.ROUNDED, ShapeSlot.SMALL)
        assertTrue(CorsacDrawableFactory.cacheHits > 0)

        GpuCompatibilityDetector.detectOrLoad(context, "test-fp") {
            Triple("Qualcomm", "Adreno (TM) 306", "OpenGL ES 3.0")
        }
        MediaCodecCapabilityDetector.detectOrLoad(context, "test-fp") {
            MediaCodecCapabilities(
                hasHardwareAv1Decoder = true,
                hardwareAv1DecoderName = "c2.qti.av1.decoder",
                probed = true,
            )
        }
        assertTrue(GpuCompatibilityDetector.getInMemoryCached("test-fp") != null)
        assertTrue(MediaCodecCapabilityDetector.getInMemoryCached("test-fp") != null)
        LocalCrashInspector.recordJvmException(context, "main", IllegalStateException("leak-test"))
        assertTrue(LocalCrashInspector.readJvmCrashEntries(context).isNotEmpty())

        TestStateResetRule.resetAll(context)

        assertEquals(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED, AppCompatDelegate.getDefaultNightMode())
        assertFalse(ExtensionsFragment.skipRuntimeSyncForTesting)
        assertEquals(0, CorsacDrawableFactory.cacheHits)
        assertNull(GpuCompatibilityDetector.getInMemoryCached("test-fp"))
        assertNull(MediaCodecCapabilityDetector.getInMemoryCached("test-fp"))
        assertTrue(LocalCrashInspector.readJvmCrashEntries(context).isEmpty())
        assertNull(
            PreferenceManager.getDefaultSharedPreferences(context)
                .getString(ThemeController.KEY_APP_THEME, null),
        )
        assertNull(
            context.getSharedPreferences(ThemeController.LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(ThemeController.LEGACY_KEY_THEME_MODE, null),
        )
        assertTrue(
            context.getSharedPreferences(ThemeStore.PREFS_NAME, Context.MODE_PRIVATE)
                .all.isEmpty(),
        )
    }
}
