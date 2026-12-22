// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.app.Activity
import android.os.Handler
import android.os.Looper
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

class ExtensionManager(
    private val runtimeProvider: () -> GeckoRuntime,
) {
    sealed class ActionOutcome {
        data class Success(
            val extension: WebExtension? = null,
            val updated: Boolean = true,
        ) : ActionOutcome()

        data class Failure(val error: Throwable) : ActionOutcome()
    }

    fun interface Listener {
        fun onExtensionsChanged(extensions: List<WebExtension>)
    }

    var onAttachDelegates: ((WebExtension) -> Unit)? = null
    var onExtensionRemoved: ((String) -> Unit)? = null

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val extensionMap = LinkedHashMap<String, WebExtension>()
    private val _extensions = MutableStateFlow<List<WebExtension>>(emptyList())
    val extensions: StateFlow<List<WebExtension>> = _extensions.asStateFlow()

    @Volatile
    private var initialized = false
    private var boundController: WebExtensionController? = null
    private var promptActivityRef: WeakReference<Activity>? = null
    private var tabDelegate: WebExtension.TabDelegate? = null

    val promptDelegate = CorsacExtensionPromptDelegate {
        promptActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    }
    val actionDelegate = CorsacActionDelegate()

    val controller: WebExtensionController
        get() {
            boundController?.let { return it }
            ensureInitialized()
            return boundController ?: runtimeProvider().webExtensionController
        }

    private val addonManagerDelegate = object : WebExtensionController.AddonManagerDelegate {
        override fun onInstalled(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onEnabled(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onDisabled(extension: WebExtension) {
            actionDelegate.removeExtension(extension.id)
            upsertExtension(extension)
        }

        override fun onOptionalPermissionsChanged(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onReady(extension: WebExtension) {
            upsertExtension(extension)
        }

        override fun onUninstalled(extension: WebExtension) {
            removeExtension(extension.id)
        }
    }

    fun initialize() {
        ensureInitialized()
    }

    fun ensureInitialized(runtime: GeckoRuntime = runtimeProvider()) {
        val shouldRefresh: Boolean
        synchronized(lock) {
            if (initialized && boundController != null) {
                return
            }
            val webExtController = runtime.webExtensionController
            webExtController.setAddonManagerDelegate(addonManagerDelegate)
            webExtController.setPromptDelegate(promptDelegate)
            boundController = webExtController
            initialized = true
            shouldRefresh = true
        }
        if (shouldRefresh) {
            refresh()
        }
    }

    fun attachPromptActivity(activity: Activity) {
        promptActivityRef = WeakReference(activity)
    }

    fun detachPromptActivity(activity: Activity) {
        if (promptActivityRef?.get() === activity) {
            promptActivityRef = null
        }
    }

    fun currentExtensions(): List<WebExtension> = _extensions.value

    fun userExtensions(): List<WebExtension> = currentExtensions().filter { !it.isBuiltIn }

    fun findById(id: String): WebExtension? = synchronized(lock) { extensionMap[id] }

    fun addListener(listener: Listener, notifyImmediately: Boolean = true) {
        listeners.add(listener)
        if (notifyImmediately) {
            val snapshot = currentExtensions()
            runOnMain {
                if (listeners.contains(listener)) {
                    listener.onExtensionsChanged(snapshot)
                }
            }
        }
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun enable(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.enable(extension, WebExtensionController.EnableSource.USER).accept(
                { updated ->
                    val resolved = updated ?: extension
                    upsertExtension(resolved)
                    attachDelegates(resolved)
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Enable failed")),
                    )
                },
            )
        }
    }

    fun disable(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.disable(extension, WebExtensionController.EnableSource.USER).accept(
                { updated ->
                    val resolved = updated ?: extension
                    actionDelegate.removeExtension(resolved.id)
                    upsertExtension(resolved)
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Disable failed")),
                    )
                },
            )
        }
    }

    fun update(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.update(extension).accept(
                { updated ->
                    if (updated == null) {
                        onComplete?.invoke(ActionOutcome.Success(extension, updated = false))
                    } else {
                        upsertExtension(updated)
                        attachDelegates(updated)
                        onComplete?.invoke(ActionOutcome.Success(updated, updated = true))
                    }
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Update failed")),
                    )
                },
            )
        }
    }

    fun setAllowedInPrivateBrowsing(
        extension: WebExtension,
        allowed: Boolean,
        onComplete: ((ActionOutcome) -> Unit)? = null,
    ) {
        val targetController = controller
        runOnMain {
            targetController.setAllowedInPrivateBrowsing(extension, allowed).accept(
                { updated ->
                    val resolved = updated ?: extension
                    upsertExtension(resolved)
                    if (resolved.metaData.enabled) {
                        attachDelegates(resolved)
                    }
                    onComplete?.invoke(ActionOutcome.Success(resolved))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(
                            error ?: IllegalStateException("Private browsing toggle failed"),
                        ),
                    )
                },
            )
        }
    }

    fun uninstall(extension: WebExtension, onComplete: ((ActionOutcome) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.uninstall(extension).accept(
                {
                    removeExtension(extension.id)
                    onComplete?.invoke(ActionOutcome.Success(null))
                },
                { error ->
                    onComplete?.invoke(
                        ActionOutcome.Failure(error ?: IllegalStateException("Uninstall failed")),
                    )
                },
            )
        }
    }

    fun setTabDelegate(delegate: WebExtension.TabDelegate) {
        tabDelegate = delegate
        val snapshot = currentExtensions()
        runOnMain {
            for (ext in snapshot) {
                if (ext.metaData.enabled) {
                    ext.setTabDelegate(delegate)
                }
            }
        }
    }

    fun attachDelegates(extension: WebExtension) {
        if (!extension.metaData.enabled) return
        val callback = onAttachDelegates
        val activeTabDelegate = tabDelegate
        runOnMain {
            actionDelegate.attachToExtension(extension)
            activeTabDelegate?.let { extension.setTabDelegate(it) }
            callback?.invoke(extension)
        }
    }

    fun refresh(onComplete: ((List<WebExtension>) -> Unit)? = null) {
        val targetController = controller
        runOnMain {
            targetController.list().accept(
                { list ->
                    val snapshot = synchronized(lock) {
                        extensionMap.clear()
                        list?.forEach { ext ->
                            extensionMap[ext.id] = ext
                        }
                        sortedSnapshotLocked()
                    }
                    snapshot.forEach(::attachDelegates)
                    publish(snapshot)
                    onComplete?.invoke(snapshot)
                },
                {
                    onComplete?.invoke(currentExtensions())
                },
            )
        }
    }

    fun upsertExtension(extension: WebExtension) {
        val snapshot = synchronized(lock) {
            extensionMap[extension.id] = extension
            sortedSnapshotLocked()
        }
        attachDelegates(extension)
        publish(snapshot)
    }

    fun removeExtension(extensionId: String) {
        val snapshot = synchronized(lock) {
            if (extensionMap.remove(extensionId) == null) {
                return
            }
            sortedSnapshotLocked()
        }
        onExtensionRemoved?.invoke(extensionId)
        actionDelegate.removeExtension(extensionId)
        publish(snapshot)
    }

    private fun sortedSnapshotLocked(): List<WebExtension> =
        extensionMap.values.sortedWith(
            compareBy<WebExtension>(
                { (it.metaData.name ?: it.id).lowercase(Locale.ROOT) },
                { it.id },
            ),
        )

    private fun publish(snapshot: List<WebExtension>) {
        _extensions.value = snapshot
        runOnMain {
            for (listener in listeners) {
                listener.onExtensionsChanged(snapshot)
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
