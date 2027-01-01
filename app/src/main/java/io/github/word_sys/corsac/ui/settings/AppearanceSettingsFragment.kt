// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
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

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_PICTURE_IN_PICTURE)?.isVisible =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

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
            isPersistent = false
            if (ThemeController.getActiveCustomTheme(context) == null) {
                value = ThemeController.getAppThemePalette(context).prefValue
            }
            setOnPreferenceChangeListener { pref, newValue ->
                val palette = AppThemePalette.fromPrefValue(newValue as? String)
                    ?: return@setOnPreferenceChangeListener false
                val ctx = requireContext()
                val previous = ThemeController.getAppThemePalette(ctx)
                val hadCustom = ThemeController.getActiveCustomThemeId(ctx) != null
                val nightModeChanged = ThemeController.setAppThemePalette(ctx, palette)
                (pref as? ListPreference)?.summary = ctx.getString(ThemeController.paletteLabelRes(palette))
                if (
                    hadCustom ||
                    (palette != previous &&
                        (!nightModeChanged ||
                            previous == AppThemePalette.FOLLOW_SYSTEM ||
                            palette == AppThemePalette.FOLLOW_SYSTEM))
                ) {
                    activity?.recreate()
                }
                true
            }
        }
        updateAppThemeSummary()

        findPreference<Preference>(KEY_OPEN_THEME_STUDIO)?.setOnPreferenceClickListener {
            val title = getString(R.string.pref_theme_studio_title)
            val host = activity as? SettingsActivity
            if (host != null) {
                host.openSubScreen(ThemeStudioFragment(), title)
            } else {
                parentFragmentManager.beginTransaction()
                    .replace(id, ThemeStudioFragment())
                    .addToBackStack(title)
                    .commit()
            }
            true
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

    override fun onResume() {
        super.onResume()
        updateAppThemeSummary()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_appearance_title)

    private fun updateAppThemeSummary() {
        val ctx = context ?: return
        val appThemePref = findPreference<ListPreference>(CorsacPreferences.KEY_APP_THEME) ?: return
        val activeCustom = ThemeController.getActiveCustomTheme(ctx)
        if (activeCustom != null) {
            appThemePref.summary = getString(R.string.pref_app_theme_custom_summary, activeCustom.name)
        } else {
            val palette = ThemeController.getAppThemePalette(ctx)
            appThemePref.value = palette.prefValue
            appThemePref.summary = ctx.getString(ThemeController.paletteLabelRes(palette))
        }
    }

    companion object {
        const val KEY_OPEN_THEME_STUDIO = "pref_open_theme_studio"
    }
}
