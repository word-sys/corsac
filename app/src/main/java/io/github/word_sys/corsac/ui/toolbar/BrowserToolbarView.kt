// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewBrowserToolbarBinding
import io.github.word_sys.corsac.engine.TabState
import java.util.Locale

class BrowserToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    val binding: ViewBrowserToolbarBinding =
        ViewBrowserToolbarBinding.inflate(LayoutInflater.from(context), this)

    var onUrlClicked: (() -> Unit)? = null
    var onSecurityClicked: (() -> Unit)? = null
    var onReaderClicked: (() -> Unit)? = null
    var onReloadOrStopClicked: (() -> Unit)? = null
    var onTabsClicked: (() -> Unit)? = null
    var onMenuClicked: (() -> Unit)? = null

    private var isPrivateMode = false
    private var primaryTint = ContextCompat.getColor(context, R.color.corsac_text_primary)
    private var secondaryTint = ContextCompat.getColor(context, R.color.corsac_text_secondary)

    init {
        orientation = VERTICAL
        setBackgroundColor(ContextCompat.getColor(context, R.color.corsac_toolbar))
        elevation = 2f * resources.displayMetrics.density

        binding.urlDisplay.setOnClickListener { onUrlClicked?.invoke() }
        binding.btnSecurity.setOnClickListener { onSecurityClicked?.invoke() }
        binding.btnReader.setOnClickListener { onReaderClicked?.invoke() }
        binding.btnReloadStop.setOnClickListener { onReloadOrStopClicked?.invoke() }
        binding.btnTabs.setOnClickListener { onTabsClicked?.invoke() }
        binding.btnMenu.setOnClickListener { onMenuClicked?.invoke() }

        setPrivateMode(false)
    }

    fun render(state: TabState) {
        if (state.isPrivate != isPrivateMode) {
            setPrivateMode(state.isPrivate)
        }

        binding.urlDisplay.text = formatDisplayUrl(state.url)

        val scheme = Uri.parse(state.url).scheme?.lowercase(Locale.ROOT)
        when {
            state.url.isBlank() || scheme == "about" -> {
                binding.btnSecurity.visibility = View.GONE
            }
            state.isSecure || scheme == "https" -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_lock)
                val color = ContextCompat.getColor(context, R.color.corsac_security_secure)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(color))
            }
            else -> {
                binding.btnSecurity.visibility = View.VISIBLE
                binding.btnSecurity.setImageResource(R.drawable.ic_warning)
                val color = ContextCompat.getColor(context, R.color.corsac_security_insecure)
                ImageViewCompat.setImageTintList(binding.btnSecurity, ColorStateList.valueOf(color))
            }
        }

        val showReader = state.isReaderable || state.isReaderActive
        binding.btnReader.visibility = if (showReader) View.VISIBLE else View.GONE
        val readerTint = if (state.isReaderActive) {
            val accentRes = if (isPrivateMode) R.color.corsac_private_accent else R.color.corsac_accent
            ContextCompat.getColor(context, accentRes)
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
        ImageViewCompat.setImageTintList(binding.btnReloadStop, ColorStateList.valueOf(primaryTint))
    }

    fun setTabCount(count: Int) {
        binding.tabCounterText.text = if (count > 99) "∞" else count.coerceAtLeast(1).toString()
    }

    fun setPrivateMode(isPrivate: Boolean) {
        isPrivateMode = isPrivate
        val toolbarColor = ContextCompat.getColor(
            context,
            if (isPrivate) R.color.corsac_private_toolbar else R.color.corsac_toolbar,
        )
        val pillColor = ContextCompat.getColor(
            context,
            if (isPrivate) R.color.corsac_private_bg else R.color.corsac_url_pill,
        )
        primaryTint = if (isPrivate) {
            Color.WHITE
        } else {
            ContextCompat.getColor(context, R.color.corsac_text_primary)
        }
        secondaryTint = ContextCompat.getColor(
            context,
            if (isPrivate) R.color.corsac_private_accent else R.color.corsac_text_secondary,
        )

        setBackgroundColor(toolbarColor)
        (binding.urlPill.background?.mutate() as? GradientDrawable)?.setColor(pillColor)
        binding.urlDisplay.setTextColor(primaryTint)
        binding.urlDisplay.setHintTextColor(secondaryTint)

        val primaryList = ColorStateList.valueOf(primaryTint)
        ImageViewCompat.setImageTintList(binding.btnReloadStop, primaryList)
        ImageViewCompat.setImageTintList(binding.btnMenu, primaryList)
        ImageViewCompat.setImageTintList(binding.btnReader, primaryList)

        binding.tabCounterText.setTextColor(primaryTint)
        val strokeWidth = resources.getDimensionPixelSize(R.dimen.tab_counter_stroke)
        (binding.tabCounterText.background?.mutate() as? GradientDrawable)?.setStroke(
            strokeWidth,
            primaryTint,
        )
    }

    fun formatDisplayUrl(url: String): CharSequence {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.equals("about:home", ignoreCase = true)) {
            return ""
        }
        val uri = Uri.parse(trimmed)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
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
        val display = if (withoutScheme.endsWith("/") && withoutScheme.indexOf('/') == withoutScheme.lastIndex) {
            withoutScheme.dropLast(1)
        } else {
            withoutScheme
        }
        val hostStart = display.indexOf(host)
        if (hostStart < 0) return display
        val hostEnd = hostStart + host.length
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
}
