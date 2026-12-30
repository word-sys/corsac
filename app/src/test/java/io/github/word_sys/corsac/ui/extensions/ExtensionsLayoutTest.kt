// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.ui.settings.AppThemePalette
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import io.github.word_sys.corsac.ui.settings.ThemeController
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ExtensionsLayoutTest {
    @get:Rule
    val stateResetRule = TestStateResetRule(skipExtensionsRuntimeSync = true)

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun bottomBarButtonsHaveIdenticalMeasuredHeightAndZeroVerticalInsets() {
        for (palette in listOf(AppThemePalette.AMOLED, AppThemePalette.LIGHT)) {
            ThemeController.setAppThemePalette(context, palette)
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            try {
                val fragment = ExtensionsFragment.newInstance()
                fragment.showNow(activity.supportFragmentManager, ExtensionsFragment.TAG)
                ShadowLooper.idleMainLooper()

                val root = fragment.view!!
                val density = root.resources.displayMetrics.density
                val widthPx = (360f * density).roundToInt()
                val heightPx = (640f * density).roundToInt()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, widthPx, heightPx)

                val installBtn = root.findViewById<View>(R.id.extensions_btn_install_local)
                val browseBtn = root.findViewById<View>(R.id.extensions_btn_browse_amo)
                assertTrue("$palette installBtn is MaterialButton", installBtn is MaterialButton)
                assertTrue("$palette browseBtn is MaterialButton", browseBtn is MaterialButton)

                val installMat = installBtn as MaterialButton
                val browseMat = browseBtn as MaterialButton
                assertEquals("$palette install insetTop", 0, installMat.insetTop)
                assertEquals("$palette install insetBottom", 0, installMat.insetBottom)
                assertEquals("$palette browse insetTop", 0, browseMat.insetTop)
                assertEquals("$palette browse insetBottom", 0, browseMat.insetBottom)

                val expectedMinTouchPx = root.resources.getDimensionPixelSize(R.dimen.touch_target_min)
                assertEquals("$palette bottom bar button heights match", browseMat.measuredHeight, installMat.measuredHeight)
                assertTrue("$palette bottom bar height >= touch_target_min", installMat.measuredHeight >= expectedMinTouchPx)
                assertEquals("$palette bottom bar button widths match", browseMat.measuredWidth, installMat.measuredWidth)

                fragment.dismissAllowingStateLoss()
                activity.supportFragmentManager.executePendingTransactions()
                ShadowLooper.idleMainLooper()
            } finally {
                TestStateResetRule.finishActivity(controller)
            }
        }
    }

    @Test
    fun extensionItemRowActionButtonsHaveUniformHeightAndSquareIconBox() {
        for (palette in listOf(AppThemePalette.AMOLED, AppThemePalette.CLASSIC_GRAY)) {
            ThemeController.setAppThemePalette(context, palette)
            val themedContext = ThemeController.wrapWithActiveTheme(context)
            val row = LayoutInflater.from(themedContext).inflate(R.layout.item_extension, null, false)
            val density = themedContext.resources.displayMetrics.density
            val widthPx = (360f * density).roundToInt()
            row.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            row.layout(0, 0, widthPx, row.measuredHeight)

            val optionsBtn = row.findViewById<TextView>(R.id.ext_item_btn_options)
            val updateBtn = row.findViewById<TextView>(R.id.ext_item_btn_update)
            val uninstallBtn = row.findViewById<TextView>(R.id.ext_item_btn_uninstall)
            val icon = row.findViewById<ImageView>(R.id.ext_item_icon)

            val expectedRowActionPx = themedContext.resources.getDimensionPixelSize(R.dimen.extension_row_action_height)
            val expectedIconPx = themedContext.resources.getDimensionPixelSize(R.dimen.extension_icon_size)

            assertEquals("$palette options vs update height", optionsBtn.measuredHeight, updateBtn.measuredHeight)
            assertEquals("$palette update vs uninstall height", updateBtn.measuredHeight, uninstallBtn.measuredHeight)
            assertTrue("$palette row action height >= 40dp", optionsBtn.measuredHeight >= expectedRowActionPx)
            assertEquals("$palette icon box square", icon.measuredWidth, icon.measuredHeight)
            assertEquals("$palette icon box size", expectedIconPx, icon.measuredWidth)
        }
    }

    @Test
    @Config(sdk = [23], qualifiers = "w360dp-h640dp-xxxhdpi")
    fun bottomBarBrowseAddonsLabelDoesNotEllipsizeAt640DpiNote4Width() {
        ThemeController.setAppThemePalette(context, AppThemePalette.DARK)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        try {
            val fragment = ExtensionsFragment.newInstance()
            fragment.showNow(activity.supportFragmentManager, ExtensionsFragment.TAG)
            ShadowLooper.idleMainLooper()

            val root = fragment.view!!
            val density = root.resources.displayMetrics.density
            val widthPx = (360f * density).roundToInt()
            val heightPx = (640f * density).roundToInt()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, widthPx, heightPx)

            val installMat = root.findViewById<MaterialButton>(R.id.extensions_btn_install_local)
            val browseMat = root.findViewById<MaterialButton>(R.id.extensions_btn_browse_amo)

            assertEquals("Browse Add-ons", browseMat.text.toString())
            assertEquals(browseMat.measuredHeight, installMat.measuredHeight)
            assertEquals(browseMat.measuredWidth, installMat.measuredWidth)

            val renderedLabel = browseMat.text.toString().uppercase()
            val requiredTextPx = browseMat.paint.measureText(renderedLabel)
            val availableInnerPx = browseMat.measuredWidth - browseMat.compoundPaddingLeft - browseMat.compoundPaddingRight
            assertTrue(
                "Expected '$renderedLabel' (${requiredTextPx}px) to fit inside ${availableInnerPx}px at 360dp/640dpi",
                requiredTextPx <= availableInnerPx,
            )

            fragment.dismissAllowingStateLoss()
            activity.supportFragmentManager.executePendingTransactions()
            ShadowLooper.idleMainLooper()
        } finally {
            TestStateResetRule.finishActivity(controller)
        }
    }
}
