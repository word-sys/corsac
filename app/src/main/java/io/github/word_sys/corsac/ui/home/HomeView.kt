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
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle

data class HomeLayoutConfig(
    val showWordmark: Boolean = true,
    val showQuickChips: Boolean = true,
    val showTopSites: Boolean = true,
)

class HomeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    interface Callbacks {
        fun onOpenUrl(url: String)
        fun onPreconnectUrl(url: String) {}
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
    private var tokens: ResolvedThemeTokens = ThemeController.activeTokens(context)
    private var uiSurfaceStyle: UiSurfaceStyle = tokens.surfaceStyle
    private var layoutConfig: HomeLayoutConfig = HomeLayoutConfig()

    fun applyLayoutConfig(config: HomeLayoutConfig) {
        layoutConfig = config
        applySectionVisibility(lastRenderedPrivateMode ?: false)
    }

    fun applyTokens(next: ResolvedThemeTokens) {
        tokens = next
        uiSurfaceStyle = next.surfaceStyle
        val prevPrivate = lastRenderedPrivateMode
        lastRenderedPrivateMode = null
        if (prevPrivate != null) {
            render(prevPrivate, topSitesAdapter.currentList)
        }
    }

    fun applySurfaceStyle(style: UiSurfaceStyle) {
        if (style == uiSurfaceStyle) return
        applyTokens(tokens.copy(surfaceStyle = style))
    }

    private val topSitesAdapter = TopSitesAdapter(
        onSiteClick = { site -> callbacks?.onOpenUrl(site.url) },
        onSiteLongClick = { site -> callbacks?.onTopSiteLongClick(site) },
        onSiteTouchDown = { site ->
            if (lastRenderedPrivateMode != true) {
                callbacks?.onPreconnectUrl(site.url)
            }
        },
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
            val bgColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_bg) else tokens.bg
            val surfaceColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_surface) else tokens.surface
            val dividerColor = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_divider) else tokens.divider
            val textPrimary = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_text) else tokens.textPrimary
            val textSecondary = if (isPrivate) ContextCompat.getColor(context, R.color.private_chrome_text) else tokens.textSecondary
            val touchHighlight = tokens.touchHighlight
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

        applySectionVisibility(isPrivate)
        topSitesAdapter.submitList(topSites)
    }

    private fun applySectionVisibility(isPrivate: Boolean) {
        binding.homeBrandRow.visibility = if (layoutConfig.showWordmark) View.VISIBLE else View.GONE
        binding.homeQuickChips.visibility = if (layoutConfig.showQuickChips) View.VISIBLE else View.GONE
        val showTopSitesNow = !isPrivate && layoutConfig.showTopSites
        binding.homeTopSitesSection.visibility = if (showTopSitesNow) View.VISIBLE else View.GONE
        val hasUpper = layoutConfig.showWordmark || layoutConfig.showQuickChips || isPrivate
        binding.homeSectionDivider.visibility = if (showTopSitesNow && hasUpper) View.VISIBLE else View.GONE

        val density = resources.displayMetrics.density
        val topPadPx = if (!layoutConfig.showWordmark && !isPrivate) (16f * density).toInt() else 0
        binding.homeQuickChips.setPadding(
            binding.homeQuickChips.paddingLeft,
            topPadPx,
            binding.homeQuickChips.paddingRight,
            binding.homeQuickChips.paddingBottom,
        )
        (binding.homePrivateNotice.layoutParams as? MarginLayoutParams)?.let { lp ->
            val desiredTopMargin = if (!layoutConfig.showWordmark) (16f * density).toInt() else 0
            if (lp.topMargin != desiredTopMargin) {
                lp.topMargin = desiredTopMargin
                binding.homePrivateNotice.layoutParams = lp
            }
        }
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
