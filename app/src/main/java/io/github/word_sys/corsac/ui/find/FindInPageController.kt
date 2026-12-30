// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.find

import android.content.Context
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ViewFindInPageBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.toolbar.ToolbarPosition
import org.mozilla.geckoview.GeckoSession
import io.github.word_sys.corsac.ui.settings.ThemeController

class FindInPageController(
    private val binding: ViewFindInPageBinding,
    private val sessionProvider: () -> CorsacSession?,
    private val toolbarPositionProvider: () -> ToolbarPosition = { ToolbarPosition.TOP },
    private val onVisibilityChanged: (Boolean) -> Unit = {},
) {
    private val context: Context = binding.root.context
    private var _isShowing = false
    private var activeGeckoSession: GeckoSession? = null
    private var requestGeneration = 0

    val isShowing: Boolean
        get() = _isShowing

    init {
        val primaryTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary),
        )
        ImageViewCompat.setImageTintList(binding.findBtnPrev, primaryTint)
        ImageViewCompat.setImageTintList(binding.findBtnNext, primaryTint)
        ImageViewCompat.setImageTintList(binding.findBtnClose, primaryTint)

        binding.findInput.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!_isShowing) return
                    val query = s?.toString().orEmpty()
                    if (query.isEmpty()) {
                        requestGeneration++
                        activeGeckoSession?.finder?.clear()
                        resetMatchUi()
                    } else {
                        performFind(query, GeckoSession.FINDER_FIND_FORWARD)
                    }
                }
            },
        )

        binding.findInput.setOnEditorActionListener { _, actionId, event ->
            val isSearch = actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO
            val isEnter = event != null &&
                event.action == KeyEvent.ACTION_DOWN &&
                event.keyCode == KeyEvent.KEYCODE_ENTER
            if (isSearch || isEnter) {
                val query = binding.findInput.text?.toString().orEmpty()
                if (query.isNotEmpty()) {
                    performFind(query, GeckoSession.FINDER_FIND_FORWARD)
                }
                true
            } else {
                false
            }
        }

        binding.findBtnPrev.setOnClickListener {
            val query = binding.findInput.text?.toString().orEmpty()
            if (query.isNotEmpty()) {
                performFind(query, GeckoSession.FINDER_FIND_BACKWARDS)
            }
        }

        binding.findBtnNext.setOnClickListener {
            val query = binding.findInput.text?.toString().orEmpty()
            if (query.isNotEmpty()) {
                performFind(query, GeckoSession.FINDER_FIND_FORWARD)
            }
        }

        binding.findBtnClose.setOnClickListener { dismiss() }
        setNavigationEnabled(false)
        applyEdgeDocking()
    }

    fun show() {
        val session = sessionProvider() ?: return
        activeGeckoSession = session.session
        activeGeckoSession?.finder?.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
        applyEdgeDocking()
        _isShowing = true

        val edge = if (toolbarPositionProvider() == ToolbarPosition.BOTTOM) {
            CorsacMotion.EdgeDirection.BOTTOM
        } else {
            CorsacMotion.EdgeDirection.TOP
        }
        CorsacMotion.showOverlay(
            view = binding.findRoot,
            edge = edge,
            travelDp = 12f,
            durationMs = CorsacMotion.NORMAL_MS,
        )
        binding.findInput.requestFocus()
        val currentQuery = binding.findInput.text?.toString().orEmpty()
        if (currentQuery.isNotEmpty()) {
            binding.findInput.selectAll()
            performFind(currentQuery, GeckoSession.FINDER_FIND_FORWARD)
        } else {
            resetMatchUi()
        }
        binding.findInput.post { showKeyboard() }
        onVisibilityChanged(true)
    }

    fun dismiss(animate: Boolean = true): Boolean {
        if (!_isShowing) return false
        _isShowing = false
        requestGeneration++

        val bound = activeGeckoSession
        val current = sessionProvider()?.session
        activeGeckoSession = null
        bound?.finder?.clear()
        if (current != null && current !== bound) {
            current.finder.clear()
        }

        hideKeyboard()
        binding.findInput.clearFocus()
        if (animate) {
            val edge = if (toolbarPositionProvider() == ToolbarPosition.BOTTOM) {
                CorsacMotion.EdgeDirection.BOTTOM
            } else {
                CorsacMotion.EdgeDirection.TOP
            }
            CorsacMotion.hideOverlay(
                view = binding.findRoot,
                edge = edge,
                travelDp = 12f,
                durationMs = CorsacMotion.FAST_MS,
            )
        } else {
            CorsacMotion.cancelAndReset(binding.findRoot)
            binding.findRoot.visibility = View.GONE
        }
        resetMatchUi()
        binding.findRoot.translationY = 0f
        onVisibilityChanged(false)
        return true
    }

    fun setImeGlideOffset(offsetPx: Float) {
        val target = if (_isShowing && toolbarPositionProvider() == ToolbarPosition.BOTTOM && !offsetPx.isNaN()) {
            offsetPx
        } else {
            0f
        }
        if (binding.findRoot.translationY != target) {
            binding.findRoot.translationY = target
        }
    }

    fun onToolbarPositionChanged() {
        applyEdgeDocking()
    }

    fun cancelAnimations() {
        CorsacMotion.cancelAndReset(binding.findRoot)
    }

    private fun applyEdgeDocking() {
        val atBottom = toolbarPositionProvider() == ToolbarPosition.BOTTOM
        (binding.findRoot.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            val targetGravity = if (atBottom) Gravity.BOTTOM else Gravity.TOP
            if (lp.gravity != targetGravity) {
                lp.gravity = targetGravity
                binding.findRoot.layoutParams = lp
            }
        }
        binding.findTopDivider.visibility = if (atBottom) View.VISIBLE else View.GONE
        binding.findBottomDivider.visibility = if (atBottom) View.GONE else View.VISIBLE
    }

    private fun performFind(query: String, flags: Int) {
        val session = activeGeckoSession ?: sessionProvider()?.session ?: return
        activeGeckoSession = session
        val generation = ++requestGeneration
        session.finder.find(query, flags).accept(
            { result ->
                if (!_isShowing || generation != requestGeneration) return@accept
                val found = result?.found == true
                val current = result?.current ?: 0
                val total = result?.total ?: 0
                val text = formatMatchCount(query, found, current, total)
                binding.findMatchCount.text = text
                val color = if (!found || total == 0) {
                    ContextCompat.getColor(context, R.color.chrome_security_insecure)
                } else {
                    ThemeController.resolveThemeColor(
                        context,
                        R.attr.corsacChromeTextSecondary,
                        R.color.chrome_text_secondary,
                    )
                }
                binding.findMatchCount.setTextColor(color)
                setNavigationEnabled(found)
            },
            {
                if (!_isShowing || generation != requestGeneration) return@accept
                binding.findMatchCount.text = formatMatchCount(query, found = false, current = 0, total = 0)
                binding.findMatchCount.setTextColor(
                    ContextCompat.getColor(context, R.color.chrome_security_insecure),
                )
                setNavigationEnabled(false)
            },
        )
    }

    private fun resetMatchUi() {
        binding.findMatchCount.text = ""
        binding.findMatchCount.setTextColor(
            ThemeController.resolveThemeColor(context, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary),
        )
        setNavigationEnabled(false)
    }

    private fun setNavigationEnabled(enabled: Boolean) {
        val alpha = if (enabled) 1f else 0.4f
        binding.findBtnPrev.isEnabled = enabled
        binding.findBtnPrev.alpha = alpha
        binding.findBtnNext.isEnabled = enabled
        binding.findBtnNext.alpha = alpha
    }

    private fun showKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(binding.findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.findInput.windowToken, 0)
    }

    companion object {
        fun formatMatchCount(query: String, found: Boolean, current: Int, total: Int): String {
            if (query.isEmpty()) return ""
            if (!found || total == 0) return "0/0"
            return if (total > 0) {
                "${current.coerceAtLeast(0)}/$total"
            } else {
                current.coerceAtLeast(1).toString()
            }
        }
    }
}
