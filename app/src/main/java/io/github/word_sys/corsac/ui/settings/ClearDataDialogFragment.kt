// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.CompoundButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogClearDataBinding
import io.github.word_sys.corsac.storage.ClearDataOptions
import io.github.word_sys.corsac.storage.CorsacPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ClearDataDialogFragment : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val themedContext = ThemeController.wrapWithActiveTheme(requireContext())
        val binding = DialogClearDataBinding.inflate(LayoutInflater.from(themedContext))
        val dialog = AlertDialog.Builder(themedContext, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.clear_data_dialog_title)
            .setView(binding.root)
            .setPositiveButton(R.string.clear_data_action_clear, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()

        val updateConfirmEnabled = {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled =
                hasAnySelection(currentOptions(binding))
        }
        val listener = CompoundButton.OnCheckedChangeListener { _, _ -> updateConfirmEnabled() }
        binding.clearDataOpenTabs.setOnCheckedChangeListener(listener)
        binding.clearDataHistory.setOnCheckedChangeListener(listener)
        binding.clearDataCookies.setOnCheckedChangeListener(listener)
        binding.clearDataCache.setOnCheckedChangeListener(listener)
        binding.clearDataSitePermissions.setOnCheckedChangeListener(listener)
        binding.clearDataDownloads.setOnCheckedChangeListener(listener)

        dialog.setOnShowListener {
            updateConfirmEnabled()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                val options = currentOptions(binding)
                if (!hasAnySelection(options)) return@setOnClickListener
                val hostActivity = activity as? AppCompatActivity ?: run {
                    dismiss()
                    return@setOnClickListener
                }
                val anchorView = hostActivity.findViewById<View>(R.id.settings_root)
                    ?: hostActivity.findViewById<View>(android.R.id.content)
                val cleaner: suspend (ClearDataOptions) -> Unit = cleanerOverride ?: { opts ->
                    (hostActivity.applicationContext as? CorsacApplication)
                        ?.siteDataCleaner
                        ?.clearAll(opts)
                }
                val dispatcher = ioDispatcher
                dismiss()
                hostActivity.lifecycleScope.launch {
                    val outcome = runCatching {
                        withContext(dispatcher) {
                            cleaner(options)
                        }
                    }
                    if (hostActivity.isFinishing || hostActivity.isDestroyed) return@launch
                    val messageRes = if (outcome.isSuccess) {
                        R.string.clear_data_completed
                    } else {
                        R.string.clear_data_failed
                    }
                    Snackbar.make(anchorView, messageRes, Snackbar.LENGTH_SHORT).show()
                }
            }
        }

        return dialog
    }

    private fun currentOptions(binding: DialogClearDataBinding): ClearDataOptions =
        buildClearOptions(
            openTabs = binding.clearDataOpenTabs.isChecked,
            history = binding.clearDataHistory.isChecked,
            cookies = binding.clearDataCookies.isChecked,
            cache = binding.clearDataCache.isChecked,
            sitePermissions = binding.clearDataSitePermissions.isChecked,
            downloads = binding.clearDataDownloads.isChecked,
        )

    companion object {
        const val TAG = "clear_data_dialog"

        internal var cleanerOverride: (suspend (ClearDataOptions) -> Unit)? = null
        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

        fun buildClearOptions(
            openTabs: Boolean,
            history: Boolean,
            cookies: Boolean,
            cache: Boolean,
            sitePermissions: Boolean,
            downloads: Boolean,
        ): ClearDataOptions {
            val categories = buildSet {
                if (openTabs) add(CorsacPreferences.CLEAR_CAT_OPEN_TABS)
                if (history) add(CorsacPreferences.CLEAR_CAT_HISTORY)
                if (cookies) add(CorsacPreferences.CLEAR_CAT_COOKIES)
                if (cache) add(CorsacPreferences.CLEAR_CAT_CACHE)
                if (sitePermissions) add(CorsacPreferences.CLEAR_CAT_SITE_PERMISSIONS)
                if (downloads) add(CorsacPreferences.CLEAR_CAT_DOWNLOADS)
            }
            return CorsacPreferences.toClearDataOptions(categories)
        }

        fun hasAnySelection(options: ClearDataOptions): Boolean =
            options.openTabs ||
                options.closedTabs ||
                options.browsingHistory ||
                options.cookies ||
                options.domStorages ||
                options.authSessions ||
                options.cache ||
                options.imageCache ||
                options.siteSettings ||
                options.downloads ||
                options.favicons
    }
}
