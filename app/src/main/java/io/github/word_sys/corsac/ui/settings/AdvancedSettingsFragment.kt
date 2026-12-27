// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.BrowserActivity

class AdvancedSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_advanced, rootKey)
        val runtimeManager = (requireContext().applicationContext as? CorsacApplication)?.runtimeManager
        val autoFontPref = findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_AUTOMATIC_FONT_SIZING)
        val fontSizePref = findPreference<SeekBarPreference>(CorsacPreferences.KEY_FONT_SIZE_PERCENT)

        fun updateFontSizeUi(autoEnabled: Boolean, percent: Int) {
            val clamped = percent.coerceIn(
                CorsacPreferences.MIN_FONT_SIZE_PERCENT,
                CorsacPreferences.MAX_FONT_SIZE_PERCENT,
            )
            fontSizePref?.isEnabled = !autoEnabled
            fontSizePref?.summary = if (autoEnabled) {
                getString(R.string.pref_font_size_auto_summary)
            } else {
                getString(R.string.pref_font_size_value, clamped)
            }
        }

        val initialAuto = autoFontPref?.isChecked ?: true
        val initialPercent = fontSizePref?.value ?: CorsacPreferences.DEFAULT_FONT_SIZE_PERCENT
        updateFontSizeUi(initialAuto, initialPercent)

        autoFontPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
            val currentPercent = fontSizePref?.value ?: CorsacPreferences.DEFAULT_FONT_SIZE_PERCENT
            updateFontSizeUi(enabled, currentPercent)
            if (runtimeManager != null && runtimeManager.isInitialized) {
                runtimeManager.updateSettings(
                    automaticFontSizeAdjustment = enabled,
                    fontSizeFactor = if (enabled) {
                        null
                    } else {
                        currentPercent.coerceIn(
                            CorsacPreferences.MIN_FONT_SIZE_PERCENT,
                            CorsacPreferences.MAX_FONT_SIZE_PERCENT,
                        ) / 100f
                    },
                )
            }
            true
        }

        fontSizePref?.setOnPreferenceChangeListener { pref, newValue ->
            val raw = newValue as? Int ?: return@setOnPreferenceChangeListener false
            val clamped = raw.coerceIn(
                CorsacPreferences.MIN_FONT_SIZE_PERCENT,
                CorsacPreferences.MAX_FONT_SIZE_PERCENT,
            )
            val autoEnabled = autoFontPref?.isChecked ?: true
            updateFontSizeUi(autoEnabled, clamped)
            if (runtimeManager != null && runtimeManager.isInitialized && !autoEnabled) {
                runtimeManager.updateSettings(fontSizeFactor = clamped / 100f)
            }
            if (clamped != raw) {
                (pref as SeekBarPreference).value = clamped
                false
            } else {
                true
            }
        }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_BLOCK_WEB_FONTS)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistBlockWebFontsPref(enabled)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_IMAGE_LOADING_POLICY)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistImageLoadingPolicyPref(policy)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_RESIST_FINGERPRINTING)
            ?.setOnPreferenceChangeListener { pref, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                val switchPref = pref as SwitchPreferenceCompat
                if (enabled) {
                    AlertDialog.Builder(requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
                        .setTitle(R.string.resist_fingerprinting_warning_title)
                        .setMessage(R.string.resist_fingerprinting_warning_message)
                        .setPositiveButton(R.string.resist_fingerprinting_warning_enable) { _, _ ->
                            switchPref.isChecked = true
                            runtimeManager?.persistResistFingerprintingPref(true)
                            Toast.makeText(
                                requireContext(),
                                R.string.resist_fingerprinting_restart_notice,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        .setNegativeButton(R.string.action_cancel, null)
                        .show()
                    false
                } else {
                    runtimeManager?.persistResistFingerprintingPref(false)
                    Toast.makeText(
                        requireContext(),
                        R.string.resist_fingerprinting_restart_notice,
                        Toast.LENGTH_SHORT,
                    ).show()
                    true
                }
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_REMOTE_DEBUGGING)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(remoteDebuggingEnabled = enabled)
                }
                true
            }

        findPreference<Preference>(KEY_OPEN_EXTENSIONS)?.setOnPreferenceClickListener {
            openInBrowser {
                putExtra(BrowserActivity.EXTRA_OPEN_EXTENSIONS, true)
            }
            true
        }

        findPreference<Preference>(KEY_OPEN_ABOUT_CONFIG)?.setOnPreferenceClickListener {
            showAboutConfigWarningDialog()
            true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_advanced_title)

    private fun showAboutConfigWarningDialog() {
        AlertDialog.Builder(requireContext(), R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.about_config_warning_title)
            .setMessage(R.string.about_config_warning_message)
            .setPositiveButton(R.string.about_config_warning_proceed) { _, _ ->
                openInBrowser {
                    putExtra(BrowserActivity.EXTRA_OPEN_INTERNAL_URL, URL_ABOUT_CONFIG)
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun openInBrowser(configure: Intent.() -> Unit) {
        val hostActivity = requireActivity()
        val intent = Intent(hostActivity, BrowserActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            configure()
        }
        startActivity(intent)
        hostActivity.finish()
        SettingsActivity.applyExitTransition(hostActivity)
    }

    companion object {
        const val KEY_OPEN_EXTENSIONS = "pref_open_extensions"
        const val KEY_OPEN_ABOUT_CONFIG = "pref_open_about_config"
        const val URL_ABOUT_CONFIG = "about:config"
    }
}
