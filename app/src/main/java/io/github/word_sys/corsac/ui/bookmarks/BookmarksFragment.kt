// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.bookmarks

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogEditBookmarkBinding
import io.github.word_sys.corsac.databinding.FragmentBookmarksBinding
import io.github.word_sys.corsac.storage.BookmarkHtmlCodec
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class BookmarksFragment : DialogFragment() {

    interface Callbacks {
        fun onOpenBookmark(url: String)
        fun onOpenBookmarkInNewTab(url: String, isPrivate: Boolean)
    }

    private enum class IoFormat { HTML, JSON }

    private var _binding: FragmentBookmarksBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private lateinit var repository: BookmarkRepository
    private var adapter: BookmarksAdapter? = null
    private var menuPopup: PopupWindow? = null
    private var backCallback: OnBackPressedCallback? = null
    private var loadJob: Job? = null
    private var currentFolderId: Long = BookmarkEntity.ROOT_FOLDER_ID
    private var currentQuery: String = ""
    private var pendingImportFormat: IoFormat = IoFormat.HTML
    private var pendingExportFormat: IoFormat = IoFormat.HTML

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || !isAdded) return@registerForActivityResult
        performImport(uri, pendingImportFormat)
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { uri ->
        if (uri == null || !isAdded) return@registerForActivityResult
        performExport(uri, pendingExportFormat)
    }

    private val exportJsonLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null || !isAdded) return@registerForActivityResult
        performExport(uri, IoFormat.JSON)
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callbacks = when {
            parentFragment is Callbacks -> parentFragment as Callbacks
            context is Callbacks -> context
            else -> null
        }
        repository = CorsacApplication.from(context).bookmarkRepository
    }

    override fun onDetach() {
        callbacks = null
        super.onDetach()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, ThemeController.dialogThemeStyleRes(requireContext()))
        currentFolderId = savedInstanceState?.getLong(KEY_FOLDER_ID)
            ?: BookmarkEntity.ROOT_FOLDER_ID
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return super.onCreateDialog(savedInstanceState).apply {
            window?.setElevation(0f)
            window?.setWindowAnimations(R.style.Animation_Corsac_Panel)
            val componentDialog = this as? ComponentDialog
            if (componentDialog != null) {
                val callback = object : OnBackPressedCallback(false) {
                    override fun handleOnBackPressed() {
                        if (menuPopup?.isShowing == true) {
                            menuPopup?.dismiss()
                            updateBackCallbackEnabled()
                            return
                        }
                        if (currentQuery.isNotEmpty()) {
                            _binding?.bookmarksSearchInput?.setText("")
                            updateBackCallbackEnabled()
                            return
                        }
                        if (currentFolderId != BookmarkEntity.ROOT_FOLDER_ID) {
                            navigateUpOneFolder()
                            return
                        }
                        updateBackCallbackEnabled()
                    }
                }
                backCallback = callback
                componentDialog.onBackPressedDispatcher.addCallback(componentDialog, callback)
                updateBackCallbackEnabled()
            }
        }
    }

    private fun updateBackCallbackEnabled() {
        backCallback?.isEnabled =
            (menuPopup?.isShowing == true) ||
            currentQuery.isNotEmpty() ||
            currentFolderId != BookmarkEntity.ROOT_FOLDER_ID
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        EdgeToEdgeHelper.enableEdgeToEdge(dialog?.window)
        _binding?.bookmarksRoot?.let { ViewCompat.requestApplyInsets(it) }
        val tokens = ThemeController.activeTokens(dialog?.context ?: requireContext())
        _binding?.let { ThemeApplier.applyFullScreenDialogChrome(dialog, it.bookmarksRoot, tokens) }
            ?: ThemeApplier.applySystemBars(dialog?.window, tokens)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_FOLDER_ID, currentFolderId)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentBookmarksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = dialog?.window,
            rootView = binding.bookmarksRoot,
            includeIme = true,
        )

        val tokens = ThemeController.activeTokens(view.context)
        ThemeApplier.applyFullScreenDialogChrome(dialog, binding.bookmarksRoot, tokens)
        ThemeApplier.applyHeaderBar(
            binding.bookmarksTitle.parent as? View,
            binding.bookmarksTitle,
            null,
            tokens,
            binding.bookmarksBtnClose,
            binding.bookmarksBtnNewFolder,
            binding.bookmarksBtnMenu,
        )
        ThemeApplier.applySearchBar(
            binding.bookmarksSearchInput.parent as? View,
            binding.bookmarksSearchInput,
            binding.bookmarksSearchClear,
            tokens,
        )
        binding.bookmarksBreadcrumbsScroll.setBackgroundColor(tokens.surface)
        binding.bookmarksEmpty.setTextColor(tokens.textSecondary)

        val listAdapter = BookmarksAdapter(
            onItemClick = ::handleItemClick,
            onItemLongClick = { item, _ -> showItemActionsDialog(item) },
            onMoreClick = { item, _ -> showItemActionsDialog(item) },
        )
        adapter = listAdapter
        binding.bookmarksRecycler.setHasFixedSize(true)
        binding.bookmarksRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.bookmarksRecycler.adapter = listAdapter
        binding.bookmarksRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.bookmarksBtnClose.setOnClickListener { dismissAllowingStateLoss() }
        binding.bookmarksBtnNewFolder.setOnClickListener { showCreateFolderDialog() }
        binding.bookmarksBtnMenu.setOnClickListener { showOverflowMenu(it) }
        binding.bookmarksSearchClear.setOnClickListener {
            binding.bookmarksSearchInput.setText("")
        }
        binding.bookmarksSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                binding.bookmarksSearchClear.visibility =
                    if (currentQuery.isNotEmpty()) View.VISIBLE else View.GONE
                updateBackCallbackEnabled()
                reload()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        reload()
    }

    override fun onDismiss(dialog: DialogInterface) {
        menuPopup?.dismiss()
        menuPopup = null
        updateBackCallbackEnabled()
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        loadJob = null
        menuPopup?.dismiss()
        menuPopup = null
        updateBackCallbackEnabled()
        binding.bookmarksRecycler.itemAnimator?.endAnimations()
        CorsacMotion.cancelAndReset(binding.bookmarksRecycler)
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun handleItemClick(item: BookmarkEntity) {
        if (item.isFolder) {
            currentFolderId = item.id
            updateBackCallbackEnabled()
            if (currentQuery.isNotEmpty()) {
                binding.bookmarksSearchInput.setText("")
            } else {
                reload()
            }
            CorsacMotion.nudgeSwap(binding.bookmarksRecycler, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
        } else {
            val url = item.url ?: return
            callbacks?.onOpenBookmark(url)
            dismissAllowingStateLoss()
        }
    }

    private fun navigateUpOneFolder() {
        lifecycleScope.launch {
            val current = repository.getById(currentFolderId)
            currentFolderId = current?.parentId
                ?.takeIf { it != BookmarkEntity.ROOT_PARENT_ID }
                ?: BookmarkEntity.ROOT_FOLDER_ID
            updateBackCallbackEnabled()
            reload()
            _binding?.bookmarksRecycler?.let {
                CorsacMotion.nudgeSwap(it, travelDp = 8f, durationMs = CorsacMotion.FAST_MS)
            }
        }
    }

    private fun reload() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            repository.ensureRootFolder()
            val query = currentQuery.trim()
            val items = if (query.isNotEmpty()) {
                repository.search(query, limit = 100)
            } else {
                repository.listChildren(currentFolderId)
            }
            val breadcrumbs = repository.getBreadcrumbPath(currentFolderId)
            if (_binding == null) return@launch
            adapter?.submitList(items)
            renderBreadcrumbs(breadcrumbs)
            binding.bookmarksEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            binding.bookmarksEmpty.setText(
                if (query.isNotEmpty()) {
                    R.string.bookmarks_empty_search
                } else {
                    R.string.bookmarks_empty_folder
                },
            )
            binding.bookmarksBreadcrumbsScroll.visibility =
                if (query.isNotEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun renderBreadcrumbs(path: List<BookmarkEntity>) {
        val ctx = dialog?.context ?: requireContext()
        val density = ctx.resources.displayMetrics.density
        val padH = (8 * density).toInt()
        val container = binding.bookmarksBreadcrumbsContainer
        container.removeAllViews()
        path.forEachIndexed { index, folder ->
            val isLast = index == path.lastIndex
            if (index > 0) {
                val sep = TextView(ctx).apply {
                    text = "/"
                    textSize = 13f
                    setTextColor(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary))
                }
                container.addView(sep)
            }
            val label = TextView(ctx).apply {
                text = folder.title
                textSize = 13f
                setPadding(padH, 0, padH, 0)
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundResource(R.drawable.bg_sharp_ripple)
                setTextColor(
                    if (isLast) {
                        ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeAccent, R.color.chrome_accent)
                    } else {
                        ThemeController.resolveThemeColor(
                            ctx,
                            R.attr.corsacChromeTextPrimary,
                            R.color.chrome_text_primary,
                        )
                    },
                )
                setOnClickListener {
                    if (!isLast) {
                        currentFolderId = folder.id
                        updateBackCallbackEnabled()
                        reload()
                    }
                }
            }
            container.addView(label)
        }
        binding.bookmarksBreadcrumbsScroll.post {
            _binding?.bookmarksBreadcrumbsScroll?.fullScroll(View.FOCUS_RIGHT)
        }
    }

    private fun showOverflowMenu(anchor: View) {
        menuPopup?.dismiss()
        val ctx = dialog?.context ?: requireContext()
        val density = ctx.resources.displayMetrics.density
        val widthPx = (196 * density).toInt()
        val rowHeightPx = (44 * density).toInt()
        val padHPx = (16 * density).toInt()

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_sharp_popup)
            elevation = 0f
        }

        fun addItem(labelRes: Int, action: () -> Unit) {
            val tv = TextView(ctx).apply {
                setText(labelRes)
                textSize = 14f
                setTextColor(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary))
                setBackgroundResource(R.drawable.bg_sharp_ripple)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(padHPx, 0, padHPx, 0)
                minHeight = rowHeightPx
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setOnClickListener {
                    menuPopup?.dismiss()
                    action()
                }
            }
            container.addView(tv)
        }

        fun addDivider() {
            container.addView(
                View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        resources.getDimensionPixelSize(R.dimen.chrome_hairline),
                    )
                    setBackgroundColor(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeDivider, R.color.chrome_divider))
                },
            )
        }

        addItem(R.string.bookmarks_new_folder) { showCreateFolderDialog() }
        addDivider()
        addItem(R.string.bookmarks_import_html) {
            pendingImportFormat = IoFormat.HTML
            importLauncher.launch(arrayOf("text/html", "text/plain", "*/*"))
        }
        addItem(R.string.bookmarks_import_json) {
            pendingImportFormat = IoFormat.JSON
            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
        addDivider()
        addItem(R.string.bookmarks_export_html) {
            pendingExportFormat = IoFormat.HTML
            exportLauncher.launch("corsac-bookmarks.html")
        }
        addItem(R.string.bookmarks_export_json) {
            exportJsonLauncher.launch("corsac-bookmarks.json")
        }

        val tokens = ThemeController.activeTokens(ctx)
        val popup = PopupWindow(
            container,
            widthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 0f
            animationStyle = R.style.Animation_Corsac_PopupTop
            setOnDismissListener {
                menuPopup = null
                updateBackCallbackEnabled()
            }
        }
        ThemeApplier.applyPopupSurface(ctx, container, popup, tokens)
        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        val marginPx = (8 * density).toInt()
        val x = (location[0] + anchor.width - widthPx)
            .coerceIn(marginPx, resources.displayMetrics.widthPixels - widthPx - marginPx)
        val y = location[1] + anchor.height
        menuPopup = popup
        popup.showAtLocation(anchor, Gravity.TOP or Gravity.START, x, y)
        updateBackCallbackEnabled()
    }

    private fun showItemActionsDialog(item: BookmarkEntity) {
        val ctx = dialog?.context ?: requireContext()
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (!item.isFolder) {
            val url = item.url.orEmpty()
            actions.add(getString(R.string.context_open_new_tab) to {
                callbacks?.onOpenBookmarkInNewTab(url, false)
                dismissAllowingStateLoss()
            })
            actions.add(getString(R.string.context_open_private_tab) to {
                callbacks?.onOpenBookmarkInNewTab(url, true)
                dismissAllowingStateLoss()
            })
        }
        actions.add(getString(R.string.bookmarks_edit) to { showEditDialog(item) })
        if (item.id != BookmarkEntity.ROOT_FOLDER_ID) {
            actions.add(getString(R.string.bookmarks_move) to { showMoveDialog(item) })
            actions.add(getString(R.string.bookmarks_delete) to { confirmOrDelete(item) })
        }
        AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(item.title)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which ->
                actions[which].second()
            }
            .show()
    }

    private fun showCreateFolderDialog() {
        val ctx = dialog?.context ?: requireContext()
        val form = DialogEditBookmarkBinding.inflate(LayoutInflater.from(ctx))
        form.editBookmarkUrlGroup.visibility = View.GONE
        form.editBookmarkFolderGroup.visibility = View.GONE
        AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.bookmarks_new_folder_title)
            .setView(form.root)
            .setPositiveButton(R.string.bookmarks_save) { _, _ ->
                val title = form.editBookmarkTitle.text?.toString()?.trim().orEmpty()
                if (title.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    repository.createFolder(title = title, parentId = currentFolderId)
                    reload()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showEditDialog(item: BookmarkEntity) {
        lifecycleScope.launch {
            val folders = repository.listAllFolders()
            if (!isAdded) return@launch
            showEditBookmarkDialog(
                context = dialog?.context ?: requireContext(),
                item = item,
                folders = folders,
                onSave = { title, url, parentId ->
                    lifecycleScope.launch {
                        repository.editBookmark(
                            id = item.id,
                            title = title,
                            url = url,
                            parentId = parentId,
                        )
                        reload()
                    }
                },
            )
        }
    }

    private fun showMoveDialog(item: BookmarkEntity) {
        lifecycleScope.launch {
            val folders = repository.listAllFolders().filter { it.id != item.id }
            if (!isAdded || folders.isEmpty()) return@launch
            val labels = folders.map { it.title }.toTypedArray()
            AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.bookmarks_move)
                .setItems(labels) { _, index ->
                    val target = folders[index]
                    lifecycleScope.launch {
                        repository.moveBookmark(item.id, target.id)
                        reload()
                    }
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun confirmOrDelete(item: BookmarkEntity) {
        if (!item.isFolder) {
            lifecycleScope.launch {
                repository.deleteRecursively(item.id)
                reload()
            }
            return
        }
        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.bookmarks_delete_confirm_title)
            .setMessage(getString(R.string.bookmarks_delete_confirm_message, item.title))
            .setPositiveButton(R.string.bookmarks_delete) { _, _ ->
                lifecycleScope.launch {
                    repository.deleteRecursively(item.id)
                    if (currentFolderId == item.id) {
                        currentFolderId = BookmarkEntity.ROOT_FOLDER_ID
                        updateBackCallbackEnabled()
                    }
                    reload()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun performImport(uri: android.net.Uri, format: IoFormat) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            val imported = runCatching {
                val text = withContext(Dispatchers.IO) {
                    resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } ?: return@runCatching -1
                val nodes = when (format) {
                    IoFormat.HTML -> BookmarkHtmlCodec.parseHtml(text)
                    IoFormat.JSON -> BookmarkHtmlCodec.parseJson(text)
                }
                BookmarkHtmlCodec.importIntoRepository(nodes, repository, currentFolderId)
            }.getOrDefault(-1)
            if (!isAdded) return@launch
            if (imported >= 0) {
                Toast.makeText(
                    requireContext(),
                    getString(R.string.bookmarks_imported_count, imported),
                    Toast.LENGTH_SHORT,
                ).show()
                reload()
            } else {
                Toast.makeText(requireContext(), R.string.bookmarks_io_error, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun performExport(uri: android.net.Uri, format: IoFormat) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            val ok = runCatching {
                val all = repository.listAll()
                val payload = when (format) {
                    IoFormat.HTML -> BookmarkHtmlCodec.exportHtml(all)
                    IoFormat.JSON -> BookmarkHtmlCodec.exportJson(all)
                }
                withContext(Dispatchers.IO) {
                    resolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(payload)
                    } != null
                }
            }.getOrDefault(false)
            if (!isAdded) return@launch
            Toast.makeText(
                requireContext(),
                if (ok) R.string.bookmarks_exported else R.string.bookmarks_io_error,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    companion object {
        const val TAG = "bookmarks_fragment"
        private const val KEY_FOLDER_ID = "folder_id"

        fun newInstance(): BookmarksFragment = BookmarksFragment()

        fun showEditBookmarkDialog(
            context: Context,
            item: BookmarkEntity,
            folders: List<BookmarkEntity>,
            onSave: (title: String, url: String?, parentId: Long?) -> Unit,
        ) {
            val form = DialogEditBookmarkBinding.inflate(LayoutInflater.from(context))
            form.editBookmarkTitle.setText(item.title)
            if (item.isFolder) {
                form.editBookmarkUrlGroup.visibility = View.GONE
            } else {
                form.editBookmarkUrlGroup.visibility = View.VISIBLE
                form.editBookmarkUrl.setText(item.url.orEmpty())
            }
            val selectableFolders = folders.filter { it.id != item.id }
            val showFolderPicker = item.id != BookmarkEntity.ROOT_FOLDER_ID && selectableFolders.isNotEmpty()
            if (showFolderPicker) {
                form.editBookmarkFolderGroup.visibility = View.VISIBLE
                val spinnerAdapter = ArrayAdapter(
                    context,
                    android.R.layout.simple_spinner_item,
                    selectableFolders.map { it.title },
                ).apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                form.editBookmarkFolderSpinner.adapter = spinnerAdapter
                val selectedIndex = selectableFolders.indexOfFirst { it.id == item.parentId }
                if (selectedIndex >= 0) {
                    form.editBookmarkFolderSpinner.setSelection(selectedIndex)
                }
            } else {
                form.editBookmarkFolderGroup.visibility = View.GONE
            }

            AlertDialog.Builder(context, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(
                    if (item.isFolder) R.string.bookmarks_edit_folder_title else R.string.bookmarks_edit_title,
                )
                .setView(form.root)
                .setPositiveButton(R.string.bookmarks_save) { _, _ ->
                    val nextTitle = form.editBookmarkTitle.text?.toString()?.trim().orEmpty()
                    val nextUrl = if (item.isFolder) {
                        null
                    } else {
                        form.editBookmarkUrl.text?.toString()?.trim()
                    }
                    val nextParentId = if (showFolderPicker) {
                        selectableFolders.getOrNull(form.editBookmarkFolderSpinner.selectedItemPosition)?.id
                    } else {
                        null
                    }
                    onSave(nextTitle.ifEmpty { item.title }, nextUrl, nextParentId)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }
}
