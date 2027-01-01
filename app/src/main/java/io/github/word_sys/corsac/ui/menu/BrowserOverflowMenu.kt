// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.menu

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.PopupBrowserMenuBinding
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.ui.extensions.ExtensionActionsAdapter
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class BrowserOverflowMenu(private val context: Context) {

    data class State(
        val canGoBack: Boolean = false,
        val canGoForward: Boolean,
        val isLoading: Boolean,
        val isBookmarked: Boolean,
        val canBookmark: Boolean = true,
        val isDesktopMode: Boolean,
        val isReaderable: Boolean,
        val isReaderActive: Boolean,
        val canOpenExternalApp: Boolean = false,
        val showBurnSession: Boolean = false,
        val showQuit: Boolean = false,
    )

    interface Callbacks {
        fun onBack() {}
        fun onBackLongClick() {}
        fun onForward() {}
        fun onForwardLongClick() {}
        fun onReloadOrStop() {}
        fun onToggleBookmark() {}
        fun onShare() {}
        fun onSiteInfo() {}
        fun onNewTab() {}
        fun onNewPrivateTab() {}
        fun onNewContainerTab() {}
        fun onBookmarks() {}
        fun onHistory() {}
        fun onDownloads() {}
        fun onExtensions() {}
        fun onFindInPage() {}
        fun onToggleDesktopSite() {}
        fun onToggleReaderMode() {}
        fun onReaderAppearance() {}
        fun onListenToArticle() {}
        fun onAddToHomeScreen() {}
        fun onSavePageOffline() {}
        fun onSaveAsPdf() {}
        fun onOpenInExternalApp() {}
        fun onSettings() {}
        fun onBurnSession() {}
        fun onQuit() {}
    }

    private var popupWindow: PopupWindow? = null

    val isShowing: Boolean
        get() = popupWindow?.isShowing == true

    internal val popupContentView: View?
        get() = popupWindow?.contentView

    fun show(
        anchor: View,
        toolbarPosition: ToolbarPosition,
        state: State,
        callbacks: Callbacks,
        extensionActions: List<ExtensionActionState> = emptyList(),
        onExtensionActionClick: ((ExtensionActionState) -> Unit)? = null,
        onExtensionActionLongClick: ((ExtensionActionState) -> Unit)? = null,
        onPopulateExtensions: ((LinearLayout) -> Unit)? = null,
    ) {
        dismiss()

        val binding = PopupBrowserMenuBinding.inflate(LayoutInflater.from(context))
        val density = context.resources.displayMetrics.density
        val tokens = ThemeController.activeTokens(context)
        val primaryTint = ColorStateList.valueOf(tokens.textPrimary)
        val disabledTint = ColorStateList.valueOf(tokens.textSecondary)
        val accentTint = ColorStateList.valueOf(tokens.accent)
        binding.menuQuickActionsRow.setBackgroundColor(tokens.bg)
        listOf(
            binding.menuDividerTop,
            binding.menuDividerTabs,
            binding.menuDividerTools,
            binding.menuDividerSettings,
        ).forEach { it.setBackgroundColor(tokens.divider) }
        listOf(
            binding.menuNewTab,
            binding.menuNewPrivateTab,
            binding.menuNewContainerTab,
            binding.menuBookmarks,
            binding.menuHistory,
            binding.menuDownloads,
            binding.menuExtensions,
            binding.menuFindInPage,
            binding.menuDesktopSiteLabel,
            binding.menuReaderMode,
            binding.menuReaderAppearance,
            binding.menuReaderListen,
            binding.menuAddToHome,
            binding.menuSavePageOffline,
            binding.menuSavePdf,
            binding.menuOpenExternalApp,
            binding.menuSettings,
            binding.menuQuit,
        ).forEach { it.setTextColor(tokens.textPrimary) }
        binding.menuBurnSession.setTextColor(
            ContextCompat.getColor(
                context,
                if (tokens.isDark) R.color.chrome_danger_dark else R.color.chrome_danger_light,
            ),
        )

        binding.menuBtnBack.isEnabled = state.canGoBack
        binding.menuBtnBack.alpha = if (state.canGoBack) 1f else 0.4f
        ImageViewCompat.setImageTintList(
            binding.menuBtnBack,
            if (state.canGoBack) primaryTint else disabledTint,
        )

        binding.menuBtnForward.isEnabled = state.canGoForward
        binding.menuBtnForward.alpha = if (state.canGoForward) 1f else 0.4f
        ImageViewCompat.setImageTintList(
            binding.menuBtnForward,
            if (state.canGoForward) primaryTint else disabledTint,
        )

        if (state.isLoading) {
            binding.menuBtnReloadStop.setImageResource(R.drawable.ic_stop)
            binding.menuBtnReloadStop.contentDescription = context.getString(R.string.cd_stop)
        } else {
            binding.menuBtnReloadStop.setImageResource(R.drawable.ic_reload)
            binding.menuBtnReloadStop.contentDescription = context.getString(R.string.cd_reload)
        }
        ImageViewCompat.setImageTintList(binding.menuBtnReloadStop, primaryTint)

        binding.menuBtnBookmark.isEnabled = state.canBookmark
        binding.menuBtnBookmark.alpha = if (state.canBookmark) 1f else 0.4f
        if (!state.canBookmark) {
            binding.menuBtnBookmark.setImageResource(R.drawable.ic_star_outline)
            binding.menuBtnBookmark.contentDescription = context.getString(R.string.cd_bookmark)
            ImageViewCompat.setImageTintList(binding.menuBtnBookmark, disabledTint)
        } else if (state.isBookmarked) {
            binding.menuBtnBookmark.setImageResource(R.drawable.ic_star_filled)
            binding.menuBtnBookmark.contentDescription = context.getString(R.string.cd_remove_bookmark)
            ImageViewCompat.setImageTintList(binding.menuBtnBookmark, accentTint)
        } else {
            binding.menuBtnBookmark.setImageResource(R.drawable.ic_star_outline)
            binding.menuBtnBookmark.contentDescription = context.getString(R.string.cd_bookmark)
            ImageViewCompat.setImageTintList(binding.menuBtnBookmark, primaryTint)
        }

        ImageViewCompat.setImageTintList(binding.menuBtnShare, primaryTint)
        ImageViewCompat.setImageTintList(binding.menuBtnSiteInfo, primaryTint)

        binding.menuDesktopSiteCheckbox.buttonDrawable = CorsacDrawableFactory.checkboxDrawable(
            context = context,
            uncheckedBorderColor = tokens.textSecondary,
            checkedFillColor = tokens.accent,
            checkedInnerColor = tokens.onAccent,
            shapeStyle = tokens.shapeStyle,
        )
        binding.menuDesktopSiteCheckbox.isChecked = state.isDesktopMode
        binding.menuDesktopSiteRow.isSelected = state.isDesktopMode
        val readerEnabled = state.isReaderable || state.isReaderActive
        binding.menuReaderMode.isEnabled = readerEnabled
        binding.menuReaderMode.alpha = if (readerEnabled) 1f else 0.45f
        binding.menuReaderAppearance.visibility = if (state.isReaderActive) View.VISIBLE else View.GONE
        binding.menuReaderListen.visibility = if (state.isReaderActive) View.VISIBLE else View.GONE
        binding.menuOpenExternalApp.visibility = if (state.canOpenExternalApp) View.VISIBLE else View.GONE
        binding.menuBurnSession.visibility = if (state.showBurnSession) View.VISIBLE else View.GONE
        binding.menuQuit.visibility = if (state.showQuit) View.VISIBLE else View.GONE

        if (extensionActions.isNotEmpty()) {
            ExtensionActionsAdapter.populateMenuStrip(
                container = binding.menuExtensionsSlot,
                actions = extensionActions,
                onActionClick = { action ->
                    dismiss()
                    onExtensionActionClick?.invoke(action)
                },
                onActionLongClick = onExtensionActionLongClick?.let { longClick ->
                    { action ->
                        dismiss()
                        longClick(action)
                    }
                },
                tokens = tokens,
            )
        } else if (onPopulateExtensions != null) {
            onPopulateExtensions(binding.menuExtensionsSlot)
            binding.menuExtensionsSlot.visibility =
                if (binding.menuExtensionsSlot.childCount > 0) View.VISIBLE else View.GONE
        }

        fun bindAction(view: View, action: () -> Unit) {
            view.setOnClickListener {
                dismiss()
                action()
            }
        }

        bindAction(binding.menuBtnBack, callbacks::onBack)
        binding.menuBtnBack.setOnLongClickListener {
            if (!state.canGoBack) return@setOnLongClickListener false
            dismiss()
            callbacks.onBackLongClick()
            true
        }
        bindAction(binding.menuBtnForward, callbacks::onForward)
        binding.menuBtnForward.setOnLongClickListener {
            if (!state.canGoForward) return@setOnLongClickListener false
            dismiss()
            callbacks.onForwardLongClick()
            true
        }
        bindAction(binding.menuBtnReloadStop, callbacks::onReloadOrStop)
        bindAction(binding.menuBtnBookmark, callbacks::onToggleBookmark)
        bindAction(binding.menuBtnShare, callbacks::onShare)
        bindAction(binding.menuBtnSiteInfo, callbacks::onSiteInfo)
        bindAction(binding.menuNewTab, callbacks::onNewTab)
        bindAction(binding.menuNewPrivateTab, callbacks::onNewPrivateTab)
        bindAction(binding.menuNewContainerTab, callbacks::onNewContainerTab)
        bindAction(binding.menuBookmarks, callbacks::onBookmarks)
        bindAction(binding.menuHistory, callbacks::onHistory)
        bindAction(binding.menuDownloads, callbacks::onDownloads)
        bindAction(binding.menuExtensions, callbacks::onExtensions)
        bindAction(binding.menuFindInPage, callbacks::onFindInPage)
        bindAction(binding.menuDesktopSiteRow, callbacks::onToggleDesktopSite)
        bindAction(binding.menuReaderMode, callbacks::onToggleReaderMode)
        bindAction(binding.menuReaderAppearance, callbacks::onReaderAppearance)
        bindAction(binding.menuReaderListen, callbacks::onListenToArticle)
        bindAction(binding.menuAddToHome, callbacks::onAddToHomeScreen)
        bindAction(binding.menuSavePageOffline, callbacks::onSavePageOffline)
        bindAction(binding.menuSavePdf, callbacks::onSaveAsPdf)
        bindAction(binding.menuOpenExternalApp, callbacks::onOpenInExternalApp)
        bindAction(binding.menuSettings, callbacks::onSettings)
        bindAction(binding.menuBurnSession, callbacks::onBurnSession)
        bindAction(binding.menuQuit, callbacks::onQuit)

        val widthPx = (268 * density).toInt()
        val displayMetrics = context.resources.displayMetrics
        val maxHeightPx = (displayMetrics.heightPixels * 0.78f).toInt()

        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST),
        )
        val measuredHeight = binding.root.measuredHeight.coerceAtMost(maxHeightPx)

        val popup = PopupWindow(
            binding.root,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = if (toolbarPosition == ToolbarPosition.TOP) {
                R.style.Animation_Corsac_PopupTop
            } else {
                R.style.Animation_Corsac_PopupBottom
            }
            setOnDismissListener { popupWindow = null }
        }
        ThemeApplier.applyPopupSurface(context, binding.root, popup, tokens)

        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + anchor.width - widthPx)
            .coerceIn(marginPx, displayMetrics.widthPixels - widthPx - marginPx)
        val y = if (toolbarPosition == ToolbarPosition.TOP) {
            (location[1] + anchor.height).coerceAtMost(displayMetrics.heightPixels - measuredHeight - marginPx)
        } else {
            (location[1] - measuredHeight).coerceAtLeast(marginPx)
        }

        popupWindow = popup
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
    }

    fun dismiss() {
        popupWindow?.dismiss()
        popupWindow = null
    }
}
