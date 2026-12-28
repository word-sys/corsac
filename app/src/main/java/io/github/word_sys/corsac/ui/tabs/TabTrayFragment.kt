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
import android.widget.LinearLayout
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
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.util.WindowSecurityHelper
import io.github.word_sys.corsac.ui.settings.ThemeController
import java.util.Locale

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
        fun getContainers(): List<TabContainer> = TabContainer.DEFAULT_CONTAINERS
        fun onNewTabInContainer(containerId: String?) = onNewTab(false)
        fun onCloseAllTabsInContainer(containerId: String) = onCloseAllTabs(false)
        fun onClearContainerData(containerId: String) {}
        fun onOpenContainerPicker() {}
        fun onOpenManageContainers() {}
        fun requestPrivateUnlock(onUnlocked: () -> Unit) {
            onUnlocked()
        }
    }

    private var _binding: DialogTabTrayBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private var adapter: TabTrayAdapter? = null
    private var menuPopup: PopupWindow? = null
    private var undoSnackbar: Snackbar? = null
    private var showingPrivate: Boolean = false
    private var selectedContainerId: String? = null
    private var currentSnapshot: TabStore.Snapshot = TabStore.Snapshot(emptyList(), null)
    private var containersById: Map<String, TabContainer> = emptyMap()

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
        setStyle(STYLE_NO_TITLE, ThemeController.dialogThemeStyleRes(requireContext()))
        showingPrivate = savedInstanceState?.getBoolean(KEY_SHOWING_PRIVATE)
            ?: arguments?.getBoolean(ARG_INITIAL_PRIVATE, false)
            ?: false
        selectedContainerId = savedInstanceState?.getString(KEY_SELECTED_CONTAINER_ID)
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

        refreshContainersCache()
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
            resolveContainer = { id ->
                if (id.isNullOrBlank()) null else containersById[id]
            },
        )
        adapter = trayAdapter

        binding.tabTrayRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.tabTrayRecycler.setHasFixedSize(true)
        binding.tabTrayRecycler.setItemViewCacheSize(12)
        binding.tabTrayRecycler.adapter = trayAdapter
        binding.tabTrayRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.tabTrayNormalBtn.setOnClickListener { switchPrivacy(false) }
        binding.tabTrayPrivateBtn.setOnClickListener {
            if (!showingPrivate && currentSnapshot.tabs.any { it.isPrivate }) {
                val hostCallbacks = callbacks
                if (hostCallbacks != null) {
                    hostCallbacks.requestPrivateUnlock {
                        if (isAdded && _binding != null) {
                            switchPrivacy(true)
                        }
                    }
                } else {
                    switchPrivacy(true)
                }
            } else {
                switchPrivacy(true)
            }
        }
        binding.tabTrayAdd.setOnClickListener {
            if (!showingPrivate && selectedContainerId != null) {
                callbacks?.onNewTabInContainer(selectedContainerId)
            } else {
                callbacks?.onNewTab(showingPrivate)
            }
            dismissAllowingStateLoss()
        }
        binding.tabTrayAdd.setOnLongClickListener {
            if (showingPrivate) return@setOnLongClickListener false
            dismissAllowingStateLoss()
            callbacks?.onOpenContainerPicker()
            true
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
        outState.putString(KEY_SELECTED_CONTAINER_ID, selectedContainerId)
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
        containersById = emptyMap()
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
        val ctx = dialog?.context ?: requireContext()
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
        val ctx = dialog?.context ?: requireContext()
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

        ThemeController.applyDialogSystemBars(
            dialog,
            ctx,
            forceDarkBarColor = if (showingPrivate) bg else null,
        )
        val protectPrivate = CorsacPreferences(ctx).privateFlagSecureEnabled
        WindowSecurityHelper.applySecureFlag(
            dialog?.window,
            WindowSecurityHelper.shouldApplySecureFlag(showingPrivate, protectPrivate),
        )

        val showContainerBar = !showingPrivate
        binding.tabTrayContainerScroll.visibility = if (showContainerBar) View.VISIBLE else View.GONE
        binding.tabTrayContainerDivider.visibility = if (showContainerBar) View.VISIBLE else View.GONE
        binding.tabTrayContainerScroll.setBackgroundColor(
            ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeSurface, R.color.chrome_surface),
        )
        binding.tabTrayContainerDivider.setBackgroundColor(divider)

        adapter?.setPrivacyMode(showingPrivate)
    }

    private fun refreshContainersCache(): List<TabContainer> {
        val containers = callbacks?.getContainers().orEmpty()
        containersById = if (containers.isEmpty()) emptyMap() else containers.associateBy { it.id }
        return containers
    }

    private fun renderContainerChips(containers: List<TabContainer>) {
        if (showingPrivate) return
        val ctx = dialog?.context ?: requireContext()
        val bar = binding.tabTrayContainerBar
        bar.removeAllViews()
        val density = ctx.resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (5 * density).toInt()
        val marginEnd = (6 * density).toInt()
        val strokePx = (1f * density).toInt().coerceAtLeast(1)
        val surfaceBg = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeSurfaceElevated, R.color.chrome_surface_elevated)
        val dividerColor = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val textPrimary = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
        val accentColor = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent)
        val onAccent = ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeOnAccent, R.color.chrome_on_accent)
        val tileText = ContextCompat.getColor(ctx, R.color.chrome_tile_text)

        if (selectedContainerId != null && !containersById.containsKey(selectedContainerId)) {
            selectedContainerId = null
        }

        fun makeChip(label: String, isSelected: Boolean, chipColor: Int): TextView {
            return TextView(ctx).apply {
                text = label
                textSize = 11f
                isSingleLine = true
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(padH, padV, padH, padV)
                setTextColor(
                    if (isSelected) {
                        if (chipColor == accentColor) onAccent else tileText
                    } else {
                        textPrimary
                    },
                )
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(if (isSelected) chipColor else surfaceBg)
                    setStroke(strokePx, if (isSelected) chipColor else dividerColor)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    setMargins(0, 0, marginEnd, 0)
                }
                isClickable = true
                isFocusable = true
            }
        }

        val allChip = makeChip(
            label = ctx.getString(R.string.tab_tray_container_all).uppercase(Locale.ROOT),
            isSelected = selectedContainerId == null,
            chipColor = accentColor,
        ).apply {
            setOnClickListener {
                if (selectedContainerId != null) {
                    selectedContainerId = null
                    renderTabs()
                }
            }
        }
        bar.addView(allChip)

        containers.forEach { container ->
            val count = currentSnapshot.tabs.count { !it.isPrivate && it.containerId == container.id }
            val label = if (count > 0) "${container.name} ($count)" else container.name
            val chipColor = ContextCompat.getColor(ctx, container.colorResId)
            val chip = makeChip(
                label = label.uppercase(Locale.ROOT),
                isSelected = selectedContainerId == container.id,
                chipColor = chipColor,
            ).apply {
                setOnClickListener {
                    selectedContainerId = if (selectedContainerId == container.id) null else container.id
                    renderTabs()
                }
                setOnLongClickListener {
                    showContainerActionsDialog(container)
                    true
                }
            }
            bar.addView(chip)
        }
    }

    private fun showContainerActionsDialog(container: TabContainer) {
        val ctx = dialog?.context ?: requireContext()
        val actions = arrayOf(
            ctx.getString(R.string.container_action_new_tab, container.name),
            ctx.getString(R.string.container_action_clear_data, container.name),
        )
        AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(container.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        callbacks?.onNewTabInContainer(container.id)
                        dismissAllowingStateLoss()
                    }
                    1 -> callbacks?.onClearContainerData(container.id)
                }
            }
            .setNeutralButton(R.string.tab_tray_manage_containers) { _, _ ->
                dismissAllowingStateLoss()
                callbacks?.onOpenManageContainers()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun renderTabs() {
        val containers = refreshContainersCache()
        renderContainerChips(containers)
        val activeFilter = if (showingPrivate) null else selectedContainerId
        val filtered = currentSnapshot.tabs.filter { tab ->
            tab.isPrivate == showingPrivate &&
                (activeFilter == null || tab.containerId == activeFilter)
        }
        adapter?.setActiveTabId(currentSnapshot.activeTabId)
        adapter?.submitList(filtered)

        val isEmpty = filtered.isEmpty()
        binding.tabTrayRecycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.tabTrayEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.tabTrayEmpty.text = when {
            showingPrivate -> getString(R.string.tab_tray_empty_private)
            activeFilter != null -> {
                val containerName = containersById[activeFilter]?.name ?: activeFilter
                getString(R.string.container_empty_filter, containerName)
            }
            else -> getString(R.string.tab_tray_empty_normal)
        }

        val menuEnabled = !showingPrivate || !isEmpty
        binding.tabTrayMenu.isEnabled = menuEnabled
        binding.tabTrayMenu.alpha = if (menuEnabled) 1f else 0.4f
    }

    private fun showTrayMenu(anchor: View) {
        menuPopup?.dismiss()
        val ctx = dialog?.context ?: requireContext()
        val density = ctx.resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (12 * density).toInt()

        val bgColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_surface) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeSurfaceElevated, R.color.chrome_surface_elevated)
        val borderColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val textColor = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun addMenuItem(label: String, onClick: () -> Unit) {
            list.addView(
                TextView(ctx).apply {
                    text = label
                    setTextColor(textColor)
                    textSize = 14f
                    setPadding(padH, padV, padH, padV)
                    background = ContextCompat.getDrawable(ctx, R.drawable.bg_sharp_ripple)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        menuPopup?.dismiss()
                        onClick()
                    }
                },
            )
        }

        if (!showingPrivate) {
            addMenuItem(ctx.getString(R.string.tab_tray_new_container_tab)) {
                dismissAllowingStateLoss()
                callbacks?.onOpenContainerPicker()
            }
            addMenuItem(ctx.getString(R.string.tab_tray_manage_containers)) {
                dismissAllowingStateLoss()
                callbacks?.onOpenManageContainers()
            }
        }

        val activeFilter = if (showingPrivate) null else selectedContainerId
        val hasVisibleTabs = currentSnapshot.tabs.any { tab ->
            tab.isPrivate == showingPrivate && (activeFilter == null || tab.containerId == activeFilter)
        }
        if (hasVisibleTabs) {
            addMenuItem(ctx.getString(R.string.tab_tray_close_all)) {
                confirmCloseAll()
            }
        }

        val popupBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bgColor)
            setStroke((1f * density).toInt().coerceAtLeast(1), borderColor)
        }
        val widthPx = (200 * density).toInt()
        val popup = PopupWindow(
            list,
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
        val activeFilter = if (showingPrivate) null else selectedContainerId
        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setMessage(R.string.tab_tray_close_all)
            .setPositiveButton(R.string.tab_tray_close_all) { _, _ ->
                if (activeFilter != null) {
                    callbacks?.onCloseAllTabsInContainer(activeFilter)
                } else {
                    callbacks?.onCloseAllTabs(showingPrivate)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        const val TAG = "TabTrayFragment"
        private const val ARG_INITIAL_PRIVATE = "initial_private"
        private const val KEY_SHOWING_PRIVATE = "showing_private"
        private const val KEY_SELECTED_CONTAINER_ID = "selected_container_id"

        fun newInstance(initialPrivate: Boolean = false): TabTrayFragment {
            return TabTrayFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_INITIAL_PRIVATE, initialPrivate)
                }
            }
        }
    }
}
