// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.text.InputFilter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.tabs.TabContainer
import io.github.word_sys.corsac.tabs.TabManager
import io.github.word_sys.corsac.tabs.TabModel
import io.github.word_sys.corsac.ui.tabs.TabTrayFragment

internal class BrowserContainerCoordinator(
    private val activity: AppCompatActivity,
    private val tabManagerProvider: () -> TabManager,
    private val configuredHomepageUrl: () -> String,
    private val onShowUndoCloseSnackbar: (TabManager.ClosedTabsBatch) -> Unit,
    private val onShowSnackbar: (String) -> Unit,
) {
    fun getContainers(): List<TabContainer> =
        CorsacApplication.from(activity).containerStore.getAllContainers()

    fun resolveContainerForTab(tab: TabModel): TabContainer? {
        if (tab.isPrivate || tab.containerId.isNullOrBlank()) return null
        return CorsacApplication.from(activity).containerStore.findById(tab.containerId)
    }

    fun newTabInContainer(containerId: String?) {
        tabManagerProvider().createTab(
            url = configuredHomepageUrl(),
            isPrivate = false,
            select = true,
            containerId = containerId,
        )
    }

    fun closeAllTabsInContainer(containerId: String) {
        val batch = tabManagerProvider().closeAllTabsInContainer(containerId) ?: return
        val tray = activity.supportFragmentManager.findFragmentByTag(TabTrayFragment.TAG) as? TabTrayFragment
        if (tray != null) {
            tray.showUndoSnackbar(batch.count, isPrivate = false)
        } else {
            onShowUndoCloseSnackbar(batch)
        }
    }

    fun clearContainerData(containerId: String) {
        val container = CorsacApplication.from(activity).containerStore.findById(containerId) ?: return
        val tabManager = tabManagerProvider()
        tabManager.clearContainerData(containerId)
        if (tabManager.tabStore.activeTab() == null) {
            tabManager.createTab(url = configuredHomepageUrl(), isPrivate = false, select = true)
        }
        onShowSnackbar(activity.getString(R.string.container_data_cleared, container.name))
    }

    fun showNewContainerTabDialog() {
        val containers = CorsacApplication.from(activity).containerStore.getAllContainers()
        val labels = containers.map { container ->
            if (container.isDisposable) {
                "${container.name} [${activity.getString(R.string.container_disposable_suffix)}]"
            } else {
                container.name
            }
        }.toTypedArray()

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_picker_title)
            .setItems(labels) { _, which ->
                val chosen = containers.getOrNull(which) ?: return@setItems
                newTabInContainer(chosen.id)
            }
            .setNeutralButton(R.string.tab_tray_manage_containers) { _, _ ->
                showManageContainersDialog()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    fun showManageContainersDialog() {
        val store = CorsacApplication.from(activity).containerStore
        val containers = store.getAllContainers()
        val labels = containers.map { container ->
            val tags = buildList {
                if (container.isBuiltIn) add(activity.getString(R.string.container_builtin_label))
                if (container.isDisposable) add(activity.getString(R.string.container_disposable_suffix))
            }
            if (tags.isEmpty()) container.name else "${container.name} (${tags.joinToString(", ")})"
        }.toTypedArray()

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_manage_title)
            .setItems(labels) { _, which ->
                val selected = containers.getOrNull(which) ?: return@setItems
                showContainerDetailActionsDialog(selected)
            }
            .setPositiveButton(R.string.container_add_title) { _, _ ->
                showAddContainerDialog()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showContainerDetailActionsDialog(container: TabContainer) {
        val actions = buildList {
            add(activity.getString(R.string.container_action_new_tab, container.name))
            add(activity.getString(R.string.container_action_clear_data, container.name))
            if (!container.isBuiltIn) {
                add(activity.getString(R.string.container_action_delete))
            }
        }.toTypedArray()

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(container.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> newTabInContainer(container.id)
                    1 -> clearContainerData(container.id)
                    2 -> {
                        val store = CorsacApplication.from(activity).containerStore
                        val tabManager = tabManagerProvider()
                        tabManager.clearContainerData(container.id)
                        if (store.removeCustomContainer(container.id)) {
                            onShowSnackbar(activity.getString(R.string.container_deleted, container.name))
                        }
                        if (tabManager.tabStore.activeTab() == null) {
                            tabManager.createTab(
                                url = configuredHomepageUrl(),
                                isPrivate = false,
                                select = true,
                            )
                        }
                    }
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showAddContainerDialog() {
        val density = activity.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.container_name_hint)
            isSingleLine = true
            filters = arrayOf(InputFilter.LengthFilter(TabContainer.MAX_NAME_LENGTH))
        }
        val disposableBox = CheckBox(activity).apply {
            text = activity.getString(R.string.container_disposable_checkbox)
        }
        container.addView(nameInput)
        container.addView(disposableBox)

        val store = CorsacApplication.from(activity).containerStore
        val nextColorIndex = store.getAllContainers().size % TabContainer.COLOR_RES_IDS.size

        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.container_add_title)
            .setView(container)
            .setPositiveButton(R.string.custom_engine_action_add) { _, _ ->
                val rawName = nameInput.text?.toString().orEmpty().trim()
                if (rawName.isEmpty()) {
                    onShowSnackbar(activity.getString(R.string.container_error_name_empty))
                    return@setPositiveButton
                }
                val added = store.addCustomContainer(
                    name = rawName,
                    colorIndex = nextColorIndex,
                    isDisposable = disposableBox.isChecked,
                )
                if (added != null) {
                    onShowSnackbar(activity.getString(R.string.container_added, added.name))
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }
}
