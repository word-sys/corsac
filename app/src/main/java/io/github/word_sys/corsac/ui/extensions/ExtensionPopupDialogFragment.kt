// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogExtensionPopupBinding
import org.mozilla.geckoview.GeckoSession

class ExtensionPopupDialogFragment : DialogFragment() {

    private var _binding: DialogExtensionPopupBinding? = null
    private val binding get() = _binding!!

    private var popupSession: GeckoSession? = null
    private var isExpanded = false

    var onPopupDestroyed: ((GeckoSession?) -> Unit)? = null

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
        return super.onCreateDialog(savedInstanceState).apply {
            window?.apply {
                setGravity(Gravity.BOTTOM)
                setBackgroundDrawable(ContextCompat.getDrawable(requireContext(), R.drawable.bg_sharp_dialog))
                setElevation(0f)
                setDimAmount(0.45f)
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

        binding.popupExtensionTitle.text = arguments?.getString(ARG_TITLE).orEmpty()

        val primaryTint = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.chrome_text_primary),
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
        binding.popupGeckoView.setSession(session)
        session.setActive(true)
    }

    override fun onDestroyView() {
        val session = popupSession
        _binding?.popupGeckoView?.releaseSession()
        _binding = null
        onPopupDestroyed?.invoke(session)
        super.onDestroyView()
    }

    private fun applyWindowHeight() {
        val window = dialog?.window ?: return
        val height = if (isExpanded) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            (resources.displayMetrics.heightPixels * DEFAULT_HEIGHT_RATIO).toInt()
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height)
    }

    companion object {
        const val TAG = "extension_popup_dialog"
        private const val ARG_TITLE = "title"
        private const val DEFAULT_HEIGHT_RATIO = 0.72f

        fun newInstance(title: String, session: GeckoSession): ExtensionPopupDialogFragment =
            ExtensionPopupDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_TITLE, title)
                }
                attachSession(session)
            }
    }
}
