// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.SiteJavaScriptStore
import io.github.word_sys.corsac.storage.SitePermissionPolicy
import io.github.word_sys.corsac.storage.SitePermissionRepository
import io.github.word_sys.corsac.storage.SitePermissionType
import io.github.word_sys.corsac.storage.SitePreferencesStore
import io.github.word_sys.corsac.storage.entity.SitePermissionEntity
import kotlinx.coroutines.launch

class SitePermissionsSettingsFragment :
    PreferenceFragmentCompat(),
    SettingsTitleProvider {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.prefs_site_permissions, rootKey)
        listOf(
            SitePermissionType.AUTOPLAY_AUDIBLE,
            SitePermissionType.AUTOPLAY_INAUDIBLE,
        ).forEach { type ->
            findPreference<ListPreference>(type.prefKey)?.setOnPreferenceChangeListener { _, newValue ->
                val raw = newValue as? String ?: return@setOnPreferenceChangeListener false
                val policy = SitePermissionPolicy.fromPrefValue(raw, type.defaultPolicy)
                CorsacPreferences(requireContext()).setSitePermissionPolicy(type, policy)
                true
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        SettingsActivity.applySharpPreferenceStyle(this)
        refreshSavedExceptions()
    }

    override fun onResume() {
        super.onResume()
        context?.let { ctx ->
            val prefs = CorsacPreferences(ctx)
            listOf(
                SitePermissionType.AUTOPLAY_AUDIBLE,
                SitePermissionType.AUTOPLAY_INAUDIBLE,
            ).forEach { type ->
                findPreference<ListPreference>(type.prefKey)?.value =
                    prefs.getSitePermissionPolicy(type).prefValue
            }
        }
        if (view != null) {
            refreshSavedExceptions()
        }
    }

    override fun getSettingsTitle(context: Context): CharSequence =
        context.getString(R.string.settings_site_permissions_title)

    private fun repository(): SitePermissionRepository {
        val app = requireContext().applicationContext
        return (app as? CorsacApplication)?.sitePermissionRepository
            ?: SitePermissionRepository(CorsacDatabase.getInstance(app).sitePermissionDao())
    }

    private fun refreshSavedExceptions() {
        val group = findPreference<PreferenceCategory>(KEY_SAVED_GROUP) ?: return
        val repo = repository()
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = runCatching { repo.listAll() }.getOrDefault(emptyList())
                .filterNot { SitePreferencesStore.isPreferencePermissionType(it.permissionType) }
            if (!isAdded || view == null) return@launch
            group.removeAll()
            val context = requireContext()
            if (saved.isEmpty()) {
                group.addPreference(
                    Preference(context).apply {
                        key = "site_perm_empty"
                        isPersistent = false
                        isIconSpaceReserved = false
                        isSelectable = false
                        title = context.getString(R.string.site_perm_no_exceptions)
                    },
                )
                return@launch
            }
            saved.forEach { entity ->
                val type = SitePermissionType.fromDbKey(entity.permissionType)
                val typeLabel = when {
                    entity.permissionType == SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT ->
                        context.getString(R.string.security_javascript)
                    type != null -> context.getString(permissionTitleRes(type))
                    else -> entity.permissionType
                }
                val stateLabel = context.getString(
                    if (entity.allowed) R.string.site_perm_state_allowed else R.string.site_perm_state_blocked,
                )
                group.addPreference(
                    Preference(context).apply {
                        key = "site_perm_${entity.origin}_${entity.permissionType}"
                        isPersistent = false
                        isIconSpaceReserved = false
                        title = "${entity.origin} — $typeLabel"
                        summary = stateLabel
                        setOnPreferenceClickListener {
                            showExceptionActionsDialog(entity, typeLabel)
                            true
                        }
                    },
                )
            }
            group.addPreference(
                Preference(context).apply {
                    key = "site_perm_clear_all"
                    isPersistent = false
                    isIconSpaceReserved = false
                    title = context.getString(R.string.site_perm_clear_all_title)
                    setOnPreferenceClickListener {
                        confirmClearAllExceptions()
                        true
                    }
                },
            )
        }
    }

    private fun showExceptionActionsDialog(entity: SitePermissionEntity, typeLabel: String) {
        val context = requireContext()
        val options = arrayOf(
            context.getString(R.string.site_perm_action_allow),
            context.getString(R.string.site_perm_action_block),
            context.getString(R.string.site_perm_action_reset),
        )
        AlertDialog.Builder(context, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle("${entity.origin} — $typeLabel")
            .setItems(options) { _, which ->
                val repo = repository()
                val jsStore = (context.applicationContext as? CorsacApplication)?.siteJavaScriptStore
                viewLifecycleOwner.lifecycleScope.launch {
                    when (which) {
                        0 -> {
                            repo.setPermission(entity.origin, entity.permissionType, allowed = true)
                            if (entity.permissionType == SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT) {
                                jsStore?.syncNormalOverride(entity.origin, allowed = true)
                            }
                        }
                        1 -> {
                            repo.setPermission(entity.origin, entity.permissionType, allowed = false)
                            if (entity.permissionType == SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT) {
                                jsStore?.syncNormalOverride(entity.origin, allowed = false)
                            }
                        }
                        2 -> {
                            repo.deletePermission(entity.origin, entity.permissionType)
                            if (entity.permissionType == SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT) {
                                jsStore?.syncNormalOverride(entity.origin, allowed = null)
                            }
                        }
                    }
                    if (isAdded && view != null) {
                        refreshSavedExceptions()
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun confirmClearAllExceptions() {
        val context = requireContext()
        AlertDialog.Builder(context, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.site_perm_clear_all_title)
            .setMessage(R.string.site_perm_clear_all_message)
            .setPositiveButton(R.string.custom_engine_delete_action) { _, _ ->
                val repo = repository()
                val jsStore = (context.applicationContext as? CorsacApplication)?.siteJavaScriptStore
                val prefsStore = (context.applicationContext as? CorsacApplication)?.sitePreferencesStore
                viewLifecycleOwner.lifecycleScope.launch {
                    repo.clearAll()
                    jsStore?.clearAll()
                    prefsStore?.clearAll()
                    if (isAdded && view != null) {
                        Toast.makeText(
                            requireContext(),
                            R.string.site_perm_cleared_all,
                            Toast.LENGTH_SHORT,
                        ).show()
                        refreshSavedExceptions()
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    companion object {
        const val KEY_SAVED_GROUP = "pref_group_saved_permissions"

        @StringRes
        fun permissionTitleRes(type: SitePermissionType): Int = when (type) {
            SitePermissionType.NOTIFICATIONS -> R.string.pref_perm_notifications_title
            SitePermissionType.GEOLOCATION -> R.string.pref_perm_geolocation_title
            SitePermissionType.CAMERA -> R.string.pref_perm_camera_title
            SitePermissionType.MICROPHONE -> R.string.pref_perm_microphone_title
            SitePermissionType.AUTOPLAY_AUDIBLE -> R.string.pref_perm_autoplay_audible_title
            SitePermissionType.AUTOPLAY_INAUDIBLE -> R.string.pref_perm_autoplay_inaudible_title
            SitePermissionType.PERSISTENT_STORAGE -> R.string.pref_perm_persistent_storage_title
            SitePermissionType.DRM -> R.string.pref_perm_drm_title
            SitePermissionType.STORAGE_ACCESS -> R.string.pref_perm_storage_access_title
            SitePermissionType.LOCAL_DEVICE -> R.string.pref_perm_local_device_title
            SitePermissionType.LOCAL_NETWORK -> R.string.pref_perm_local_network_title
            SitePermissionType.XR -> R.string.pref_perm_xr_title
        }
    }
}
