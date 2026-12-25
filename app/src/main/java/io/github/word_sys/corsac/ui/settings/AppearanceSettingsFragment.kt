// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.View
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences

class AppearanceSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_appearance, rootKey)
        val context = requireContext()
        val preferences = CorsacPreferences(context)

        findPreference<EditTextPreference>(CorsacPreferences.KEY_HOMEPAGE_URL)?.apply {
            text = preferences.homepageUrl
            setOnBindEditTextListener { editText ->
                editText.isSingleLine = true
                editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                editText.setSelection(editText.text?.length ?: 0)
            }
            setOnPreferenceChangeListener { pref, newValue ->
                val raw = newValue as? String
                val normalized = CorsacPreferences.normalizeHomepageUrl(raw)
                if (normalized != raw) {
                    (pref as EditTextPreference).text = normalized
                    false
                } else {
                    true
                }
            }
        }

        findPreference<ListPreference>(CorsacPreferences.KEY_APP_THEME)?.apply {
            value = ThemeController.getAppThemePalette(context).prefValue
            setOnPreferenceChangeListener { _, newValue ->
                val palette = AppThemePalette.fromPrefValue(newValue as? String)
                    ?: return@setOnPreferenceChangeListener false
                val ctx = requireContext()
                val previous = ThemeController.getAppThemePalette(ctx)
                val nightModeChanged = ThemeController.setAppThemePalette(ctx, palette)
                if (
                    palette != previous &&
                    (!nightModeChanged ||
                        previous == AppThemePalette.FOLLOW_SYSTEM ||
                        palette == AppThemePalette.FOLLOW_SYSTEM)
                ) {
                    activity?.recreate()
                }
                true
            }
        }

        findPreference<ListPreference>(CorsacPreferences.KEY_WEB_COLOR_SCHEME)?.apply {
            value = ThemeController.getWebColorScheme(context).prefValue
            setOnPreferenceChangeListener { _, newValue ->
                val mode = ColorSchemeMode.fromPrefValue(newValue as? String)
                    ?: return@setOnPreferenceChangeListener false
                val runtimeManager = (requireContext().applicationContext as? CorsacApplication)?.runtimeManager
                ThemeController.setWebColorScheme(requireContext(), mode, runtimeManager)
                true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_appearance_title)
}
