// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.tabs

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogTabTrayBinding
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.util.WindowSecurityHelper
import io.github.word_sys.corsac.ui.settings.ThemeController

class TabTrayFragment : DialogFragment() {

    interface Callbacks {
        fun getTabsSnapshot(): TabStore.Snapshot
        fun addTabsListener(listener: TabStore.Listener)
        fun removeTabsListener(listener: TabStore.Listener)
        fun onSelectTab(tab: TabModel)
        fun onCloseTab(tab: TabModel)
        fun onNewTab(isPrivate: Boolean)
        fun onCloseAllTabs(isPrivate: Boolean)
        fun loadTabThumbnail(tab: TabModel, onResult: (Bitmap?) -> Unit)
        fun onUndoCloseTab()
        fun onTabTrayDismissed() {}
    }

    private var _binding: DialogTabTrayBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private var adapter: TabTrayAdapter? = null
    private var menuPopup: PopupWindow? = null
    private var undoSnackbar: Snackbar? = null
    private var showingPrivate: Boolean = false
    private var currentSnapshot: TabStore.Snapshot = TabStore.Snapshot(emptyList(), null)

    private val tabsListener = TabStore.Listener { snapshot ->
        val view = _binding?.root ?: return@Listener
        view.post {
            if (_binding != null) {
                currentSnapshot = snapshot
                renderTabs()
            }
        }
    }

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
        setStyle(STYLE_NO_TITLE, R.style.Theme_Corsac)
        showingPrivate = savedInstanceState?.getBoolean(KEY_SHOWING_PRIVATE)
            ?: arguments?.getBoolean(ARG_INITIAL_PRIVATE, false)
            ?: false
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return super.onCreateDialog(savedInstanceState).apply {
            window?.setElevation(0f)
            window?.setWindowAnimations(R.style.Animation_Corsac_Panel)
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        val protectPrivate = CorsacPreferences(requireContext()).privateFlagSecureEnabled
        WindowSecurityHelper.applySecureFlag(
            dialog?.window,
            WindowSecurityHelper.shouldApplySecureFlag(showingPrivate, protectPrivate),
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogTabTrayBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val trayAdapter = TabTrayAdapter(
            onSelectTab = { tab ->
                callbacks?.onSelectTab(tab)
                dismissAllowingStateLoss()
            },
            onCloseTab = { tab ->
                callbacks?.onCloseTab(tab)
            },
            loadThumbnail = { tab, onResult ->
                callbacks?.loadTabThumbnail(tab, onResult) ?: onResult(null)
            },
        )
        adapter = trayAdapter

        binding.tabTrayRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.tabTrayRecycler.adapter = trayAdapter
        binding.tabTrayRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.tabTrayNormalBtn.setOnClickListener { switchPrivacy(false) }
        binding.tabTrayPrivateBtn.setOnClickListener { switchPrivacy(true) }
        binding.tabTrayAdd.setOnClickListener {
            callbacks?.onNewTab(showingPrivate)
            dismissAllowingStateLoss()
        }
        binding.tabTrayMenu.setOnClickListener { anchor -> showTrayMenu(anchor) }
        binding.tabTrayClose.setOnClickListener { dismissAllowingStateLoss() }

        val host = callbacks
        if (host != null) {
            currentSnapshot = host.getTabsSnapshot()
            host.addTabsListener(tabsListener)
        }

        applyTheme()
        renderTabs()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_SHOWING_PRIVATE, showingPrivate)
    }

    override fun onDestroyView() {
        callbacks?.removeTabsListener(tabsListener)
        undoSnackbar?.dismiss()
        undoSnackbar = null
        menuPopup?.dismiss()
        menuPopup = null
        binding.tabTrayRecycler.itemAnimator?.endAnimations()
        CorsacMotion.cancelAndReset(binding.tabTrayRecycler)
        CorsacMotion.cancelAndReset(binding.tabTrayEmpty)
        binding.tabTrayRecycler.adapter = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        callbacks?.onTabTrayDismissed()
    }

    fun showUndoSnackbar(closedCount: Int, isPrivate: Boolean) {
        val root = _binding?.tabTrayRoot ?: return
        undoSnackbar?.dismiss()
        val ctx = requireContext()
        val message = if (closedCount == 1) {
            getString(R.string.tab_closed_single)
        } else {
            getString(R.string.tab_closed_multiple, closedCount)
        }
        val bgColor = if (isPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_surface) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeSurfaceElevated, R.color.chrome_surface_elevated)
        val borderColor = if (isPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val textColor = if (isPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
        val actionColor = if (isPrivate) ContextCompat.getColor(ctx, R.color.private_accent) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent)
        val strokePx = ctx.resources.displayMetrics.density.toInt().coerceAtLeast(1)
        val snackbar = Snackbar.make(root, message, TabManager.UNDO_TIMEOUT_MS.toInt())
            .setAction(R.string.action_undo) { callbacks?.onUndoCloseTab() }
            .setTextColor(textColor)
            .setActionTextColor(actionColor)
        snackbar.view.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(bgColor)
                setStroke(strokePx, borderColor)
            }
            elevation = 0f
        }
        undoSnackbar = snackbar
        snackbar.show()
    }

    private fun switchPrivacy(isPrivate: Boolean) {
        if (showingPrivate == isPrivate) return
        showingPrivate = isPrivate
        applyTheme()
        renderTabs()
        CorsacMotion.nudgeSwap(binding.tabTrayRecycler, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
        CorsacMotion.nudgeSwap(binding.tabTrayEmpty, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
    }

    private fun applyTheme() {
        val ctx = requireContext()
        val bg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_bg) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeBg, R.color.chrome_bg)
        val divider = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val textPrimary = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
        val textSecondary = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary)
        val normalAccent = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent)
        val privateAccent = ContextCompat.getColor(ctx, R.color.private_accent)

        binding.tabTrayRoot.setBackgroundColor(bg)
        binding.tabTrayHeader.setBackgroundColor(bg)
        binding.tabTrayDivider.setBackgroundColor(divider)
        binding.tabTrayEmpty.setTextColor(textSecondary)

        binding.tabTrayNormalLabel.setTextColor(if (showingPrivate) textSecondary else normalAccent)
        binding.tabTrayNormalLabel.alpha = if (showingPrivate) 0.72f else 1f
        binding.tabTrayNormalIndicator.setBackgroundColor(normalAccent)
        binding.tabTrayNormalIndicator.visibility =
            if (showingPrivate) View.INVISIBLE else View.VISIBLE

        binding.tabTrayPrivateLabel.setTextColor(if (showingPrivate) privateAccent else textSecondary)
        binding.tabTrayPrivateLabel.alpha = 1f
        binding.tabTrayPrivateIndicator.setBackgroundColor(privateAccent)
        binding.tabTrayPrivateIndicator.visibility =
            if (showingPrivate) View.VISIBLE else View.INVISIBLE

        val privateIconTint = ColorStateList.valueOf(
            if (showingPrivate) privateAccent else textSecondary,
        )
        ImageViewCompat.setImageTintList(binding.tabTrayPrivateIcon, privateIconTint)

        val iconTint = ColorStateList.valueOf(textPrimary)
        ImageViewCompat.setImageTintList(binding.tabTrayAdd, iconTint)
        ImageViewCompat.setImageTintList(binding.tabTrayMenu, iconTint)
        ImageViewCompat.setImageTintList(binding.tabTrayClose, iconTint)

        dialog?.window?.statusBarColor = bg
        dialog?.window?.navigationBarColor = bg
        val protectPrivate = CorsacPreferences(requireContext()).privateFlagSecureEnabled
        WindowSecurityHelper.applySecureFlag(
            dialog?.window,
            WindowSecurityHelper.shouldApplySecureFlag(showingPrivate, protectPrivate),
        )

        adapter?.setPrivacyMode(showingPrivate)
    }

    private fun renderTabs() {
        val filtered = currentSnapshot.tabs.filter { it.isPrivate == showingPrivate }
        adapter?.setActiveTabId(currentSnapshot.activeTabId)
        adapter?.submitList(filtered)

        val isEmpty = filtered.isEmpty()
        binding.tabTrayRecycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.tabTrayEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.tabTrayEmpty.setText(
            if (showingPrivate) R.string.tab_tray_empty_private else R.string.tab_tray_empty_normal,
        )

        binding.tabTrayMenu.isEnabled = !isEmpty
        binding.tabTrayMenu.alpha = if (isEmpty) 0.4f else 1f
    }

    private fun showTrayMenu(anchor: View) {
        menuPopup?.dismiss()
        val ctx = requireContext()
        val density = ctx.resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (12 * density).toInt()

        val bgColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_surface) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeSurfaceElevated, R.color.chrome_surface_elevated)
        val borderColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val textColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)

        val item = TextView(ctx).apply {
            text = ctx.getString(R.string.tab_tray_close_all)
            setTextColor(textColor)
            textSize = 14f
            setPadding(padH, padV, padH, padV)
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_sharp_ripple)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                menuPopup?.dismiss()
                confirmCloseAll()
            }
        }

        val popupBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bgColor)
            setStroke((1f * density).toInt().coerceAtLeast(1), borderColor)
        }
        val widthPx = (180 * density).toInt()
        val popup = PopupWindow(
            item,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = R.style.Animation_Corsac_PopupTop
            setBackgroundDrawable(popupBackground)
            setOnDismissListener { menuPopup = null }
        }

        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + anchor.width - widthPx)
            .coerceIn(marginPx, ctx.resources.displayMetrics.widthPixels - widthPx - marginPx)
        val y = location[1] + anchor.height

        menuPopup = popup
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
    }

    private fun confirmCloseAll() {
        AlertDialog.Builder(requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setMessage(R.string.tab_tray_close_all)
            .setPositiveButton(R.string.tab_tray_close_all) { _, _ ->
                callbacks?.onCloseAllTabs(showingPrivate)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        const val TAG = "TabTrayFragment"
        private const val ARG_INITIAL_PRIVATE = "initial_private"
        private const val KEY_SHOWING_PRIVATE = "showing_private"

        fun newInstance(initialPrivate: Boolean = false): TabTrayFragment {
            return TabTrayFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_INITIAL_PRIVATE, initialPrivate)
                }
            }
        }
    }
}
