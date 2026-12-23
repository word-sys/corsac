// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.R

class MainSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_main, rootKey)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        if (preference.fragment.isNullOrBlank()) {
            Toast.makeText(
                requireContext(),
                R.string.settings_section_unavailable,
                Toast.LENGTH_SHORT,
            ).show()
            return true
        }
        return super.onPreferenceTreeClick(preference)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_title)

    companion object {
        const val KEY_APPEARANCE = "pref_screen_appearance"
        const val KEY_SEARCH = "pref_screen_search"
        const val KEY_PRIVACY = "pref_screen_privacy"
        const val KEY_ADVANCED = "pref_screen_advanced"
        const val KEY_ABOUT = "pref_screen_about"
    }
}
