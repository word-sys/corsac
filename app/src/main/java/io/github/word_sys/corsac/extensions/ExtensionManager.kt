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
    fun interface Listener {
        fun onExtensionsChanged(extensions: List<WebExtension>)
    }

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

    val promptDelegate = CorsacExtensionPromptDelegate {
        promptActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    }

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
        publish(snapshot)
    }

    fun removeExtension(extensionId: String) {
        val snapshot = synchronized(lock) {
            if (extensionMap.remove(extensionId) == null) {
                return
            }
            sortedSnapshotLocked()
        }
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
