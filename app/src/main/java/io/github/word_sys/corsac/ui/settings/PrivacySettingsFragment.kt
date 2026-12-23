// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences

class PrivacySettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_privacy, rootKey)
        val runtimeManager = (requireContext().applicationContext as? CorsacApplication)?.runtimeManager

        findPreference<ListPreference>(CorsacPreferences.KEY_TRACKING_PROTECTION)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val level = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val (etpLevel, antiTracking) = GeckoRuntimeManager.mapTrackingProtection(level)
                    runtimeManager.updateSettings(
                        contentBlockingAntiTracking = antiTracking,
                        etpLevel = etpLevel,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_COOKIE_POLICY)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    val behavior = GeckoRuntimeManager.mapCookieBehavior(policy)
                    runtimeManager.updateSettings(
                        cookieBehavior = behavior,
                        cookieBehaviorPrivateMode = behavior,
                    )
                }
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_HTTPS_ONLY_MODE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(
                        allowInsecureConnections = GeckoRuntimeManager.mapHttpsOnlyMode(mode),
                    )
                }
                true
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_GLOBAL_PRIVACY_CONTROL)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                if (runtimeManager != null && runtimeManager.isInitialized) {
                    runtimeManager.updateSettings(globalPrivacyControl = enabled)
                }
                true
            }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_SEND_DNT)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistDoNotTrackPref(enabled)
                true
            }

        findPreference<Preference>(KEY_CLEAR_BROWSING_DATA)
            ?.setOnPreferenceClickListener {
                if (!parentFragmentManager.isStateSaved &&
                    parentFragmentManager.findFragmentByTag(ClearDataDialogFragment.TAG) == null
                ) {
                    ClearDataDialogFragment().show(
                        parentFragmentManager,
                        ClearDataDialogFragment.TAG,
                    )
                }
                true
            }

        findPreference<MultiSelectListPreference>(CorsacPreferences.KEY_CLEAR_ON_QUIT_CATEGORIES)?.apply {
            val emptyLabel = getString(R.string.pref_clear_on_quit_none)
            summary = formatSelectedCategoriesSummary(
                selectedValues = values.orEmpty(),
                entries = entries.orEmpty(),
                entryValues = entryValues.orEmpty(),
                emptyLabel = emptyLabel,
            )
            setOnPreferenceChangeListener { pref, newValue ->
                @Suppress("UNCHECKED_CAST")
                val selected = (newValue as? Set<String>).orEmpty()
                val multi = pref as MultiSelectListPreference
                multi.summary = formatSelectedCategoriesSummary(
                    selectedValues = selected,
                    entries = multi.entries.orEmpty(),
                    entryValues = multi.entryValues.orEmpty(),
                    emptyLabel = emptyLabel,
                )
                true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_privacy_title)

    companion object {
        const val KEY_CLEAR_BROWSING_DATA = "pref_clear_browsing_data"

        fun formatSelectedCategoriesSummary(
            selectedValues: Set<String>,
            entries: Array<out CharSequence>,
            entryValues: Array<out CharSequence>,
            emptyLabel: String,
        ): String {
            if (selectedValues.isEmpty()) return emptyLabel
            val labels = buildList {
                for (i in entryValues.indices) {
                    val value = entryValues[i].toString()
                    if (value in selectedValues && i < entries.size) {
                        add(entries[i].toString())
                    }
                }
            }
            return if (labels.isEmpty()) emptyLabel else labels.joinToString(", ")
        }
    }
}
