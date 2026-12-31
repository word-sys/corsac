// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.toolbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewBrowserToolbarBinding
import io.github.word_sys.corsac.databinding.ViewToolbarProgressBinding
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.tabs.TabStripAdapter
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.extensions.ExtensionActionState
import io.github.word_sys.corsac.storage.SitePreferencesStore
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.util.IdnUrlGuard
import java.util.Locale
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ResolvedThemeTokens
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import io.github.word_sys.corsac.ui.settings.UiShapeStyle
import io.github.word_sys.corsac.ui.settings.UiSurfaceStyle
import kotlin.math.abs
import kotlin.math.roundToInt

class BrowserToolbarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    val binding: ViewBrowserToolbarBinding =
        ViewBrowserToolbarBinding.inflate(LayoutInflater.from(context), this)

    private val progressBinding: ViewToolbarProgressBinding =
        ViewToolbarProgressBinding.inflate(LayoutInflater.from(context), this, false)

    var onUrlClicked: (() -> Unit)? = null
    var onUrlLongClicked: (() -> Unit)? = null
    var onSwipeTab: ((direction: Int) -> Boolean)? = null
    var swipeToSwitchTabsEnabled: Boolean = true
    var onPullOpenTabTray: (() -> Unit)? = null
    var pullToTabTrayEnabled: Boolean = true
    var toolbarPosition: ToolbarPosition = ToolbarPosition.TOP
    var onSecurityClicked: (() -> Unit)? = null
    var onReaderClicked: (() -> Unit)? = null
    var onReaderLongClicked: (() -> Unit)? = null
    var onReloadOrStopClicked: (() -> Unit)? = null
    var onTabsClicked: (() -> Unit)? = null
    var onTabsLongClicked: (() -> Unit)? = null
    var onPinnedExtensionClicked: (() -> Unit)? = null
    var onMenuClicked: (() -> Unit)? = null
    var onStripTabSelected: ((TabModel) -> Unit)? = null
    var onStripTabClosed: ((TabModel) -> Unit)? = null
    var onStripNewTabClicked: (() -> Unit)? = null
    var resolveStripContainer: ((String?) -> TabContainer?)? = null

    val isTabStripVisible: Boolean
        get() = binding.tabStripRow.visibility == View.VISIBLE

    private var tabStripAdapter: TabStripAdapter? = null
    private var lastStripActiveTabId: String? = null

    private var isPrivateMode = false
    private var hasAppliedPrivateMode = false
    private var isProgressAtTop = false
    private var wasLoading = false
    private var lastProgressTarget = -1
    private var hasPinnedExtensionBitmap = false
    private var lastIsLoading: Boolean? = null
    private var lastShowReader: Boolean? = null
    private var lastReaderActive: Boolean? = null
    private var lastTabCount: Int? = null
    private var lastRenderedUrl: String? = null
    private var lastRenderedSecure: Boolean? = null
    private var lastRenderedPrivateForChrome: Boolean? = null
    private var lastRenderedReaderForChrome: Boolean? = null
    private var hasRenderedContainer = false
    private var lastContainerKey: String? = null
    private var lastOverrideZoomPercent: Int = SitePreferencesStore.DEFAULT_ZOOM_PERCENT
    private var lastOverrideJsAllowed: Boolean = true
    private var lastOverrideRenderedKey: String? = null
    internal var urlFormatCount: Int = 0
        private set
    private var progressAnimator: ObjectAnimator? = null
    private val progressInterpolator = DecelerateInterpolator()
    private var tokens: ResolvedThemeTokens = ThemeController.activeTokens(context)
    private var primaryTint = tokens.textPrimary
    private var secondaryTint = tokens.textSecondary
    private var primaryTintList = ColorStateList.valueOf(primaryTint)
    private var secondaryTintList = ColorStateList.valueOf(secondaryTint)
    private val secureTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chrome_security_secure))
    private val insecureTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chrome_security_insecure))
    private var privateAccentTintList = ColorStateList.valueOf(
        tokens.privateAccent ?: ContextCompat.getColor(context, R.color.private_accent),
    )
    private var chromeAccentColor = tokens.accent
    private var chromeOnAccentColor = tokens.onAccent
    private var chromeAccentTintList = ColorStateList.valueOf(chromeAccentColor)
    private var uiSurfaceStyle: UiSurfaceStyle = tokens.surfaceStyle

    init {
        orientation = VERTICAL
        setBackgroundColor(tokens.bg)
        elevation = 0f
        addView(progressBinding.root)
        applyDensityHeights(uiSurfaceStyle)

        binding.urlDisplay.setOnClickListener { onUrlClicked?.invoke() }
        binding.urlDisplay.setOnLongClickListener {
            val handler = onUrlLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        installUrlBarSwipeHandler()
        binding.btnSecurity.setOnClickListener { onSecurityClicked?.invoke() }
        binding.toolbarOverrideBadge.setOnClickListener { onSecurityClicked?.invoke() }
        binding.btnReader.setOnClickListener { onReaderClicked?.invoke() }
        binding.btnReader.setOnLongClickListener {
            val handler = onReaderLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        binding.btnReloadStop.setOnClickListener { onReloadOrStopClicked?.invoke() }
        binding.btnTabs.setOnClickListener { onTabsClicked?.invoke() }
        binding.btnTabs.setOnLongClickListener {
            val handler = onTabsLongClicked ?: return@setOnLongClickListener false
            handler()
            true
        }
        binding.btnPinnedExtension.setOnClickListener { onPinnedExtensionClicked?.invoke() }
        binding.btnMenu.setOnClickListener { onMenuClicked?.invoke() }
        binding.btnTabStripAdd.setOnClickListener { onStripNewTabClicked?.invoke() }

        setPrivateMode(false)
    }

    fun render(state: TabState) {
        if (state.isPrivate != isPrivateMode) {
            setPrivateMode(state.isPrivate)
        }

        val urlOrSecurityChanged =
            lastRenderedUrl != state.url ||
                lastRenderedSecure != state.isSecure ||
                lastRenderedPrivateForChrome != isPrivateMode ||
                lastRenderedReaderForChrome != state.isReaderActive
        if (urlOrSecurityChanged) {
            val trimmedUrl = state.url.trim()
            val uri = if (trimmedUrl.isEmpty()) null else Uri.parse(trimmedUrl)
            val scheme = uri?.scheme?.lowercase(Locale.ROOT)
            val idnInspection = if (trimmedUrl.isEmpty() || scheme == "about") {
                null
            } else {
                IdnUrlGuard.inspectUrl(trimmedUrl)
            }
            urlFormatCount++
            binding.urlDisplay.text = formatDisplayUrl(trimmedUrl, uri, idnInspection)

            when {
                trimmedUrl.isEmpty() || scheme == "about" -> {
                    binding.btnSecurity.visibility = View.GONE
                }
                state.isReaderActive && scheme == "data" -> {
                    binding.btnSecurity.visibility = View.GONE
                }
                idnInspection?.isSuspicious == true -> {
                    binding.btnSecurity.visibility = View.VISIBLE
                    binding.btnSecurity.setImageResource(R.drawable.ic_warning)
                    ImageViewCompat.setImageTintList(binding.btnSecurity, insecureTintList)
                    binding.btnSecurity.contentDescription = context.getString(R.string.cd_security_idn_warning)
                }
                state.isSecure || scheme == "https" -> {
                    binding.btnSecurity.visibility = View.VISIBLE
                    binding.btnSecurity.setImageResource(R.drawable.ic_lock)
                    ImageViewCompat.setImageTintList(binding.btnSecurity, secureTintList)
                    binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
                }
                scheme == "file" -> {
                    binding.btnSecurity.visibility = View.VISIBLE
                    binding.btnSecurity.setImageResource(R.drawable.ic_file_generic)
                    ImageViewCompat.setImageTintList(binding.btnSecurity, secondaryTintList)
                    binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
                }
                else -> {
                    binding.btnSecurity.visibility = View.VISIBLE
                    binding.btnSecurity.setImageResource(R.drawable.ic_warning)
                    ImageViewCompat.setImageTintList(binding.btnSecurity, insecureTintList)
                    binding.btnSecurity.contentDescription = context.getString(R.string.cd_site_security)
                }
            }
            lastRenderedUrl = state.url
            lastRenderedSecure = state.isSecure
            lastRenderedPrivateForChrome = isPrivateMode
            lastRenderedReaderForChrome = state.isReaderActive
        }

        val showReader = state.isReaderable || state.isReaderActive
        if (lastShowReader == null) {
            binding.btnReader.visibility = if (showReader) View.VISIBLE else View.GONE
        } else if (lastShowReader != showReader) {
            if (showReader) {
                CorsacMotion.fadeIn(binding.btnReader, CorsacMotion.FAST_MS)
            } else {
                CorsacMotion.fadeOut(binding.btnReader, CorsacMotion.FAST_MS)
            }
        }
        lastShowReader = showReader

        if (lastReaderActive != state.isReaderActive) {
            binding.btnReader.isSelected = state.isReaderActive
            binding.btnReader.contentDescription = context.getString(
                if (state.isReaderActive) R.string.cd_exit_reader_mode else R.string.cd_reader_mode,
            )
            val readerTintList = if (state.isReaderActive) {
                if (isPrivateMode) privateAccentTintList else chromeAccentTintList
            } else {
                primaryTintList
            }
            ImageViewCompat.setImageTintList(binding.btnReader, readerTintList)
            lastReaderActive = state.isReaderActive
        }

        if (lastIsLoading != state.isLoading) {
            if (state.isLoading) {
                binding.btnReloadStop.setImageResource(R.drawable.ic_stop)
                binding.btnReloadStop.contentDescription = context.getString(R.string.cd_stop)
            } else {
                binding.btnReloadStop.setImageResource(R.drawable.ic_reload)
                binding.btnReloadStop.contentDescription = context.getString(R.string.cd_reload)
            }
            if (lastIsLoading != null) {
                CorsacMotion.pulseIcon(binding.btnReloadStop, CorsacMotion.FAST_MS)
            }
            ImageViewCompat.setImageTintList(binding.btnReloadStop, primaryTintList)
            lastIsLoading = state.isLoading
        }
        updateProgress(state.isLoading, state.progress)
    }

    fun setProgressAtTop(atTop: Boolean) {
        if (atTop == isProgressAtTop) return
        isProgressAtTop = atTop
        removeView(progressBinding.root)
        if (atTop) {
            addView(progressBinding.root, 0)
        } else {
            addView(progressBinding.root)
        }
        (progressBinding.toolbarDivider.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.gravity = if (atTop) Gravity.TOP else Gravity.BOTTOM
            progressBinding.toolbarDivider.layoutParams = lp
        }
    }

    fun updateProgress(isLoading: Boolean, progress: Int) {
        val progressBar = progressBinding.toolbarProgress
        val clamped = progress.coerceIn(0, 100)
        val target = clamped * PROGRESS_SCALE

        if (isLoading) {
            if (wasLoading && clamped > 0 && target == lastProgressTarget) {
                return
            }
            progressBar.animate().cancel()
            if (!wasLoading || clamped == 0) {
                progressAnimator?.cancel()
                progressBar.progress = 0
            }
            progressBar.alpha = 1f
            progressBar.visibility = View.VISIBLE
            if (target > progressBar.progress) {
                progressAnimator?.cancel()
                progressAnimator = ObjectAnimator.ofInt(
                    progressBar,
                    "progress",
                    progressBar.progress,
                    target,
                ).apply {
                    duration = PROGRESS_ANIM_DURATION_MS
                    interpolator = progressInterpolator
                    start()
                }
            }
            lastProgressTarget = target
        } else if (wasLoading) {
            lastProgressTarget = -1
            progressAnimator?.cancel()
            if (clamped >= 100 && progressBar.progress < MAX_PROGRESS) {
                progressAnimator = ObjectAnimator.ofInt(
                    progressBar,
                    "progress",
                    progressBar.progress,
                    MAX_PROGRESS,
                ).apply {
                    duration = PROGRESS_FINISH_DURATION_MS
                    interpolator = progressInterpolator
                    addListener(
                        object : AnimatorListenerAdapter() {
                            private var canceled = false

                            override fun onAnimationCancel(animation: Animator) {
                                canceled = true
                            }

                            override fun onAnimationEnd(animation: Animator) {
                                if (!canceled) {
                                    fadeOutProgress()
                                }
                            }
                        },
                    )
                    start()
                }
            } else {
                fadeOutProgress()
            }
        } else {
            lastProgressTarget = -1
        }
        wasLoading = isLoading
    }

    private fun fadeOutProgress() {
        val progressBar = progressBinding.toolbarProgress
        progressBar.animate()
            .alpha(0f)
            .setDuration(PROGRESS_FADE_DURATION_MS)
            .withEndAction {
                progressBar.visibility = View.INVISIBLE
                progressBar.progress = 0
                progressBar.alpha = 1f
            }
            .start()
    }

    override fun onDetachedFromWindow() {
        progressAnimator?.cancel()
        progressBinding.toolbarProgress.animate().cancel()
        CorsacMotion.cancelAndReset(binding.btnReader)
        CorsacMotion.cancelAndReset(binding.btnReloadStop)
        CorsacMotion.cancelAndReset(binding.tabCounterText)
        CorsacMotion.cancelAndReset(binding.urlDisplay)
        super.onDetachedFromWindow()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installUrlBarSwipeHandler() {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val density = resources.displayMetrics.density
        val swipeThresholdPx = maxOf(SWIPE_THRESHOLD_DP * density, touchSlop * 2f)
        val maxSwipeDragPx = SWIPE_MAX_DRAG_DP * density
        val pullThresholdPx = maxOf(PULL_THRESHOLD_DP * density, touchSlop * 2f)
        val maxPullDragPx = PULL_MAX_DRAG_DP * density
        var downRawX = 0f
        var downRawY = 0f
        var dragAxis = ToolbarDragAxis.NONE
        var thresholdHapticFired = false

        binding.urlDisplay.setOnTouchListener { v, event ->
            val canSwipe = swipeToSwitchTabsEnabled && onSwipeTab != null
            val canPull = pullToTabTrayEnabled && onPullOpenTabTray != null
            if (!canSwipe && !canPull) {
                return@setOnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragAxis = ToolbarDragAxis.NONE
                    thresholdHapticFired = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (dragAxis == ToolbarDragAxis.NONE) {
                        val candidate = resolveDragAxis(dx, dy, touchSlop)
                        val locked = when (candidate) {
                            ToolbarDragAxis.HORIZONTAL -> if (canSwipe) ToolbarDragAxis.HORIZONTAL else ToolbarDragAxis.NONE
                            ToolbarDragAxis.VERTICAL -> if (canPull && isValidPullDirection(dy, toolbarPosition)) {
                                ToolbarDragAxis.VERTICAL
                            } else {
                                ToolbarDragAxis.NONE
                            }
                            ToolbarDragAxis.NONE -> ToolbarDragAxis.NONE
                        }
                        if (locked != ToolbarDragAxis.NONE) {
                            dragAxis = locked
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            v.cancelLongPress()
                            v.isPressed = false
                        }
                    }
                    when (dragAxis) {
                        ToolbarDragAxis.HORIZONTAL -> {
                            if (!thresholdHapticFired && abs(dx) >= swipeThresholdPx) {
                                thresholdHapticFired = true
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            binding.urlDisplay.translationX =
                                (dx * SWIPE_DRAG_DAMPING).coerceIn(-maxSwipeDragPx, maxSwipeDragPx)
                            true
                        }
                        ToolbarDragAxis.VERTICAL -> {
                            if (!thresholdHapticFired &&
                                shouldTriggerPullTabTray(dy, toolbarPosition, pullThresholdPx)
                            ) {
                                thresholdHapticFired = true
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            binding.urlDisplay.translationY =
                                (dy * PULL_DRAG_DAMPING).coerceIn(-maxPullDragPx, maxPullDragPx)
                            true
                        }
                        ToolbarDragAxis.NONE -> false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val activeAxis = dragAxis
                    if (activeAxis == ToolbarDragAxis.NONE) return@setOnTouchListener false
                    dragAxis = ToolbarDragAxis.NONE
                    thresholdHapticFired = false
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    when (activeAxis) {
                        ToolbarDragAxis.HORIZONTAL -> {
                            val dx = event.rawX - downRawX
                            if (abs(dx) >= swipeThresholdPx) {
                                val direction = if (dx < 0f) 1 else -1
                                val switched = onSwipeTab?.invoke(direction) == true
                                if (switched) {
                                    CorsacMotion.nudgeHorizontal(
                                        binding.urlDisplay,
                                        travelDp = if (direction > 0) 12f else -12f,
                                        durationMs = CorsacMotion.FAST_MS,
                                    )
                                } else {
                                    snapUrlDisplayBack()
                                }
                            } else {
                                snapUrlDisplayBack()
                            }
                        }
                        ToolbarDragAxis.VERTICAL -> {
                            val dy = event.rawY - downRawY
                            snapUrlDisplayBack()
                            if (shouldTriggerPullTabTray(dy, toolbarPosition, pullThresholdPx)) {
                                onPullOpenTabTray?.invoke()
                            }
                        }
                        ToolbarDragAxis.NONE -> Unit
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    thresholdHapticFired = false
                    if (dragAxis != ToolbarDragAxis.NONE) {
                        dragAxis = ToolbarDragAxis.NONE
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        CorsacMotion.cancelAndReset(binding.urlDisplay)
                    }
                    false
                }
                else -> false
            }
        }
    }

    private fun snapUrlDisplayBack() {
        binding.urlDisplay.animate()
            .translationX(0f)
            .translationY(0f)
            .setDuration(CorsacMotion.FAST_MS)
            .setInterpolator(CorsacMotion.ENTER_INTERPOLATOR)
            .start()
    }

    fun setTabStripVisible(visible: Boolean) {
        val targetVisibility = if (visible) View.VISIBLE else View.GONE
        if (binding.tabStripRow.visibility == targetVisibility &&
            binding.tabStripDivider.visibility == targetVisibility
        ) {
            return
        }
        if (visible) {
            ensureTabStripAdapter()
        }
        binding.tabStripRow.visibility = targetVisibility
        binding.tabStripDivider.visibility = targetVisibility
    }

    fun updateTabStrip(tabs: List<TabModel>, activeTabId: String?, isPrivate: Boolean) {
        if (!isTabStripVisible) return
        val stripAdapter = ensureTabStripAdapter()
        val filtered = tabs
            .filter { it.isPrivate == isPrivate }
            .sortedByDescending { it.isPinned }
        stripAdapter.setPrivacyMode(isPrivate)
        stripAdapter.setActiveTabId(activeTabId)
        val activeChanged = activeTabId != lastStripActiveTabId
        lastStripActiveTabId = activeTabId
        stripAdapter.submitList(filtered) {
            if (activeChanged && activeTabId != null && isTabStripVisible) {
                val activeIndex = filtered.indexOfFirst { it.id == activeTabId }
                if (activeIndex >= 0) {
                    binding.tabStripRecycler.scrollToPosition(activeIndex)
                }
            }
        }
    }

    private fun ensureTabStripAdapter(): TabStripAdapter {
        tabStripAdapter?.let { return it }
        val created = TabStripAdapter(
            onSelectTab = { tab -> onStripTabSelected?.invoke(tab) },
            onCloseTab = { tab -> onStripTabClosed?.invoke(tab) },
            resolveContainer = { id -> resolveStripContainer?.invoke(id) },
        )
        created.setThemeTokens(tokens)
        created.setPrivacyMode(isPrivateMode)
        binding.tabStripRecycler.layoutManager =
            LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        binding.tabStripRecycler.itemAnimator = null
        binding.tabStripRecycler.adapter = created
        tabStripAdapter = created
        return created
    }

    fun setTabCount(count: Int) {
        val clamped = count.coerceAtLeast(1)
        if (lastTabCount == clamped) return
        binding.tabCounterText.text = if (clamped > 99) "∞" else clamped.toString()
        if (lastTabCount != null) {
            CorsacMotion.nudgeSwap(binding.tabCounterText, travelDp = 4f, durationMs = CorsacMotion.FAST_MS)
        }
        lastTabCount = clamped
    }

    fun setPinnedExtensionAction(action: ExtensionActionState?) {
        if (action == null) {
            hasPinnedExtensionBitmap = false
            binding.btnPinnedExtension.visibility = View.GONE
            return
        }
        binding.btnPinnedExtension.visibility = View.VISIBLE
        binding.btnPinnedExtension.isEnabled = action.enabled
        binding.btnPinnedExtension.alpha = if (action.enabled) 1f else 0.45f
        binding.btnPinnedExtension.contentDescription =
            action.title.ifBlank { action.extensionName }

        if (action.iconBitmap != null) {
            hasPinnedExtensionBitmap = true
            ImageViewCompat.setImageTintList(binding.pinnedExtensionIcon, null)
            binding.pinnedExtensionIcon.setImageBitmap(action.iconBitmap)
        } else {
            hasPinnedExtensionBitmap = false
            binding.pinnedExtensionIcon.setImageResource(R.drawable.ic_file_generic)
            ImageViewCompat.setImageTintList(
                binding.pinnedExtensionIcon,
                primaryTintList,
            )
        }

        val badge = action.badgeText?.trim().orEmpty()
        if (badge.isNotEmpty()) {
            binding.pinnedExtensionBadge.visibility = View.VISIBLE
            binding.pinnedExtensionBadge.text = badge.take(4)
            binding.pinnedExtensionBadge.setBackgroundColor(
                action.badgeBackgroundColor ?: chromeAccentColor,
            )
            binding.pinnedExtensionBadge.setTextColor(
                action.badgeTextColor ?: chromeOnAccentColor,
            )
        } else {
            binding.pinnedExtensionBadge.visibility = View.GONE
        }
    }

    fun setSiteOverrideBadge(zoomPercent: Int, javascriptAllowed: Boolean) {
        lastOverrideZoomPercent = SitePreferencesStore.clampZoomPercent(zoomPercent)
        lastOverrideJsAllowed = javascriptAllowed
        renderSiteOverrideBadge(force = false)
    }

    private fun renderSiteOverrideBadge(force: Boolean) {
        val label = formatSiteOverrideBadge(
            zoomPercent = lastOverrideZoomPercent,
            javascriptAllowed = lastOverrideJsAllowed,
            jsOffLabel = context.getString(R.string.toolbar_override_js_off),
        )
        val key = "$isPrivateMode:${tokens.accent}:${label.orEmpty()}"
        if (!force && key == lastOverrideRenderedKey) return
        lastOverrideRenderedKey = key
        if (label == null) {
            binding.toolbarOverrideBadge.visibility = View.GONE
            return
        }
        val activeAccent = if (isPrivateMode) {
            tokens.privateAccent ?: ContextCompat.getColor(context, R.color.private_accent)
        } else {
            tokens.accent
        }
        val surfaceFill = if (isPrivateMode) {
            ContextCompat.getColor(context, R.color.private_chrome_surface)
        } else {
            tokens.surfaceElevated
        }
        val strokePx = (1f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        binding.toolbarOverrideBadge.text = label
        binding.toolbarOverrideBadge.setTextColor(activeAccent)
        binding.toolbarOverrideBadge.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = surfaceFill,
            strokeColor = activeAccent,
            shapeStyle = uiSurfaceStyle.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokePx,
        )
        binding.toolbarOverrideBadge.visibility = View.VISIBLE
    }

    fun setContainer(container: TabContainer?) {
        val key = if (container == null || isPrivateMode) {
            null
        } else {
            "${container.id}:${container.name}:${container.colorResId}"
        }
        if (hasRenderedContainer && key == lastContainerKey) return
        hasRenderedContainer = true
        lastContainerKey = key
        if (container == null || isPrivateMode) {
            binding.toolbarContainerBadge.visibility = View.GONE
            return
        }
        val color = ContextCompat.getColor(context, container.colorResId)
        binding.toolbarContainerBadge.text = container.name.uppercase(Locale.ROOT)
        binding.toolbarContainerBadge.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = color,
            strokeColor = Color.TRANSPARENT,
            shapeStyle = uiSurfaceStyle.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = 0,
        )
        binding.toolbarContainerBadge.setTextColor(ContextCompat.getColor(context, R.color.chrome_tile_text))
        binding.toolbarContainerBadge.visibility = View.VISIBLE
    }

    fun applyTokens(next: ResolvedThemeTokens) {
        tokens = next
        uiSurfaceStyle = next.surfaceStyle
        chromeAccentColor = next.accent
        chromeOnAccentColor = next.onAccent
        chromeAccentTintList = ColorStateList.valueOf(chromeAccentColor)
        privateAccentTintList = ColorStateList.valueOf(
            next.privateAccent ?: ContextCompat.getColor(context, R.color.private_accent),
        )
        applyDensityHeights(uiSurfaceStyle)
        hasAppliedPrivateMode = false
        hasRenderedContainer = false
        setPrivateMode(isPrivateMode)
    }

    fun applySurfaceStyle(style: UiSurfaceStyle) {
        if (style == uiSurfaceStyle) return
        applyTokens(tokens.copy(surfaceStyle = style))
    }

    private fun applyDensityHeights(style: UiSurfaceStyle) {
        val density = resources.displayMetrics.density
        val toolbarHeightPx = (style.toolbarDensity.toolbarHeightDp * density).roundToInt()
        val urlHeightPx = (style.toolbarDensity.urlBarHeightDp * density).roundToInt()
        binding.toolbarRow.layoutParams = binding.toolbarRow.layoutParams?.apply {
            height = toolbarHeightPx
        }
        binding.urlPill.layoutParams = binding.urlPill.layoutParams?.apply {
            height = urlHeightPx
        }
    }

    fun setPrivateMode(isPrivate: Boolean) {
        if (hasAppliedPrivateMode && isPrivateMode == isPrivate) return
        hasAppliedPrivateMode = true
        isPrivateMode = isPrivate
        lastRenderedUrl = null
        lastRenderedSecure = null
        lastRenderedPrivateForChrome = null
        lastRenderedReaderForChrome = null
        lastReaderActive = null
        lastIsLoading = null
        hasRenderedContainer = false
        lastContainerKey = null
        lastOverrideRenderedKey = null
        if (isPrivate) {
            binding.toolbarContainerBadge.visibility = View.GONE
        }
        val toolbarColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_bg)
        } else {
            tokens.bg
        }
        val urlSurfaceColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_surface)
        } else {
            tokens.surface
        }
        val dividerColor = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_divider)
        } else {
            tokens.divider
        }
        primaryTint = if (isPrivate) {
            ContextCompat.getColor(context, R.color.private_chrome_text)
        } else {
            tokens.textPrimary
        }
        secondaryTint = if (isPrivate) {
            tokens.privateAccent ?: ContextCompat.getColor(context, R.color.private_accent)
        } else {
            tokens.textSecondary
        }

        setBackgroundColor(toolbarColor)
        val density = resources.displayMetrics.density
        binding.urlPill.background = CorsacDrawableFactory.surface(
            context = context,
            fillColor = urlSurfaceColor,
            strokeColor = dividerColor,
            shapeStyle = uiSurfaceStyle.shapeStyle,
            slot = ShapeSlot.PILL,
            strokeWidthPx = uiSurfaceStyle.strokeWidthPx(density),
        )
        binding.urlPill.clipToOutline = uiSurfaceStyle.shapeStyle != UiShapeStyle.SHARP
        progressBinding.toolbarDivider.setBackgroundColor(dividerColor)

        binding.urlDisplay.setTextColor(primaryTint)
        binding.urlDisplay.setHintTextColor(secondaryTint)

        primaryTintList = ColorStateList.valueOf(primaryTint)
        secondaryTintList = ColorStateList.valueOf(secondaryTint)
        ImageViewCompat.setImageTintList(binding.btnReloadStop, primaryTintList)
        ImageViewCompat.setImageTintList(binding.btnMenu, primaryTintList)
        ImageViewCompat.setImageTintList(binding.btnReader, primaryTintList)
        ImageViewCompat.setImageTintList(binding.btnTabStripAdd, primaryTintList)
        if (!hasPinnedExtensionBitmap) {
            ImageViewCompat.setImageTintList(binding.pinnedExtensionIcon, primaryTintList)
        }
        binding.tabStripRow.setBackgroundColor(toolbarColor)
        binding.tabStripDivider.setBackgroundColor(dividerColor)
        tabStripAdapter?.setThemeTokens(tokens)
        tabStripAdapter?.setPrivacyMode(isPrivate)
        renderSiteOverrideBadge(force = true)

        binding.tabCounterText.setTextColor(primaryTint)
        val strokeWidth = resources.getDimensionPixelSize(R.dimen.tab_counter_stroke)
        binding.tabCounterText.background = CorsacDrawableFactory.outlineStroke(
            context = context,
            strokeColor = primaryTint,
            shapeStyle = uiSurfaceStyle.shapeStyle,
            slot = ShapeSlot.SMALL,
            strokeWidthPx = strokeWidth,
        )

        val progressColor = if (isPrivate) {
            tokens.privateAccent ?: ContextCompat.getColor(context, R.color.private_accent)
        } else {
            tokens.accent
        }
        val progressLayer =
            (progressBinding.toolbarProgress.progressDrawable?.mutate() as? LayerDrawable)
                ?.findDrawableByLayerId(android.R.id.progress)
        if (progressLayer != null) {
            DrawableCompat.setTint(progressLayer, progressColor)
        }
    }

    fun formatDisplayUrl(url: String): CharSequence {
        val trimmed = url.trim()
        if (trimmed.isEmpty() ||
            trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("about:newtab", ignoreCase = true)
        ) {
            return ""
        }
        val uri = Uri.parse(trimmed)
        val idnInspection = IdnUrlGuard.inspectUrl(trimmed)
        return formatDisplayUrl(trimmed, uri, idnInspection)
    }

    private fun formatDisplayUrl(
        trimmed: String,
        uri: Uri?,
        idnInspection: IdnUrlGuard.IdnInspection?,
    ): CharSequence {
        if (trimmed.isEmpty() ||
            trimmed.equals("about:home", ignoreCase = true) ||
            trimmed.equals("about:newtab", ignoreCase = true)
        ) {
            return ""
        }
        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
        if (scheme == "file") {
            return IncomingFileHandler.friendlyDisplayName(context.cacheDir, trimmed) ?: trimmed
        }
        if (scheme != "http" && scheme != "https") {
            return trimmed
        }
        val host = uri.host ?: return trimmed
        val prefix = "$scheme://"
        val withoutScheme = if (trimmed.startsWith(prefix, ignoreCase = true)) {
            trimmed.substring(prefix.length)
        } else {
            trimmed
        }
        val rawDisplay = if (withoutScheme.endsWith("/") && withoutScheme.indexOf('/') == withoutScheme.lastIndex) {
            withoutScheme.dropLast(1)
        } else {
            withoutScheme
        }
        val displayHost: String
        val display: String
        if (idnInspection?.isSuspicious == true && !host.equals(idnInspection.asciiHost, ignoreCase = true)) {
            val rawHostIdx = rawDisplay.indexOf(host)
            if (rawHostIdx >= 0) {
                displayHost = idnInspection.asciiHost
                display = rawDisplay.substring(0, rawHostIdx) +
                    idnInspection.asciiHost +
                    rawDisplay.substring(rawHostIdx + host.length)
            } else {
                displayHost = host
                display = rawDisplay
            }
        } else {
            displayHost = host
            display = rawDisplay
        }
        val hostStart = display.indexOf(displayHost)
        if (hostStart < 0) return display
        val hostEnd = hostStart + displayHost.length
        return SpannableString(display).apply {
            setSpan(StyleSpan(Typeface.BOLD), hostStart, hostEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (hostStart > 0) {
                setSpan(
                    ForegroundColorSpan(secondaryTint),
                    0,
                    hostStart,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
            if (hostEnd < display.length) {
                setSpan(
                    ForegroundColorSpan(secondaryTint),
                    hostEnd,
                    display.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
    }

    enum class ToolbarDragAxis {
        NONE,
        HORIZONTAL,
        VERTICAL,
    }

    companion object {
        private const val PROGRESS_SCALE = 10
        private const val MAX_PROGRESS = 100 * PROGRESS_SCALE
        private const val PROGRESS_ANIM_DURATION_MS = 140L
        private const val PROGRESS_FINISH_DURATION_MS = 100L
        private const val PROGRESS_FADE_DURATION_MS = 200L
        private const val SWIPE_THRESHOLD_DP = 48f
        private const val SWIPE_MAX_DRAG_DP = 18f
        private const val SWIPE_DRAG_DAMPING = 0.25f
        private const val SWIPE_HORIZONTAL_BIAS = 1.25f
        private const val PULL_THRESHOLD_DP = 44f
        private const val PULL_MAX_DRAG_DP = 14f
        private const val PULL_DRAG_DAMPING = 0.25f
        private const val PULL_VERTICAL_BIAS = 1.25f
        const val WIDE_VIEWPORT_MIN_DP = 600
        const val MIN_SPLIT_TAB_STRIP_WIDTH_DP = 480

        fun formatSiteOverrideBadge(
            zoomPercent: Int,
            javascriptAllowed: Boolean,
            jsOffLabel: String = "JS OFF",
        ): String? {
            val parts = ArrayList<String>(2)
            if (zoomPercent != SitePreferencesStore.DEFAULT_ZOOM_PERCENT) {
                parts.add("$zoomPercent%")
            }
            if (!javascriptAllowed) {
                parts.add(jsOffLabel)
            }
            return if (parts.isEmpty()) null else parts.joinToString(" · ")
        }

        fun shouldShowTabStrip(
            prefEnabled: Boolean,
            screenWidthDp: Int,
            smallestScreenWidthDp: Int,
            orientation: Int,
        ): Boolean {
            if (!prefEnabled) return false
            if (screenWidthDp in 1 until MIN_SPLIT_TAB_STRIP_WIDTH_DP) return false
            return smallestScreenWidthDp >= WIDE_VIEWPORT_MIN_DP ||
                (screenWidthDp >= WIDE_VIEWPORT_MIN_DP && orientation == Configuration.ORIENTATION_LANDSCAPE)
        }

        fun isValidPullDirection(dy: Float, position: ToolbarPosition): Boolean = when (position) {
            ToolbarPosition.TOP -> dy > 0f
            ToolbarPosition.BOTTOM -> dy < 0f
        }

        fun resolveDragAxis(dx: Float, dy: Float, touchSlop: Int): ToolbarDragAxis {
            val absDx = abs(dx)
            val absDy = abs(dy)
            return when {
                absDx > touchSlop && absDx > absDy * SWIPE_HORIZONTAL_BIAS -> ToolbarDragAxis.HORIZONTAL
                absDy > touchSlop && absDy > absDx * PULL_VERTICAL_BIAS -> ToolbarDragAxis.VERTICAL
                else -> ToolbarDragAxis.NONE
            }
        }

        fun shouldTriggerPullTabTray(
            dy: Float,
            position: ToolbarPosition,
            thresholdPx: Float,
        ): Boolean = when (position) {
            ToolbarPosition.TOP -> dy >= thresholdPx
            ToolbarPosition.BOTTOM -> dy <= -thresholdPx
        }

        fun resolveAdjacentTabId(
            tabs: List<TabModel>,
            activeTabId: String?,
            direction: Int,
            wrap: Boolean = false,
        ): String? {
            if (direction == 0) return null
            val active = tabs.firstOrNull { it.id == activeTabId } ?: return null
            val sameModeTabs = tabs.filter { it.isPrivate == active.isPrivate }
            if (sameModeTabs.size <= 1) return null
            val currentIndex = sameModeTabs.indexOfFirst { it.id == active.id }
            if (currentIndex < 0) return null
            val nextIndex = currentIndex + if (direction > 0) 1 else -1
            return when {
                nextIndex in sameModeTabs.indices -> sameModeTabs[nextIndex].id
                wrap -> sameModeTabs[(nextIndex + sameModeTabs.size) % sameModeTabs.size].id
                else -> null
            }
        }
    }
}
