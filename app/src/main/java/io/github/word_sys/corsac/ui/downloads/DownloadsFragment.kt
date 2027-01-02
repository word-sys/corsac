// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.downloads

import android.app.Dialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.FragmentDownloadsBinding
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.dao.DownloadDao
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class DownloadsFragment : DialogFragment() {

    interface Callbacks {
        fun onRetryDownload(url: String)
        fun onOpenDownloadInBrowser(uri: String, filename: String, mimeType: String?) {}
    }

    private var _binding: FragmentDownloadsBinding? = null
    private val binding get() = _binding!!

    enum class DownloadFilter {
        ALL,
        ACTIVE,
        COMPLETED,
        FAILED,
    }

    private var callbacks: Callbacks? = null
    private lateinit var downloadDao: DownloadDao
    private lateinit var corsacDownloadManager: CorsacDownloadManager
    private lateinit var preferences: CorsacPreferences
    private var adapter: DownloadsAdapter? = null
    private var observeJob: Job? = null
    private var pollJob: Job? = null
    private var allEntries: List<DownloadEntity> = emptyList()
    private var searchQuery: String = ""
    private var activeFilter: DownloadFilter = DownloadFilter.ALL
    private var updatingSearchField: Boolean = false

    private val openFolderTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null || !isAdded) return@registerForActivityResult
        val ctx = requireContext()
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val persisted = runCatching {
            ctx.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            true
        }.getOrDefault(false)
        if (!persisted) {
            Toast.makeText(ctx, R.string.downloads_folder_pick_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val label = CorsacDownloadManager.formatTreeFolderLabel(ctx, treeUri)
        preferences.customDownloadFolderUri = treeUri.toString()
        preferences.customDownloadFolderLabel = label
        updateFolderBar()
        Toast.makeText(
            ctx,
            getString(R.string.downloads_folder_updated, label),
            Toast.LENGTH_SHORT,
        ).show()
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callbacks = when {
            parentFragment is Callbacks -> parentFragment as Callbacks
            context is Callbacks -> context
            else -> null
        }
        val app = CorsacApplication.from(context)
        downloadDao = app.database.downloadDao()
        corsacDownloadManager = app.downloadManager
        preferences = app.preferences
    }

    override fun onDetach() {
        callbacks = null
        super.onDetach()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, ThemeController.dialogThemeStyleRes(requireContext()))
        searchQuery = savedInstanceState?.getString(KEY_SEARCH_QUERY).orEmpty()
        activeFilter = savedInstanceState?.getString(KEY_ACTIVE_FILTER)
            ?.let { raw -> DownloadFilter.values().firstOrNull { it.name == raw } }
            ?: DownloadFilter.ALL
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SEARCH_QUERY, searchQuery)
        outState.putString(KEY_ACTIVE_FILTER, activeFilter.name)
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
        _binding?.downloadsRoot?.let { ViewCompat.requestApplyInsets(it) }
        val tokens = ThemeController.activeTokens(dialog?.context ?: requireContext())
        _binding?.let { ThemeApplier.applyFullScreenDialogChrome(dialog, it.downloadsRoot, tokens) }
            ?: ThemeApplier.applySystemBars(dialog?.window, tokens)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentDownloadsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = dialog?.window,
            rootView = binding.downloadsRoot,
            includeIme = true,
        )

        val tokens = ThemeController.activeTokens(view.context)
        ThemeApplier.applyFullScreenDialogChrome(dialog, binding.downloadsRoot, tokens)
        ThemeApplier.applyHeaderBar(
            binding.downloadsTitle.parent as? View,
            binding.downloadsTitle,
            null,
            tokens,
            binding.downloadsBtnClose,
        )
        binding.downloadsBtnClearCompleted.setTextColor(tokens.accent)
        binding.downloadsEmpty.setTextColor(tokens.textSecondary)
        ThemeApplier.applySearchBar(
            container = binding.downloadsSearchBar,
            input = binding.downloadsSearchInput,
            clearIcon = binding.downloadsSearchClear,
            tokens = tokens,
        )
        binding.downloadsFilterScroll.setBackgroundColor(tokens.surface)
        binding.downloadsFolderBar.setBackgroundColor(tokens.bg)
        binding.downloadsFolderLabel.setTextColor(tokens.textSecondary)
        binding.downloadsBtnChangeFolder.setTextColor(tokens.accent)

        val listAdapter = DownloadsAdapter(
            onItemClick = ::handleItemClick,
            onItemOptionsClick = ::showItemActionsDialog,
            onPauseClick = { entity ->
                viewLifecycleOwner.lifecycleScope.launch {
                    corsacDownloadManager.pauseDownload(entity.id)
                }
            },
            onResumeClick = { entity ->
                corsacDownloadManager.launchResumeDownload(entity.id)
            },
            onCancelClick = { entity ->
                viewLifecycleOwner.lifecycleScope.launch {
                    corsacDownloadManager.cancelDownload(entity.id)
                }
            },
            onRetryClick = { entity ->
                retryDownload(entity)
            },
            speedProvider = { rowId -> corsacDownloadManager.getTransferSpeedBps(rowId) },
        )
        adapter = listAdapter
        binding.downloadsRecycler.setHasFixedSize(true)
        binding.downloadsRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.downloadsRecycler.adapter = listAdapter
        binding.downloadsRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.downloadsBtnClose.setOnClickListener { dismissAllowingStateLoss() }
        binding.downloadsBtnClearCompleted.setOnClickListener { clearCompletedDownloads() }
        binding.downloadsBtnChangeFolder.setOnClickListener { handleChangeFolderClick() }
        binding.downloadsSearchClear.setOnClickListener {
            binding.downloadsSearchInput.setText("")
        }
        binding.downloadsSearchInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (updatingSearchField) return
                    searchQuery = s?.toString().orEmpty()
                    binding.downloadsSearchClear.visibility =
                        if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                    applyFilters()
                }
            },
        )
        if (searchQuery.isNotEmpty()) {
            updatingSearchField = true
            try {
                binding.downloadsSearchInput.setText(searchQuery)
                binding.downloadsSearchInput.setSelection(searchQuery.length)
            } finally {
                updatingSearchField = false
            }
        }
        binding.downloadsSearchClear.visibility =
            if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
        renderFilterChips()
        updateFolderBar()

        observeJob = viewLifecycleOwner.lifecycleScope.launch {
            downloadDao.observeAll().collect { entries ->
                if (_binding == null) return@collect
                allEntries = entries
                applyFilters()
                val hasCompleted = entries.any { it.status == DownloadEntity.STATUS_COMPLETED }
                binding.downloadsBtnClearCompleted.isEnabled = hasCompleted
                binding.downloadsBtnClearCompleted.alpha = if (hasCompleted) 1f else 0.4f
                val hasActiveSystem = entries.any {
                    it.systemDownloadId > 0L &&
                        (it.status == DownloadEntity.STATUS_PENDING ||
                            it.status == DownloadEntity.STATUS_RUNNING)
                }
                if (hasActiveSystem) {
                    startSystemDownloadPolling()
                } else {
                    stopSystemDownloadPolling()
                }
            }
        }

        reconcileActiveSystemDownloads()
    }

    override fun onDestroyView() {
        stopSystemDownloadPolling()
        observeJob?.cancel()
        observeJob = null
        binding.downloadsRecycler.itemAnimator?.endAnimations()
        CorsacMotion.cancelAndReset(binding.downloadsRecycler)
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun handleItemClick(entity: DownloadEntity) {
        when (entity.status) {
            DownloadEntity.STATUS_COMPLETED -> openDownload(entity)
            DownloadEntity.STATUS_FAILED,
            DownloadEntity.STATUS_CANCELLED,
            -> showItemActionsDialog(entity)
            else -> Toast.makeText(
                requireContext(),
                R.string.downloads_in_progress,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun showItemActionsDialog(entity: DownloadEntity) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (entity.status == DownloadEntity.STATUS_COMPLETED && !entity.contentUri.isNullOrBlank()) {
            if (IncomingFileHandler.isSupportedFile(entity.mimeType, entity.filename) && callbacks != null) {
                actions.add(getString(R.string.downloads_action_open_in_corsac) to { openDownloadInCorsac(entity) })
                actions.add(getString(R.string.downloads_action_open_external) to { openDownloadExternal(entity) })
            } else {
                actions.add(getString(R.string.downloads_action_open) to { openDownloadExternal(entity) })
            }
            actions.add(getString(R.string.downloads_action_share) to { shareDownload(entity) })
        }
        if (entity.status == DownloadEntity.STATUS_RUNNING && entity.systemDownloadId <= 0L) {
            actions.add(getString(R.string.downloads_action_pause) to {
                viewLifecycleOwner.lifecycleScope.launch { corsacDownloadManager.pauseDownload(entity.id) }
            })
        }
        if (entity.status == DownloadEntity.STATUS_PAUSED && entity.systemDownloadId <= 0L) {
            actions.add(getString(R.string.downloads_action_resume) to {
                corsacDownloadManager.launchResumeDownload(entity.id)
            })
        }
        if (entity.status == DownloadEntity.STATUS_PENDING ||
            entity.status == DownloadEntity.STATUS_RUNNING ||
            entity.status == DownloadEntity.STATUS_PAUSED
        ) {
            actions.add(getString(R.string.downloads_action_cancel) to {
                viewLifecycleOwner.lifecycleScope.launch { corsacDownloadManager.cancelDownload(entity.id) }
            })
        }
        if (entity.status == DownloadEntity.STATUS_FAILED ||
            entity.status == DownloadEntity.STATUS_CANCELLED
        ) {
            actions.add(getString(R.string.downloads_action_retry) to { retryDownload(entity) })
        }
        actions.add(getString(R.string.downloads_action_delete) to { showDeleteDialog(entity) })

        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(entity.filename)
            .setItems(actions.map { it.first }.toTypedArray()) { _, index ->
                actions[index].second.invoke()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun openDownload(entity: DownloadEntity) {
        if (IncomingFileHandler.isSupportedFile(entity.mimeType, entity.filename) && callbacks != null) {
            openDownloadInCorsac(entity)
        } else {
            openDownloadExternal(entity)
        }
    }

    private fun openDownloadInCorsac(entity: DownloadEntity) {
        val ctx = requireContext()
        val uri = resolveShareableUri(ctx, entity.contentUri)
        if (uri == null) {
            Toast.makeText(ctx, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val cb = callbacks
        dismissAllowingStateLoss()
        cb?.onOpenDownloadInBrowser(uri.toString(), entity.filename, entity.mimeType)
    }

    private fun openDownloadExternal(entity: DownloadEntity) {
        if (CorsacDownloadManager.isDangerousDownload(entity.filename, entity.mimeType)) {
            AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.download_open_dangerous_title)
                .setMessage(getString(R.string.download_open_dangerous_message, entity.filename))
                .setPositiveButton(R.string.download_open_dangerous_confirm) { _, _ ->
                    launchExternalDownloadIntent(entity)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
            return
        }
        launchExternalDownloadIntent(entity)
    }

    private fun launchExternalDownloadIntent(entity: DownloadEntity) {
        val ctx = requireContext()
        val uri = resolveShareableUri(ctx, entity.contentUri)
        if (uri == null) {
            Toast.makeText(ctx, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entity.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.download_no_app_to_open, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(ctx, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show()
        } catch (_: IllegalArgumentException) {
            Toast.makeText(ctx, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareDownload(entity: DownloadEntity) {
        val ctx = requireContext()
        val uri = resolveShareableUri(ctx, entity.contentUri)
        if (uri == null) {
            Toast.makeText(ctx, R.string.downloads_file_missing, Toast.LENGTH_SHORT).show()
            return
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = entity.mimeType ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, entity.filename)
            clipData = ClipData.newRawUri(entity.filename, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, entity.filename))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.download_no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyFilters() {
        val b = _binding ?: return
        val filtered = filterDownloads(allEntries, searchQuery, activeFilter)
        adapter?.submitList(filtered)
        b.downloadsEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        b.downloadsEmpty.setText(
            if (searchQuery.isNotBlank() || activeFilter != DownloadFilter.ALL) {
                R.string.downloads_empty_search
            } else {
                R.string.downloads_empty
            },
        )
    }

    private fun renderFilterChips() {
        val b = _binding ?: return
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        val density = ctx.resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (5 * density).toInt()
        val marginEnd = (6 * density).toInt()
        val hairlinePx = (1f * density).toInt().coerceAtLeast(1)

        val bar = b.downloadsFilterBar
        bar.removeAllViews()
        val items = listOf(
            DownloadFilter.ALL to R.string.downloads_filter_all,
            DownloadFilter.ACTIVE to R.string.downloads_filter_active,
            DownloadFilter.COMPLETED to R.string.downloads_filter_completed,
            DownloadFilter.FAILED to R.string.downloads_filter_failed,
        )
        items.forEach { (filter, labelRes) ->
            val isSelected = activeFilter == filter
            val strokePx = if (isSelected || tokens.showBorders) hairlinePx else 0
            val chip = TextView(ctx).apply {
                text = ctx.getString(labelRes).uppercase(Locale.ROOT)
                textSize = 11f
                isSingleLine = true
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(padH, padV, padH, padV)
                setTextColor(if (isSelected) tokens.onAccent else tokens.textPrimary)
                background = CorsacDrawableFactory.interactiveSurface(
                    context = ctx,
                    fillColor = if (isSelected) tokens.accent else tokens.surfaceElevated,
                    strokeColor = if (isSelected) tokens.accent else tokens.divider,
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
                setOnClickListener {
                    if (activeFilter != filter) {
                        activeFilter = filter
                        renderFilterChips()
                        applyFilters()
                    }
                }
            }
            bar.addView(chip)
        }
    }

    private fun updateFolderBar() {
        val b = _binding ?: return
        val folderName = preferences.customDownloadFolderLabel
            ?: preferences.customDownloadFolderUri?.let { raw ->
                runCatching {
                    CorsacDownloadManager.formatTreeFolderLabel(requireContext(), Uri.parse(raw))
                }.getOrNull()
            }
            ?: getString(R.string.downloads_folder_default)
        b.downloadsFolderLabel.text = getString(R.string.downloads_folder_prefix, folderName)
    }

    private fun handleChangeFolderClick() {
        if (preferences.customDownloadFolderUri.isNullOrBlank()) {
            launchFolderPicker()
            return
        }
        val ctx = dialog?.context ?: requireContext()
        val options = arrayOf(
            getString(R.string.downloads_folder_choose),
            getString(R.string.downloads_folder_reset),
        )
        val pickerDialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchFolderPicker()
                    1 -> {
                        preferences.clearCustomDownloadFolder()
                        updateFolderBar()
                        Toast.makeText(ctx, R.string.downloads_folder_reset_done, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        ThemeApplier.applyDialogChrome(pickerDialog, ctx, ThemeController.activeTokens(ctx))
        pickerDialog.show()
    }

    private fun launchFolderPicker() {
        runCatching { openFolderTreeLauncher.launch(null) }
            .onFailure {
                if (isAdded) {
                    Toast.makeText(requireContext(), R.string.downloads_folder_pick_failed, Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun retryDownload(entity: DownloadEntity) {
        if (!DownloadsAdapter.isRetryableUrl(entity.url)) {
            Toast.makeText(requireContext(), R.string.downloads_retry_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val owner = viewLifecycleOwnerOrNull() ?: return
        owner.lifecycleScope.launch {
            val outcome = corsacDownloadManager.retryDownload(entity.id)
            if (!isAdded) return@launch
            when (outcome) {
                is CorsacDownloadManager.DownloadOutcome.Failed ->
                    Toast.makeText(requireContext(), R.string.downloads_retry_failed, Toast.LENGTH_SHORT).show()
                is CorsacDownloadManager.DownloadOutcome.InsufficientStorage ->
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.download_insufficient_storage, outcome.filename),
                        Toast.LENGTH_LONG,
                    ).show()
                else -> Unit
            }
        }
    }

    private fun viewLifecycleOwnerOrNull() = runCatching { viewLifecycleOwner }.getOrNull()

    private fun showDeleteDialog(entity: DownloadEntity) {
        if (!entity.contentUri.isNullOrBlank()) {
            val options = arrayOf(
                getString(R.string.downloads_delete_entry_only),
                getString(R.string.downloads_delete_file_and_entry),
            )
            AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.downloads_delete_title)
                .setItems(options) { _, which ->
                    deleteEntry(entity, deleteFile = which == 1)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        } else {
            AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.downloads_delete_title)
                .setMessage(entity.filename)
                .setPositiveButton(R.string.downloads_action_delete) { _, _ ->
                    deleteEntry(entity, deleteFile = false)
                }
                .setNegativeButton(R.string.action_cancel, null)
                .show()
        }
    }

    private fun deleteEntry(entity: DownloadEntity, deleteFile: Boolean) {
        val appContext = requireContext().applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            if (deleteFile) {
                if (entity.systemDownloadId > 0L) {
                    runCatching { dm?.remove(entity.systemDownloadId) }
                }
                val rawUri = entity.contentUri
                if (!rawUri.isNullOrBlank()) {
                    val parsed = Uri.parse(rawUri)
                    when (parsed.scheme?.lowercase()) {
                        "content" -> runCatching {
                            appContext.contentResolver.delete(parsed, null, null)
                        }
                        "file" -> parsed.path?.let { path ->
                            runCatching { File(path).delete() }
                        }
                    }
                }
            } else if (entity.status == DownloadEntity.STATUS_PENDING ||
                entity.status == DownloadEntity.STATUS_RUNNING ||
                entity.status == DownloadEntity.STATUS_PAUSED
            ) {
                corsacDownloadManager.cancelDownload(entity.id)
            }
            downloadDao.deleteById(entity.id)
        }
    }

    private fun clearCompletedDownloads() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                downloadDao.deleteByStatus(DownloadEntity.STATUS_COMPLETED)
            }
            if (!isAdded) return@launch
            Toast.makeText(
                requireContext(),
                R.string.downloads_cleared_completed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun startSystemDownloadPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                reconcileActiveSystemDownloads()
            }
        }
    }

    private fun stopSystemDownloadPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    private fun reconcileActiveSystemDownloads() {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val activeEntries = downloadDao.listAll().filter {
                it.systemDownloadId > 0L &&
                    (it.status == DownloadEntity.STATUS_PENDING ||
                        it.status == DownloadEntity.STATUS_RUNNING)
            }
            if (activeEntries.isEmpty()) return@launch
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: return@launch
            for (entry in activeEntries) {
                val cursor = runCatching {
                    dm.query(DownloadManager.Query().setFilterById(entry.systemDownloadId))
                }.getOrNull() ?: continue
                cursor.use { c ->
                    if (!c.moveToFirst()) return@use
                    var status = entry.status
                    var contentUri = entry.contentUri
                    var totalBytes = entry.totalBytes
                    var downloadedBytes = entry.downloadedBytes

                    val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    if (statusIdx >= 0) {
                        status = when (c.getInt(statusIdx)) {
                            DownloadManager.STATUS_SUCCESSFUL -> DownloadEntity.STATUS_COMPLETED
                            DownloadManager.STATUS_FAILED -> DownloadEntity.STATUS_FAILED
                            DownloadManager.STATUS_PENDING -> DownloadEntity.STATUS_PENDING
                            DownloadManager.STATUS_RUNNING,
                            DownloadManager.STATUS_PAUSED,
                            -> DownloadEntity.STATUS_RUNNING
                            else -> entry.status
                        }
                    }

                    val uriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                    if (uriIdx >= 0 && !c.isNull(uriIdx)) {
                        contentUri = resolveShareableUri(appContext, c.getString(uriIdx))?.toString()
                            ?: entry.contentUri
                    }

                    val totalIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    if (totalIdx >= 0 && !c.isNull(totalIdx)) {
                        val queriedTotal = c.getLong(totalIdx)
                        if (queriedTotal >= 0L) totalBytes = queriedTotal
                    }

                    val bytesIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    if (bytesIdx >= 0 && !c.isNull(bytesIdx)) {
                        val queriedBytes = c.getLong(bytesIdx)
                        if (queriedBytes >= 0L) downloadedBytes = queriedBytes
                    }

                    if (status != entry.status ||
                        contentUri != entry.contentUri ||
                        totalBytes != entry.totalBytes ||
                        downloadedBytes != entry.downloadedBytes
                    ) {
                        downloadDao.updateBySystemDownloadId(
                            systemDownloadId = entry.systemDownloadId,
                            status = status,
                            contentUri = contentUri,
                            totalBytes = totalBytes,
                            downloadedBytes = downloadedBytes,
                        )
                    }
                }
            }
        }
    }

    private fun resolveShareableUri(context: Context, rawUri: String?): Uri? {
        if (rawUri.isNullOrBlank()) return null
        val parsed = Uri.parse(rawUri)
        return when (parsed.scheme?.lowercase()) {
            "content" -> parsed
            "file" -> {
                val path = parsed.path ?: return null
                val file = File(path)
                if (!file.exists()) return null
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                }.getOrNull()
            }
            else -> null
        }
    }

    companion object {
        const val TAG = "downloads_fragment"
        private const val POLL_INTERVAL_MS = 1000L
        private const val KEY_SEARCH_QUERY = "search_query"
        private const val KEY_ACTIVE_FILTER = "active_filter"

        fun filterDownloads(
            entries: List<DownloadEntity>,
            query: String,
            filter: DownloadFilter = DownloadFilter.ALL,
        ): List<DownloadEntity> {
            val needle = query.trim().lowercase(Locale.ROOT)
            return entries.filter { entity ->
                val matchesFilter = when (filter) {
                    DownloadFilter.ALL -> true
                    DownloadFilter.ACTIVE ->
                        entity.status == DownloadEntity.STATUS_PENDING ||
                            entity.status == DownloadEntity.STATUS_RUNNING ||
                            entity.status == DownloadEntity.STATUS_PAUSED
                    DownloadFilter.COMPLETED ->
                        entity.status == DownloadEntity.STATUS_COMPLETED
                    DownloadFilter.FAILED ->
                        entity.status == DownloadEntity.STATUS_FAILED ||
                            entity.status == DownloadEntity.STATUS_CANCELLED
                }
                val matchesQuery = needle.isEmpty() ||
                    entity.filename.lowercase(Locale.ROOT).contains(needle) ||
                    entity.url.lowercase(Locale.ROOT).contains(needle) ||
                    entity.mimeType.orEmpty().lowercase(Locale.ROOT).contains(needle)
                matchesFilter && matchesQuery
            }
        }

        fun newInstance(): DownloadsFragment = DownloadsFragment()
    }
}
