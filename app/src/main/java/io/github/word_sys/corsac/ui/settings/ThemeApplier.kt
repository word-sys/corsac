// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.ImageViewCompat
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R

object ThemeApplier {

    fun applySystemBars(
        window: Window?,
        tokens: ResolvedThemeTokens,
        forceDarkBarColor: Int? = null,
    ) {
        val barColor = forceDarkBarColor ?: tokens.bg
        val lightBars = if (forceDarkBarColor != null) false else !tokens.isDark
        ThemeController.applySystemBars(window, barColor, lightBars)
    }

    fun applyFullScreenDialogChrome(
        dialog: Dialog?,
        root: View,
        tokens: ResolvedThemeTokens,
        forceDarkBarColor: Int? = null,
    ) {
        root.setBackgroundColor(forceDarkBarColor ?: tokens.bg)
        applySystemBars(dialog?.window, tokens, forceDarkBarColor)
    }

    fun applyHeaderBar(
        header: View?,
        title: TextView?,
        divider: View?,
        tokens: ResolvedThemeTokens,
        vararg icons: ImageView,
    ) {
        header?.setBackgroundColor(tokens.bg)
        title?.setTextColor(tokens.textPrimary)
        divider?.setBackgroundColor(tokens.divider)
        val iconTint = ColorStateList.valueOf(tokens.textPrimary)
        icons.forEach { ImageViewCompat.setImageTintList(it, iconTint) }
    }

    fun applySearchBar(
        container: View?,
        input: EditText,
        clearIcon: ImageView?,
        tokens: ResolvedThemeTokens,
    ) {
        val density = input.resources.displayMetrics.density
        container?.setBackgroundColor(tokens.bg)
        input.background = CorsacDrawableFactory.surface(
            context = input.context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = tokens.strokeWidthPx(density),
        )
        input.setTextColor(tokens.textPrimary)
        input.setHintTextColor(tokens.textSecondary)
        if (clearIcon != null) {
            ImageViewCompat.setImageTintList(clearIcon, ColorStateList.valueOf(tokens.textPrimary))
        }
    }

    fun applyCardSurface(
        view: View,
        tokens: ResolvedThemeTokens,
        elevated: Boolean = false,
        slot: ShapeSlot = ShapeSlot.MEDIUM,
    ) {
        val density = view.resources.displayMetrics.density
        val fill = if (elevated) tokens.surfaceElevated else tokens.surface
        view.background = CorsacDrawableFactory.surface(
            context = view.context,
            fillColor = fill,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = slot,
            strokeWidthPx = tokens.strokeWidthPx(density),
        )
        view.clipToOutline = tokens.shapeStyle != UiShapeStyle.SHARP
    }

    fun applyPopupSurface(
        context: Context,
        root: View,
        popup: PopupWindow,
        tokens: ResolvedThemeTokens,
    ) {
        val density = context.resources.displayMetrics.density
        val hairlinePx = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
        val bg = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surfaceElevated,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.MEDIUM,
            strokeWidthPx = tokens.strokeWidthPx(density).coerceAtLeast(hairlinePx),
        )
        root.background = bg
        root.clipToOutline = tokens.shapeStyle != UiShapeStyle.SHARP
        popup.elevation = 0f
        popup.setBackgroundDrawable(bg)
    }

    fun applyDialogChrome(
        dialog: Dialog?,
        context: Context,
        tokens: ResolvedThemeTokens = ThemeController.activeTokens(context),
    ) {
        val dlg = dialog ?: return
        val density = context.resources.displayMetrics.density
        val bg = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surfaceElevated,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.MEDIUM,
            strokeWidthPx = tokens.strokeWidthPx(density),
        )
        val targetWidth = resolveDialogTargetWidthPx(
            maxWidthPx = context.resources.getDimensionPixelSize(R.dimen.dialog_max_width),
            screenWidthPx = context.resources.displayMetrics.widthPixels,
        )
        dlg.window?.apply {
            setBackgroundDrawable(bg)
            setElevation(0f)
        }
        val applyWindowWidth = {
            if (targetWidth != null) {
                dlg.window?.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        if (dlg is AlertDialog) {
            val applyButtons = {
                val accent = tokens.accent
                dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(accent)
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(accent)
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(accent)
            }
            if (dlg.isShowing) {
                applyButtons()
                applyWindowWidth()
            } else {
                dlg.setOnShowListener {
                    applyButtons()
                    applyWindowWidth()
                }
            }
        } else {
            applyWindowWidth()
        }
    }

    internal fun resolveDialogTargetWidthPx(maxWidthPx: Int, screenWidthPx: Int): Int? {
        if (maxWidthPx <= 0 || screenWidthPx <= 0) return null
        return minOf(maxWidthPx, (screenWidthPx * 0.90f).toInt())
    }

    fun applyButtonStyle(
        button: MaterialButton,
        tokens: ResolvedThemeTokens,
        primary: Boolean,
    ) {
        val density = button.resources.displayMetrics.density
        if (primary) {
            button.backgroundTintList = ColorStateList.valueOf(tokens.accent)
            button.setTextColor(tokens.onAccent)
            button.strokeWidth = 0
            button.strokeColor = ColorStateList.valueOf(Color.TRANSPARENT)
        } else {
            button.backgroundTintList = ColorStateList.valueOf(tokens.surfaceElevated)
            button.setTextColor(tokens.textPrimary)
            button.strokeWidth = tokens.strokeWidthPx(density)
            button.strokeColor = ColorStateList.valueOf(tokens.divider)
        }
        button.rippleColor = ColorStateList.valueOf(tokens.touchHighlight)
        CorsacDrawableFactory.applyButtonCorners(button, tokens.shapeStyle, ShapeSlot.SMALL)
    }
}
