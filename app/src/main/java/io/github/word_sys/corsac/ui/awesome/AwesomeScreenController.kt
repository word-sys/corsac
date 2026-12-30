// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.databinding.ViewHomeTopSitesBinding
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.SearchEngine
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.util.UrlClassifier
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController

class AwesomeScreenController(
    private val binding: ViewAwesomeScreenBinding,
    private val searchTemplateProvider: () -> String = { UrlClassifier.DEFAULT_SEARCH_TEMPLATE },
    private val searchEnginesProvider: () -> List<SearchEngine> = { emptyList() },
    private val onNavigate: (String) -> Unit,
    private val onQueryChanged: (String) -> Unit = {},
    private val onVisibilityChanged: (Boolean) -> Unit = {},
    private val toolbarPositionProvider: () -> ToolbarPosition = { ToolbarPosition.TOP },
) {
    enum class HomePanelTab {
        TOP_SITES,
        BOOKMARKS,
        HISTORY,
    }

    data class LiveQuerySources(
        val scope: CoroutineScope,
        val adapter: AwesomeAdapter,
        val tabStore: TabStore,
        val bookmarkRepository: BookmarkRepository,
        val historyRepository: HistoryRepository,
        val searchEngineProvider: () -> SearchEngine,
        val searchSuggestionClient: SearchSuggestionClient,
        val isPrivateProvider: () -> Boolean,
        val suggestionsEnabledProvider: () -> Boolean = { true },
        val privateSuggestionsEnabledProvider: () -> Boolean = { false },
        val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    )

    private val context: Context = binding.root.context
    private var clipboardText: String? = null
    private var selectedTab: HomePanelTab = HomePanelTab.TOP_SITES
    private var suppressInitialQueryChange = false
    private var showingSuggestions = false
    private var liveSources: LiveQuerySources? = null
    private var queryJob: Job? = null
    private var panelLoadJob: Job? = null
    private var _isShowing = false
    private var activeTokens: ResolvedThemeTokens = ThemeController.activeTokens(context)
    private var lastEngineChipSignature: String? = null

    val isShowing: Boolean
        get() = _isShowing

    val recyclerView: RecyclerView
        get() = binding.awesomeRecycler

    val topSitesBinding: ViewHomeTopSitesBinding
        get() = binding.awesomeTopSites

    init {
        binding.awesomeRecycler.layoutManager = LinearLayoutManager(context)
        binding.awesomeRecycler.setHasFixedSize(true)
        binding.awesomeRecycler.setItemViewCacheSize(12)
        applyTokens(activeTokens)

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
                    if (text.isEmpty()) {
                        CorsacMotion.fadeOut(binding.awesomeBtnClear, CorsacMotion.FAST_MS)
                    } else {
                        CorsacMotion.fadeIn(binding.awesomeBtnClear, CorsacMotion.FAST_MS)
                    }
                    if (!suppressInitialQueryChange) {
                        onQueryChanged(text)
                        updateEngineChips(text)
                        if (liveSources != null) {
                            handleLiveQuery(text)
                        }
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

    fun connectLiveQueries(sources: LiveQuerySources) {
        liveSources = sources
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
        _isShowing = true
        applyTokens(ThemeController.activeTokens(context))
        val edge = if (toolbarPositionProvider() == ToolbarPosition.BOTTOM) {
            CorsacMotion.EdgeDirection.BOTTOM
        } else {
            CorsacMotion.EdgeDirection.TOP
        }
        CorsacMotion.showOverlay(
            view = binding.awesomeRoot,
            edge = edge,
            travelDp = 16f,
            durationMs = CorsacMotion.NORMAL_MS,
        )
        selectedTab = initialTab ?: HomePanelTab.TOP_SITES
        suppressInitialQueryChange = true
        binding.awesomeUrlInput.setText(displayValue)
        suppressInitialQueryChange = false
        if (displayValue.isNotEmpty()) {
            binding.awesomeUrlInput.selectAll()
        }
        binding.awesomeBtnClear.visibility =
            if (displayValue.isEmpty()) View.GONE else View.VISIBLE
        CorsacMotion.cancelAndReset(binding.awesomeBtnClear)
        setShowingTopSites(true)
        updatePasteAndGoChip(currentUrl)
        updateEngineChips(displayValue)
        binding.awesomeUrlInput.requestFocus()
        binding.awesomeUrlBox.isActivated = true
        binding.awesomeUrlInput.post { showKeyboard() }
        onVisibilityChanged(true)
    }

    fun setShowingTopSites(showTopSites: Boolean) {
        showingSuggestions = !showTopSites
        if (showingSuggestions) {
            panelLoadJob?.cancel()
            panelLoadJob = null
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
        val changed = selectedTab != tab
        selectedTab = tab
        if (!showingSuggestions) {
            applyPanelTabUi()
            if (changed) {
                val target = if (tab == HomePanelTab.TOP_SITES) {
                    binding.awesomeTopSites.root
                } else {
                    binding.awesomeRecycler
                }
                CorsacMotion.nudgeSwap(target, travelDp = 6f, durationMs = CorsacMotion.FAST_MS)
            }
        }
    }

    private fun handleLiveQuery(rawQuery: String) {
        val sources = liveSources ?: return
        queryJob?.cancel()
        queryJob = null
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            sources.searchSuggestionClient.cancel()
            setShowingTopSites(true)
            return
        }
        panelLoadJob?.cancel()
        panelLoadJob = null

        queryJob = sources.scope.launch(sources.mainDispatcher) {
            delay(QUERY_DEBOUNCE_MS)
            val isPrivate = sources.isPrivateProvider()
            val engine = sources.searchEngineProvider()
            val suggestionsEnabled = sources.suggestionsEnabledProvider()
            val allowInPrivate = sources.privateSuggestionsEnabledProvider()
            val tabsSnapshot = sources.tabStore.snapshot()
            val openTabsLabel = context.getString(R.string.awesome_section_open_tabs)
            val bookmarksLabel = context.getString(R.string.awesome_tab_bookmarks)
            val historyLabel = context.getString(R.string.awesome_tab_history)
            val searchLabel = context.getString(R.string.awesome_section_search_with, engine.name)

            val items = coroutineScope {
                val tabsDeferred = async(sources.ioDispatcher) {
                    tabsSnapshot.tabs
                        .asSequence()
                        .filter { tab ->
                            tab.isPrivate == isPrivate &&
                                tab.id != tabsSnapshot.activeTabId &&
                                !HomeView.isHomeUrl(tab.url) &&
                                !tab.url.equals("about:blank", ignoreCase = true) &&
                                (tab.title.contains(trimmed, ignoreCase = true) ||
                                    tab.url.contains(trimmed, ignoreCase = true))
                        }
                        .take(MAX_TAB_RESULTS)
                        .toList()
                }
                val bookmarksDeferred = async(sources.ioDispatcher) {
                    runCatching {
                        sources.bookmarkRepository.search(trimmed, MAX_BOOKMARK_RESULTS)
                    }.getOrDefault(emptyList())
                }
                val historyDeferred = async(sources.ioDispatcher) {
                    runCatching {
                        sources.historyRepository.search(trimmed, MAX_HISTORY_RESULTS)
                    }.getOrDefault(emptyList())
                }
                val suggestionsDeferred = async(sources.ioDispatcher) {
                    runCatching {
                        sources.searchSuggestionClient.fetch(
                            query = trimmed,
                            engine = engine,
                            enabled = suggestionsEnabled,
                            isPrivate = isPrivate,
                            allowInPrivate = allowInPrivate,
                            ioDispatcher = sources.ioDispatcher,
                        )
                    }.getOrDefault(emptyList())
                }

                val tabs = tabsDeferred.await()
                val bookmarks = bookmarksDeferred.await()
                val history = historyDeferred.await()
                val suggestions = suggestionsDeferred.await()

                withContext(sources.ioDispatcher) {
                    mergeQueryResults(
                        tabs = tabs,
                        bookmarks = bookmarks,
                        history = history,
                        suggestions = suggestions,
                        openTabsHeader = openTabsLabel,
                        bookmarksHeader = bookmarksLabel,
                        historyHeader = historyLabel,
                        searchHeader = searchLabel,
                    )
                }
            }

            if (!isShowing) return@launch
            sources.adapter.submitList(items)
            setShowingTopSites(items.isEmpty())
        }
    }

    fun applyTokens(tokens: ResolvedThemeTokens = ThemeController.activeTokens(context)) {
        activeTokens = tokens
        val density = context.resources.displayMetrics.density
        val strokePx = tokens.strokeWidthPx(density)
        binding.awesomeRoot.setBackgroundColor(tokens.bg)
        (binding.awesomeUrlBox.parent as? View)?.setBackgroundColor(tokens.bg)
        binding.awesomePasteContainer.setBackgroundColor(tokens.bg)
        binding.awesomePanelTabs.setBackgroundColor(tokens.bg)
        binding.awesomePanelDivider.setBackgroundColor(tokens.divider)
        binding.awesomeUrlBox.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = strokePx,
        )
        binding.awesomePasteGoChip.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = strokePx,
        )
        binding.awesomePasteGoChip.setTextColor(tokens.accent)
        binding.awesomeUrlInput.setTextColor(tokens.textPrimary)
        binding.awesomeUrlInput.setHintTextColor(tokens.textSecondary)
        binding.awesomeBtnCancel.setTextColor(tokens.accent)
        binding.awesomePanelEmpty.setTextColor(tokens.textSecondary)
        ImageViewCompat.setImageTintList(
            binding.awesomeBtnClear,
            ColorStateList.valueOf(tokens.textSecondary),
        )
        binding.awesomeTabTopSitesIndicator.setBackgroundColor(tokens.accent)
        binding.awesomeTabBookmarksIndicator.setBackgroundColor(tokens.accent)
        binding.awesomeTabHistoryIndicator.setBackgroundColor(tokens.accent)
        binding.awesomeEngineStripScroll.setBackgroundColor(tokens.bg)
        binding.awesomeEngineStripDivider.setBackgroundColor(tokens.divider)
        lastEngineChipSignature = null
        updateEngineChips(binding.awesomeUrlInput.text?.toString().orEmpty())
        applyPanelTabUi()
    }

    private fun applyPanelTabUi() {
        val accent = activeTokens.accent
        val secondary = activeTokens.textSecondary

        val isTopSites = selectedTab == HomePanelTab.TOP_SITES
        val isBookmarks = selectedTab == HomePanelTab.BOOKMARKS
        val isHistory = selectedTab == HomePanelTab.HISTORY

        binding.awesomeTabTopSitesLabel.setTextColor(if (isTopSites) accent else secondary)
        binding.awesomeTabBookmarksLabel.setTextColor(if (isBookmarks) accent else secondary)
        binding.awesomeTabHistoryLabel.setTextColor(if (isHistory) accent else secondary)

        binding.awesomeTabTopSitesIndicator.visibility = if (isTopSites) View.VISIBLE else View.INVISIBLE
        binding.awesomeTabBookmarksIndicator.visibility = if (isBookmarks) View.VISIBLE else View.INVISIBLE
        binding.awesomeTabHistoryIndicator.visibility = if (isHistory) View.VISIBLE else View.INVISIBLE

        if (isTopSites) {
            panelLoadJob?.cancel()
            panelLoadJob = null
            binding.awesomeTopSites.root.visibility = View.VISIBLE
            binding.awesomePanelEmpty.visibility = View.GONE
            binding.awesomeRecycler.visibility = View.GONE
            return
        }

        binding.awesomeTopSites.root.visibility = View.GONE
        val emptyTextRes = if (isBookmarks) {
            R.string.awesome_empty_bookmarks
        } else {
            R.string.awesome_empty_history
        }
        val sources = liveSources
        if (sources == null) {
            binding.awesomeRecycler.visibility = View.GONE
            binding.awesomePanelEmpty.setText(emptyTextRes)
            binding.awesomePanelEmpty.visibility = View.VISIBLE
            return
        }

        panelLoadJob?.cancel()
        panelLoadJob = sources.scope.launch(sources.mainDispatcher) {
            val rows = withContext(sources.ioDispatcher) {
                if (isBookmarks) {
                    runCatching {
                        sources.bookmarkRepository.listAll()
                            .asSequence()
                            .filter { !it.isFolder && !it.url.isNullOrBlank() }
                            .take(MAX_PANEL_ITEMS)
                            .map { AwesomeItem.BookmarkRow(it.id, it.title, it.url!!) }
                            .toList()
                    }.getOrDefault(emptyList())
                } else {
                    runCatching {
                        sources.historyRepository.listRecent(MAX_PANEL_ITEMS)
                            .map { AwesomeItem.HistoryRow(it.id, it.title, it.url) }
                    }.getOrDefault(emptyList())
                }
            }
            if (!isShowing || showingSuggestions) return@launch
            if (isBookmarks && selectedTab != HomePanelTab.BOOKMARKS) return@launch
            if (isHistory && selectedTab != HomePanelTab.HISTORY) return@launch

            if (rows.isEmpty()) {
                sources.adapter.submitList(emptyList())
                binding.awesomeRecycler.visibility = View.GONE
                binding.awesomePanelEmpty.setText(emptyTextRes)
                binding.awesomePanelEmpty.visibility = View.VISIBLE
            } else {
                binding.awesomePanelEmpty.visibility = View.GONE
                sources.adapter.submitList(rows)
                binding.awesomeRecycler.visibility = View.VISIBLE
            }
        }
    }

    fun dismiss(animate: Boolean = true) {
        if (!_isShowing) return
        _isShowing = false
        queryJob?.cancel()
        queryJob = null
        panelLoadJob?.cancel()
        panelLoadJob = null
        liveSources?.searchSuggestionClient?.cancel()
        hideKeyboard()
        binding.awesomeUrlBox.isActivated = false
        binding.awesomeUrlInput.clearFocus()
        if (animate) {
            val edge = if (toolbarPositionProvider() == ToolbarPosition.BOTTOM) {
                CorsacMotion.EdgeDirection.BOTTOM
            } else {
                CorsacMotion.EdgeDirection.TOP
            }
            CorsacMotion.hideOverlay(
                view = binding.awesomeRoot,
                edge = edge,
                travelDp = 12f,
                durationMs = CorsacMotion.FAST_MS,
            )
        } else {
            CorsacMotion.cancelAndReset(binding.awesomeRoot)
            binding.awesomeRoot.visibility = View.GONE
        }
        onQueryChanged("")
        updateEngineChips("")
        onVisibilityChanged(false)
    }

    fun cancelPendingWork() {
        queryJob?.cancel()
        queryJob = null
        panelLoadJob?.cancel()
        panelLoadJob = null
        liveSources?.searchSuggestionClient?.cancel()
    }

    fun cancelAnimations() {
        CorsacMotion.cancelAndReset(binding.awesomeRoot)
        CorsacMotion.cancelAndReset(binding.awesomeBtnClear)
        CorsacMotion.cancelAndReset(binding.awesomePasteContainer)
        CorsacMotion.cancelAndReset(binding.awesomeTopSites.root)
        CorsacMotion.cancelAndReset(binding.awesomeRecycler)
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

    private fun updateEngineChips(rawQuery: String) {
        val engines = searchEnginesProvider()
        val show = shouldShowEngineChips(rawQuery, engines.size)
        if (!show) {
            binding.awesomeEngineStripScroll.visibility = View.GONE
            binding.awesomeEngineStripDivider.visibility = View.GONE
            return
        }
        val activeEngineId = liveSources?.searchEngineProvider?.invoke()?.id
        val signature = buildString {
            append(activeTokens.bg).append(':').append(activeTokens.accent).append(':')
            append(activeTokens.surface).append(':').append(activeTokens.divider).append(':')
            append(activeTokens.textPrimary).append(':').append(activeEngineId.orEmpty()).append(':')
            engines.forEach { append(it.id).append(',') }
        }
        if (signature != lastEngineChipSignature) {
            lastEngineChipSignature = signature
            val container = binding.awesomeEngineStrip
            container.removeAllViews()
            val density = context.resources.displayMetrics.density
            val padH = (10 * density).toInt()
            val padV = (5 * density).toInt()
            val marginEnd = (6 * density).toInt()
            val strokePx = activeTokens.strokeWidthPx(density).coerceAtLeast(1)
            for (engine in engines) {
                val isDefault = engine.id == activeEngineId
                val chip = TextView(context).apply {
                    text = engine.name
                    textSize = 11f
                    isSingleLine = true
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setPadding(padH, padV, padH, padV)
                    setTextColor(if (isDefault) activeTokens.accent else activeTokens.textPrimary)
                    background = CorsacDrawableFactory.interactiveSurface(
                        context = context,
                        fillColor = activeTokens.surface,
                        strokeColor = if (isDefault) activeTokens.accent else activeTokens.divider,
                        rippleColor = activeTokens.touchHighlight,
                        shapeStyle = activeTokens.shapeStyle,
                        slot = ShapeSlot.PILL,
                        strokeWidthPx = strokePx,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        setMargins(0, 0, marginEnd, 0)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        val query = binding.awesomeUrlInput.text?.toString().orEmpty()
                        val searchUrl = buildEngineChipSearchUrl(query, engine) ?: return@setOnClickListener
                        dismiss()
                        onNavigate(searchUrl)
                    }
                }
                container.addView(chip)
            }
        }
        binding.awesomeEngineStripScroll.visibility = View.VISIBLE
        binding.awesomeEngineStripDivider.visibility = View.VISIBLE
    }

    private fun updatePasteAndGoChip(currentUrl: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipItem = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        val raw = clipItem?.coerceToText(context)?.toString()?.trim()
        if (!raw.isNullOrEmpty() && raw != currentUrl.trim()) {
            clipboardText = raw
            binding.awesomePasteGoChip.text = context.getString(R.string.awesome_paste_and_go, raw)
            CorsacMotion.fadeIn(binding.awesomePasteContainer, CorsacMotion.FAST_MS)
        } else {
            clipboardText = null
            CorsacMotion.fadeOut(binding.awesomePasteContainer, CorsacMotion.FAST_MS)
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

    internal companion object {
        private const val QUERY_DEBOUNCE_MS = 120L
        private const val MAX_TAB_RESULTS = 3
        private const val MAX_BOOKMARK_RESULTS = 5
        private const val MAX_HISTORY_RESULTS = 6
        private const val MAX_PANEL_ITEMS = 50

        fun shouldShowEngineChips(query: String, engineCount: Int): Boolean =
            query.trim().isNotEmpty() && engineCount > 1

        fun buildEngineChipSearchUrl(query: String, engine: SearchEngine): String? {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return null
            return engine.buildSearchUrl(trimmed)
        }

        fun preconnectUrlForItem(item: AwesomeItem, isPrivate: Boolean): String? {
            if (isPrivate) return null
            return when (item) {
                is AwesomeItem.BookmarkRow -> item.url
                is AwesomeItem.HistoryRow -> item.url
                is AwesomeItem.Header,
                is AwesomeItem.SwitchToTab,
                is AwesomeItem.SearchSuggestion,
                -> null
            }
        }

        fun normalizeUrlForDedup(url: String): String {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return ""
            val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
            val scheme = parsed?.scheme?.lowercase(Locale.ROOT)
            val host = parsed?.host?.lowercase(Locale.ROOT)?.removePrefix("www.")
            if (scheme != null && !host.isNullOrEmpty()) {
                val port = if (parsed.port > 0) ":${parsed.port}" else ""
                val rawPath = parsed.encodedPath.orEmpty().trimEnd('/')
                val query = parsed.encodedQuery?.let { "?$it" }.orEmpty()
                return "$scheme://$host$port$rawPath$query"
            }
            return trimmed.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
        }

        fun mergeQueryResults(
            tabs: List<TabModel>,
            bookmarks: List<BookmarkEntity>,
            history: List<HistoryEntity>,
            suggestions: List<String>,
            openTabsHeader: String,
            bookmarksHeader: String,
            historyHeader: String,
            searchHeader: String,
        ): List<AwesomeItem> {
            val items = ArrayList<AwesomeItem>()
            val seenUrls = HashSet<String>()

            val tabRows = ArrayList<AwesomeItem.SwitchToTab>(tabs.size)
            for (tab in tabs) {
                val norm = normalizeUrlForDedup(tab.url)
                if (norm.isEmpty() || seenUrls.add(norm)) {
                    tabRows.add(AwesomeItem.SwitchToTab(tab.id, tab.title, tab.url))
                }
            }
            if (tabRows.isNotEmpty()) {
                items.add(AwesomeItem.Header(openTabsHeader))
                items.addAll(tabRows)
            }

            val bookmarkRows = ArrayList<AwesomeItem.BookmarkRow>(bookmarks.size)
            for (bookmark in bookmarks) {
                val url = bookmark.url ?: continue
                if (url.isBlank()) continue
                if (seenUrls.add(normalizeUrlForDedup(url))) {
                    bookmarkRows.add(AwesomeItem.BookmarkRow(bookmark.id, bookmark.title, url))
                }
            }
            if (bookmarkRows.isNotEmpty()) {
                items.add(AwesomeItem.Header(bookmarksHeader))
                items.addAll(bookmarkRows)
            }

            val historyRows = ArrayList<AwesomeItem.HistoryRow>(history.size)
            for (entry in history) {
                if (entry.url.isBlank()) continue
                if (seenUrls.add(normalizeUrlForDedup(entry.url))) {
                    historyRows.add(AwesomeItem.HistoryRow(entry.id, entry.title, entry.url))
                }
            }
            if (historyRows.isNotEmpty()) {
                items.add(AwesomeItem.Header(historyHeader))
                items.addAll(historyRows)
            }

            val seenSuggestions = HashSet<String>()
            val suggestionRows = ArrayList<AwesomeItem.SearchSuggestion>(suggestions.size)
            for (suggestion in suggestions) {
                val cleaned = suggestion.trim()
                if (cleaned.isNotEmpty() && seenSuggestions.add(cleaned.lowercase(Locale.ROOT))) {
                    suggestionRows.add(AwesomeItem.SearchSuggestion(cleaned))
                }
            }
            if (suggestionRows.isNotEmpty()) {
                items.add(AwesomeItem.Header(searchHeader))
                items.addAll(suggestionRows)
            }

            return items
        }
    }
}
