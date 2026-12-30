// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.LruCache
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.R

object CorsacDrawableFactory {
    private const val MAX_CACHE_ENTRIES = 64

    private data class SurfaceKey(
        val fillColor: Int,
        val strokeColor: Int,
        val strokeWidthPx: Int,
        val radiusPxBits: Int,
    )

    private val surfaceCache = LruCache<SurfaceKey, Drawable.ConstantState>(MAX_CACHE_ENTRIES)

    @Volatile
    internal var cacheHits: Int = 0

    fun clearCache() {
        synchronized(surfaceCache) {
            surfaceCache.evictAll()
            cacheHits = 0
        }
    }

    private fun defaultHairlinePx(context: Context): Int =
        context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)

    fun surface(
        context: Context,
        fillColor: Int,
        strokeColor: Int,
        shapeStyle: UiShapeStyle,
        slot: ShapeSlot = ShapeSlot.MEDIUM,
        strokeWidthPx: Int = defaultHairlinePx(context),
    ): GradientDrawable {
        val density = context.resources.displayMetrics.density
        val radiusPx = (shapeStyle.radiusDp(slot) * density).coerceAtLeast(0f)
        val normalizedStroke = strokeWidthPx.coerceAtLeast(0)
        val normalizedStrokeColor = if (normalizedStroke > 0) strokeColor else Color.TRANSPARENT
        val key = SurfaceKey(
            fillColor = fillColor,
            strokeColor = normalizedStrokeColor,
            strokeWidthPx = normalizedStroke,
            radiusPxBits = radiusPx.toBits(),
        )
        val cachedState = synchronized(surfaceCache) {
            surfaceCache.get(key)
        }
        if (cachedState != null) {
            cacheHits++
            return cachedState.newDrawable().mutate() as GradientDrawable
        }
        val created = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = radiusPx
            if (normalizedStroke > 0) {
                setStroke(normalizedStroke, normalizedStrokeColor)
            }
        }
        val state = created.constantState ?: return created
        synchronized(surfaceCache) {
            surfaceCache.put(key, state)
        }
        return state.newDrawable().mutate() as GradientDrawable
    }

    fun outlineStroke(
        context: Context,
        strokeColor: Int,
        shapeStyle: UiShapeStyle,
        slot: ShapeSlot = ShapeSlot.SMALL,
        strokeWidthPx: Int = defaultHairlinePx(context),
    ): GradientDrawable = surface(
        context = context,
        fillColor = Color.TRANSPARENT,
        strokeColor = strokeColor,
        shapeStyle = shapeStyle,
        slot = slot,
        strokeWidthPx = strokeWidthPx,
    )

    fun interactiveSurface(
        context: Context,
        fillColor: Int,
        strokeColor: Int,
        rippleColor: Int,
        shapeStyle: UiShapeStyle,
        slot: ShapeSlot = ShapeSlot.MEDIUM,
        strokeWidthPx: Int = defaultHairlinePx(context),
    ): Drawable {
        val content = surface(
            context = context,
            fillColor = fillColor,
            strokeColor = strokeColor,
            shapeStyle = shapeStyle,
            slot = slot,
            strokeWidthPx = strokeWidthPx,
        )
        val mask = surface(
            context = context,
            fillColor = Color.WHITE,
            strokeColor = Color.TRANSPARENT,
            shapeStyle = shapeStyle,
            slot = slot,
            strokeWidthPx = 0,
        )
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun switchThumb(
        context: Context,
        uncheckedColor: Int,
        checkedColor: Int,
        borderColor: Int,
        shapeStyle: UiShapeStyle,
        checkedBorderColor: Int = borderColor,
        borderWidthPx: Int = defaultHairlinePx(context),
    ): StateListDrawable {
        val density = context.resources.displayMetrics.density
        val sizePx = (18f * density).toInt().coerceAtLeast(12)
        val strokePx = borderWidthPx.coerceAtLeast(0)
        val checked = surface(context, checkedColor, checkedBorderColor, shapeStyle, ShapeSlot.SMALL, strokePx).apply {
            setSize(sizePx, sizePx)
        }
        val unchecked = surface(context, uncheckedColor, borderColor, shapeStyle, ShapeSlot.SMALL, strokePx).apply {
            setSize(sizePx, sizePx)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), checked)
            addState(intArrayOf(), unchecked)
        }
    }

    fun switchTrack(
        context: Context,
        uncheckedColor: Int,
        checkedColor: Int,
        borderColor: Int,
        shapeStyle: UiShapeStyle,
        borderWidthPx: Int = defaultHairlinePx(context),
    ): StateListDrawable {
        val hairline = defaultHairlinePx(context)
        val density = context.resources.displayMetrics.density
        val heightPx = (20f * density).toInt().coerceAtLeast(14)
        val widthPx = (38f * density).toInt().coerceAtLeast(28)
        val uncheckedStrokePx = borderWidthPx.coerceAtLeast(hairline)
        val checked = surface(context, checkedColor, checkedColor, shapeStyle, ShapeSlot.PILL, hairline).apply {
            setSize(widthPx, heightPx)
        }
        val unchecked = surface(context, uncheckedColor, borderColor, shapeStyle, ShapeSlot.PILL, uncheckedStrokePx).apply {
            setSize(widthPx, heightPx)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), checked)
            addState(intArrayOf(), unchecked)
        }
    }

    fun checkboxDrawable(
        context: Context,
        uncheckedBorderColor: Int,
        checkedFillColor: Int,
        checkedInnerColor: Int,
        shapeStyle: UiShapeStyle,
    ): StateListDrawable {
        val density = context.resources.displayMetrics.density
        val sizePx = (18f * density).toInt().coerceAtLeast(12)
        val strokePx = (2f * density).toInt().coerceAtLeast(1)
        val insetPx = (4f * density).toInt().coerceAtLeast(2)
        val outer = surface(context, checkedFillColor, checkedFillColor, shapeStyle, ShapeSlot.SMALL, 0).apply {
            setSize(sizePx, sizePx)
        }
        val inner = surface(context, checkedInnerColor, Color.TRANSPARENT, shapeStyle, ShapeSlot.SMALL, 0)
        val checked = LayerDrawable(arrayOf(outer, inner)).apply {
            setLayerInset(1, insetPx, insetPx, insetPx, insetPx)
        }
        val unchecked = outlineStroke(context, uncheckedBorderColor, shapeStyle, ShapeSlot.SMALL, strokePx).apply {
            setSize(sizePx, sizePx)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), checked)
            addState(intArrayOf(), unchecked)
        }
    }

    fun applyButtonCorners(
        button: MaterialButton,
        shapeStyle: UiShapeStyle,
        slot: ShapeSlot = ShapeSlot.SMALL,
    ) {
        val density = button.resources.displayMetrics.density
        button.cornerRadius = (shapeStyle.radiusDp(slot) * density).toInt().coerceAtLeast(0)
    }
}
