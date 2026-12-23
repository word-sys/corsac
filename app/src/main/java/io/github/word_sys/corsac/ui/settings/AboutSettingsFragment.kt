// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogThirdPartyLicensesBinding
import io.github.word_sys.corsac.ui.BrowserActivity
import java.io.IOException

class AboutSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_about, rootKey)

        findPreference<Preference>(KEY_VERSION)?.summary =
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        findPreference<Preference>(KEY_ENGINE)?.summary =
            formatEngineRevision(BuildConfig.ESR_COMMIT)
        findPreference<Preference>(KEY_ABI)?.summary = BuildConfig.TARGET_ABI

        findPreference<Preference>(KEY_SOURCE_REPO)?.setOnPreferenceClickListener {
            openInBrowser {
                action = Intent.ACTION_VIEW
                data = Uri.parse(SOURCE_REPO_URL)
            }
            true
        }

        findPreference<Preference>(KEY_GECKO_LICENSE)?.setOnPreferenceClickListener {
            openInBrowser {
                putExtra(BrowserActivity.EXTRA_OPEN_INTERNAL_URL, URL_ABOUT_LICENSE)
            }
            true
        }

        findPreference<Preference>(KEY_THIRD_PARTY)?.setOnPreferenceClickListener {
            showThirdPartyNoticesDialog()
            true
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_about_title)

    private fun showThirdPartyNoticesDialog() {
        val context = requireContext()
        val binding = DialogThirdPartyLicensesBinding.inflate(layoutInflater)
        binding.thirdPartyNoticesText.text = loadThirdPartyNotices(context)
        AlertDialog.Builder(context, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.pref_about_third_party_title)
            .setView(binding.root)
            .setPositiveButton(R.string.action_close, null)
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
        const val KEY_VERSION = "pref_about_version"
        const val KEY_ENGINE = "pref_about_engine"
        const val KEY_ABI = "pref_about_abi"
        const val KEY_LICENSE = "pref_about_license"
        const val KEY_SOURCE_REPO = "pref_about_source_repo"
        const val KEY_GECKO_LICENSE = "pref_about_gecko_license"
        const val KEY_THIRD_PARTY = "pref_about_third_party"

        const val SOURCE_REPO_URL = "https://github.com/word-sys/corsac"
        const val URL_ABOUT_LICENSE = "about:license"
        const val NOTICES_ASSET_NAME = "THIRD_PARTY_NOTICES.md"

        fun formatEngineRevision(commitSha: String): String {
            val shortSha = commitSha.trim().take(10).ifEmpty { "unknown" }
            return "Gecko esr153 ($shortSha)"
        }

        fun loadThirdPartyNotices(context: Context): String = try {
            val raw = context.assets.open(NOTICES_ASSET_NAME).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            stripLeadingHtmlComment(raw).trim()
        } catch (_: IOException) {
            context.getString(R.string.third_party_notices_unavailable)
        }

        private fun stripLeadingHtmlComment(text: String): String {
            val trimmed = text.trimStart()
            if (!trimmed.startsWith("<!--")) return text
            val endIndex = trimmed.indexOf("-->")
            return if (endIndex >= 0) trimmed.substring(endIndex + 3) else text
        }
    }
}
