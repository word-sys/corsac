// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.tabs

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogEditBookmarkBinding
import io.github.word_sys.corsac.databinding.DialogTabTrayBinding
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabExportHelper
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import io.github.word_sys.corsac.util.WindowSecurityHelper
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.CustomThemeSpec
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.util.UrlClassifier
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
        fun onTogglePinTab(tab: TabModel) {}
        fun getRecentlyClosedTabs(): List<TabManager.RecentlyClosedTab> = emptyList()
        fun onReopenRecentlyClosedTab(entry: TabManager.RecentlyClosedTab) {}
        fun onClearRecentlyClosedTabs() {}
        fun getSleepableBackgroundTabCount(): Int = 0
        fun onSleepBackgroundTabs(): Int = 0
        fun onBookmarkAllTabs(folderTitle: String, tabs: List<TabExportHelper.ExportableTab>) {}
        fun onShareExportedTabs(title: String, content: String) {}
        fun onSaveExportedTabs(
            format: TabExportHelper.Format,
            suggestedFileName: String,
            content: String,
        ) {}
        fun requestPrivateUnlock(onUnlocked: () -> Unit) {
            onUnlocked()
        }
    }

    private var _binding: DialogTabTrayBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private var adapter: TabTrayAdapter? = null
    private var swipeHelper: ItemTouchHelper? = null
    private var menuPopup: PopupWindow? = null
    private var undoSnackbar: Snackbar? = null
    private var showingPrivate: Boolean = false
    private var selectedContainerId: String? = null
    private var searchQuery: String = ""
    private var searchExplicitVisibility: Boolean? = null
    private var updatingSearchField: Boolean = false
    private var currentSnapshot: TabStore.Snapshot = TabStore.Snapshot(emptyList(), null)
    private data class ContainerChipSummary(
        val id: String,
        val name: String,
        val colorResId: Int,
        val count: Int,
    )

    private data class ContainerChipsKey(
        val selectedContainerId: String?,
        val normalCount: Int,
        val containers: List<ContainerChipSummary>,
        val tokens: ResolvedThemeTokens,
    )

    private var containersById: Map<String, TabContainer> = emptyMap()
    private var lastContainerChipsKey: ContainerChipsKey? = null
    internal var containerChipRebuildCountForTesting: Int = 0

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
        searchQuery = savedInstanceState?.getString(KEY_SEARCH_QUERY).orEmpty()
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
        EdgeToEdgeHelper.enableEdgeToEdge(dialog?.window)
        _binding?.tabTrayRoot?.let { ViewCompat.requestApplyInsets(it) }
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
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = dialog?.window,
            rootView = binding.tabTrayRoot,
            includeIme = true,
        )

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
            onTogglePinTab = { tab ->
                callbacks?.onTogglePinTab(tab)
            },
        )
        adapter = trayAdapter

        binding.tabTrayRecycler.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.tabTrayRecycler.setHasFixedSize(true)
        binding.tabTrayRecycler.setItemViewCacheSize(12)
        binding.tabTrayRecycler.adapter = trayAdapter
        binding.tabTrayRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()
        swipeHelper?.attachToRecyclerView(null)
        swipeHelper = ItemTouchHelper(
            object : ItemTouchHelper.SimpleCallback(
                0,
                ItemTouchHelper.START or ItemTouchHelper.END,
            ) {
                override fun onMove(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder,
                ): Boolean = false

                override fun getSwipeDirs(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                ): Int {
                    val pos = viewHolder.bindingAdapterPosition
                    val tab = trayAdapter.currentList.getOrNull(pos)
                    return if (canSwipeCloseTab(tab)) {
                        super.getSwipeDirs(recyclerView, viewHolder)
                    } else {
                        0
                    }
                }

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                    val pos = viewHolder.bindingAdapterPosition
                    val tab = trayAdapter.currentList.getOrNull(pos) ?: return
                    if (!canSwipeCloseTab(tab)) {
                        trayAdapter.notifyItemChanged(pos)
                        return
                    }
                    callbacks?.onCloseTab(tab)
                }

                override fun onChildDraw(
                    c: Canvas,
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                    dX: Float,
                    dY: Float,
                    actionState: Int,
                    isCurrentlyActive: Boolean,
                ) {
                    val width = viewHolder.itemView.width
                    if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && width > 0) {
                        val fraction = (kotlin.math.abs(dX) / width.toFloat()).coerceIn(0f, 1f)
                        viewHolder.itemView.alpha = 1f - 0.65f * fraction
                    }
                    super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                }

                override fun clearView(
                    recyclerView: RecyclerView,
                    viewHolder: RecyclerView.ViewHolder,
                ) {
                    viewHolder.itemView.alpha = 1f
                    super.clearView(recyclerView, viewHolder)
                }
            },
        ).also { it.attachToRecyclerView(binding.tabTrayRecycler) }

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
        binding.tabTraySearchToggle.setOnClickListener { toggleSearchBar() }
        binding.tabTraySearchClear.setOnClickListener {
            binding.tabTraySearchInput.setText("")
        }
        binding.tabTraySearchInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (updatingSearchField) return
                    searchQuery = s?.toString().orEmpty()
                    renderTabs()
                }
            },
        )
        if (searchQuery.isNotEmpty()) {
            updatingSearchField = true
            try {
                binding.tabTraySearchInput.setText(searchQuery)
                binding.tabTraySearchInput.setSelection(searchQuery.length)
            } finally {
                updatingSearchField = false
            }
        }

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
        outState.putString(KEY_SEARCH_QUERY, searchQuery)
    }

    override fun onDestroyView() {
        callbacks?.removeTabsListener(tabsListener)
        undoSnackbar?.dismiss()
        undoSnackbar = null
        menuPopup?.dismiss()
        menuPopup = null
        binding.tabTrayRecycler.itemAnimator?.endAnimations()
        swipeHelper?.attachToRecyclerView(null)
        swipeHelper = null
        CorsacMotion.cancelAndReset(binding.tabTrayRecycler)
        CorsacMotion.cancelAndReset(binding.tabTrayEmpty)
        binding.tabTrayRecycler.adapter = null
        adapter = null
        containersById = emptyMap()
        lastContainerChipsKey = null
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
        val tokens = ThemeController.activeTokens(ctx)
        val effectiveTokens = effectiveTokensForMode(ctx, tokens, isPrivate)
        val bgColor = effectiveTokens.surfaceElevated
        val borderColor = effectiveTokens.divider
        val textColor = effectiveTokens.textPrimary
        val actionColor = if (isPrivate) {
            tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent)
        } else {
            tokens.accent
        }
        val strokePx = effectiveTokens.strokeWidthPx(ctx.resources.displayMetrics.density)
        val snackbar = Snackbar.make(root, message, TabManager.UNDO_TIMEOUT_MS.toInt())
            .setAction(R.string.action_undo) { callbacks?.onUndoCloseTab() }
            .setTextColor(textColor)
            .setActionTextColor(actionColor)
        snackbar.view.apply {
            background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = bgColor,
                strokeColor = borderColor,
                shapeStyle = effectiveTokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
            elevation = 0f
        }
        undoSnackbar = snackbar
        snackbar.show()
    }

    fun showTrayMessage(message: String, isPrivate: Boolean = showingPrivate) {
        val root = _binding?.tabTrayRoot ?: return
        undoSnackbar?.dismiss()
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        val effectiveTokens = effectiveTokensForMode(ctx, tokens, isPrivate)
        val strokePx = effectiveTokens.strokeWidthPx(ctx.resources.displayMetrics.density)
        val snackbar = Snackbar.make(root, message, Snackbar.LENGTH_SHORT)
            .setTextColor(effectiveTokens.textPrimary)
        snackbar.view.apply {
            background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = effectiveTokens.surfaceElevated,
                strokeColor = effectiveTokens.divider,
                shapeStyle = effectiveTokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
            elevation = 0f
        }
        undoSnackbar = snackbar
        snackbar.show()
    }

    private fun toggleSearchBar() {
        val currentlyVisible = binding.tabTraySearchBar.visibility == View.VISIBLE
        if (currentlyVisible) {
            searchExplicitVisibility = false
            clearSearchQuery()
        } else {
            searchExplicitVisibility = true
            renderTabs()
            binding.tabTraySearchInput.requestFocus()
            return
        }
        renderTabs()
    }

    private fun clearSearchQuery() {
        if (searchQuery.isEmpty() && binding.tabTraySearchInput.text.isNullOrEmpty()) return
        searchQuery = ""
        updatingSearchField = true
        try {
            binding.tabTraySearchInput.setText("")
        } finally {
            updatingSearchField = false
        }
    }

    private fun effectiveTokensForMode(
        ctx: Context,
        tokens: ResolvedThemeTokens,
        isPrivate: Boolean,
    ): ResolvedThemeTokens {
        if (!isPrivate) return tokens
        val privateBg = ContextCompat.getColor(ctx, R.color.private_chrome_bg)
        val privateSurface = ContextCompat.getColor(ctx, R.color.private_chrome_surface)
        val privateDivider = ContextCompat.getColor(ctx, R.color.private_chrome_divider)
        val privateText = ContextCompat.getColor(ctx, R.color.private_chrome_text)
        val privateAccent = tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent)
        return tokens.copy(
            isDark = true,
            bg = privateBg,
            surface = privateSurface,
            surfaceElevated = privateSurface,
            divider = privateDivider,
            textPrimary = privateText,
            textSecondary = privateText,
            accent = privateAccent,
            onAccent = CustomThemeSpec.bestOnColor(privateAccent),
        )
    }

    private fun switchPrivacy(isPrivate: Boolean) {
        if (showingPrivate == isPrivate) return
        showingPrivate = isPrivate
        searchExplicitVisibility = null
        clearSearchQuery()
        applyTheme()
        renderTabs()
        CorsacMotion.nudgeSwap(binding.tabTrayRecycler, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
        CorsacMotion.nudgeSwap(binding.tabTrayEmpty, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
    }

    private fun applyTheme() {
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        val bg = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_bg) else tokens.bg
        val divider = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_divider) else tokens.divider
        val textPrimary = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textPrimary
        val textSecondary = if (showingPrivate) ContextCompat.getColor(ctx, R.color.private_chrome_text) else tokens.textSecondary
        val normalAccent = tokens.accent
        val privateAccent = tokens.privateAccent ?: ContextCompat.getColor(ctx, R.color.private_accent)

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
        ImageViewCompat.setImageTintList(binding.tabTraySearchToggle, iconTint)
        ImageViewCompat.setImageTintList(binding.tabTrayAdd, iconTint)
        ImageViewCompat.setImageTintList(binding.tabTrayMenu, iconTint)
        ImageViewCompat.setImageTintList(binding.tabTrayClose, iconTint)

        val effectiveTokens = effectiveTokensForMode(ctx, tokens, showingPrivate)
        ThemeApplier.applySearchBar(
            container = binding.tabTraySearchBar,
            input = binding.tabTraySearchInput,
            clearIcon = binding.tabTraySearchClear,
            tokens = effectiveTokens,
        )
        binding.tabTraySearchDivider.setBackgroundColor(divider)

        ThemeApplier.applyFullScreenDialogChrome(
            dialog,
            binding.tabTrayRoot,
            tokens,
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
        binding.tabTrayContainerScroll.setBackgroundColor(tokens.surface)
        binding.tabTrayContainerDivider.setBackgroundColor(divider)

        adapter?.setThemeTokens(tokens)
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
        if (selectedContainerId != null && !containersById.containsKey(selectedContainerId)) {
            selectedContainerId = null
        }
        val tokens = ThemeController.activeTokens(ctx)
        val normalCount = currentSnapshot.tabs.count { !it.isPrivate }
        val containerCounts = HashMap<String, Int>(containers.size)
        for (tab in currentSnapshot.tabs) {
            if (!tab.isPrivate && tab.containerId != null) {
                containerCounts[tab.containerId] = (containerCounts[tab.containerId] ?: 0) + 1
            }
        }
        val key = ContainerChipsKey(
            selectedContainerId = selectedContainerId,
            normalCount = normalCount,
            containers = containers.map { c ->
                ContainerChipSummary(
                    id = c.id,
                    name = c.name,
                    colorResId = c.colorResId,
                    count = containerCounts[c.id] ?: 0,
                )
            },
            tokens = tokens,
        )
        if (key == lastContainerChipsKey && bar.childCount > 0) {
            return
        }
        lastContainerChipsKey = key
        containerChipRebuildCountForTesting++
        bar.removeAllViews()
        val density = ctx.resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (5 * density).toInt()
        val marginEnd = (6 * density).toInt()
        val hairlinePx = (1f * density).toInt().coerceAtLeast(1)
        val surfaceBg = tokens.surfaceElevated
        val dividerColor = tokens.divider
        val textPrimary = tokens.textPrimary
        val accentColor = tokens.accent
        val onAccent = tokens.onAccent
        val tileText = ContextCompat.getColor(ctx, R.color.chrome_tile_text)

        fun makeChip(label: String, isSelected: Boolean, chipColor: Int): TextView {
            val strokePx = if (isSelected || tokens.showBorders) hairlinePx else 0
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
                background = CorsacDrawableFactory.interactiveSurface(
                    context = ctx,
                    fillColor = if (isSelected) chipColor else surfaceBg,
                    strokeColor = if (isSelected) chipColor else dividerColor,
                    rippleColor = tokens.touchHighlight,
                    shapeStyle = tokens.shapeStyle,
                    slot = ShapeSlot.PILL,
                    strokeWidthPx = strokePx,
                )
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

        val allBase = ctx.getString(R.string.tab_tray_container_all)
        val allLabel = if (normalCount > 0) "$allBase ($normalCount)" else allBase
        val allChip = makeChip(
            label = allLabel.uppercase(Locale.ROOT),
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
            val count = containerCounts[container.id] ?: 0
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
        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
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
            .create()
        ThemeApplier.applyDialogChrome(dialog, ctx, ThemeController.activeTokens(ctx))
        dialog.show()
    }

    private fun renderTabs() {
        val containers = refreshContainersCache()
        renderContainerChips(containers)
        val modeTabs = currentSnapshot.tabs.filter { it.isPrivate == showingPrivate }
        val showSearch = searchQuery.isNotEmpty() ||
            (searchExplicitVisibility ?: (modeTabs.size >= AUTO_SHOW_SEARCH_THRESHOLD))
        binding.tabTraySearchBar.visibility = if (showSearch) View.VISIBLE else View.GONE
        binding.tabTraySearchDivider.visibility = if (showSearch) View.VISIBLE else View.GONE
        binding.tabTraySearchClear.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE

        val activeFilter = if (showingPrivate) null else selectedContainerId
        val filtered = filterTabs(
            tabs = currentSnapshot.tabs,
            showingPrivate = showingPrivate,
            containerId = activeFilter,
            query = searchQuery,
        )
        adapter?.setActiveTabId(currentSnapshot.activeTabId)
        adapter?.submitList(filtered)

        val isEmpty = filtered.isEmpty()
        binding.tabTrayRecycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
        binding.tabTrayEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.tabTrayEmpty.text = when {
            searchQuery.isNotBlank() -> getString(R.string.tab_tray_empty_search)
            showingPrivate -> getString(R.string.tab_tray_empty_private)
            activeFilter != null -> {
                val containerName = containersById[activeFilter]?.name ?: activeFilter
                getString(R.string.container_empty_filter, containerName)
            }
            else -> getString(R.string.tab_tray_empty_normal)
        }

        val sleepableCount = callbacks?.getSleepableBackgroundTabCount() ?: 0
        val menuEnabled = !showingPrivate || !isEmpty || sleepableCount > 0
        binding.tabTrayMenu.isEnabled = menuEnabled
        binding.tabTrayMenu.alpha = if (menuEnabled) 1f else 0.4f
    }

    private fun showTrayMenu(anchor: View) {
        menuPopup?.dismiss()
        val ctx = dialog?.context ?: requireContext()
        val density = ctx.resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (12 * density).toInt()

        val effectiveTokens = effectiveTokensForMode(ctx, ThemeController.activeTokens(ctx), showingPrivate)
        val textColor = effectiveTokens.textPrimary

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun addMenuItem(label: String, enabled: Boolean = true, onClick: () -> Unit) {
            list.addView(
                TextView(ctx).apply {
                    text = label
                    setTextColor(if (enabled) textColor else effectiveTokens.textSecondary)
                    alpha = if (enabled) 1f else 0.4f
                    textSize = 14f
                    setPadding(padH, padV, padH, padV)
                    background = ContextCompat.getDrawable(ctx, R.drawable.bg_sharp_ripple)
                    isEnabled = enabled
                    isClickable = enabled
                    isFocusable = enabled
                    if (enabled) {
                        setOnClickListener {
                            menuPopup?.dismiss()
                            onClick()
                        }
                    }
                },
            )
        }

        val sleepableCount = callbacks?.getSleepableBackgroundTabCount() ?: 0
        val sleepLabel = if (sleepableCount > 0) {
            ctx.getString(R.string.tab_tray_sleep_background_count, sleepableCount)
        } else {
            ctx.getString(R.string.tab_tray_sleep_background)
        }
        addMenuItem(sleepLabel, enabled = sleepableCount > 0) {
            val sleptCount = callbacks?.onSleepBackgroundTabs() ?: 0
            val message = when (sleptCount) {
                0 -> ctx.getString(R.string.tab_tray_slept_none)
                1 -> ctx.getString(R.string.tab_tray_slept_single)
                else -> ctx.getString(R.string.tab_tray_slept_multiple, sleptCount)
            }
            showTrayMessage(message, isPrivate = showingPrivate)
        }

        if (!showingPrivate) {
            val closedCount = callbacks?.getRecentlyClosedTabs()?.size ?: 0
            val closedLabel = if (closedCount > 0) {
                ctx.getString(R.string.tab_tray_recently_closed_count, closedCount)
            } else {
                ctx.getString(R.string.tab_tray_recently_closed)
            }
            addMenuItem(closedLabel, enabled = closedCount > 0) {
                showRecentlyClosedDialog()
            }
            val exportableTabs = TabExportHelper.filterExportableTabs(
                tabs = currentSnapshot.tabs,
                containerId = selectedContainerId,
            )
            addMenuItem(
                ctx.getString(R.string.tab_tray_bookmark_all),
                enabled = exportableTabs.isNotEmpty(),
            ) {
                showBookmarkAllTabsDialog(exportableTabs)
            }
            addMenuItem(
                ctx.getString(R.string.tab_tray_export_open_tabs),
                enabled = exportableTabs.isNotEmpty(),
            ) {
                showExportOpenTabsDialog(exportableTabs)
            }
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
        val hasVisibleClosableTabs = currentSnapshot.tabs.any { tab ->
            tab.isPrivate == showingPrivate &&
                (showingPrivate || !tab.isPinned) &&
                (activeFilter == null || tab.containerId == activeFilter)
        }
        if (hasVisibleClosableTabs) {
            addMenuItem(ctx.getString(R.string.tab_tray_close_all)) {
                confirmCloseAll()
            }
        }

        val widthPx = (236 * density).toInt()
        val popup = PopupWindow(
            list,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = R.style.Animation_Corsac_PopupTop
            setOnDismissListener { menuPopup = null }
        }
        ThemeApplier.applyPopupSurface(ctx, list, popup, effectiveTokens)

        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + anchor.width - widthPx)
            .coerceIn(marginPx, ctx.resources.displayMetrics.widthPixels - widthPx - marginPx)
        val y = location[1] + anchor.height

        menuPopup = popup
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
    }

    private fun showRecentlyClosedDialog() {
        val ctx = dialog?.context ?: requireContext()
        val entries = callbacks?.getRecentlyClosedTabs().orEmpty()
        val tokens = ThemeController.activeTokens(ctx)
        if (entries.isEmpty()) {
            val emptyDialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.tab_tray_recently_closed)
                .setMessage(R.string.tab_tray_recently_closed_empty)
                .setNegativeButton(R.string.action_close, null)
                .create()
            ThemeApplier.applyDialogChrome(emptyDialog, ctx, tokens)
            emptyDialog.show()
            return
        }
        val labels = entries.map { entry ->
            entry.title.trim().ifEmpty { UrlClassifier.formatDisplayUrl(entry.url).ifEmpty { entry.url } }
        }.toTypedArray()
        val listDialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.tab_tray_recently_closed)
            .setItems(labels) { _, which ->
                callbacks?.onReopenRecentlyClosedTab(entries[which])
                dismissAllowingStateLoss()
            }
            .setNeutralButton(R.string.tab_tray_recently_closed_clear) { _, _ ->
                callbacks?.onClearRecentlyClosedTabs()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(listDialog, ctx, tokens)
        listDialog.show()
    }

    private fun showBookmarkAllTabsDialog(tabs: List<TabExportHelper.ExportableTab>) {
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        val containerName = selectedContainerId?.let { containersById[it]?.name }
        val defaultTitle = TabExportHelper.defaultBookmarkFolderTitle(containerName = containerName)
        val form = DialogEditBookmarkBinding.inflate(LayoutInflater.from(ctx))
        form.editBookmarkUrlGroup.visibility = View.GONE
        form.editBookmarkFolderGroup.visibility = View.GONE
        form.editBookmarkTitle.setText(defaultTitle)
        form.editBookmarkTitle.setSelection(defaultTitle.length)
        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.tab_tray_bookmark_all_title)
            .setView(form.root)
            .setPositiveButton(R.string.bookmarks_save) { _, _ ->
                val folderTitle = form.editBookmarkTitle.text?.toString()?.trim()
                    .takeUnless { it.isNullOrEmpty() }
                    ?: defaultTitle
                callbacks?.onBookmarkAllTabs(folderTitle, tabs)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, ctx, tokens)
        dialog.show()
    }

    private fun showExportOpenTabsDialog(tabs: List<TabExportHelper.ExportableTab>) {
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        val containerName = selectedContainerId?.let { containersById[it]?.name }
        val subject = ctx.getString(R.string.tab_tray_export_subject)
        val header = TabExportHelper.defaultBookmarkFolderTitle(containerName = containerName)
        val options = arrayOf(
            ctx.getString(R.string.tab_tray_export_share_markdown),
            ctx.getString(R.string.tab_tray_export_share_urls),
            ctx.getString(R.string.tab_tray_export_save_markdown),
            ctx.getString(R.string.tab_tray_export_save_urls),
        )
        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.tab_tray_export_open_tabs)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> callbacks?.onShareExportedTabs(
                        subject,
                        TabExportHelper.formatMarkdown(tabs, headerTitle = header),
                    )
                    1 -> callbacks?.onShareExportedTabs(
                        subject,
                        TabExportHelper.formatPlainUrls(tabs),
                    )
                    2 -> callbacks?.onSaveExportedTabs(
                        TabExportHelper.Format.MARKDOWN,
                        TabExportHelper.defaultExportFileName(TabExportHelper.Format.MARKDOWN),
                        TabExportHelper.formatMarkdown(tabs, headerTitle = header),
                    )
                    3 -> callbacks?.onSaveExportedTabs(
                        TabExportHelper.Format.PLAIN_URLS,
                        TabExportHelper.defaultExportFileName(TabExportHelper.Format.PLAIN_URLS),
                        TabExportHelper.formatPlainUrls(tabs),
                    )
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, ctx, tokens)
        dialog.show()
    }

    private fun confirmCloseAll() {
        val ctx = dialog?.context ?: requireContext()
        val activeFilter = if (showingPrivate) null else selectedContainerId
        val hasPinnedVisible = !showingPrivate && currentSnapshot.tabs.any { tab ->
            !tab.isPrivate && tab.isPinned && (activeFilter == null || tab.containerId == activeFilter)
        }
        val messageRes = if (hasPinnedVisible) {
            R.string.tab_tray_close_all_unpinned
        } else {
            R.string.tab_tray_close_all
        }
        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setMessage(messageRes)
            .setPositiveButton(messageRes) { _, _ ->
                if (activeFilter != null) {
                    callbacks?.onCloseAllTabsInContainer(activeFilter)
                } else {
                    callbacks?.onCloseAllTabs(showingPrivate)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(
            dialog,
            ctx,
            effectiveTokensForMode(ctx, ThemeController.activeTokens(ctx), showingPrivate),
        )
        dialog.show()
    }

    companion object {
        const val TAG = "TabTrayFragment"
        const val AUTO_SHOW_SEARCH_THRESHOLD = 4
        private const val ARG_INITIAL_PRIVATE = "initial_private"
        private const val KEY_SHOWING_PRIVATE = "showing_private"
        private const val KEY_SELECTED_CONTAINER_ID = "selected_container_id"
        private const val KEY_SEARCH_QUERY = "search_query"

        fun canSwipeCloseTab(tab: TabModel?): Boolean =
            tab != null && (tab.isPrivate || !tab.isPinned)

        fun filterTabs(
            tabs: List<TabModel>,
            showingPrivate: Boolean,
            containerId: String?,
            query: String,
        ): List<TabModel> {
            val activeFilter = if (showingPrivate) null else containerId
            val needle = query.trim().lowercase(Locale.ROOT)
            return tabs.filter { tab ->
                tab.isPrivate == showingPrivate &&
                    (activeFilter == null || tab.containerId == activeFilter) &&
                    (needle.isEmpty() ||
                        tab.title.lowercase(Locale.ROOT).contains(needle) ||
                        tab.url.lowercase(Locale.ROOT).contains(needle))
            }.sortedByDescending { it.isPinned }
        }

        fun newInstance(initialPrivate: Boolean = false): TabTrayFragment {
            return TabTrayFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_INITIAL_PRIVATE, initialPrivate)
                }
            }
        }
    }
}
