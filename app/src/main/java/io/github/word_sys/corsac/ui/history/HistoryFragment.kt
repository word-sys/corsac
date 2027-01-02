// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.history

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.FragmentHistoryBinding
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import java.util.Calendar
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class HistoryFragment : DialogFragment() {

    interface Callbacks {
        fun onOpenHistoryUrl(url: String)
        fun onOpenHistoryUrlInNewTab(url: String, isPrivate: Boolean)
    }

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private lateinit var repository: HistoryRepository
    private var adapter: HistoryAdapter? = null
    private var loadJob: Job? = null
    private var currentQuery: String = ""

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callbacks = when {
            parentFragment is Callbacks -> parentFragment as Callbacks
            context is Callbacks -> context
            else -> null
        }
        repository = CorsacApplication.from(context).historyRepository
    }

    override fun onDetach() {
        callbacks = null
        super.onDetach()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, ThemeController.dialogThemeStyleRes(requireContext()))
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
        _binding?.historyRoot?.let { ViewCompat.requestApplyInsets(it) }
        val tokens = ThemeController.activeTokens(dialog?.context ?: requireContext())
        _binding?.let { ThemeApplier.applyFullScreenDialogChrome(dialog, it.historyRoot, tokens) }
            ?: ThemeApplier.applySystemBars(dialog?.window, tokens)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = dialog?.window,
            rootView = binding.historyRoot,
            includeIme = true,
        )

        val tokens = ThemeController.activeTokens(view.context)
        ThemeApplier.applyFullScreenDialogChrome(dialog, binding.historyRoot, tokens)
        ThemeApplier.applyHeaderBar(
            binding.historyTitle.parent as? View,
            binding.historyTitle,
            null,
            tokens,
            binding.historyBtnClose,
        )
        binding.historyBtnClear.setTextColor(tokens.accent)
        ThemeApplier.applySearchBar(
            binding.historySearchInput.parent as? View,
            binding.historySearchInput,
            binding.historySearchClear,
            tokens,
        )
        binding.historyEmpty.setTextColor(tokens.textSecondary)

        val listAdapter = HistoryAdapter(
            onEntryClick = { entity ->
                callbacks?.onOpenHistoryUrl(entity.url)
                dismissAllowingStateLoss()
            },
            onEntryLongClick = ::showEntryActionsDialog,
            onDeleteClick = { entity ->
                lifecycleScope.launch {
                    repository.deleteUrl(entity.url)
                    reload()
                }
            },
        )
        adapter = listAdapter
        binding.historyRecycler.setHasFixedSize(true)
        binding.historyRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.historyRecycler.adapter = listAdapter
        binding.historyRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.historyBtnClose.setOnClickListener { dismissAllowingStateLoss() }
        binding.historyBtnClear.setOnClickListener { showClearHistoryDialog() }
        binding.historySearchClear.setOnClickListener { binding.historySearchInput.setText("") }
        binding.historySearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString().orEmpty()
                binding.historySearchClear.visibility =
                    if (currentQuery.isNotEmpty()) View.VISIBLE else View.GONE
                reload()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        reload()
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        loadJob = null
        binding.historyRecycler.itemAnimator?.endAnimations()
        CorsacMotion.cancelAndReset(binding.historyRecycler)
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun reload() {
        loadJob?.cancel()
        loadJob = lifecycleScope.launch {
            val query = currentQuery.trim()
            val entries = if (query.isNotEmpty()) {
                repository.search(query, limit = 200)
            } else {
                repository.listRecent(limit = 500)
            }
            if (_binding == null) return@launch
            val rows = if (query.isNotEmpty()) {
                entries.map { HistoryRow.Entry(it) }
            } else {
                groupEntriesByDate(entries, System.currentTimeMillis())
            }
            adapter?.submitList(rows)
            binding.historyEmpty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
            binding.historyEmpty.setText(
                if (query.isNotEmpty()) R.string.history_empty_search else R.string.awesome_empty_history,
            )
        }
    }

    private fun groupEntriesByDate(
        entries: List<HistoryEntity>,
        nowMs: Long,
    ): List<HistoryRow> {
        if (entries.isEmpty()) return emptyList()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfToday = cal.timeInMillis
        val startOfYesterday = startOfToday - DAY_MS
        val startOfLast7Days = startOfToday - 7L * DAY_MS
        val startOfLast30Days = startOfToday - 30L * DAY_MS

        val buckets = linkedMapOf(
            getString(R.string.history_group_today) to mutableListOf<HistoryEntity>(),
            getString(R.string.history_group_yesterday) to mutableListOf(),
            getString(R.string.history_group_last_7_days) to mutableListOf(),
            getString(R.string.history_group_last_30_days) to mutableListOf(),
            getString(R.string.history_group_older) to mutableListOf(),
        )
        for (entry in entries) {
            val ts = entry.lastVisitedAt
            val key = when {
                ts >= startOfToday -> getString(R.string.history_group_today)
                ts >= startOfYesterday -> getString(R.string.history_group_yesterday)
                ts >= startOfLast7Days -> getString(R.string.history_group_last_7_days)
                ts >= startOfLast30Days -> getString(R.string.history_group_last_30_days)
                else -> getString(R.string.history_group_older)
            }
            buckets[key]?.add(entry)
        }

        val rows = ArrayList<HistoryRow>()
        for ((label, list) in buckets) {
            if (list.isEmpty()) continue
            rows.add(HistoryRow.Header(label))
            list.forEach { rows.add(HistoryRow.Entry(it)) }
        }
        return rows
    }

    private fun showEntryActionsDialog(entity: HistoryEntity) {
        val actions = arrayOf(
            getString(R.string.context_open_new_tab),
            getString(R.string.context_open_private_tab),
            getString(R.string.bookmarks_delete),
        )
        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(entity.title.ifBlank { entity.url })
            .setItems(actions) { _, index ->
                when (index) {
                    0 -> {
                        callbacks?.onOpenHistoryUrlInNewTab(entity.url, false)
                        dismissAllowingStateLoss()
                    }
                    1 -> {
                        callbacks?.onOpenHistoryUrlInNewTab(entity.url, true)
                        dismissAllowingStateLoss()
                    }
                    2 -> lifecycleScope.launch {
                        repository.deleteUrl(entity.url)
                        reload()
                    }
                }
            }
            .show()
    }

    private fun showClearHistoryDialog() {
        val options = arrayOf(
            getString(R.string.history_clear_last_hour),
            getString(R.string.history_clear_today),
            getString(R.string.history_clear_last_7_days),
            getString(R.string.history_clear_all_time),
        )
        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.history_clear_dialog_title)
            .setItems(options) { _, which ->
                val now = System.currentTimeMillis()
                lifecycleScope.launch {
                    when (which) {
                        0 -> repository.deleteRange(now - HOUR_MS)
                        1 -> repository.deleteRange(startOfTodayMs(now))
                        2 -> repository.deleteRange(now - 7L * DAY_MS)
                        3 -> repository.clearAll()
                    }
                    if (!isAdded) return@launch
                    Toast.makeText(requireContext(), R.string.history_cleared, Toast.LENGTH_SHORT)
                        .show()
                    reload()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun startOfTodayMs(nowMs: Long): Long = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    companion object {
        const val TAG = "history_fragment"
        private const val HOUR_MS = 60L * 60L * 1000L
        private const val DAY_MS = 24L * HOUR_MS

        fun newInstance(): HistoryFragment = HistoryFragment()
    }
}
