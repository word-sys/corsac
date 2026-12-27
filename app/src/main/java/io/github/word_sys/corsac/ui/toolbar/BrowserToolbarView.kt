// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewBrowserToolbarBinding
import io.github.word_sys.corsac.databinding.ViewToolbarProgressBinding
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.util.IdnUrlGuard
import java.util.Locale
import io.github.word_sys.corsac.ui.settings.ThemeController

class BrowserToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    val binding: ViewBrowserToolbarBinding =
        ViewBrowserToolbarBinding.inflate(LayoutInflater.from(context), this)

    private val progressBinding: ViewToolbarProgressBinding =
        ViewToolbarProgressBinding.inflate(LayoutInflater.from(context), this, false)

    var onUrlClicked: (() -> Unit)? = null
    var onUrlLongClicked: (() -> Unit)? = null
    var onSecurityClicked: (() -> Unit)? = null
    var onReaderClicked: (() -> Unit)? = null
    var onReaderLongClicked: (() -> Unit)? = null
    var onReloadOrStopClicked: (() -> Unit)? = null
    var onTabsClicked: (() -> Unit)? = null
    var onTabsLongClicked: (() -> Unit)? = null
    var onPinnedExtensionClicked: (() -> Unit)? = null
    var onMenuClicked: (() -> Unit)? = null

    private var isPrivateMode = false
    private var isProgressAtTop = false
    private var wasLoading = false
    private var hasPinnedExtensionBitmap = false
    private var lastIsLoading: Boolean? = null
    private var lastShowReader: Boolean? = null
    private var lastTabCount: Int? = null
    private var progressAnimator: ObjectAnimator? = null
    private var primaryTint = ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
    private var secondaryTint = ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary)

    init {
        orientation = VERTICAL
        setBackgroundColor(ThemeController.resolveThemeColor(context, R.attr.corsacChromeBg, R.color.chrome_bg))
        elevation = 0f
        addView(progressBinding.root)

        binding.urlDisplay.setOnClickListener { onUrlClicked?.invoke() }
        binding.urlDisplay.setOnLongClickListener {
            val handler = onUrlLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        binding.btnSecurity.setOnClickListener { onSecurityClicked?.invoke() }
        binding.btnReader.setOnClickListener { onReaderClicked?.invoke() }
        binding.btnReader.setOnLongClickListener {
            val handler = onReaderLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        binding.btnReloadStop.setOnClickListener { onReloadOrStopClicked?.invoke() }
        binding.btnTabs.setOnClickListener { onTabsClicked?.invoke() }
        binding.btnTabs.setOnLongClickListener {
            val handler = onTabsLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        binding.btnPinnedExtension.setOnClickListener { onPinnedExtensionClicked?.invoke() }
        binding.btnMenu.setOnClickListener { onMenuClicked?.invoke() }

        setPrivateMode(false)
    }

    fun render(state: TabState) {
        if (state.isPrivate != isPrivateMode) {
            setPrivateMode(state.isPrivate)
        }

        binding.urlDisplay.text = formatDisplayUrl(state.url)

        val scheme = Uri.parse(state.url).scheme?.lowercase(Locale.ROOT)
        val idnInspection = IdnUrlGuard.inspectUrl(state.url)
        when {
            state.url.isBlank() || scheme == "about" -> {
                binding.btnSecurity.visibility = View.GONE
            }
            idnInspection?.isSuspicious == true -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_warning)
                val color = ContextCompat.getColor(context, R.color.chrome_security_insecure)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(color))
                binding.btnSecurity.contentDescription = context.getString(R.string.cd_security_idn_warning)
            }
            state.isSecure || scheme == "https" -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_lock)
                val color = ContextCompat.getColor(context, R.color.chrome_security_secure)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(color))
                binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
            }
            scheme == "file" -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_file_generic)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(secondaryTint))
                binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
            }
            else -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_warning)
                val color = ContextCompat.getColor(context, R.color.chrome_security_insecure)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(color))
                binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
            }
        }

        val showReader = state.isReaderable || state.isReaderActive
        if (lastShowReader == null) {
            binding.btnReader.visibility = if (showReader) View.VISIBLE else View.GONE
        } else if (lastShowReader != showReader) {
            if (showReader) {
                CorsacMotion.fadeIn(binding.btnReader, CorsacMotion.FAST_MS)
            } else {
                CorsacMotion.fadeOut(binding.btnReader, CorsacMotion.FAST_MS)
            }
        }
        lastShowReader = showReader
        binding.btnReader.isSelected = state.isReaderActive
        binding.btnReader.contentDescription = context.getString(
            if (state.isReaderActive) R.string.cd_exit_reader_mode else R.string.cd_reader_mode,
        )
        val readerTint = if (state.isReaderActive) {
            if (isPrivateMode) {
                ContextCompat.getColor(context, R.color.private_accent)
            } else {
                ThemeController.resolveThemeColor(context, R.attr.corsacChromeAccent, R.color.chrome_accent)
            }
        } else {
            primaryTint
        }
        ImageViewCompat.setImageTintList(binding.btnReader, ColorStateList.valueOf(readerTint))

        if (state.isLoading) {
            binding.btnReloadStop.setImageResource(R.drawable.ic_stop)
            binding.btnReloadStop.contentDescription = context.getString(R.string.cd_stop)
        } else {
            binding.btnReloadStop.setImageResource(R.drawable.ic_reload)
            binding.btnReloadStop.contentDescription = context.getString(R.string.cd_reload)
        }
        if (lastIsLoading != null && lastIsLoading != state.isLoading) {
            CorsacMotion.pulseIcon(binding.btnReloadStop, CorsacMotion.FAST_MS)
        }
        lastIsLoading = state.isLoading
        ImageViewCompat.setImageTintList(binding.btnReloadStop, ColorStateList.valueOf(primaryTint))
        updateProgress(state.isLoading, state.progress)
    }

    fun setProgressAtTop(atTop: Boolean) {
        if (atTop == isProgressAtTop) return
        isProgressAtTop = atTop
        removeView(progressBinding.root)
        if (atTop) {
            addView(progressBinding.root, 0)
        } else {
            addView(progressBinding.root)
        }
        (progressBinding.toolbarDivider.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.gravity = if (atTop) Gravity.TOP else Gravity.BOTTOM
            progressBinding.toolbarDivider.layoutParams = lp
        }
    }

    fun updateProgress(isLoading: Boolean, progress: Int) {
        val progressBar = progressBinding.toolbarProgress
        val clamped = progress.coerceIn(0, 100)
        val target = clamped * PROGRESS_SCALE

        if (isLoading) {
            progressBar.animate().cancel()
            if (!wasLoading || clamped == 0) {
                progressAnimator?.cancel()
                progressBar.progress = 0
            }
            progressBar.alpha = 1f
            progressBar.visibility = View.VISIBLE
            if (target > progressBar.progress) {
                progressAnimator?.cancel()
                progressAnimator = ObjectAnimator.ofInt(
                    progressBar,
                    "progress",
                    progressBar.progress,
                    target,
                ).apply {
                    duration = PROGRESS_ANIM_DURATION_MS
                    interpolator = DecelerateInterpolator()
                    start()
                }
            }
        } else if (wasLoading) {
            progressAnimator?.cancel()
            if (clamped >= 100 && progressBar.progress < MAX_PROGRESS) {
                progressAnimator = ObjectAnimator.ofInt(
                    progressBar,
                    "progress",
                    progressBar.progress,
                    MAX_PROGRESS,
                ).apply {
                    duration = PROGRESS_FINISH_DURATION_MS
                    interpolator = DecelerateInterpolator()
                    addListener(
                        object : AnimatorListenerAdapter() {
                            private var canceled = false

                            override fun onAnimationCancel(animation: Animator) {
                                canceled = true
                            }

                            override fun onAnimationEnd(animation: Animator) {
                                if (!canceled) {
                                    fadeOutProgress()
                                }
                            }
                        },
                    )
                    start()
                }
            } else {
                fadeOutProgress()
            }
        }
        wasLoading = isLoading
    }

    private fun fadeOutProgress() {
        val progressBar = progressBinding.toolbarProgress
        progressBar.animate()
            .alpha(0f)
            .setDuration(PROGRESS_FADE_DURATION_MS)
            .withEndAction {
                progressBar.visibility = View.INVISIBLE
                progressBar.progress = 0
                progressBar.alpha = 1f
            }
            .start()
    }

    override fun onDetachedFromWindow() {
        progressAnimator?.cancel()
        progressBinding.toolbarProgress.animate().cancel()
        CorsacMotion.cancelAndReset(binding.btnReader)
        CorsacMotion.cancelAndReset(binding.btnReloadStop)
        CorsacMotion.cancelAndReset(binding.tabCounterText)
        super.onDetachedFromWindow()
    }

    fun setTabCount(count: Int) {
        val clamped = count.coerceAtLeast(1)
        binding.tabCounterText.text = if (clamped > 99) "∞" else clamped.toString()
        if (lastTabCount != null && lastTabCount != clamped) {
            CorsacMotion.nudgeSwap(binding.tabCounterText, travelDp = 4f, durationMs = CorsacMotion.FAST_MS)
        }
        lastTabCount = clamped
    }

    fun setPinnedExtensionAction(action: ExtensionActionState?) {
        if (action == null) {
            hasPinnedExtensionBitmap = false
            binding.btnPinnedExtension.visibility = View.GONE
            return
        }
        binding.btnPinnedExtension.visibility = View.VISIBLE
        binding.btnPinnedExtension.isEnabled = action.enabled
        binding.btnPinnedExtension.alpha = if (action.enabled) 1f else 0.45f
        binding.btnPinnedExtension.contentDescription =
            action.title.ifBlank { action.extensionName }

        if (action.iconBitmap != null) {
            hasPinnedExtensionBitmap = true
            ImageViewCompat.setImageTintList(binding.pinnedExtensionIcon, null)
            binding.pinnedExtensionIcon.setImageBitmap(action.iconBitmap)
        } else {
            hasPinnedExtensionBitmap = false
            binding.pinnedExtensionIcon.setImageResource(R.drawable.ic_file_generic)
            ImageViewCompat.setImageTintList(
                binding.pinnedExtensionIcon,
                ColorStateList.valueOf(primaryTint),
            )
        }

        val badge = action.badgeText?.trim().orEmpty()
        if (badge.isNotEmpty()) {
            binding.pinnedExtensionBadge.visibility = View.VISIBLE
            binding.pinnedExtensionBadge.text = badge.take(4)
            binding.pinnedExtensionBadge.setBackgroundColor(
                action.badgeBackgroundColor ?: ThemeController.resolveThemeColor(context, R.attr.corsacChromeAccent, R.color.chrome_accent),
            )
            binding.pinnedExtensionBadge.setTextColor(
                action.badgeTextColor ?: ThemeController.resolveThemeColor(context, R.attr.corsacChromeOnAccent, R.color.chrome_on_accent),
            )
        } else {
            binding.pinnedExtensionBadge.visibility = View.GONE
        }
    }

    fun setContainer(container: TabContainer?) {
        if (container == null || isPrivateMode) {
            binding.toolbarContainerBadge.visibility = View.GONE
            return
        }
        val color = ContextCompat.getColor(context, container.colorResId)
        binding.toolbarContainerBadge.text = container.name.uppercase(Locale.ROOT)
        binding.toolbarContainerBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
        }
        binding.toolbarContainerBadge.setTextColor(ContextCompat.getColor(context, R.color.chrome_tile_text))
        binding.toolbarContainerBadge.visibility = View.VISIBLE
    }

    fun setPrivateMode(isPrivate: Boolean) {
        isPrivateMode = isPrivate
        if (isPrivate) {
            binding.toolbarContainerBadge.visibility = View.GONE
        }
        val toolbarColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_bg)
        } else {
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeBg, R.color.chrome_bg)
        }
        val urlSurfaceColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_surface)
        } else {
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeSurface, R.color.chrome_surface)
        }
        val dividerColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_divider)
        } else {
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeDivider, R.color.chrome_divider)
        }
        primaryTint = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_text)
        } else {
            ThemeController.resolveThemeColor(
                context,
                R.attr.corsacChromeTextPrimary,
                R.color.chrome_text_primary,
            )
        }
        secondaryTint = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_accent)
        } else {
            ThemeController.resolveThemeColor(
                context,
                R.attr.corsacChromeTextSecondary,
                R.color.chrome_text_secondary,
            )
        }

        setBackgroundColor(toolbarColor)
        val hairlinePx = resources.getDimensionPixelSize(R.dimen.chrome_hairline)
        (binding.urlPill.background?.mutate() as? GradientDrawable)?.apply {
            setColor(urlSurfaceColor)
            setStroke(hairlinePx, dividerColor)
        }
        progressBinding.toolbarDivider.setBackgroundColor(dividerColor)

        binding.urlDisplay.setTextColor(primaryTint)
        binding.urlDisplay.setHintTextColor(secondaryTint)

        val primaryList = ColorStateList.valueOf(primaryTint)
        ImageViewCompat.setImageTintList(binding.btnReloadStop, primaryList)
        ImageViewCompat.setImageTintList(binding.btnMenu, primaryList)
        ImageViewCompat.setImageTintList(binding.btnReader, primaryList)
        if (!hasPinnedExtensionBitmap) {
            ImageViewCompat.setImageTintList(binding.pinnedExtensionIcon, primaryList)
        }

        binding.tabCounterText.setTextColor(primaryTint)
        val strokeWidth = resources.getDimensionPixelSize(R.dimen.tab_counter_stroke)
        (binding.tabCounterText.background?.mutate() as? GradientDrawable)?.setStroke(
            strokeWidth,
            primaryTint,
        )

        val progressColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_accent)
        } else {
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeAccent, R.color.chrome_accent)
        }
        val progressLayer =
            (progressBinding.toolbarProgress.progressDrawable?.mutate() as? LayerDrawable)
                ?.findDrawableByLayerId(android.R.id.progress)
        if (progressLayer != null) {
            DrawableCompat.setTint(progressLayer, progressColor)
        }
    }

    fun formatDisplayUrl(url: String): CharSequence {
        val trimmed = url.trim()
        if (trimmed.isEmpty() ||
            trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("about:newtab", ignoreCase = true)
        ) {
            return ""
        }
        val uri = Uri.parse(trimmed)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "file") {
            return IncomingFileHandler.friendlyDisplayName(context.cacheDir, trimmed) ?: trimmed
        }
        if (scheme != "http" && scheme != "https") {
            return trimmed
        }
        val host = uri.host ?: return trimmed
        val prefix = "$scheme://"
        val withoutScheme = if (trimmed.startsWith(prefix, ignoreCase = true)) {
            trimmed.substring(prefix.length)
        } else {
            trimmed
        }
        val rawDisplay = if (withoutScheme.endsWith("/") && withoutScheme.indexOf('/') == withoutScheme.lastIndex) {
            withoutScheme.dropLast(1)
        } else {
            withoutScheme
        }
        val idnInspection = IdnUrlGuard.inspectUrl(trimmed)
        val displayHost: String
        val display: String
        if (idnInspection?.isSuspicious == true && !host.equals(idnInspection.asciiHost, ignoreCase = true)) {
            val rawHostIdx = rawDisplay.indexOf(host)
            if (rawHostIdx >= 0) {
                displayHost = idnInspection.asciiHost
                display = rawDisplay.substring(0, rawHostIdx) +
                    idnInspection.asciiHost +
                    rawDisplay.substring(rawHostIdx + host.length)
            } else {
                displayHost = host
                display = rawDisplay
            }
        } else {
            displayHost = host
            display = rawDisplay
        }
        val hostStart = display.indexOf(displayHost)
        if (hostStart < 0) return display
        val hostEnd = hostStart + displayHost.length
        return SpannableString(display).apply {
            setSpan(StyleSpan(Typeface.BOLD), hostStart, hostEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (hostStart > 0) {
                setSpan(
                    ForegroundColorSpan(secondaryTint),
                    0,
                    hostStart,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            if (hostEnd < display.length) {
                setSpan(
                    ForegroundColorSpan(secondaryTint),
                    hostEnd,
                    display.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
    }

    companion object {
        private const val PROGRESS_SCALE = 10
        private const val MAX_PROGRESS = 100 * PROGRESS_SCALE
        private const val PROGRESS_ANIM_DURATION_MS = 140L
        private const val PROGRESS_FINISH_DURATION_MS = 100L
        private const val PROGRESS_FADE_DURATION_MS = 200L
    }
}
