// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

enum class ShapeSlot {
    SMALL,
    MEDIUM,
    PILL,
}

enum class UiShapeStyle(
    val prefValue: String,
    val smallRadiusDp: Float,
    val mediumRadiusDp: Float,
    val pillRadiusDp: Float,
) {
    SHARP("sharp", 0f, 0f, 0f),
    SUBTLE("subtle", 4f, 4f, 4f),
    ROUNDED("rounded", 8f, 10f, 10f),
    PILL("pill", 10f, 12f, 18f),
    ;

    fun radiusDp(slot: ShapeSlot): Float = when (slot) {
        ShapeSlot.SMALL -> smallRadiusDp
        ShapeSlot.MEDIUM -> mediumRadiusDp
        ShapeSlot.PILL -> pillRadiusDp
    }

    companion object {
        fun fromPrefValue(value: String?): UiShapeStyle =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: SHARP
    }
}

enum class ToolbarDensity(
    val prefValue: String,
    val toolbarHeightDp: Int,
    val urlBarHeightDp: Int,
) {
    COMPACT("compact", 46, 32),
    STANDARD("standard", 52, 36),
    COMFORTABLE("comfortable", 58, 40),
    ;

    companion object {
        fun fromPrefValue(value: String?): ToolbarDensity =
            values().firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: STANDARD
    }
}

data class UiSurfaceStyle(
    val shapeStyle: UiShapeStyle = UiShapeStyle.SHARP,
    val toolbarDensity: ToolbarDensity = ToolbarDensity.STANDARD,
    val showBorders: Boolean = true,
) {
    fun radiusPx(slot: ShapeSlot, density: Float): Float = shapeStyle.radiusDp(slot) * density

    fun strokeWidthPx(density: Float): Int =
        if (showBorders) (1f * density).toInt().coerceAtLeast(1) else 0
}
