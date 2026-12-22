// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.databinding.ViewHomeTopSitesBinding
import io.github.word_sys.corsac.util.UrlClassifier

class AwesomeScreenController(
    private val binding: ViewAwesomeScreenBinding,
    private val searchTemplateProvider: () -> String = { UrlClassifier.DEFAULT_SEARCH_TEMPLATE },
    private val onNavigate: (String) -> Unit,
    private val onQueryChanged: (String) -> Unit = {},
    private val onVisibilityChanged: (Boolean) -> Unit = {},
) {
    enum class HomePanelTab {
        TOP_SITES,
        BOOKMARKS,
        HISTORY,
    }

    private val context: Context = binding.root.context
    private var clipboardText: String? = null
    private var selectedTab: HomePanelTab = HomePanelTab.TOP_SITES
    private var suppressInitialQueryChange = false
    private var showingSuggestions = false

    val isShowing: Boolean
        get() = binding.awesomeRoot.visibility == View.VISIBLE

    val recyclerView: RecyclerView
        get() = binding.awesomeRecycler

    val topSitesBinding: ViewHomeTopSitesBinding
        get() = binding.awesomeTopSites

    init {
        binding.awesomeRecycler.layoutManager = LinearLayoutManager(context)
        val secondaryTint = ContextCompat.getColor(context, R.color.chrome_text_secondary)
        ImageViewCompat.setImageTintList(
            binding.awesomeBtnClear,
            ColorStateList.valueOf(secondaryTint),
        )

        binding.awesomeUrlInput.setOnFocusChangeListener { _, hasFocus ->
            binding.awesomeUrlBox.isActivated = hasFocus
        }

        binding.awesomeTabTopSites.setOnClickListener { selectPanelTab(HomePanelTab.TOP_SITES) }
        binding.awesomeTabBookmarks.setOnClickListener { selectPanelTab(HomePanelTab.BOOKMARKS) }
        binding.awesomeTabHistory.setOnClickListener { selectPanelTab(HomePanelTab.HISTORY) }

        binding.awesomeUrlInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val text = s?.toString().orEmpty()
                    binding.awesomeBtnClear.visibility =
                        if (text.isEmpty()) View.GONE else View.VISIBLE
                    if (!suppressInitialQueryChange) {
                        onQueryChanged(text)
                    }
                }
            },
        )

        binding.awesomeUrlInput.setOnEditorActionListener { _, actionId, event ->
            val isGoAction = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE
            val isEnterKey = event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                event.keyCode == KeyEvent.KEYCODE_ENTER
            if (isGoAction || isEnterKey) {
                submitRawInput(binding.awesomeUrlInput.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        binding.awesomeBtnClear.setOnClickListener {
            binding.awesomeUrlInput.setText("")
            binding.awesomeUrlInput.requestFocus()
            showKeyboard()
        }

        binding.awesomeBtnCancel.setOnClickListener {
            dismiss()
        }

        binding.awesomePasteGoChip.setOnClickListener {
            val text = clipboardText ?: return@setOnClickListener
            submitRawInput(text)
        }

        selectPanelTab(HomePanelTab.TOP_SITES)
    }

    fun show(currentUrl: String, initialTab: HomePanelTab? = null) {
        val displayValue = if (
            currentUrl.equals("about:home", ignoreCase = true) ||
            currentUrl.equals("about:newtab", ignoreCase = true)
        ) {
            ""
        } else {
            currentUrl
        }
        binding.awesomeRoot.visibility = View.VISIBLE
        if (initialTab != null) {
            selectPanelTab(initialTab)
        }
        suppressInitialQueryChange = true
        binding.awesomeUrlInput.setText(displayValue)
        suppressInitialQueryChange = false
        if (displayValue.isNotEmpty()) {
            binding.awesomeUrlInput.selectAll()
        }
        binding.awesomeBtnClear.visibility =
            if (displayValue.isEmpty()) View.GONE else View.VISIBLE
        selectedTab = HomePanelTab.TOP_SITES
        setShowingTopSites(true)
        updatePasteAndGoChip(currentUrl)
        binding.awesomeUrlInput.requestFocus()
        binding.awesomeUrlBox.isActivated = true
        binding.awesomeUrlInput.post { showKeyboard() }
        onVisibilityChanged(true)
    }

    fun setShowingTopSites(showTopSites: Boolean) {
        showingSuggestions = !showTopSites
        if (showingSuggestions) {
            binding.awesomePanelTabs.visibility = View.GONE
            binding.awesomePanelDivider.visibility = View.GONE
            binding.awesomeTopSites.root.visibility = View.GONE
            binding.awesomePanelEmpty.visibility = View.GONE
            binding.awesomeRecycler.visibility = View.VISIBLE
        } else {
            binding.awesomePanelTabs.visibility = View.VISIBLE
            binding.awesomePanelDivider.visibility = View.VISIBLE
            binding.awesomeRecycler.visibility = View.GONE
            applyPanelTabUi()
        }
    }

    fun selectPanelTab(tab: HomePanelTab) {
        selectedTab = tab
        if (!showingSuggestions) {
            applyPanelTabUi()
        }
    }

    private fun applyPanelTabUi() {
        val accent = ContextCompat.getColor(context, R.color.chrome_accent)
        val secondary = ContextCompat.getColor(context, R.color.chrome_text_secondary)

        val isTopSites = selectedTab == HomePanelTab.TOP_SITES
        val isBookmarks = selectedTab == HomePanelTab.BOOKMARKS
        val isHistory = selectedTab == HomePanelTab.HISTORY

        binding.awesomeTabTopSitesLabel.setTextColor(if (isTopSites) accent else secondary)
        binding.awesomeTabBookmarksLabel.setTextColor(if (isBookmarks) accent else secondary)
        binding.awesomeTabHistoryLabel.setTextColor(if (isHistory) accent else secondary)

        binding.awesomeTabTopSitesIndicator.visibility = if (isTopSites) View.VISIBLE else View.INVISIBLE
        binding.awesomeTabBookmarksIndicator.visibility = if (isBookmarks) View.VISIBLE else View.INVISIBLE
        binding.awesomeTabHistoryIndicator.visibility = if (isHistory) View.VISIBLE else View.INVISIBLE

        binding.awesomeTopSites.root.visibility = if (isTopSites) View.VISIBLE else View.GONE
        if (isBookmarks) {
            binding.awesomePanelEmpty.setText(R.string.awesome_empty_bookmarks)
            binding.awesomePanelEmpty.visibility = View.VISIBLE
        } else if (isHistory) {
            binding.awesomePanelEmpty.setText(R.string.awesome_empty_history)
            binding.awesomePanelEmpty.visibility = View.VISIBLE
        } else {
            binding.awesomePanelEmpty.visibility = View.GONE
        }
    }

    fun dismiss() {
        if (!isShowing) return
        hideKeyboard()
        binding.awesomeUrlBox.isActivated = false
        binding.awesomeUrlInput.clearFocus()
        binding.awesomeRoot.visibility = View.GONE
        onQueryChanged("")
        onVisibilityChanged(false)
    }

    fun setInputText(text: String) {
        binding.awesomeUrlInput.setText(text)
        binding.awesomeUrlInput.setSelection(text.length)
        binding.awesomeUrlInput.requestFocus()
    }

    fun submitRawInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val targetUrl = when (
            val classification = UrlClassifier.classify(trimmed, searchTemplateProvider())
        ) {
            is UrlClassifier.Classification.Url -> classification.url
            is UrlClassifier.Classification.Search -> classification.url
        }
        dismiss()
        onNavigate(targetUrl)
    }

    private fun updatePasteAndGoChip(currentUrl: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipItem = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val raw = clipItem?.coerceToText(context)?.toString()?.trim()
        if (!raw.isNullOrEmpty() && raw != currentUrl.trim()) {
            clipboardText = raw
            binding.awesomePasteGoChip.text = context.getString(R.string.awesome_paste_and_go, raw)
            binding.awesomePasteContainer.visibility = View.VISIBLE
        } else {
            clipboardText = null
            binding.awesomePasteContainer.visibility = View.GONE
        }
    }

    private fun showKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(binding.awesomeUrlInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.awesomeUrlInput.windowToken, 0)
    }
}
