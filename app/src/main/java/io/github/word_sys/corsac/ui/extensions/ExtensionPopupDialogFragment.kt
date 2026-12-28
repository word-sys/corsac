// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogExtensionPopupBinding
import io.github.word_sys.corsac.engine.SessionPermissionDelegate
import io.github.word_sys.corsac.engine.SessionPromptDelegate
import io.github.word_sys.corsac.util.ExternalAppIntentHandler
import io.github.word_sys.corsac.util.LeakWatch
import java.util.Locale
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import io.github.word_sys.corsac.ui.settings.ThemeController

class ExtensionPopupDialogFragment : DialogFragment() {

    interface Callbacks {
        fun onExtensionPopupNewSession(uri: String): GeckoResult<GeckoSession>?
    }

    private var _binding: DialogExtensionPopupBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private var popupSession: GeckoSession? = null
    private var promptDelegate: SessionPromptDelegate? = null
    private var permissionDelegate: SessionPermissionDelegate? = null
    private var isExpanded = false

    val extensionId: String
        get() = arguments?.getString(ARG_EXTENSION_ID).orEmpty()

    var onPopupDestroyed: ((GeckoSession?) -> Unit)? = null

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

    fun attachSession(session: GeckoSession) {
        popupSession = session
        _binding?.popupGeckoView?.let { geckoView ->
            if (geckoView.session !== session) {
                if (geckoView.session != null) {
                    geckoView.releaseSession()
                }
                geckoView.setSession(session)
            }
            session.setActive(true)
        }
    }

    fun currentSession(): GeckoSession? = popupSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, R.style.ThemeOverlay_Corsac_SharpDialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val themedContext = ThemeController.wrapWithActiveTheme(requireContext())
        return Dialog(themedContext, theme).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            window?.apply {
                setGravity(Gravity.BOTTOM)
                setBackgroundDrawable(ContextCompat.getDrawable(context, R.drawable.bg_sharp_dialog))
                setElevation(0f)
                setDimAmount(0.45f)
                setWindowAnimations(R.style.Animation_Corsac_Sheet)
                @Suppress("DEPRECATION")
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        applyWindowHeight()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = DialogExtensionPopupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val defaultTitle = arguments?.getString(ARG_TITLE).orEmpty()
        binding.popupExtensionTitle.text = defaultTitle

        val primaryTint = ColorStateList.valueOf(
            ThemeController.resolveThemeColor(view.context, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary),
        )
        ImageViewCompat.setImageTintList(binding.popupBtnExpand, primaryTint)
        ImageViewCompat.setImageTintList(binding.popupBtnClose, primaryTint)

        binding.popupBtnClose.setOnClickListener { dismissAllowingStateLoss() }
        binding.popupBtnExpand.setOnClickListener {
            isExpanded = !isExpanded
            binding.popupBtnExpand.contentDescription = getString(
                if (isExpanded) R.string.cd_collapse_popup else R.string.cd_expand_popup,
            )
            applyWindowHeight()
        }

        val session = popupSession
        if (session == null) {
            dismissAllowingStateLoss()
            return
        }

        val hostActivity = requireActivity()
        promptDelegate = SessionPromptDelegate {
            activity?.takeUnless { it.isFinishing || it.isDestroyed }
        }
        permissionDelegate = SessionPermissionDelegate(hostActivity)

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val next = title?.trim().orEmpty()
                if (next.isNotEmpty() && defaultTitle.isEmpty()) {
                    _binding?.popupExtensionTitle?.text = next
                }
            }

            override fun onCloseRequest(session: GeckoSession) {
                dismissAllowingStateLoss()
            }

            override fun onCrash(session: GeckoSession) {
                dismissAllowingStateLoss()
            }

            override fun onKill(session: GeckoSession) {
                dismissAllowingStateLoss()
            }
        }
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val result = callbacks?.onExtensionPopupNewSession(uri)
                dismissAllowingStateLoss()
                return result
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<AllowOrDeny> {
                val scheme = runCatching {
                    Uri.parse(request.uri).scheme?.lowercase(Locale.ROOT)
                }.getOrNull()
                if (scheme == null || scheme in IN_POPUP_SCHEMES) {
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
                val act = activity?.takeUnless { it.isFinishing || it.isDestroyed }
                val handled = if (act != null) {
                    ExternalAppIntentHandler.handleUri(act, request.uri) { fallback ->
                        callbacks?.onExtensionPopupNewSession(fallback)
                        dismissAllowingStateLoss()
                    }
                } else {
                    false
                }
                return GeckoResult.fromValue(if (handled) AllowOrDeny.DENY else AllowOrDeny.ALLOW)
            }
        }
        session.promptDelegate = promptDelegate
        session.permissionDelegate = permissionDelegate

        binding.popupGeckoView.setSession(session)
        session.setActive(true)
    }

    override fun onDestroyView() {
        val session = popupSession
        popupSession = null
        val popupGeckoView = _binding?.popupGeckoView
        popupGeckoView?.releaseSession()
        if (session != null) {
            session.progressDelegate = null
            session.contentDelegate = null
            session.navigationDelegate = null
            session.promptDelegate = null
            session.permissionDelegate = null
            session.historyDelegate = null
            session.scrollDelegate = null
            session.printDelegate = null
            session.setActive(false)
            if (session.isOpen) {
                session.close()
            }
        }
        promptDelegate = null
        permissionDelegate = null
        _binding = null
        popupGeckoView?.let { LeakWatch.watch("ExtensionPopup.GeckoView", it) }
        onPopupDestroyed?.invoke(session)
        super.onDestroyView()
    }

    override fun onDestroy() {
        super.onDestroy()
        LeakWatch.watch("ExtensionPopupDialogFragment", this)
    }

    private fun applyWindowHeight() {
        val window = dialog?.window ?: return
        val height = if (isExpanded) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            (resources.displayMetrics.heightPixels * DEFAULT_HEIGHT_RATIO).toInt()
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height)
        ThemeController.applySheetNavigationBar(
            dialog,
            dialog?.context ?: requireContext(),
            includeStatusBar = isExpanded,
        )
    }

    companion object {
        const val TAG = "extension_popup_dialog"
        private const val ARG_EXTENSION_ID = "extension_id"
        private const val ARG_TITLE = "title"
        private const val DEFAULT_HEIGHT_RATIO = 0.72f
        private val IN_POPUP_SCHEMES = setOf(
            "http",
            "https",
            "about",
            "data",
            "blob",
            "javascript",
            "moz-extension",
            "resource",
        )

        fun newInstance(
            extensionId: String,
            title: String,
            session: GeckoSession,
        ): ExtensionPopupDialogFragment =
            ExtensionPopupDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_EXTENSION_ID, extensionId)
                    putString(ARG_TITLE, title)
                }
                attachSession(session)
            }
    }
}
