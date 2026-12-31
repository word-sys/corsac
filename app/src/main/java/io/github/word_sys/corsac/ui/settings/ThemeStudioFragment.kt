// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogThemeColorPickerBinding
import io.github.word_sys.corsac.databinding.FragmentThemeStudioBinding
import io.github.word_sys.corsac.databinding.ItemThemeSwatchBinding
import io.github.word_sys.corsac.storage.ThemeStore
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.roundToInt

class ThemeStudioFragment :
    Fragment(),
    SettingsTitleProvider {

    private enum class TokenField(val labelRes: Int) {
        BG(R.string.theme_token_bg),
        SURFACE(R.string.theme_token_surface),
        ACCENT(R.string.theme_token_accent),
        TEXT(R.string.theme_token_text),
        DIVIDER(R.string.theme_token_divider),
    }

    private var _binding: FragmentThemeStudioBinding? = null
    private val binding get() = _binding!!

    private lateinit var themeStore: ThemeStore
    private lateinit var draft: CustomThemeSpec
    private var selectedBuiltInPalette: AppThemePalette? = null
    private var selectedCustomThemeId: String? = null
    private var colorsModified: Boolean = false
    private var updatingUi: Boolean = false

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(JSON_MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            handleExportUri(uri)
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            handleImportUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val context = requireContext()
        themeStore = (context.applicationContext as? CorsacApplication)?.themeStore
            ?: ThemeStore(context)
        initDraftFromActiveTheme(context)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentThemeStudioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        bindControls()
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
    }

    override fun onDestroyView() {
        val host = activity as? SettingsActivity
        if (host != null && !host.isFinishing && !host.isDestroyed) {
            host.applyChromeTokens(ThemeController.activeTokens(host))
        }
        _binding = null
        super.onDestroyView()
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.pref_theme_studio_title)

    private fun initDraftFromActiveTheme(context: Context) {
        val activeCustom = ThemeController.getActiveCustomTheme(context)
        val surfaceStyle = ThemeController.getUiSurfaceStyle(context)
        if (activeCustom != null) {
            selectedCustomThemeId = activeCustom.id
            selectedBuiltInPalette = null
            draft = activeCustom.copy(
                shapeStyle = surfaceStyle.shapeStyle,
                toolbarDensity = surfaceStyle.toolbarDensity,
                showBorders = surfaceStyle.showBorders,
            )
        } else {
            val activePalette = ThemeController.getAppThemePalette(context)
            selectedBuiltInPalette = activePalette
            selectedCustomThemeId = null
            draft = CustomThemeSpec.fromBuiltInPalette(
                context = context,
                palette = activePalette,
                name = context.getString(ThemeController.paletteLabelRes(activePalette)),
                id = CustomThemeSpec.newId(),
                surfaceStyle = surfaceStyle,
            )
        }
        colorsModified = false
    }

    private fun bindControls() {
        val b = binding

        b.themeShapeSharp.setOnClickListener { setShapeStyle(UiShapeStyle.SHARP) }
        b.themeShapeSubtle.setOnClickListener { setShapeStyle(UiShapeStyle.SUBTLE) }
        b.themeShapeRounded.setOnClickListener { setShapeStyle(UiShapeStyle.ROUNDED) }
        b.themeShapePill.setOnClickListener { setShapeStyle(UiShapeStyle.PILL) }

        b.themeDensityCompact.setOnClickListener { setToolbarDensity(ToolbarDensity.COMPACT) }
        b.themeDensityStandard.setOnClickListener { setToolbarDensity(ToolbarDensity.STANDARD) }
        b.themeDensityComfortable.setOnClickListener { setToolbarDensity(ToolbarDensity.COMFORTABLE) }

        b.themeStudioBordersSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (updatingUi) return@setOnCheckedChangeListener
            draft = draft.copy(showBorders = isChecked)
            renderPreview()
        }

        b.themeStudioDarkSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (updatingUi) return@setOnCheckedChangeListener
            draft = draft.copy(
                isDark = isChecked,
                touchHighlight = CustomThemeSpec.defaultTouchHighlight(isChecked, draft.textPrimary),
            )
            colorsModified = true
            renderPreview()
        }

        b.themeStudioNameInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (updatingUi) return
                    val updatedName = s?.toString().orEmpty()
                    draft = draft.copy(name = updatedName)
                }
            },
        )

        b.themeTokenBg.setOnClickListener { openColorPicker(TokenField.BG) }
        b.themeTokenSurface.setOnClickListener { openColorPicker(TokenField.SURFACE) }
        b.themeTokenAccent.setOnClickListener { openColorPicker(TokenField.ACCENT) }
        b.themeTokenText.setOnClickListener { openColorPicker(TokenField.TEXT) }
        b.themeTokenDivider.setOnClickListener { openColorPicker(TokenField.DIVIDER) }

        b.themeBtnApply.setOnClickListener { onApplyClicked() }
        b.themeBtnSave.setOnClickListener { onSaveClicked() }
        b.themeBtnDuplicate.setOnClickListener { onDuplicateClicked() }
        b.themeBtnDelete.setOnClickListener { onDeleteClicked() }
        b.themeBtnReset.setOnClickListener { onResetClicked() }
        b.themeBtnExport.setOnClickListener { onExportClicked() }
        b.themeBtnImport.setOnClickListener { onImportClicked() }
    }

    private fun setShapeStyle(shape: UiShapeStyle) {
        draft = draft.copy(shapeStyle = shape)
        renderPreview()
    }

    private fun setToolbarDensity(density: ToolbarDensity) {
        draft = draft.copy(toolbarDensity = density)
        renderPreview()
    }

    private fun syncInputsFromDraft() {
        val b = _binding ?: return
        updatingUi = true
        try {
            b.themeStudioNameInput.setText(draft.name)
            b.themeStudioNameInput.setSelection(draft.name.length.coerceAtLeast(0))
            b.themeStudioDarkSwitch.isChecked = draft.isDark
            b.themeStudioBordersSwitch.isChecked = draft.showBorders
            b.themeBtnDelete.isEnabled = selectedCustomThemeId != null
            b.themeBtnDelete.alpha = if (selectedCustomThemeId != null) 1f else DISABLED_ALPHA
        } finally {
            updatingUi = false
        }
    }

    private fun draftTokens(): ResolvedThemeTokens = ResolvedThemeTokens(
        isCustom = selectedCustomThemeId != null || colorsModified,
        customThemeId = selectedCustomThemeId,
        isDark = draft.isDark,
        bg = draft.bg,
        surface = draft.surface,
        surfaceElevated = draft.surfaceElevated,
        divider = draft.divider,
        textPrimary = draft.textPrimary,
        textSecondary = draft.textSecondary,
        accent = draft.accent,
        onAccent = draft.onAccent,
        touchHighlight = draft.touchHighlight,
        privateAccent = draft.privateAccent,
        surfaceStyle = draft.toSurfaceStyle(),
    )

    private fun renderSwatches() {
        val b = _binding ?: return
        val context = b.root.context
        val inflater = LayoutInflater.from(context)
        val container = b.themeStudioSwatchContainer
        container.removeAllViews()

        val activeCustomId = ThemeController.getActiveCustomThemeId(context)
        val activeBuiltIn = if (activeCustomId == null) ThemeController.getAppThemePalette(context) else null
        val previewTokens = draftTokens()
        val density = resources.displayMetrics.density

        AppThemePalette.values().forEach { palette ->
            val spec = CustomThemeSpec.fromBuiltInPalette(
                context = context,
                palette = palette,
                name = context.getString(ThemeController.paletteLabelRes(palette)),
                id = "builtin-${palette.prefValue}",
                surfaceStyle = draft.toSurfaceStyle(),
            )
            val isSelected = selectedCustomThemeId == null && selectedBuiltInPalette == palette
            val isActive = activeCustomId == null && activeBuiltIn == palette
            val itemBinding = ItemThemeSwatchBinding.inflate(inflater, container, false)
            bindSwatchItem(
                itemBinding = itemBinding,
                spec = spec,
                isSelected = isSelected,
                badgeText = if (isActive) getString(R.string.theme_studio_badge_active) else null,
                previewTokens = previewTokens,
                density = density,
                onClick = { selectBuiltInPalette(palette) },
            )
            container.addView(itemBinding.root)
        }

        themeStore.getAll().forEach { custom ->
            val isSelected = selectedCustomThemeId == custom.id
            val isActive = activeCustomId == custom.id
            val itemBinding = ItemThemeSwatchBinding.inflate(inflater, container, false)
            bindSwatchItem(
                itemBinding = itemBinding,
                spec = custom,
                isSelected = isSelected,
                badgeText = when {
                    isActive -> getString(R.string.theme_studio_badge_active)
                    else -> getString(R.string.theme_studio_badge_custom)
                },
                previewTokens = previewTokens,
                density = density,
                onClick = { selectCustomTheme(custom) },
            )
            container.addView(itemBinding.root)
        }
    }

    private fun bindSwatchItem(
        itemBinding: ItemThemeSwatchBinding,
        spec: CustomThemeSpec,
        isSelected: Boolean,
        badgeText: String?,
        previewTokens: ResolvedThemeTokens,
        density: Float,
        onClick: () -> Unit,
    ) {
        val context = itemBinding.root.context
        val strokeColor = if (isSelected) previewTokens.accent else previewTokens.divider
        val strokeWidth = if (isSelected) {
            (SELECTED_STROKE_DP * density).toInt().coerceAtLeast(2)
        } else {
            previewTokens.strokeWidthPx(density)
        }
        itemBinding.themeSwatchRoot.background = CorsacDrawableFactory.interactiveSurface(
            context = context,
            fillColor = previewTokens.surface,
            strokeColor = strokeColor,
            rippleColor = previewTokens.touchHighlight,
            shapeStyle = previewTokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokeWidth,
        )
        itemBinding.themeSwatchBg.setBackgroundColor(spec.bg)
        itemBinding.themeSwatchSurface.setBackgroundColor(spec.surface)
        itemBinding.themeSwatchAccent.setBackgroundColor(spec.accent)
        itemBinding.themeSwatchPreview.background = CorsacDrawableFactory.outlineStroke(
            context = context,
            strokeColor = previewTokens.divider,
            shapeStyle = UiShapeStyle.SHARP,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1),
        )
        itemBinding.themeSwatchName.text = spec.name
        itemBinding.themeSwatchName.setTextColor(previewTokens.textPrimary)
        if (!badgeText.isNullOrEmpty()) {
            itemBinding.themeSwatchBadge.visibility = View.VISIBLE
            itemBinding.themeSwatchBadge.text = badgeText
            itemBinding.themeSwatchBadge.setTextColor(previewTokens.accent)
        } else {
            itemBinding.themeSwatchBadge.visibility = View.GONE
        }
        itemBinding.themeSwatchRoot.setOnClickListener { onClick() }
    }

    private fun selectBuiltInPalette(palette: AppThemePalette) {
        val context = requireContext()
        selectedBuiltInPalette = palette
        selectedCustomThemeId = null
        colorsModified = false
        draft = CustomThemeSpec.fromBuiltInPalette(
            context = context,
            palette = palette,
            name = context.getString(ThemeController.paletteLabelRes(palette)),
            id = CustomThemeSpec.newId(),
            surfaceStyle = draft.toSurfaceStyle(),
        )
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
    }

    private fun selectCustomTheme(custom: CustomThemeSpec) {
        selectedCustomThemeId = custom.id
        selectedBuiltInPalette = null
        colorsModified = false
        draft = custom
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
    }

    private fun renderPreview() {
        val b = _binding ?: return
        val context = b.root.context
        val tokens = draftTokens()
        val density = resources.displayMetrics.density
        val strokeWidth = tokens.strokeWidthPx(density)

        b.themeStudioRoot.setBackgroundColor(tokens.bg)
        b.themeStudioPreviewHeading.setTextColor(tokens.textSecondary)
        b.themeStudioPresetsHeading.setTextColor(tokens.textSecondary)
        b.themeStudioShapeHeading.setTextColor(tokens.textSecondary)
        b.themeStudioDensityHeading.setTextColor(tokens.textSecondary)
        b.themeStudioEditorHeading.setTextColor(tokens.textSecondary)
        b.themeStudioColorsHeading.setTextColor(tokens.textSecondary)
        (activity as? SettingsActivity)?.applyChromeTokens(tokens)

        // Root preview shell
        b.themePreviewShell.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.bg,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.MEDIUM,
            strokeWidthPx = strokeWidth.coerceAtLeast(
                context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1),
            ),
        )
        b.themePreviewShell.clipToOutline = tokens.shapeStyle != UiShapeStyle.SHARP

        // Preview toolbar & density sizing
        b.themePreviewToolbar.setBackgroundColor(tokens.bg)
        b.themePreviewToolbar.layoutParams = b.themePreviewToolbar.layoutParams.apply {
            height = (tokens.toolbarDensity.toolbarHeightDp * density).toInt()
        }
        b.themePreviewUrlBar.layoutParams = b.themePreviewUrlBar.layoutParams.apply {
            height = (tokens.toolbarDensity.urlBarHeightDp * density).toInt()
        }
        b.themePreviewUrlBar.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = strokeWidth,
        )
        ImageViewCompat.setImageTintList(
            b.themePreviewSecurityIcon,
            ColorStateList.valueOf(tokens.accent),
        )
        b.themePreviewUrlText.setTextColor(tokens.textPrimary)

        val tabStroke = context.resources.getDimensionPixelSize(R.dimen.tab_counter_stroke).coerceAtLeast(1)
        b.themePreviewTabBadge.background = CorsacDrawableFactory.outlineStroke(
            context = context,
            strokeColor = tokens.textPrimary,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = tabStroke,
        )
        b.themePreviewTabBadge.setTextColor(tokens.textPrimary)

        b.themePreviewDivider.setBackgroundColor(tokens.divider)
        b.themePreviewBody.setBackgroundColor(tokens.bg)

        b.themePreviewCard.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.MEDIUM,
            strokeWidthPx = strokeWidth,
        )
        b.themePreviewCard.clipToOutline = tokens.shapeStyle != UiShapeStyle.SHARP
        b.themePreviewCardTitle.setTextColor(tokens.textPrimary)
        b.themePreviewCardBody.setTextColor(tokens.textSecondary)
        ThemeApplier.applyButtonStyle(b.themePreviewButton, tokens, primary = true)

        // Contrast audit warning banner
        val audit = draft.auditContrast()
        if (audit.hasLowContrastWarning) {
            val details = mutableListOf<String>()
            if (audit.textOnBgRatio < CustomThemeSpec.MIN_AA_CONTRAST) {
                details += getString(R.string.theme_studio_contrast_detail_bg, audit.textOnBgRatio)
            }
            if (audit.textOnSurfaceRatio < CustomThemeSpec.MIN_AA_CONTRAST) {
                details += getString(R.string.theme_studio_contrast_detail_surface, audit.textOnSurfaceRatio)
            }
            if (audit.onAccentRatio < CustomThemeSpec.MIN_AA_CONTRAST) {
                details += getString(R.string.theme_studio_contrast_detail_accent, audit.onAccentRatio)
            }
            val warningBg = ColorUtils.blendARGB(tokens.surfaceElevated, tokens.accent, WARNING_BLEND_ALPHA)
            b.themeStudioContrastWarning.visibility = View.VISIBLE
            b.themeStudioContrastWarning.background = CorsacDrawableFactory.surface(
                context = context,
                fillColor = warningBg,
                strokeColor = tokens.accent,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1),
            )
            ImageViewCompat.setImageTintList(
                b.themeStudioContrastWarningIcon,
                ColorStateList.valueOf(tokens.textPrimary),
            )
            b.themeStudioContrastWarningText.text = getString(
                R.string.theme_studio_contrast_warning,
                details.joinToString(", "),
            )
            b.themeStudioContrastWarningText.setTextColor(tokens.textPrimary)
        } else {
            b.themeStudioContrastWarning.visibility = View.GONE
        }

        // Shape chips
        applyChipState(b.themeShapeSharp, draft.shapeStyle == UiShapeStyle.SHARP, tokens)
        applyChipState(b.themeShapeSubtle, draft.shapeStyle == UiShapeStyle.SUBTLE, tokens)
        applyChipState(b.themeShapeRounded, draft.shapeStyle == UiShapeStyle.ROUNDED, tokens)
        applyChipState(b.themeShapePill, draft.shapeStyle == UiShapeStyle.PILL, tokens)

        // Density chips
        applyChipState(b.themeDensityCompact, draft.toolbarDensity == ToolbarDensity.COMPACT, tokens)
        applyChipState(b.themeDensityStandard, draft.toolbarDensity == ToolbarDensity.STANDARD, tokens)
        applyChipState(
            b.themeDensityComfortable,
            draft.toolbarDensity == ToolbarDensity.COMFORTABLE,
            tokens,
        )

        // Switch styling
        val switchTokens = resolveSwitchVisualTokens(tokens)
        val hairline = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
        val switchStrokePx = maxOf(hairline, (1.5f * context.resources.displayMetrics.density).roundToInt())
        fun styleSwitch(switchView: androidx.appcompat.widget.SwitchCompat) {
            switchView.thumbTintList = null
            switchView.trackTintList = null
            switchView.thumbDrawable = CorsacDrawableFactory.switchThumb(
                context = context,
                uncheckedColor = switchTokens.uncheckedThumb,
                checkedColor = switchTokens.checkedThumb,
                borderColor = switchTokens.uncheckedBorder,
                shapeStyle = tokens.shapeStyle,
                checkedBorderColor = switchTokens.checkedThumbBorder,
                borderWidthPx = hairline,
            )
            switchView.trackDrawable = CorsacDrawableFactory.switchTrack(
                context = context,
                uncheckedColor = switchTokens.uncheckedTrack,
                checkedColor = switchTokens.checkedTrack,
                borderColor = switchTokens.uncheckedBorder,
                shapeStyle = tokens.shapeStyle,
                borderWidthPx = switchStrokePx,
            )
        }
        styleSwitch(b.themeStudioBordersSwitch)
        styleSwitch(b.themeStudioDarkSwitch)
        b.themeStudioBordersSwitch.setTextColor(tokens.textPrimary)
        b.themeStudioDarkSwitch.setTextColor(tokens.textPrimary)

        // Token swatches and hex labels
        bindTokenRow(b.themeTokenBg, b.themeTokenBgSwatch, b.themeTokenBgLabel, b.themeTokenBgHex, draft.bg, tokens)
        bindTokenRow(b.themeTokenSurface, b.themeTokenSurfaceSwatch, b.themeTokenSurfaceLabel, b.themeTokenSurfaceHex, draft.surface, tokens)
        bindTokenRow(b.themeTokenAccent, b.themeTokenAccentSwatch, b.themeTokenAccentLabel, b.themeTokenAccentHex, draft.accent, tokens)
        bindTokenRow(b.themeTokenText, b.themeTokenTextSwatch, b.themeTokenTextLabel, b.themeTokenTextHex, draft.textPrimary, tokens)
        bindTokenRow(b.themeTokenDivider, b.themeTokenDividerSwatch, b.themeTokenDividerLabel, b.themeTokenDividerHex, draft.divider, tokens)

        // Name input box matches current surface style
        b.themeStudioNameInput.setTextColor(tokens.textPrimary)
        b.themeStudioNameInput.setHintTextColor(tokens.textSecondary)
        b.themeStudioNameInput.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokeWidth,
        )

        // Action buttons
        ThemeApplier.applyButtonStyle(b.themeBtnApply, tokens, primary = true)
        ThemeApplier.applyButtonStyle(b.themeBtnSave, tokens, primary = false)
        ThemeApplier.applyButtonStyle(b.themeBtnDuplicate, tokens, primary = false)
        ThemeApplier.applyButtonStyle(b.themeBtnDelete, tokens, primary = false)
        ThemeApplier.applyButtonStyle(b.themeBtnReset, tokens, primary = false)
        ThemeApplier.applyButtonStyle(b.themeBtnExport, tokens, primary = false)
        ThemeApplier.applyButtonStyle(b.themeBtnImport, tokens, primary = false)
        b.themeBtnDelete.isEnabled = selectedCustomThemeId != null
        b.themeBtnDelete.alpha = if (selectedCustomThemeId != null) 1f else DISABLED_ALPHA
    }

    private fun applyChipState(button: MaterialButton, selected: Boolean, tokens: ResolvedThemeTokens) {
        ThemeApplier.applyButtonStyle(button, tokens, primary = selected)
    }

    private fun bindTokenRow(
        rowView: View,
        swatchView: View,
        labelView: android.widget.TextView,
        hexView: android.widget.TextView,
        color: Int,
        tokens: ResolvedThemeTokens,
    ) {
        val context = swatchView.context
        val hairline = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
        rowView.background = CorsacDrawableFactory.interactiveSurface(
            context = context,
            fillColor = Color.TRANSPARENT,
            strokeColor = Color.TRANSPARENT,
            rippleColor = tokens.touchHighlight,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = 0,
        )
        swatchView.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = color,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = hairline,
        )
        labelView.setTextColor(tokens.textPrimary)
        hexView.setTextColor(tokens.textSecondary)
        hexView.text = CustomThemeSpec.formatHexRgb(color)
    }

    private fun tokenValue(field: TokenField): Int = when (field) {
        TokenField.BG -> draft.bg
        TokenField.SURFACE -> draft.surface
        TokenField.ACCENT -> draft.accent
        TokenField.TEXT -> draft.textPrimary
        TokenField.DIVIDER -> draft.divider
    }

    private fun applyTokenColor(field: TokenField, color: Int) {
        draft = when (field) {
            TokenField.BG -> draft.copy(bg = color)
            TokenField.SURFACE -> {
                val elevatedBlendTarget = if (draft.isDark) Color.WHITE else Color.BLACK
                val elevatedBlendRatio = if (draft.isDark) DARK_ELEVATED_BLEND else LIGHT_ELEVATED_BLEND
                draft.copy(
                    surface = color,
                    surfaceElevated = ColorUtils.blendARGB(color, elevatedBlendTarget, elevatedBlendRatio),
                )
            }
            TokenField.ACCENT -> draft.copy(
                accent = color,
                onAccent = CustomThemeSpec.bestOnColor(color),
            )
            TokenField.TEXT -> draft.copy(
                textPrimary = color,
                textSecondary = ColorUtils.blendARGB(color, draft.bg, SECONDARY_TEXT_BLEND),
                touchHighlight = CustomThemeSpec.defaultTouchHighlight(draft.isDark, color),
            )
            TokenField.DIVIDER -> draft.copy(divider = color)
        }
        colorsModified = true
        renderSwatches()
        renderPreview()
    }

    private fun openColorPicker(field: TokenField) {
        val context = requireContext()
        val pickerBinding = DialogThemeColorPickerBinding.inflate(LayoutInflater.from(context))
        val tokens = draftTokens()

        var currentColor = tokenValue(field)
        var hslMode = false
        var syncing = false
        val hsl = FloatArray(3)

        val refColor = when (field) {
            TokenField.BG -> draft.textPrimary
            TokenField.SURFACE -> draft.textPrimary
            TokenField.ACCENT -> draft.onAccent
            TokenField.TEXT -> draft.bg
            TokenField.DIVIDER -> draft.bg
        }
        val refLabel = when (field) {
            TokenField.BG -> getString(R.string.theme_token_text)
            TokenField.SURFACE -> getString(R.string.theme_token_text)
            TokenField.ACCENT -> getString(R.string.theme_token_accent)
            TokenField.TEXT -> getString(R.string.theme_token_bg)
            TokenField.DIVIDER -> getString(R.string.theme_token_bg)
        }

        fun updatePickerPreview(updateHexField: Boolean) {
            val hairline = context.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
            pickerBinding.pickerColorPreview.background = CorsacDrawableFactory.surface(
                context = context,
                fillColor = currentColor,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = hairline,
            )
            val ratio = CustomThemeSpec.contrastRatio(currentColor, refColor)
            val status = if (ratio >= CustomThemeSpec.MIN_AA_CONTRAST) {
                getString(R.string.theme_picker_contrast_pass)
            } else {
                getString(R.string.theme_picker_contrast_warn)
            }
            pickerBinding.pickerContrastLabel.text = getString(
                R.string.theme_picker_contrast_label,
                refLabel,
                ratio,
                status,
            )
            if (updateHexField) {
                val hexText = CustomThemeSpec.formatHexRgb(currentColor)
                pickerBinding.pickerHexInput.setText(hexText)
                pickerBinding.pickerHexInput.setSelection(hexText.length)
                pickerBinding.pickerHexInput.error = null
            }
        }

        fun syncSlidersFromColor(updateHexField: Boolean) {
            syncing = true
            try {
                if (hslMode) {
                    ColorUtils.colorToHSL(currentColor, hsl)
                    pickerBinding.pickerCh1Label.setText(R.string.theme_picker_ch_h)
                    pickerBinding.pickerCh2Label.setText(R.string.theme_picker_ch_s)
                    pickerBinding.pickerCh3Label.setText(R.string.theme_picker_ch_l)
                    pickerBinding.pickerCh1Seek.max = HSL_HUE_MAX
                    pickerBinding.pickerCh2Seek.max = HSL_PERCENT_MAX
                    pickerBinding.pickerCh3Seek.max = HSL_PERCENT_MAX
                    val h = hsl[0].toInt().coerceIn(0, HSL_HUE_MAX)
                    val s = (hsl[1] * HSL_PERCENT_MAX).toInt().coerceIn(0, HSL_PERCENT_MAX)
                    val l = (hsl[2] * HSL_PERCENT_MAX).toInt().coerceIn(0, HSL_PERCENT_MAX)
                    pickerBinding.pickerCh1Seek.progress = h
                    pickerBinding.pickerCh2Seek.progress = s
                    pickerBinding.pickerCh3Seek.progress = l
                    pickerBinding.pickerCh1Value.text = h.toString()
                    pickerBinding.pickerCh2Value.text = s.toString()
                    pickerBinding.pickerCh3Value.text = l.toString()
                } else {
                    pickerBinding.pickerCh1Label.setText(R.string.theme_picker_ch_r)
                    pickerBinding.pickerCh2Label.setText(R.string.theme_picker_ch_g)
                    pickerBinding.pickerCh3Label.setText(R.string.theme_picker_ch_b)
                    pickerBinding.pickerCh1Seek.max = RGB_MAX
                    pickerBinding.pickerCh2Seek.max = RGB_MAX
                    pickerBinding.pickerCh3Seek.max = RGB_MAX
                    val r = Color.red(currentColor)
                    val g = Color.green(currentColor)
                    val bVal = Color.blue(currentColor)
                    pickerBinding.pickerCh1Seek.progress = r
                    pickerBinding.pickerCh2Seek.progress = g
                    pickerBinding.pickerCh3Seek.progress = bVal
                    pickerBinding.pickerCh1Value.text = r.toString()
                    pickerBinding.pickerCh2Value.text = g.toString()
                    pickerBinding.pickerCh3Value.text = bVal.toString()
                }
                ThemeApplier.applyButtonStyle(pickerBinding.pickerModeRgb, tokens, primary = !hslMode)
                ThemeApplier.applyButtonStyle(pickerBinding.pickerModeHsl, tokens, primary = hslMode)
                updatePickerPreview(updateHexField)
            } finally {
                syncing = false
            }
        }

        val sliderListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (syncing || !fromUser) return
                syncing = true
                try {
                    if (hslMode) {
                        val h = pickerBinding.pickerCh1Seek.progress.toFloat()
                        val s = pickerBinding.pickerCh2Seek.progress / HSL_PERCENT_MAX.toFloat()
                        val l = pickerBinding.pickerCh3Seek.progress / HSL_PERCENT_MAX.toFloat()
                        hsl[0] = h
                        hsl[1] = s
                        hsl[2] = l
                        currentColor = ColorUtils.HSLToColor(hsl)
                        pickerBinding.pickerCh1Value.text = h.toInt().toString()
                        pickerBinding.pickerCh2Value.text = pickerBinding.pickerCh2Seek.progress.toString()
                        pickerBinding.pickerCh3Value.text = pickerBinding.pickerCh3Seek.progress.toString()
                    } else {
                        val r = pickerBinding.pickerCh1Seek.progress
                        val g = pickerBinding.pickerCh2Seek.progress
                        val bVal = pickerBinding.pickerCh3Seek.progress
                        currentColor = Color.rgb(r, g, bVal)
                        pickerBinding.pickerCh1Value.text = r.toString()
                        pickerBinding.pickerCh2Value.text = g.toString()
                        pickerBinding.pickerCh3Value.text = bVal.toString()
                    }
                    updatePickerPreview(updateHexField = true)
                } finally {
                    syncing = false
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }

        pickerBinding.pickerCh1Seek.setOnSeekBarChangeListener(sliderListener)
        pickerBinding.pickerCh2Seek.setOnSeekBarChangeListener(sliderListener)
        pickerBinding.pickerCh3Seek.setOnSeekBarChangeListener(sliderListener)

        pickerBinding.pickerModeRgb.setOnClickListener {
            hslMode = false
            syncSlidersFromColor(updateHexField = false)
        }
        pickerBinding.pickerModeHsl.setOnClickListener {
            hslMode = true
            syncSlidersFromColor(updateHexField = false)
        }

        pickerBinding.pickerHexInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (syncing) return
                    val parsed = CustomThemeSpec.parseHexColor(s?.toString(), allowAlpha = false)
                    if (parsed != null) {
                        currentColor = parsed
                        pickerBinding.pickerHexInput.error = null
                        syncSlidersFromColor(updateHexField = false)
                    } else if (!s.isNullOrBlank()) {
                        pickerBinding.pickerHexInput.error = getString(R.string.theme_picker_hex_invalid)
                    }
                }
            },
        )

        pickerBinding.pickerHexInput.setTextColor(tokens.textPrimary)
        pickerBinding.pickerHexInput.setHintTextColor(tokens.textSecondary)
        pickerBinding.pickerContrastLabel.setTextColor(tokens.textSecondary)
        pickerBinding.pickerCh1Label.setTextColor(tokens.textPrimary)
        pickerBinding.pickerCh2Label.setTextColor(tokens.textPrimary)
        pickerBinding.pickerCh3Label.setTextColor(tokens.textPrimary)
        pickerBinding.pickerCh1Value.setTextColor(tokens.textSecondary)
        pickerBinding.pickerCh2Value.setTextColor(tokens.textSecondary)
        pickerBinding.pickerCh3Value.setTextColor(tokens.textSecondary)
        pickerBinding.pickerHexInput.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = tokens.strokeWidthPx(resources.displayMetrics.density),
        )
        syncSlidersFromColor(updateHexField = true)

        val dialog = AlertDialog.Builder(context)
            .setTitle(getString(R.string.theme_picker_title, getString(field.labelRes)))
            .setView(pickerBinding.root)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.theme_picker_apply) { _, _ ->
                applyTokenColor(field, currentColor)
            }
            .create()
        ThemeApplier.applyDialogChrome(dialog, context, tokens)
        dialog.show()
    }

    private fun resolveValidDraftName(): String? {
        val raw = (_binding?.themeStudioNameInput?.text?.toString() ?: draft.name).trim()
        if (raw.isEmpty() || raw.length > CustomThemeSpec.MAX_NAME_LENGTH) {
            return null
        }
        return raw
    }

    private fun onApplyClicked() {
        val context = requireContext()
        val palette = selectedBuiltInPalette
        if (selectedCustomThemeId == null && palette != null && !colorsModified) {
            ThemeController.setUiSurfaceStyle(context, draft.toSurfaceStyle())
            ThemeController.setAppThemePalette(context, palette)
            showToast(getString(R.string.theme_studio_applied, getString(ThemeController.paletteLabelRes(palette))))
            activity?.recreate()
            return
        }

        val name = resolveValidDraftName() ?: getString(R.string.theme_studio_default_custom_name)
        val targetId = selectedCustomThemeId ?: CustomThemeSpec.newId()
        val specToSave = draft.copy(id = targetId, name = name)
        val saved = themeStore.save(specToSave, autoFixOnAccent = false)
        if (saved == null) {
            showToast(getString(R.string.theme_studio_error_save))
            return
        }
        selectedCustomThemeId = saved.id
        selectedBuiltInPalette = null
        colorsModified = false
        draft = saved
        ThemeController.setActiveCustomTheme(context, saved)
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_applied, saved.name))
        activity?.recreate()
    }

    private fun onSaveClicked() {
        val name = resolveValidDraftName()
        if (name == null) {
            _binding?.themeStudioNameInput?.error = getString(R.string.theme_studio_error_name)
            showToast(getString(R.string.theme_studio_error_name))
            return
        }
        val targetId = selectedCustomThemeId ?: CustomThemeSpec.newId()
        val saved = themeStore.save(draft.copy(id = targetId, name = name), autoFixOnAccent = false)
        if (saved == null) {
            showToast(getString(R.string.theme_studio_error_save))
            return
        }
        selectedCustomThemeId = saved.id
        selectedBuiltInPalette = null
        colorsModified = false
        draft = saved
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_saved, saved.name))
    }

    private fun onDuplicateClicked() {
        val context = requireContext()
        val customId = selectedCustomThemeId
        val created = when {
            customId != null && !colorsModified -> themeStore.duplicateCustom(customId)
            selectedBuiltInPalette != null && !colorsModified -> themeStore.duplicateBuiltIn(
                context = context,
                palette = selectedBuiltInPalette!!,
                surfaceStyle = draft.toSurfaceStyle(),
            )
            else -> {
                val baseName = resolveValidDraftName() ?: getString(R.string.theme_studio_default_custom_name)
                val copyName = "$baseName Copy".take(CustomThemeSpec.MAX_NAME_LENGTH)
                themeStore.save(
                    draft.copy(id = CustomThemeSpec.newId(), name = copyName),
                    autoFixOnAccent = false,
                )
            }
        }
        if (created == null) {
            showToast(getString(R.string.theme_studio_error_save))
            return
        }
        selectedCustomThemeId = created.id
        selectedBuiltInPalette = null
        colorsModified = false
        draft = created
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_duplicated, created.name))
    }

    private fun onDeleteClicked() {
        val customId = selectedCustomThemeId ?: return
        val context = requireContext()
        val deletedName = draft.name
        val wasActive = ThemeController.getActiveCustomThemeId(context) == customId
        if (!themeStore.delete(customId)) return
        val fallbackPalette = if (wasActive) {
            ThemeController.defaultAppPalette(Build.VERSION.SDK_INT).also {
                ThemeController.setAppThemePalette(context, it)
            }
        } else {
            ThemeController.getAppThemePalette(context)
        }
        selectedCustomThemeId = null
        selectedBuiltInPalette = fallbackPalette
        colorsModified = false
        draft = CustomThemeSpec.fromBuiltInPalette(
            context = context,
            palette = fallbackPalette,
            name = context.getString(ThemeController.paletteLabelRes(fallbackPalette)),
            id = CustomThemeSpec.newId(),
            surfaceStyle = ThemeController.getUiSurfaceStyle(context),
        )
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_deleted, deletedName))
    }

    private fun onResetClicked() {
        val context = requireContext()
        val targetPalette = selectedBuiltInPalette ?: ThemeController.defaultAppPalette(Build.VERSION.SDK_INT)
        selectedCustomThemeId = null
        selectedBuiltInPalette = targetPalette
        colorsModified = false
        draft = CustomThemeSpec.fromBuiltInPalette(
            context = context,
            palette = targetPalette,
            name = context.getString(ThemeController.paletteLabelRes(targetPalette)),
            id = CustomThemeSpec.newId(),
            surfaceStyle = UiSurfaceStyle(),
        )
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_reset_done))
    }

    private fun onExportClicked() {
        val base = draft.name.trim()
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .ifEmpty { "corsac-theme" }
        exportLauncher.launch("$base.json")
    }

    private fun onImportClicked() {
        importLauncher.launch(arrayOf(JSON_MIME_TYPE, TEXT_MIME_TYPE))
    }

    private fun handleExportUri(uri: Uri) {
        val context = context ?: return
        val name = resolveValidDraftName() ?: getString(R.string.theme_studio_default_custom_name)
        val payload = themeStore.exportThemeJson(draft.copy(name = name))
        val success = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
                stream.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
        showToast(
            getString(
                if (success) R.string.theme_studio_export_success else R.string.theme_studio_export_failed,
            ),
        )
    }

    private fun handleImportUri(uri: Uri) {
        val context = context ?: return
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { readTextLimited(it, MAX_IMPORT_READ_BYTES) }
        }.getOrNull()
        val imported = if (raw != null) themeStore.importThemeJson(raw) else null
        if (imported == null) {
            showToast(getString(R.string.theme_studio_import_failed))
            return
        }
        selectedCustomThemeId = imported.id
        selectedBuiltInPalette = null
        colorsModified = false
        draft = imported
        syncInputsFromDraft()
        renderSwatches()
        renderPreview()
        showToast(getString(R.string.theme_studio_import_success, imported.name))
    }

    private fun readTextLimited(stream: InputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun showToast(message: String) {
        val ctx = context ?: return
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
    }

    internal data class SwitchVisualTokens(
        val checkedThumb: Int,
        val uncheckedThumb: Int,
        val checkedTrack: Int,
        val uncheckedTrack: Int,
        val checkedThumbBorder: Int,
        val uncheckedBorder: Int,
    )

    companion object {
        internal fun resolveSwitchVisualTokens(tokens: ResolvedThemeTokens): SwitchVisualTokens {
            val uncheckedTrack = if (tokens.isDark) {
                ColorUtils.blendARGB(tokens.surfaceElevated, tokens.textSecondary, 0.18f)
            } else {
                tokens.surface
            }
            val uncheckedBorder = ColorUtils.blendARGB(
                tokens.divider,
                tokens.textSecondary,
                if (tokens.isDark) 0.55f else 0.35f,
            )
            val uncheckedThumb = if (tokens.isDark) {
                ColorUtils.blendARGB(tokens.surfaceElevated, tokens.textPrimary, 0.62f)
            } else {
                tokens.textSecondary
            }
            return SwitchVisualTokens(
                checkedThumb = tokens.onAccent,
                uncheckedThumb = uncheckedThumb,
                checkedTrack = tokens.accent,
                uncheckedTrack = uncheckedTrack,
                checkedThumbBorder = tokens.accent,
                uncheckedBorder = uncheckedBorder,
            )
        }

        const val JSON_MIME_TYPE = "application/json"
        const val TEXT_MIME_TYPE = "text/plain"
        private const val MAX_IMPORT_READ_BYTES = 16_384
        private const val RGB_MAX = 255
        private const val HSL_HUE_MAX = 360
        private const val HSL_PERCENT_MAX = 100
        private const val SELECTED_STROKE_DP = 2f
        private const val DISABLED_ALPHA = 0.45f
        private const val WARNING_BLEND_ALPHA = 0.14f
        private const val DARK_ELEVATED_BLEND = 0.08f
        private const val LIGHT_ELEVATED_BLEND = 0.03f
        private const val SECONDARY_TEXT_BLEND = 0.30f
    }
}
