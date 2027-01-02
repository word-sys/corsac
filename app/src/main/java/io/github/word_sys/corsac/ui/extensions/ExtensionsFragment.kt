// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.extensions

import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.FragmentExtensionsBinding
import io.github.word_sys.corsac.extensions.ExtensionInstaller
import io.github.word_sys.corsac.extensions.ExtensionManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.mozilla.geckoview.WebExtension
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

class ExtensionsFragment : DialogFragment() {

    interface Callbacks {
        fun onBrowseAddons(url: String)
        fun onPinnedExtensionChanged()
    }

    private var _binding: FragmentExtensionsBinding? = null
    private val binding get() = _binding!!

    private var callbacks: Callbacks? = null
    private lateinit var extensionManager: ExtensionManager
    private lateinit var preferences: CorsacPreferences
    private var adapter: ExtensionsAdapter? = null
    private var latestExtensions: List<WebExtension> = emptyList()

    private val extensionsListener = ExtensionManager.Listener { list ->
        latestExtensions = list
        renderExtensions(list)
    }

    private val pickLocalXpiLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            installFromLocalUri(uri)
        }
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callbacks = when {
            parentFragment is Callbacks -> parentFragment as Callbacks
            context is Callbacks -> context
            else -> null
        }
        val app = CorsacApplication.from(context)
        extensionManager = app.extensionManager
        preferences = app.preferences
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
        _binding?.extensionsRoot?.let { ViewCompat.requestApplyInsets(it) }
        val ctx = dialog?.context ?: requireContext()
        val tokens = ThemeController.activeTokens(ctx)
        _binding?.let { ThemeApplier.applyFullScreenDialogChrome(dialog, it.extensionsRoot, tokens) }
            ?: ThemeApplier.applySystemBars(dialog?.window, tokens)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = dialog?.window,
            rootView = binding.extensionsRoot,
            includeIme = true,
        )

        val tokens = ThemeController.activeTokens(view.context)
        ThemeApplier.applyFullScreenDialogChrome(dialog, binding.extensionsRoot, tokens)
        ThemeApplier.applyHeaderBar(
            binding.extensionsTitle.parent as? View,
            binding.extensionsTitle,
            null,
            tokens,
            binding.extensionsBtnClose,
        )
        binding.extensionsEmpty.setTextColor(tokens.textSecondary)
        (binding.extensionsBtnInstallLocal.parent as? View)?.setBackgroundColor(tokens.surface)
        ThemeApplier.applyButtonStyle(binding.extensionsBtnInstallLocal, tokens, primary = false)
        ThemeApplier.applyButtonStyle(binding.extensionsBtnBrowseAmo, tokens, primary = true)

        val iconSizePx = (40f * resources.displayMetrics.density).roundToInt().coerceAtLeast(32)
        val listAdapter = ExtensionsAdapter(
            iconSizePx = iconSizePx,
            onToggleEnabled = ::handleToggleEnabled,
            onTogglePrivate = ::handleTogglePrivate,
            onTogglePin = ::handleTogglePin,
            onOpenOptions = ::handleOpenOptions,
            onCheckUpdate = ::handleCheckUpdate,
            onRequestUninstall = ::showUninstallDialog,
            cachedIconProvider = extensionManager::getCachedExtensionIcon,
            iconLoader = extensionManager::loadExtensionIcon,
        )
        adapter = listAdapter
        binding.extensionsRecycler.setHasFixedSize(true)
        binding.extensionsRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.extensionsRecycler.adapter = listAdapter
        binding.extensionsRecycler.itemAnimator = CorsacMotion.createSharpItemAnimator()

        binding.extensionsBtnClose.setOnClickListener { dismissAllowingStateLoss() }
        binding.extensionsBtnInstallLocal.setOnClickListener { launchLocalXpiPicker() }
        binding.extensionsBtnBrowseAmo.setOnClickListener {
            callbacks?.onBrowseAddons(AMO_ANDROID_URL)
            dismissAllowingStateLoss()
        }

        extensionManager.addListener(extensionsListener, notifyImmediately = true)
        if (!skipRuntimeSyncForTesting) {
            extensionManager.ensureInitialized()
            extensionManager.refresh()
        }
    }

    override fun onDestroyView() {
        extensionManager.removeListener(extensionsListener)
        binding.extensionsRecycler.itemAnimator?.endAnimations()
        CorsacMotion.cancelAndReset(binding.extensionsRecycler)
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun renderExtensions(allExtensions: List<WebExtension>) {
        if (_binding == null) return
        val pinnedId = preferences.pinnedExtensionId
        val rows = allExtensions
            .filter { !it.isBuiltIn && it.id != BUILTIN_READER_ID }
            .map { ext ->
                val meta = ext.metaData
                val displayName = meta.name?.takeIf { it.isNotBlank() } ?: ext.id
                val incognito = meta.incognito.orEmpty()
                ExtensionsAdapter.ExtensionRow(
                    extension = ext,
                    id = ext.id,
                    name = displayName,
                    version = meta.version.orEmpty(),
                    description = meta.description.orEmpty(),
                    enabled = meta.enabled,
                    allowedInPrivateBrowsing = meta.allowedInPrivateBrowsing,
                    privateBrowsingToggleable = !incognito.equals("not_allowed", ignoreCase = true),
                    hasOptionsPage = extensionManager.hasOptionsPage(ext),
                    isPinned = pinnedId == ext.id,
                )
            }
        adapter?.submitList(rows)
        binding.extensionsEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun launchLocalXpiPicker() {
        try {
            pickLocalXpiLauncher.launch(XPI_MIME_TYPES)
        } catch (_: ActivityNotFoundException) {
            showToast(getString(R.string.ext_picker_unavailable))
        }
    }

    private fun installFromLocalUri(uri: Uri) {
        val ctx = context ?: return
        val app = CorsacApplication.from(ctx)
        viewLifecycleOwner.lifecycleScope.launch {
            when (val result = app.extensionInstaller.installFromUri(ctx, uri)) {
                is ExtensionInstaller.InstallResult.Success -> {
                    val name = result.extension.metaData.name?.takeIf { it.isNotBlank() }
                        ?: result.extension.id
                    showToast(getString(R.string.ext_install_success, name))
                }
                ExtensionInstaller.InstallResult.Cancelled -> {
                    showToast(getString(R.string.ext_install_cancelled))
                }
                is ExtensionInstaller.InstallResult.Failure -> {
                    showToast(result.message)
                }
            }
        }
    }

    private fun handleToggleEnabled(extension: WebExtension, enable: Boolean) {
        if (enable) {
            extensionManager.enable(extension) { outcome ->
                if (!isAdded) return@enable
                if (outcome is ExtensionManager.ActionOutcome.Failure) {
                    showToast(getString(R.string.ext_action_failed))
                    renderExtensions(latestExtensions)
                }
            }
        } else {
            extensionManager.disable(extension) { outcome ->
                if (!isAdded) return@disable
                if (outcome is ExtensionManager.ActionOutcome.Failure) {
                    showToast(getString(R.string.ext_action_failed))
                }
                renderExtensions(latestExtensions)
                callbacks?.onPinnedExtensionChanged()
            }
        }
    }

    private fun handleTogglePrivate(extension: WebExtension, allowed: Boolean) {
        extensionManager.setAllowedInPrivateBrowsing(extension, allowed) { outcome ->
            if (!isAdded) return@setAllowedInPrivateBrowsing
            if (outcome is ExtensionManager.ActionOutcome.Failure) {
                showToast(getString(R.string.ext_action_failed))
                renderExtensions(latestExtensions)
            }
        }
    }

    private fun handleTogglePin(extension: WebExtension) {
        val name = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
        val pinned = preferences.togglePinnedExtension(extension.id)
        renderExtensions(latestExtensions)
        callbacks?.onPinnedExtensionChanged()
        val msgRes = if (pinned) {
            R.string.ext_pinned_to_toolbar
        } else {
            R.string.ext_unpinned_from_toolbar
        }
        showToast(getString(msgRes, name))
    }

    private fun handleOpenOptions(extension: WebExtension) {
        extensionManager.openOptionsPage(extension) {
            if (isAdded) {
                dismissAllowingStateLoss()
            }
        }
    }

    private fun handleCheckUpdate(extension: WebExtension) {
        val name = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
        extensionManager.update(extension) { outcome ->
            if (!isAdded) return@update
            when (outcome) {
                is ExtensionManager.ActionOutcome.Success -> {
                    val res = if (outcome.updated) {
                        R.string.ext_update_available
                    } else {
                        R.string.ext_update_up_to_date
                    }
                    showToast(getString(res, name))
                }
                is ExtensionManager.ActionOutcome.Failure -> {
                    showToast(getString(R.string.ext_update_failed))
                }
            }
        }
    }

    private fun showUninstallDialog(extension: WebExtension) {
        val name = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
        AlertDialog.Builder(dialog?.context ?: requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.ext_uninstall_title)
            .setMessage(getString(R.string.ext_uninstall_message, name))
            .setPositiveButton(R.string.ext_action_uninstall) { _, _ ->
                extensionManager.uninstall(extension) { outcome ->
                    if (!isAdded) return@uninstall
                    when (outcome) {
                        is ExtensionManager.ActionOutcome.Success -> {
                            if (preferences.pinnedExtensionId == extension.id) {
                                preferences.pinnedExtensionId = null
                                callbacks?.onPinnedExtensionChanged()
                            }
                            showToast(getString(R.string.ext_uninstalled, name))
                        }
                        is ExtensionManager.ActionOutcome.Failure -> {
                            showToast(getString(R.string.ext_action_failed))
                        }
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showToast(message: String) {
        val ctx = context ?: return
        Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val TAG = "ExtensionsFragment"
        const val AMO_ANDROID_URL = "https://addons.mozilla.org/android/"
        private const val BUILTIN_READER_ID = "corsac-reader@corsac.local"
        private val XPI_MIME_TYPES = arrayOf(
            ExtensionInstaller.XPI_MIME_TYPE,
            "application/octet-stream",
            "application/zip",
        )

        internal var skipRuntimeSyncForTesting: Boolean = false

        fun newInstance(): ExtensionsFragment = ExtensionsFragment()
    }
}
