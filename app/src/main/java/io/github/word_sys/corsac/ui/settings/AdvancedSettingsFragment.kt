// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.BackupRepository
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.EncryptedBackupCodec
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.tabs.SessionStateSerializer
import io.github.word_sys.corsac.ui.BrowserActivity
import io.github.word_sys.corsac.util.DeviceLockHelper
import java.util.Arrays
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AdvancedSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    private var pendingExportPassphrase: CharArray? = null
    private var pendingBackupAuthAction: (() -> Unit)? = null

    private val deviceCredentialLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val action = pendingBackupAuthAction
        pendingBackupAuthAction = null
        if (result.resultCode == Activity.RESULT_OK && isAdded) {
            (requireContext().applicationContext as? CorsacApplication)
                ?.privateLockGate
                ?.markUnlocked()
            action?.invoke()
        }
    }

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pass = pendingExportPassphrase
        pendingExportPassphrase = null
        if (uri == null || pass == null || !isAdded) {
            if (pass != null) Arrays.fill(pass, '\u0000')
            return@registerForActivityResult
        }
        performBackupExport(uri, pass)
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null || !isAdded) return@registerForActivityResult
        showImportPassphraseDialog(uri)
    }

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

        findPreference<ListPreference>(CorsacPreferences.KEY_ENGINE_PERFORMANCE_MODE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistEnginePerformanceModePref(mode)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_GRAPHICS_COMPAT_MODE)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistGraphicsCompatibilityModePref(mode)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<ListPreference>(CorsacPreferences.KEY_AV1_VIDEO_CODEC)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val policy = newValue as? String ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistAv1VideoCodecPolicyPref(policy)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
            }

        findPreference<Preference>(KEY_ENGINE_DIAGNOSTICS)?.setOnPreferenceClickListener {
            EngineDiagnosticsDialog.show(requireActivity())
            true
        }

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_REDUCE_VISUAL_EFFECTS)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistReduceVisualEffectsPref(enabled)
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

        findPreference<SwitchPreferenceCompat>(CorsacPreferences.KEY_HARDENED_JS_NO_JIT)
            ?.setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                runtimeManager?.persistHardenedJsNoJitPref(enabled)
                Toast.makeText(
                    requireContext(),
                    R.string.pref_restart_required_notice,
                    Toast.LENGTH_SHORT,
                ).show()
                true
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

        findPreference<Preference>(KEY_EXPORT_BACKUP)?.setOnPreferenceClickListener {
            requireBackupUnlock { showExportPassphraseDialog() }
            true
        }

        findPreference<Preference>(KEY_IMPORT_BACKUP)?.setOnPreferenceClickListener {
            requireBackupUnlock { importBackupLauncher.launch(arrayOf("*/*")) }
            true
        }
    }

    private fun requireBackupUnlock(onUnlocked: () -> Unit) {
        val ctx = requireContext()
        val app = ctx.applicationContext as? CorsacApplication
        if (app == null || !app.privateLockGate.needsUnlock()) {
            onUnlocked()
            return
        }
        val intent = DeviceLockHelper.createConfirmCredentialIntent(
            context = ctx,
            title = getString(R.string.device_lock_backup_title),
            description = getString(R.string.device_lock_backup_desc),
        )
        if (intent == null) {
            onUnlocked()
            return
        }
        pendingBackupAuthAction = onUnlocked
        try {
            deviceCredentialLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            pendingBackupAuthAction = null
            onUnlocked()
        }
    }

    override fun onDestroyView() {
        pendingBackupAuthAction = null
        pendingExportPassphrase?.let { Arrays.fill(it, '\u0000') }
        pendingExportPassphrase = null
        super.onDestroyView()
    }

    private fun buildBackupRepository(): BackupRepository {
        val app = CorsacApplication.from(requireContext())
        return BackupRepository(
            bookmarkRepository = app.bookmarkRepository,
            sitePermissionRepository = app.sitePermissionRepository,
            searchEngineStore = SearchEngineStore(app),
            containerStore = app.containerStore,
            preferences = app.preferences,
            themeStore = app.themeStore,
            pinnedTabsProvider = {
                val tabs = if (app.isTabManagerInitialized) {
                    app.tabManager.tabStore.normalTabs()
                } else {
                    SessionStateSerializer(app).load().tabs
                }
                tabs.filter { tab ->
                    !tab.isPrivate &&
                        tab.isPinned &&
                        !app.containerStore.isDisposable(tab.containerId)
                }.map { tab ->
                    val container = tab.containerId?.let { app.containerStore.findById(it) }
                    BackupRepository.PinnedTabBackup(
                        url = tab.url,
                        title = tab.title,
                        isDesktopMode = tab.isDesktopMode,
                        containerId = tab.containerId,
                        containerName = container?.name,
                    )
                }
            },
            onRestorePinnedTabs = { entries ->
                val allContainers = app.containerStore.getAllContainers()
                app.tabManager.restorePinnedTabsFromBackup(entries) { id, name ->
                    when {
                        !id.isNullOrBlank() && allContainers.any { it.id == id } -> id
                        !name.isNullOrBlank() -> allContainers.firstOrNull {
                            it.name.equals(name, ignoreCase = true)
                        }?.id
                        else -> null
                    }
                }
            },
            installedExtensionsProvider = {
                currentExtensionManifest(app)
            },
            installedExtensionIdsProvider = {
                currentExtensionManifest(app).mapTo(HashSet()) { it.id }
            },
        )
    }

    private fun currentExtensionManifest(app: CorsacApplication): List<BackupRepository.ExtensionManifestEntry> {
        if (app.isExtensionManagerInitialized) {
            val live = app.extensionManager.userExtensions()
                .filter { it.id != BUILTIN_READER_ID }
                .map { ext ->
                    BackupRepository.ExtensionManifestEntry(
                        id = ext.id,
                        name = ext.metaData.name?.takeIf { it.isNotBlank() } ?: ext.id,
                        version = ext.metaData.version?.takeIf { it.isNotBlank() }.orEmpty(),
                        enabled = ext.metaData.enabled,
                    )
                }
            if (live.isNotEmpty()) {
                return live
            }
        }
        return BackupRepository.decodeExtensionManifestJson(app.preferences.cachedInstalledExtensionsJson)
    }

    private fun showExportPassphraseDialog() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val passInput = EditText(ctx).apply {
            hint = getString(R.string.backup_passphrase_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        val confirmInput = EditText(ctx).apply {
            hint = getString(R.string.backup_passphrase_confirm_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        container.addView(passInput)
        container.addView(confirmInput)

        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.backup_export_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.backup_action_export, null)
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pass = passInput.text?.toString().orEmpty()
            val confirm = confirmInput.text?.toString().orEmpty()
            if (pass.length < MIN_BACKUP_PASSPHRASE_LENGTH) {
                Toast.makeText(ctx, R.string.backup_error_passphrase_short, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (pass != confirm) {
                Toast.makeText(ctx, R.string.backup_error_passphrase_mismatch, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            pendingExportPassphrase?.let { Arrays.fill(it, '\u0000') }
            pendingExportPassphrase = pass.toCharArray()
            dialog.dismiss()
            exportBackupLauncher.launch(DEFAULT_BACKUP_FILENAME)
        }
    }

    private fun showImportPassphraseDialog(uri: Uri) {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val passInput = EditText(ctx).apply {
            hint = getString(R.string.backup_passphrase_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        container.addView(passInput)

        AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.backup_import_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.backup_action_import) { _, _ ->
                val pass = passInput.text?.toString().orEmpty().toCharArray()
                performBackupImport(uri, pass)
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun performBackupExport(uri: Uri, passphrase: CharArray) {
        val appContext = requireContext().applicationContext
        val repo = buildBackupRepository()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = try {
                val bytes = repo.exportEncrypted(passphrase)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: error("Output stream unavailable")
                }
                true
            } catch (_: Throwable) {
                false
            } finally {
                Arrays.fill(passphrase, '\u0000')
            }
            if (isAdded) {
                Toast.makeText(
                    requireContext(),
                    if (result) R.string.backup_export_success else R.string.backup_export_failed,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun performBackupImport(uri: Uri, passphrase: CharArray) {
        val app = CorsacApplication.from(requireContext())
        val repo = buildBackupRepository()
        val beforeThemeSig = ThemeController.getActiveThemeSignature(app)
        viewLifecycleOwner.lifecycleScope.launch {
            var themeChanged = false
            var missingAddons: List<BackupRepository.ExtensionManifestEntry> = emptyList()
            val message = try {
                val bytes = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Input stream unavailable")
                }
                val summary = repo.importEncrypted(bytes, passphrase)
                app.runtimeManager.applyPrivacyPreferences(app.preferences)
                ThemeController.applySavedAppTheme(app)
                themeChanged = ThemeController.getActiveThemeSignature(app) != beforeThemeSig
                missingAddons = summary.missingExtensions
                if (summary.pinnedTabsRestored > 0) {
                    getString(
                        R.string.backup_import_success_v2,
                        summary.bookmarksImported,
                        summary.sitePermissionsImported,
                        summary.pinnedTabsRestored,
                    )
                } else {
                    getString(
                        R.string.backup_import_success,
                        summary.bookmarksImported,
                        summary.sitePermissionsImported,
                    )
                }
            } catch (_: AEADBadTagException) {
                getString(R.string.backup_import_wrong_passphrase)
            } catch (_: EncryptedBackupCodec.InvalidBackupFormatException) {
                getString(R.string.backup_import_wrong_passphrase)
            } catch (_: Throwable) {
                getString(R.string.backup_import_failed)
            } finally {
                Arrays.fill(passphrase, '\u0000')
            }
            if (isAdded) {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                if (missingAddons.isNotEmpty()) {
                    showReinstallAddonsDialog(missingAddons, recreateOnDismiss = themeChanged)
                } else if (themeChanged) {
                    activity?.recreate()
                }
            }
        }
    }

    private fun showReinstallAddonsDialog(
        missingAddons: List<BackupRepository.ExtensionManifestEntry>,
        recreateOnDismiss: Boolean,
    ) {
        val ctx = requireContext()
        val labels = missingAddons.map { entry ->
            if (entry.version.isNotBlank()) "${entry.name} (${entry.version})" else entry.name
        }.toTypedArray()
        var navigatedAway = false
        val dialog = AlertDialog.Builder(ctx, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.backup_reinstall_addons_title)
            .setItems(labels) { _, which ->
                navigatedAway = true
                openInBrowser {
                    putStringArrayListExtra(
                        BrowserActivity.EXTRA_OPEN_AMO_URLS,
                        ArrayList(listOf(missingAddons[which].amoReinstallUrl())),
                    )
                }
            }
            .setPositiveButton(R.string.backup_reinstall_addons_open_all) { _, _ ->
                navigatedAway = true
                openInBrowser {
                    putStringArrayListExtra(
                        BrowserActivity.EXTRA_OPEN_AMO_URLS,
                        ArrayList(missingAddons.map { it.amoReinstallUrl() }),
                    )
                }
            }
            .setNegativeButton(R.string.backup_reinstall_addons_later, null)
            .create()
        dialog.setOnDismissListener {
            if (recreateOnDismiss && !navigatedAway && isAdded) {
                activity?.recreate()
            }
        }
        ThemeApplier.applyDialogChrome(dialog, ctx, ThemeController.activeTokens(ctx))
        dialog.show()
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
        const val KEY_ENGINE_DIAGNOSTICS = "pref_engine_diagnostics"
        const val KEY_EXPORT_BACKUP = "pref_export_backup"
        const val KEY_IMPORT_BACKUP = "pref_import_backup"
        const val URL_ABOUT_CONFIG = "about:config"
        private const val BUILTIN_READER_ID = "corsac-reader@corsac.local"
        private const val DEFAULT_BACKUP_FILENAME = "corsac-backup.corsac-backup"
        private const val MIN_BACKUP_PASSPHRASE_LENGTH = 6
    }
}
