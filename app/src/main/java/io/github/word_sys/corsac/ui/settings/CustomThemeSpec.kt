// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import io.github.word_sys.corsac.R
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

data class ContrastAuditResult(
    val textOnBgRatio: Double,
    val textOnSurfaceRatio: Double,
    val textOnElevatedRatio: Double,
    val secondaryOnBgRatio: Double,
    val onAccentRatio: Double,
    val hasLowContrastWarning: Boolean,
)

data class CustomThemeSpec(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val divider: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val onAccent: Int,
    val touchHighlight: Int,
    val shapeStyle: UiShapeStyle = UiShapeStyle.SHARP,
    val toolbarDensity: ToolbarDensity = ToolbarDensity.STANDARD,
    val showBorders: Boolean = true,
    val privateAccent: Int? = null,
) {
    fun toSurfaceStyle(): UiSurfaceStyle = UiSurfaceStyle(
        shapeStyle = shapeStyle,
        toolbarDensity = toolbarDensity,
        showBorders = showBorders,
    )

    fun auditContrast(): ContrastAuditResult {
        val textOnBg = contrastRatio(textPrimary, bg)
        val textOnSurface = contrastRatio(textPrimary, surface)
        val textOnElevated = contrastRatio(textPrimary, surfaceElevated)
        val secondaryOnBg = contrastRatio(textSecondary, bg)
        val onAccentRatio = contrastRatio(onAccent, accent)
        val hasWarning = textOnBg < MIN_AA_CONTRAST ||
            textOnSurface < MIN_AA_CONTRAST ||
            onAccentRatio < MIN_AA_CONTRAST
        return ContrastAuditResult(
            textOnBgRatio = textOnBg,
            textOnSurfaceRatio = textOnSurface,
            textOnElevatedRatio = textOnElevated,
            secondaryOnBgRatio = secondaryOnBg,
            onAccentRatio = onAccentRatio,
            hasLowContrastWarning = hasWarning,
        )
    }

    fun autoFixOnAccent(): CustomThemeSpec =
        if (contrastRatio(onAccent, accent) < MIN_AA_CONTRAST) {
            copy(onAccent = bestOnColor(accent))
        } else {
            this
        }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isDark", isDark)
        put("bg", formatHexRgb(bg))
        put("surface", formatHexRgb(surface))
        put("surfaceElevated", formatHexRgb(surfaceElevated))
        put("divider", formatHexRgb(divider))
        put("textPrimary", formatHexRgb(textPrimary))
        put("textSecondary", formatHexRgb(textSecondary))
        put("accent", formatHexRgb(accent))
        put("onAccent", formatHexRgb(onAccent))
        put("touchHighlight", formatHexArgb(touchHighlight))
        put("shapeStyle", shapeStyle.prefValue)
        put("toolbarDensity", toolbarDensity.prefValue)
        put("showBorders", showBorders)
        if (privateAccent != null) {
            put("privateAccent", formatHexRgb(privateAccent))
        }
    }

    companion object {
        const val MIN_AA_CONTRAST = 4.5
        const val MAX_NAME_LENGTH = 40
        const val MAX_ID_LENGTH = 64
        const val CUSTOM_THEME_PREF_PREFIX = "custom:"
        private const val HEX_PREFIX = "#"
        private const val OPAQUE_ALPHA = 0xFF
        private const val RGB_MASK = 0x00FFFFFF
        private const val ALPHA_MASK = 0xFF000000.toInt()
        private const val DARK_TOUCH_ALPHA = 46
        private const val LIGHT_TOUCH_ALPHA = 38
        private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9._-]+$")
        private val HEX_6_REGEX = Regex("^[0-9a-fA-F]{6}$")
        private val HEX_8_REGEX = Regex("^[0-9a-fA-F]{8}$")

        fun newId(): String = "custom-${UUID.randomUUID()}"

        fun isValidId(id: String?): Boolean {
            if (id.isNullOrBlank()) return false
            return id.length <= MAX_ID_LENGTH && VALID_ID_REGEX.matches(id)
        }

        fun formatHexRgb(color: Int): String =
            HEX_PREFIX + String.format(Locale.US, "%06X", color and RGB_MASK)

        fun formatHexArgb(color: Int): String {
            val alpha = Color.alpha(color)
            return if (alpha == OPAQUE_ALPHA) {
                formatHexRgb(color)
            } else {
                HEX_PREFIX + String.format(Locale.US, "%08X", color)
            }
        }

        fun parseHexColor(raw: String?, allowAlpha: Boolean = false): Int? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val body = if (trimmed.startsWith(HEX_PREFIX)) trimmed.substring(1) else trimmed
            return when {
                HEX_6_REGEX.matches(body) -> {
                    val rgb = body.toLong(16).toInt()
                    ALPHA_MASK or rgb
                }
                allowAlpha && HEX_8_REGEX.matches(body) -> {
                    body.toLong(16).toInt()
                }
                else -> null
            }
        }

        fun contrastRatio(foreground: Int, background: Int): Double {
            val opaqueBg = if (Color.alpha(background) < OPAQUE_ALPHA) {
                ColorUtils.setAlphaComponent(background, OPAQUE_ALPHA)
            } else {
                background
            }
            val effectiveFg = if (Color.alpha(foreground) < OPAQUE_ALPHA) {
                ColorUtils.compositeColors(foreground, opaqueBg)
            } else {
                foreground
            }
            return ColorUtils.calculateContrast(effectiveFg, opaqueBg)
        }

        fun bestOnColor(
            background: Int,
            lightCandidate: Int = Color.WHITE,
            darkCandidate: Int = Color.BLACK,
        ): Int {
            val lightRatio = contrastRatio(lightCandidate, background)
            val darkRatio = contrastRatio(darkCandidate, background)
            return if (lightRatio >= darkRatio) lightCandidate else darkCandidate
        }

        fun defaultTouchHighlight(isDark: Boolean, textPrimary: Int): Int =
            ColorUtils.setAlphaComponent(
                textPrimary,
                if (isDark) DARK_TOUCH_ALPHA else LIGHT_TOUCH_ALPHA,
            )

        fun fromJsonObject(obj: JSONObject, fallbackId: String? = null): CustomThemeSpec? {
            val rawId = obj.optString("id").trim().ifEmpty { fallbackId.orEmpty().trim() }
            if (!isValidId(rawId)) return null
            val name = obj.optString("name").trim()
            if (name.isEmpty() || name.length > MAX_NAME_LENGTH) return null
            if (!obj.has("isDark")) return null
            val isDark = obj.optBoolean("isDark")

            val bg = parseHexColor(obj.optString("bg", ""), allowAlpha = false) ?: return null
            val surface = parseHexColor(obj.optString("surface", ""), allowAlpha = false) ?: return null
            val surfaceElevated = parseHexColor(obj.optString("surfaceElevated", ""), allowAlpha = false)
                ?: return null
            val divider = parseHexColor(obj.optString("divider", ""), allowAlpha = false) ?: return null
            val textPrimary = parseHexColor(obj.optString("textPrimary", ""), allowAlpha = false)
                ?: return null
            val textSecondary = parseHexColor(obj.optString("textSecondary", ""), allowAlpha = false)
                ?: return null
            val accent = parseHexColor(obj.optString("accent", ""), allowAlpha = false) ?: return null
            val onAccent = parseHexColor(obj.optString("onAccent", ""), allowAlpha = false) ?: return null

            val touchHighlight = if (obj.has("touchHighlight") && !obj.isNull("touchHighlight")) {
                parseHexColor(obj.optString("touchHighlight", ""), allowAlpha = true) ?: return null
            } else {
                defaultTouchHighlight(isDark, textPrimary)
            }

            val privateAccent = if (obj.has("privateAccent") && !obj.isNull("privateAccent")) {
                val rawPrivate = obj.optString("privateAccent", "")
                if (rawPrivate.isBlank()) {
                    null
                } else {
                    parseHexColor(rawPrivate, allowAlpha = false) ?: return null
                }
            } else {
                null
            }

            val shapeStyle = UiShapeStyle.fromPrefValue(obj.optString("shapeStyle", null))
            val toolbarDensity = ToolbarDensity.fromPrefValue(obj.optString("toolbarDensity", null))
            val showBorders = if (obj.has("showBorders")) obj.optBoolean("showBorders", true) else true

            return CustomThemeSpec(
                id = rawId,
                name = name,
                isDark = isDark,
                bg = bg,
                surface = surface,
                surfaceElevated = surfaceElevated,
                divider = divider,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onAccent = onAccent,
                touchHighlight = touchHighlight,
                shapeStyle = shapeStyle,
                toolbarDensity = toolbarDensity,
                showBorders = showBorders,
                privateAccent = privateAccent,
            )
        }

        fun fromBuiltInPalette(
            context: Context,
            palette: AppThemePalette,
            name: String,
            id: String = newId(),
            surfaceStyle: UiSurfaceStyle = ThemeController.getUiSurfaceStyle(context),
        ): CustomThemeSpec {
            val isDark = !ThemeController.isLightPalette(context, palette)
            val config = Configuration(context.resources.configuration).apply {
                val nightFlag = if (isDark) {
                    Configuration.UI_MODE_NIGHT_YES
                } else {
                    Configuration.UI_MODE_NIGHT_NO
                }
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightFlag
            }
            val themed = ContextThemeWrapper(
                context.createConfigurationContext(config),
                ThemeController.themeStyleRes(palette),
            )
            val sanitizedName = name.trim().ifEmpty {
                context.getString(ThemeController.paletteLabelRes(palette))
            }.take(MAX_NAME_LENGTH)
            return CustomThemeSpec(
                id = id,
                name = sanitizedName,
                isDark = isDark,
                bg = ThemeController.resolveThemeColor(themed, R.attr.corsacChromeBg, R.color.chrome_bg),
                surface = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeSurface,
                    R.color.chrome_surface,
                ),
                surfaceElevated = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeSurfaceElevated,
                    R.color.chrome_surface_elevated,
                ),
                divider = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeDivider,
                    R.color.chrome_divider,
                ),
                textPrimary = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTextPrimary,
                    R.color.chrome_text_primary,
                ),
                textSecondary = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTextSecondary,
                    R.color.chrome_text_secondary,
                ),
                accent = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeAccent,
                    R.color.chrome_accent,
                ),
                onAccent = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeOnAccent,
                    R.color.chrome_on_accent,
                ),
                touchHighlight = ThemeController.resolveThemeColor(
                    themed,
                    R.attr.corsacChromeTouchHighlight,
                    R.color.chrome_touch_highlight,
                ),
                shapeStyle = surfaceStyle.shapeStyle,
                toolbarDensity = surfaceStyle.toolbarDensity,
                showBorders = surfaceStyle.showBorders,
            )
        }
    }
}
