// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.home

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.GridLayoutManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewHomePageBinding
import io.github.word_sys.corsac.storage.TopSite
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle

class HomeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    interface Callbacks {
        fun onOpenUrl(url: String)
        fun onTopSiteLongClick(site: TopSite)
        fun onOpenBookmarks()
        fun onOpenHistory()
        fun onOpenDownloads()
        fun onOpenExtensions()
    }

    private val binding: ViewHomePageBinding =
        ViewHomePageBinding.inflate(LayoutInflater.from(context), this)

    var callbacks: Callbacks? = null

    private var lastRenderedPrivateMode: Boolean? = null
    private var uiSurfaceStyle: UiSurfaceStyle = ThemeController.getUiSurfaceStyle(context)

    fun applySurfaceStyle(style: UiSurfaceStyle) {
        if (style == uiSurfaceStyle) return
        uiSurfaceStyle = style
        val prevPrivate = lastRenderedPrivateMode
        lastRenderedPrivateMode = null
        if (prevPrivate != null) {
            render(prevPrivate, topSitesAdapter.currentList)
        }
    }

    private val topSitesAdapter = TopSitesAdapter(
        onSiteClick = { site -> callbacks?.onOpenUrl(site.url) },
        onSiteLongClick = { site -> callbacks?.onTopSiteLongClick(site) },
    )

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        elevation = 0f

        binding.homeTopSitesRecycler.apply {
            layoutManager = GridLayoutManager(context, 2)
            setHasFixedSize(true)
            setItemViewCacheSize(8)
            adapter = topSitesAdapter
        }

        binding.homeChipBookmarks.setOnClickListener { callbacks?.onOpenBookmarks() }
        binding.homeChipHistory.setOnClickListener { callbacks?.onOpenHistory() }
        binding.homeChipDownloads.setOnClickListener { callbacks?.onOpenDownloads() }
        binding.homeChipExtensions.setOnClickListener { callbacks?.onOpenExtensions() }
    }

    fun render(isPrivate: Boolean, topSites: List<TopSite>) {
        if (lastRenderedPrivateMode != isPrivate) {
            lastRenderedPrivateMode = isPrivate
            val bgColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_bg) else ThemeController.resolveThemeColor(context, R.attr.corsacChromeBg, R.color.chrome_bg)
            val surfaceColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_surface) else ThemeController.resolveThemeColor(context, R.attr.corsacChromeSurface, R.color.chrome_surface)
            val dividerColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_divider) else ThemeController.resolveThemeColor(context, R.attr.corsacChromeDivider, R.color.chrome_divider)
            val textPrimary = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_text) else ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
            val textSecondary = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_text) else ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary)
            val touchHighlight = ThemeController.resolveThemeColor(context, R.attr.corsacChromeTouchHighlight, R.color.chrome_touch_highlight)
            val strokeWidthPx = uiSurfaceStyle.strokeWidthPx(resources.displayMetrics.density)

            setBackgroundColor(bgColor)
            binding.homeBrandWordmark.setTextColor(textPrimary)
            binding.homeSectionDivider.setBackgroundColor(dividerColor)
            binding.homeTopSitesLabel.setTextColor(textSecondary)
            binding.homeTopSitesDivider.setBackgroundColor(dividerColor)

            if (isPrivate) {
                val accent = ContextCompat.getColor(context, R.color.private_accent)
                binding.homeBrandIcon.setImageResource(R.drawable.ic_private_mask)
                ImageViewCompat.setImageTintList(binding.homeBrandIcon, ColorStateList.valueOf(accent))
                binding.homePrivateNotice.background = CorsacDrawableFactory.surface(
                    context = context,
                    fillColor = surfaceColor,
                    strokeColor = dividerColor,
                    shapeStyle = uiSurfaceStyle.shapeStyle,
                    slot = ShapeSlot.MEDIUM,
                    strokeWidthPx = strokeWidthPx,
                )
                binding.homePrivateNotice.visibility = View.VISIBLE
                binding.homeTopSitesSection.visibility = View.GONE
            } else {
                ImageViewCompat.setImageTintList(binding.homeBrandIcon, null)
                binding.homeBrandIcon.setImageResource(R.drawable.ic_launcher_corsac)
                binding.homePrivateNotice.visibility = View.GONE
                binding.homeTopSitesSection.visibility = View.VISIBLE
            }

            val chips = listOf(
                binding.homeChipBookmarks,
                binding.homeChipHistory,
                binding.homeChipDownloads,
                binding.homeChipExtensions,
            )
            chips.forEach { chip ->
                chip.foreground = null
                chip.background = CorsacDrawableFactory.interactiveSurface(
                    context = context,
                    fillColor = surfaceColor,
                    strokeColor = dividerColor,
                    rippleColor = touchHighlight,
                    shapeStyle = uiSurfaceStyle.shapeStyle,
                    slot = ShapeSlot.PILL,
                    strokeWidthPx = strokeWidthPx,
                )
                chip.setTextColor(textPrimary)
            }
        }

        topSitesAdapter.submitList(topSites)
    }

    fun submitTopSites(topSites: List<TopSite>) {
        topSitesAdapter.submitList(topSites)
    }

    companion object {
        const val URL_ABOUT_HOME = "about:home"
        const val URL_ABOUT_NEWTAB = "about:newtab"

        fun isHomeUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return true
            return url.equals(URL_ABOUT_HOME, ignoreCase = true) ||
                url.equals(URL_ABOUT_NEWTAB, ignoreCase = true)
        }
    }
}
