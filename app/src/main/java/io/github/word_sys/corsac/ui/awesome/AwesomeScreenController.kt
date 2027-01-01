// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.content.ClipData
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
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.databinding.ViewHomeTopSitesBinding
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.SearchEngine
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.tabs.TabStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.home.HomeView
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import io.github.word_sys.corsac.util.ShareHelper
import io.github.word_sys.corsac.util.UrlClassifier
import io.github.word_sys.corsac.util.UrlTrackingSanitizer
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
    private val onCopyCurrentUrl: ((String) -> Unit)? = null,
    private val onShareCurrentUrl: ((String?, String) -> Unit)? = null,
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
    private var currentPageUrl: String? = null
    private var currentPageTitle: String? = null
    private var isApplyingAutocomplete = false
    private var lastUserDeleted = false
    private var currentAutocomplete: InlineAutocompleteResult? = null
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
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                    if (!isApplyingAutocomplete && !suppressInitialQueryChange) {
                        lastUserDeleted = after < count
                    }
                }
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (isApplyingAutocomplete) return
                    val text = s?.toString().orEmpty()
                    if (text.isEmpty()) {
                        CorsacMotion.fadeOut(binding.awesomeBtnClear, CorsacMotion.FAST_MS)
                    } else {
                        CorsacMotion.fadeIn(binding.awesomeBtnClear, CorsacMotion.FAST_MS)
                    }
                    if (!suppressInitialQueryChange) {
                        currentAutocomplete = null
                        setCurrentPageBarVisible(false)
                        onQueryChanged(text)
                        updateEngineChips(text)
                        if (liveSources != null) {
                            handleLiveQuery(text, allowInlineAutocomplete = !lastUserDeleted)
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

        binding.awesomeBtnCopyUrl.setOnClickListener {
            val url = currentPageUrl ?: return@setOnClickListener
            val customCopy = onCopyCurrentUrl
            if (customCopy != null) {
                customCopy(url)
            } else {
                copyUrlToClipboard(
                    context = context,
                    rawUrl = url,
                    stripTracking = CorsacPreferences(context).stripTrackingOnShareEnabled,
                )
            }
            dismiss()
        }

        binding.awesomeBtnShareUrl.setOnClickListener {
            val url = currentPageUrl ?: return@setOnClickListener
            val customShare = onShareCurrentUrl
            if (customShare != null) {
                customShare(currentPageTitle, url)
            } else {
                ShareHelper.shareUrl(context, currentPageTitle, url)
            }
            dismiss()
        }

        binding.awesomeBtnEditUrl.setOnClickListener {
            val url = currentPageUrl ?: return@setOnClickListener
            setCurrentPageBarVisible(false)
            currentAutocomplete = null
            lastUserDeleted = false
            suppressInitialQueryChange = true
            binding.awesomeUrlInput.setText(url)
            binding.awesomeUrlInput.setSelection(url.length)
            suppressInitialQueryChange = false
            binding.awesomeBtnClear.visibility = View.VISIBLE
            binding.awesomeUrlInput.requestFocus()
            showKeyboard()
        }

        selectPanelTab(HomePanelTab.TOP_SITES)
    }

    fun connectLiveQueries(sources: LiveQuerySources) {
        liveSources = sources
    }

    fun show(
        currentUrl: String,
        initialTab: HomePanelTab? = null,
        currentTitle: String? = null,
    ) {
        val displayValue = if (
            currentUrl.equals("about:home", ignoreCase = true) ||
            currentUrl.equals("about:newtab", ignoreCase = true)
        ) {
            ""
        } else {
            currentUrl
        }
        _isShowing = true
        currentAutocomplete = null
        lastUserDeleted = false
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
        updateCurrentPageBar(currentUrl, currentTitle)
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

    private fun handleLiveQuery(rawQuery: String, allowInlineAutocomplete: Boolean) {
        val sources = liveSources ?: return
        queryJob?.cancel()
        queryJob = null
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            currentAutocomplete = null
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
            val canAutocomplete = allowInlineAutocomplete && isEligibleForInlineAutocomplete(rawQuery)

            val (items, autocomplete) = coroutineScope {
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
                val acBookmarksDeferred = async(sources.ioDispatcher) {
                    if (!canAutocomplete) {
                        emptyList()
                    } else {
                        runCatching {
                            sources.bookmarkRepository.searchDomainPrefix(
                                rawQuery,
                                MAX_AUTOCOMPLETE_CANDIDATES,
                            )
                        }.getOrDefault(emptyList())
                    }
                }
                val acHistoryDeferred = async(sources.ioDispatcher) {
                    if (!canAutocomplete || isPrivate) {
                        emptyList()
                    } else {
                        runCatching {
                            sources.historyRepository.searchDomainPrefix(
                                rawQuery,
                                MAX_AUTOCOMPLETE_CANDIDATES,
                            )
                        }.getOrDefault(emptyList())
                    }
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
                val acBookmarks = acBookmarksDeferred.await()
                val acHistory = acHistoryDeferred.await()
                val suggestions = suggestionsDeferred.await()

                withContext(sources.ioDispatcher) {
                    val merged = mergeQueryResults(
                        tabs = tabs,
                        bookmarks = bookmarks,
                        history = history,
                        suggestions = suggestions,
                        openTabsHeader = openTabsLabel,
                        bookmarksHeader = bookmarksLabel,
                        historyHeader = historyLabel,
                        searchHeader = searchLabel,
                    )
                    val ac = if (canAutocomplete) {
                        resolveInlineAutocomplete(
                            rawInput = rawQuery,
                            bookmarks = acBookmarks,
                            history = acHistory,
                            isPrivate = isPrivate,
                        )
                    } else {
                        null
                    }
                    merged to ac
                }
            }

            if (!isShowing) return@launch
            if (allowInlineAutocomplete &&
                autocomplete != null &&
                autocomplete.completionSuffix.isNotEmpty()
            ) {
                val input = binding.awesomeUrlInput
                val currentText = input.text?.toString().orEmpty()
                if (currentText == rawQuery &&
                    input.selectionStart == rawQuery.length &&
                    input.selectionEnd == rawQuery.length
                ) {
                    isApplyingAutocomplete = true
                    try {
                        input.setText(autocomplete.completedText)
                        input.setSelection(
                            autocomplete.typedPrefix.length,
                            autocomplete.completedText.length,
                        )
                        currentAutocomplete = autocomplete
                    } finally {
                        isApplyingAutocomplete = false
                    }
                }
            }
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
        binding.awesomeCurrentPageBar.setBackgroundColor(tokens.bg)
        binding.awesomeCurrentPageDivider.setBackgroundColor(tokens.divider)
        binding.awesomeCurrentPageTitle.setTextColor(tokens.textPrimary)
        binding.awesomeCurrentPageUrl.setTextColor(tokens.textSecondary)
        val actionStrokePx = strokePx.coerceAtLeast(1)
        binding.awesomeBtnCopyUrl.background = CorsacDrawableFactory.interactiveSurface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            rippleColor = tokens.touchHighlight,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = actionStrokePx,
        )
        binding.awesomeBtnCopyUrl.setTextColor(tokens.accent)
        binding.awesomeBtnShareUrl.background = CorsacDrawableFactory.interactiveSurface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            rippleColor = tokens.touchHighlight,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = actionStrokePx,
        )
        binding.awesomeBtnShareUrl.setTextColor(tokens.accent)
        binding.awesomeBtnEditUrl.background = CorsacDrawableFactory.interactiveSurface(
            context = context,
            fillColor = tokens.surface,
            strokeColor = tokens.divider,
            rippleColor = tokens.touchHighlight,
            shapeStyle = tokens.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = actionStrokePx,
        )
        binding.awesomeBtnEditUrl.setTextColor(tokens.textPrimary)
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
        val ac = currentAutocomplete
        val targetUrl = if (ac != null && trimmed.equals(ac.completedText, ignoreCase = true)) {
            ac.targetUrl
        } else {
            when (val classification = UrlClassifier.classify(trimmed, searchTemplateProvider())) {
                is UrlClassifier.Classification.Url -> classification.url
                is UrlClassifier.Classification.Search -> classification.url
            }
        }
        dismiss()
        onNavigate(targetUrl)
    }

    private fun updateCurrentPageBar(currentUrl: String, currentTitle: String?) {
        val trimmedUrl = currentUrl.trim()
        if (!ShareHelper.isShareableUrl(trimmedUrl)) {
            currentPageUrl = null
            currentPageTitle = null
            setCurrentPageBarVisible(false)
            return
        }
        currentPageUrl = trimmedUrl
        val cleanTitle = currentTitle?.trim()?.takeIf { it.isNotEmpty() }
        currentPageTitle = cleanTitle
        val fallbackHost = runCatching { Uri.parse(trimmedUrl).host }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: trimmedUrl
        binding.awesomeCurrentPageTitle.text = cleanTitle ?: fallbackHost
        binding.awesomeCurrentPageUrl.text = trimmedUrl
        setCurrentPageBarVisible(true)
    }

    private fun setCurrentPageBarVisible(visible: Boolean) {
        val vis = if (visible) View.VISIBLE else View.GONE
        binding.awesomeCurrentPageBar.visibility = vis
        binding.awesomeCurrentPageDivider.visibility = vis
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
        private const val MAX_AUTOCOMPLETE_CANDIDATES = 12
        internal const val BOOKMARK_AUTOCOMPLETE_BONUS = 200.0

        data class InlineAutocompleteResult(
            val typedPrefix: String,
            val completedText: String,
            val targetUrl: String,
        ) {
            val completionSuffix: String
                get() = if (completedText.length > typedPrefix.length) {
                    completedText.substring(typedPrefix.length)
                } else {
                    ""
                }
        }

        private data class AutocompleteCandidate(
            val candidateLower: String,
            val targetUrl: String,
            var maxFrecency: Double = 0.0,
            var lastVisitedAt: Long = 0L,
            var isBookmarked: Boolean = false,
            var updatedAt: Long = 0L,
        ) {
            val totalScore: Double
                get() = maxFrecency + if (isBookmarked) BOOKMARK_AUTOCOMPLETE_BONUS else 0.0

            val recencyTimestamp: Long
                get() = maxOf(lastVisitedAt, updatedAt)
        }

        fun isEligibleForInlineAutocomplete(rawInput: String): Boolean {
            if (rawInput.isEmpty()) return false
            if (rawInput.any { it.isWhitespace() || it == '?' || it == '#' }) return false
            val first = rawInput[0]
            if (!first.isLetterOrDigit()) return false
            val lower = rawInput.lowercase(Locale.ROOT)
            return !lower.startsWith("about:") &&
                !lower.startsWith("javascript:") &&
                !lower.startsWith("data:") &&
                !lower.startsWith("file:") &&
                !lower.startsWith("moz-extension:")
        }

        fun resolveInlineAutocomplete(
            rawInput: String,
            bookmarks: List<BookmarkEntity>,
            history: List<HistoryEntity>,
            isPrivate: Boolean = false,
        ): InlineAutocompleteResult? {
            if (!isEligibleForInlineAutocomplete(rawInput)) return null
            val lowerInput = rawInput.lowercase(Locale.ROOT)
            val hasScheme = lowerInput.startsWith("http://") || lowerInput.startsWith("https://")
            val restInput = if (hasScheme) lowerInput.substringAfter("://") else lowerInput
            val wantsPath = restInput.contains('/')
            val candidates = LinkedHashMap<String, AutocompleteCandidate>()

            fun offer(
                rawUrl: String?,
                frecency: Double,
                visitedAt: Long,
                bookmarked: Boolean,
                updatedAt: Long,
            ) {
                val url = rawUrl?.trim().orEmpty()
                if (url.isEmpty()) return
                val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return
                val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return
                if (scheme != "http" && scheme != "https") return
                val host = parsed.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return
                val port = if (parsed.port > 0) ":${parsed.port}" else ""
                val hostWithPort = "$host$port"
                val hostNoWww = hostWithPort.removePrefix("www.")
                val rawPath = parsed.encodedPath.orEmpty()
                val normalizedPath = if (rawPath == "/") "" else rawPath
                val matchOptions = ArrayList<Pair<String, String>>(2)
                if (hasScheme) {
                    if (wantsPath) {
                        matchOptions.add("$scheme://$hostWithPort$normalizedPath" to url)
                        if (hostWithPort != hostNoWww && !restInput.startsWith("www.")) {
                            matchOptions.add("$scheme://$hostNoWww$normalizedPath" to url)
                        }
                    } else {
                        val origin = "$scheme://$hostWithPort/"
                        matchOptions.add(origin to origin)
                        if (hostWithPort != hostNoWww && !restInput.startsWith("www.")) {
                            matchOptions.add("$scheme://$hostNoWww/" to origin)
                        }
                    }
                } else {
                    if (wantsPath) {
                        matchOptions.add("$hostWithPort$normalizedPath" to url)
                        if (hostWithPort != hostNoWww && !restInput.startsWith("www.")) {
                            matchOptions.add("$hostNoWww$normalizedPath" to url)
                        }
                    } else {
                        val origin = "$scheme://$hostWithPort/"
                        if (restInput.startsWith("www.") || hostWithPort == hostNoWww) {
                            matchOptions.add(hostWithPort to origin)
                        } else {
                            matchOptions.add(hostNoWww to origin)
                            matchOptions.add(hostWithPort to origin)
                        }
                    }
                }
                for ((candidate, target) in matchOptions) {
                    if (candidate.startsWith(lowerInput) && candidate.length > lowerInput.length) {
                        val existing = candidates[candidate]
                        if (existing == null) {
                            candidates[candidate] = AutocompleteCandidate(
                                candidateLower = candidate,
                                targetUrl = target,
                                maxFrecency = frecency,
                                lastVisitedAt = visitedAt,
                                isBookmarked = bookmarked,
                                updatedAt = updatedAt,
                            )
                        } else {
                            existing.maxFrecency = maxOf(existing.maxFrecency, frecency)
                            existing.lastVisitedAt = maxOf(existing.lastVisitedAt, visitedAt)
                            existing.isBookmarked = existing.isBookmarked || bookmarked
                            existing.updatedAt = maxOf(existing.updatedAt, updatedAt)
                        }
                        break
                    }
                }
            }

            val effectiveHistory = if (isPrivate) emptyList() else history
            for (entry in effectiveHistory) {
                offer(
                    rawUrl = entry.url,
                    frecency = entry.frecencyScore,
                    visitedAt = entry.lastVisitedAt,
                    bookmarked = false,
                    updatedAt = 0L,
                )
            }
            for (bookmark in bookmarks) {
                if (bookmark.isFolder) continue
                offer(
                    rawUrl = bookmark.url,
                    frecency = 0.0,
                    visitedAt = 0L,
                    bookmarked = true,
                    updatedAt = bookmark.updatedAt,
                )
            }

            val best = candidates.values.maxWithOrNull(
                compareBy<AutocompleteCandidate> { it.totalScore }
                    .thenBy { it.recencyTimestamp }
                    .thenByDescending { -it.candidateLower.length },
            ) ?: return null
            val completed = rawInput + best.candidateLower.substring(rawInput.length)
            return InlineAutocompleteResult(
                typedPrefix = rawInput,
                completedText = completed,
                targetUrl = best.targetUrl,
            )
        }

        fun copyUrlToClipboard(
            context: Context,
            rawUrl: String,
            stripTracking: Boolean,
        ): UrlTrackingSanitizer.SanitizeResult? {
            if (!ShareHelper.isShareableUrl(rawUrl)) return null
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            val result = if (stripTracking) {
                UrlTrackingSanitizer.sanitizeWithResult(rawUrl)
            } else {
                UrlTrackingSanitizer.SanitizeResult(rawUrl.trim(), 0)
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("url", result.url))
            val toastRes = if (result.removedCount > 0) R.string.toast_copied_clean else R.string.toast_copied
            Toast.makeText(context, toastRes, Toast.LENGTH_SHORT).show()
            return result
        }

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
