// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.diagnostics.LocalCrashInspector
import io.github.word_sys.corsac.engine.GpuCompatibilityDetector
import io.github.word_sys.corsac.engine.MediaCodecCapabilityDetector
import io.github.word_sys.corsac.storage.ContainerStore
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.ThemeStore
import io.github.word_sys.corsac.storage.TopSitesStore
import io.github.word_sys.corsac.tabs.SessionRestoreGuard
import io.github.word_sys.corsac.ui.extensions.ExtensionsFragment
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ThemeController
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper

class TestStateResetRule(
    private val skipExtensionsRuntimeSync: Boolean = false,
) : TestRule {
    override fun apply(base: Statement, description: Description): Statement =
        object : Statement() {
            override fun evaluate() {
                resetBefore()
                try {
                    base.evaluate()
                } finally {
                    resetAfter()
                }
            }
        }

    private fun resetBefore() {
        resetAll(RuntimeEnvironment.getApplication())
        if (skipExtensionsRuntimeSync) {
            ExtensionsFragment.skipRuntimeSyncForTesting = true
        }
    }

    private fun resetAfter() {
        runCatching { resetAll(RuntimeEnvironment.getApplication()) }
    }

    companion object {
        private const val GPU_CACHE_PREFS = "corsac_gpu_compat_cache"
        private const val MEDIA_CODEC_CACHE_PREFS = "corsac_media_codec_cache"

        private val NAMED_PREFS = listOf(
            ThemeController.LEGACY_PREFS_NAME,
            ThemeStore.PREFS_NAME,
            ContainerStore.PREFS_NAME,
            TopSitesStore.PREFS_NAME,
            SearchEngineStore.PREFS_NAME,
            SessionRestoreGuard.PREFS_NAME,
            LocalCrashInspector.PREFS_NAME,
            GPU_CACHE_PREFS,
            MEDIA_CODEC_CACHE_PREFS,
        )

        fun resetAll(context: Context) {
            runCatching { ShadowLooper.idleMainLooper() }
            resetAppCompatDefaultNightMode()
            CorsacDrawableFactory.clearCache()
            ThemeController.resetCacheForTesting()
            (context.applicationContext as? CorsacApplication)?.themeStore?.invalidateCache()
            GpuCompatibilityDetector.resetCacheForTesting()
            MediaCodecCapabilityDetector.resetCacheForTesting()
            LocalCrashInspector.clear(context)
            ExtensionsFragment.skipRuntimeSyncForTesting = false

            PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
            for (prefsName in NAMED_PREFS) {
                context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
            }
            ThemeController.resetCacheForTesting()
            (context.applicationContext as? CorsacApplication)?.themeStore?.invalidateCache()
            runCatching { ShadowLooper.idleMainLooper() }
        }

        private fun resetAppCompatDefaultNightMode() {
            // AppCompatDelegate.setDefaultNightMode() ignores MODE_NIGHT_UNSPECIFIED; reset the
            // static field directly so each test starts from the exact fresh-process default (-100).
            val resetViaField = runCatching {
                val field = AppCompatDelegate::class.java.getDeclaredField("sDefaultNightMode")
                field.isAccessible = true
                field.setInt(null, AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
            }.isSuccess
            if (!resetViaField) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }

        fun waitForMainLooperCondition(
            timeoutMs: Long = 2_000L,
            condition: () -> Boolean,
        ) {
            val deadlineNs = System.nanoTime() + timeoutMs * 1_000_000L
            while (System.nanoTime() < deadlineNs) {
                ShadowLooper.idleMainLooper()
                if (condition()) return
                Thread.sleep(10L)
            }
            ShadowLooper.idleMainLooper()
        }

        fun finishActivity(controller: ActivityController<*>) {
            runCatching { controller.pause().stop().destroy() }
            runCatching { ShadowLooper.idleMainLooper() }
        }
    }
}
