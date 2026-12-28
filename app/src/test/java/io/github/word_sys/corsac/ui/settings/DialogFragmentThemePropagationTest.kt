// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.ui.bookmarks.BookmarksFragment
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.extensions.ExtensionPopupDialogFragment
import io.github.word_sys.corsac.ui.extensions.ExtensionsFragment
import io.github.word_sys.corsac.ui.history.HistoryFragment
import io.github.word_sys.corsac.ui.reader.ReaderAppearanceDialog
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class DialogFragmentThemePropagationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearPrefs()
        ExtensionsFragment.skipRuntimeSyncForTesting = true
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    @After
    fun tearDown() {
        ExtensionsFragment.skipRuntimeSyncForTesting = false
        clearPrefs()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    }

    private fun clearPrefs() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences("corsac_theme", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun fullScreenFragments(): List<Pair<String, () -> DialogFragment>> = listOf(
        ExtensionsFragment.TAG to { ExtensionsFragment.newInstance() },
        HistoryFragment.TAG to { HistoryFragment.newInstance() },
        TabTrayFragment.TAG to { TabTrayFragment.newInstance() },
        BookmarksFragment.TAG to { BookmarksFragment.newInstance() },
        DownloadsFragment.TAG to { DownloadsFragment.newInstance() },
    )

    @Suppress("DEPRECATION")
    private fun assertFullScreenPalette(
        palette: AppThemePalette,
        expectedStyleRes: Int,
        expectedBg: Int,
    ) {
        ThemeController.setAppThemePalette(context, palette)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            for ((tag, factory) in fullScreenFragments()) {
                val fragment = factory()
                fragment.showNow(activity.supportFragmentManager, tag)
                ShadowLooper.idleMainLooper()

                assertEquals("$tag theme style", expectedStyleRes, fragment.theme)
                val dialog = fragment.dialog
                assertNotNull("$tag dialog", dialog)
                val root = fragment.view
                assertNotNull("$tag root view", root)

                val dialogBg = ThemeController.resolveThemeColor(
                    dialog!!.context,
                    R.attr.corsacChromeBg,
                    R.color.chrome_bg,
                )
                val rootBgAttr = ThemeController.resolveThemeColor(
                    root!!.context,
                    R.attr.corsacChromeBg,
                    R.color.chrome_bg,
                )
                assertEquals("$tag dialog corsacChromeBg", expectedBg, dialogBg)
                assertEquals("$tag root corsacChromeBg", expectedBg, rootBgAttr)
                assertEquals(
                    "$tag root background ColorDrawable",
                    expectedBg,
                    (root.background as ColorDrawable).color,
                )
                assertEquals("$tag statusBarColor", expectedBg, dialog.window!!.statusBarColor)
                assertEquals("$tag navigationBarColor", expectedBg, dialog.window!!.navigationBarColor)

                fragment.dismissAllowingStateLoss()
                activity.supportFragmentManager.executePendingTransactions()
                ShadowLooper.idleMainLooper()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun allFiveFullScreenDialogFragmentsPropagateAmoledPalette() {
        assertFullScreenPalette(
            palette = AppThemePalette.AMOLED,
            expectedStyleRes = R.style.Theme_Corsac_Amoled,
            expectedBg = 0xFF000000.toInt(),
        )
    }

    @Test
    fun allFiveFullScreenDialogFragmentsPropagateClassicGrayPalette() {
        assertFullScreenPalette(
            palette = AppThemePalette.CLASSIC_GRAY,
            expectedStyleRes = R.style.Theme_Corsac_ClassicGray,
            expectedBg = 0xFFDCDCD8.toInt(),
        )
    }

    @Suppress("DEPRECATION")
    @Test
    fun bottomSheetAndAlertDialogFragmentsPropagateAmoledPalette() {
        ThemeController.setAppThemePalette(context, AppThemePalette.AMOLED)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val expectedBg = 0xFF000000.toInt()
            val expectedElevated = 0xFF0A0A0C.toInt()

            val readerDialog = ReaderAppearanceDialog.newInstance()
            readerDialog.showNow(activity.supportFragmentManager, ReaderAppearanceDialog.TAG)
            ShadowLooper.idleMainLooper()
            val readerWinDialog = readerDialog.dialog!!
            assertEquals(
                expectedBg,
                ThemeController.resolveThemeColor(readerWinDialog.context, R.attr.corsacChromeBg, R.color.chrome_bg),
            )
            assertEquals(
                expectedElevated,
                ThemeController.resolveThemeColor(
                    readerWinDialog.context,
                    R.attr.corsacChromeSurfaceElevated,
                    R.color.chrome_surface_elevated,
                ),
            )
            assertEquals(expectedElevated, readerWinDialog.window!!.navigationBarColor)
            readerDialog.dismissAllowingStateLoss()
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()

            val clearDialog = ClearDataDialogFragment()
            clearDialog.showNow(activity.supportFragmentManager, ClearDataDialogFragment.TAG)
            ShadowLooper.idleMainLooper()
            val clearWinDialog = clearDialog.dialog!!
            assertEquals(
                expectedBg,
                ThemeController.resolveThemeColor(clearWinDialog.context, R.attr.corsacChromeBg, R.color.chrome_bg),
            )
            assertEquals(
                expectedElevated,
                ThemeController.resolveThemeColor(
                    clearWinDialog.context,
                    R.attr.corsacChromeSurfaceElevated,
                    R.color.chrome_surface_elevated,
                ),
            )
            clearDialog.dismissAllowingStateLoss()
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()

            var capturedPopupDialog: Dialog? = null
            val cb = object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    savedInstanceState: Bundle?,
                ) {
                    if (f is ExtensionPopupDialogFragment) {
                        capturedPopupDialog = f.dialog
                    }
                }
            }
            activity.supportFragmentManager.registerFragmentLifecycleCallbacks(cb, false)
            val popupFragment = ExtensionPopupDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("extension_id", "test@corsac.local")
                    putString("title", "Test")
                }
            }
            popupFragment.showNow(activity.supportFragmentManager, ExtensionPopupDialogFragment.TAG)
            val popupDialog = capturedPopupDialog ?: popupFragment.dialog
            assertNotNull("ExtensionPopupDialogFragment dialog", popupDialog)
            assertEquals(
                expectedBg,
                ThemeController.resolveThemeColor(popupDialog!!.context, R.attr.corsacChromeBg, R.color.chrome_bg),
            )
            assertEquals(
                expectedElevated,
                ThemeController.resolveThemeColor(
                    popupDialog.context,
                    R.attr.corsacChromeSurfaceElevated,
                    R.color.chrome_surface_elevated,
                ),
            )
            activity.supportFragmentManager.unregisterFragmentLifecycleCallbacks(cb)
            ShadowLooper.idleMainLooper()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun themeControllerIsLightPaletteMapsAllPalettes() {
        assertTrue(ThemeController.isLightPalette(context, AppThemePalette.LIGHT))
        assertTrue(ThemeController.isLightPalette(context, AppThemePalette.CLASSIC_GRAY))
        assertFalse(ThemeController.isLightPalette(context, AppThemePalette.DARK))
        assertFalse(ThemeController.isLightPalette(context, AppThemePalette.AMOLED))
    }
}
