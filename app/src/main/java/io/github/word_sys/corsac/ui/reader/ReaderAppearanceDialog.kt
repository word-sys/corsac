// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.reader

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogReaderAppearanceBinding
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.ReaderAppearance
import io.github.word_sys.corsac.storage.ReaderFont
import io.github.word_sys.corsac.storage.ReaderTheme
import io.github.word_sys.corsac.ui.settings.ThemeController

class ReaderAppearanceDialog : DialogFragment() {

    interface Callbacks {
        fun onReaderAppearanceChanged(appearance: ReaderAppearance)
    }

    private var _binding: DialogReaderAppearanceBinding? = null
    private val binding get() = _binding!!
    private var callbacks: Callbacks? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callbacks = when {
            parentFragment is Callbacks -> parentFragment as Callbacks
            context is Callbacks -> context
            else -> null
        }
    }

    override fun onDetach() {
        callbacks = null
        super.onDetach()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.ThemeOverlay_Corsac_SharpDialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val themedContext = ThemeController.wrapWithActiveTheme(requireContext())
        return Dialog(themedContext, theme).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.apply {
                setGravity(Gravity.BOTTOM)
                setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.bg_sharp_dialog))
                setElevation(0f)
                setDimAmount(0.35f)
                setWindowAnimations(R.style.Animation_Corsac_Sheet)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        ThemeController.applySheetNavigationBar(
            dialog,
            dialog?.context ?: requireContext(),
            includeStatusBar = false,
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogReaderAppearanceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val prefs = CorsacApplication.from(requireContext()).preferences
        val primaryTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(view.context, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary),
        )
        ImageViewCompat.setImageTintList(binding.btnReaderAppearanceClose, primaryTint)
        binding.btnReaderAppearanceClose.setOnClickListener { dismissAllowingStateLoss() }

        binding.btnThemeLight.setOnClickListener { updateTheme(prefs, ReaderTheme.LIGHT) }
        binding.btnThemeSepia.setOnClickListener { updateTheme(prefs, ReaderTheme.SEPIA) }
        binding.btnThemeDark.setOnClickListener { updateTheme(prefs, ReaderTheme.DARK) }

        binding.btnFontSans.setOnClickListener { updateFont(prefs, ReaderFont.SANS_SERIF) }
        binding.btnFontSerif.setOnClickListener { updateFont(prefs, ReaderFont.SERIF) }

        binding.btnFontDecrease.setOnClickListener {
            updateFontSize(prefs, prefs.readerFontSizePx - CorsacPreferences.READER_FONT_STEP_PX)
        }
        binding.btnFontIncrease.setOnClickListener {
            updateFontSize(prefs, prefs.readerFontSizePx + CorsacPreferences.READER_FONT_STEP_PX)
        }

        applySelectionState(
            prefs.effectiveReaderAppearance(ThemeController.activeTokens(requireContext()).isDark),
        )
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun updateTheme(prefs: CorsacPreferences, theme: ReaderTheme) {
        prefs.readerTheme = theme
        val next = prefs.effectiveReaderAppearance(ThemeController.activeTokens(requireContext()).isDark)
        applySelectionState(next)
        callbacks?.onReaderAppearanceChanged(next)
    }

    private fun updateFont(prefs: CorsacPreferences, font: ReaderFont) {
        prefs.readerFont = font
        val next = prefs.effectiveReaderAppearance(ThemeController.activeTokens(requireContext()).isDark)
        applySelectionState(next)
        callbacks?.onReaderAppearanceChanged(next)
    }

    private fun updateFontSize(prefs: CorsacPreferences, sizePx: Int) {
        val clamped = sizePx.coerceIn(
            CorsacPreferences.MIN_READER_FONT_SIZE_PX,
            CorsacPreferences.MAX_READER_FONT_SIZE_PX,
        )
        if (clamped == prefs.readerFontSizePx) return
        prefs.readerFontSizePx = clamped
        val next = prefs.effectiveReaderAppearance(ThemeController.activeTokens(requireContext()).isDark)
        applySelectionState(next)
        callbacks?.onReaderAppearanceChanged(next)
    }

    private fun applySelectionState(appearance: ReaderAppearance) {
        styleBox(binding.btnThemeLight, R.color.reader_swatch_light_bg, appearance.theme == ReaderTheme.LIGHT)
        styleBox(binding.btnThemeSepia, R.color.reader_swatch_sepia_bg, appearance.theme == ReaderTheme.SEPIA)
        styleBox(binding.btnThemeDark, R.color.reader_swatch_dark_bg, appearance.theme == ReaderTheme.DARK)

        val surfaceColor = ThemeController.resolveThemeColor(
            dialog?.context ?: requireContext(),
            R.attr.corsacChromeSurface,
            R.color.chrome_surface,
        )
        styleBoxColor(binding.btnFontSans, surfaceColor, appearance.font == ReaderFont.SANS_SERIF)
        styleBoxColor(binding.btnFontSerif, surfaceColor, appearance.font == ReaderFont.SERIF)

        styleBoxColor(binding.btnFontDecrease, surfaceColor, selected = false)
        styleBoxColor(binding.btnFontIncrease, surfaceColor, selected = false)

        val canDecrease = appearance.fontSizePx > CorsacPreferences.MIN_READER_FONT_SIZE_PX
        val canIncrease = appearance.fontSizePx < CorsacPreferences.MAX_READER_FONT_SIZE_PX
        binding.btnFontDecrease.isEnabled = canDecrease
        binding.btnFontDecrease.alpha = if (canDecrease) 1f else 0.4f
        binding.btnFontIncrease.isEnabled = canIncrease
        binding.btnFontIncrease.alpha = if (canIncrease) 1f else 0.4f
        binding.txtFontSize.text = getString(R.string.reader_font_size_value, appearance.fontSizePx)
    }

    private fun styleBox(view: View, @ColorRes fillRes: Int, selected: Boolean) {
        styleBoxColor(view, ContextCompat.getColor(dialog?.context ?: requireContext(), fillRes), selected)
    }

    private fun styleBoxColor(view: View, fillColor: Int, selected: Boolean) {
        val ctx = dialog?.context ?: requireContext()
        val strokeColor = if (selected) {
            ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent)
        } else {
            ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        }
        val density = resources.displayMetrics.density
        val strokeWidthPx = (if (selected) 2f * density else 1f * density).toInt().coerceAtLeast(1)
        view.isSelected = selected
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 0f
            setColor(fillColor)
            setStroke(strokeWidthPx, strokeColor)
        }
    }

    companion object {
        const val TAG = "reader_appearance_dialog"

        fun newInstance(): ReaderAppearanceDialog = ReaderAppearanceDialog()
    }
}
