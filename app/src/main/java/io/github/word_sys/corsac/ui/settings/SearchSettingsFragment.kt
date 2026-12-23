// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogCustomSearchEngineBinding
import io.github.word_sys.corsac.storage.SearchEngine
import io.github.word_sys.corsac.storage.SearchEngineStore

class SearchSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {
    private lateinit var searchEngineStore: SearchEngineStore

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        searchEngineStore = SearchEngineStore(requireContext())
        setPreferencesFromResource(R.xml.prefs_search, rootKey)

        findPreference<ListPreference>(KEY_DEFAULT_ENGINE)?.setOnPreferenceChangeListener { _, newValue ->
            val engineId = newValue as? String ?: return@setOnPreferenceChangeListener false
            if (!searchEngineStore.setActiveEngine(engineId)) {
                return@setOnPreferenceChangeListener false
            }
            refreshEnginesUi()
            true
        }

        findPreference<Preference>(KEY_ADD_ENGINE)?.setOnPreferenceClickListener {
            showAddCustomEngineDialog()
            true
        }

        refreshEnginesUi()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_search_title)

    fun refreshEnginesUi() {
        val engines = searchEngineStore.getAllEngines()
        val active = searchEngineStore.getActiveEngine()

        findPreference<ListPreference>(KEY_DEFAULT_ENGINE)?.apply {
            entries = engines.map { it.name }.toTypedArray()
            entryValues = engines.map { it.id }.toTypedArray()
            value = active.id
            summary = active.name
        }

        findPreference<PreferenceCategory>(KEY_CUSTOM_ENGINES_GROUP)?.apply {
            removeAll()
            val customEngines = searchEngineStore.getCustomEngines()
            isVisible = customEngines.isNotEmpty()
            val removeHint = getString(R.string.pref_custom_engine_tap_to_delete)
            customEngines.forEach { engine ->
                val pref = Preference(requireContext()).apply {
                    key = "$CUSTOM_ENGINE_KEY_PREFIX${engine.id}"
                    isPersistent = false
                    isIconSpaceReserved = false
                    title = engine.name
                    summary = "${engine.searchUrlTemplate} · $removeHint"
                    setOnPreferenceClickListener {
                        confirmDeleteCustomEngine(engine)
                        true
                    }
                }
                addPreference(pref)
            }
        }
    }

    private fun showAddCustomEngineDialog() {
        val dialogBinding = DialogCustomSearchEngineBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.custom_engine_dialog_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.custom_engine_action_add, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = dialogBinding.customEngineName.text?.toString().orEmpty()
            val searchUrl = dialogBinding.customEngineUrl.text?.toString().orEmpty()
            val suggestUrl = dialogBinding.customEngineSuggestUrl.text?.toString()
            val errorRes = validateCustomEngineInput(searchEngineStore, name, searchUrl, suggestUrl)
            if (errorRes != null) {
                dialogBinding.customEngineError.setText(errorRes)
                dialogBinding.customEngineError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            val added = searchEngineStore.addCustomEngine(name, searchUrl, suggestUrl)
            if (added == null) {
                dialogBinding.customEngineError.setText(R.string.custom_engine_error_search_url)
                dialogBinding.customEngineError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            refreshEnginesUi()
            Toast.makeText(
                requireContext(),
                getString(R.string.custom_engine_added, added.name),
                Toast.LENGTH_SHORT,
            ).show()
            dialog.dismiss()
        }
    }

    private fun confirmDeleteCustomEngine(engine: SearchEngine) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.custom_engine_delete_title)
            .setMessage(getString(R.string.custom_engine_delete_message, engine.name))
            .setPositiveButton(R.string.custom_engine_delete_action) { _, _ ->
                if (searchEngineStore.removeCustomEngine(engine.id)) {
                    refreshEnginesUi()
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.custom_engine_deleted, engine.name),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        const val KEY_DEFAULT_ENGINE = "pref_default_search_engine"
        const val KEY_ADD_ENGINE = "pref_add_search_engine"
        const val KEY_CUSTOM_ENGINES_GROUP = "pref_group_custom_engines"
        private const val CUSTOM_ENGINE_KEY_PREFIX = "custom_engine_"

        @StringRes
        fun validateCustomEngineInput(
            store: SearchEngineStore,
            name: String,
            searchUrl: String,
            suggestionUrl: String?,
        ): Int? {
            if (name.trim().isEmpty()) {
                return R.string.custom_engine_error_name
            }
            if (!store.isValidTemplate(searchUrl)) {
                return R.string.custom_engine_error_search_url
            }
            val trimmedSuggest = suggestionUrl?.trim().orEmpty()
            if (trimmedSuggest.isNotEmpty() && !store.isValidTemplate(trimmedSuggest)) {
                return R.string.custom_engine_error_suggest_url
            }
            return null
        }
    }
}
