// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.net.Uri
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.snackbar.Snackbar
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.downloads.CorsacDownloadManager
import io.github.word_sys.corsac.downloads.FilenameSanitizer
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.engine.TabState
import io.github.word_sys.corsac.ui.downloads.DownloadsFragment
import io.github.word_sys.corsac.ui.intent.IncomingFileHandler
import io.github.word_sys.corsac.util.SavePageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.mozilla.geckoview.WebResponse

internal class BrowserDownloadCoordinator(
    private val activity: AppCompatActivity,
    private val scope: CoroutineScope,
    private val snackbarAnchorView: () -> View,
    private val isPrivateTab: () -> Boolean,
    private val activeSessionProvider: () -> CorsacSession?,
    private val activeTabIdProvider: () -> String?,
    private val isHomeVisibleProvider: () -> Boolean,
    private val currentTabStateProvider: () -> TabState,
    private val onInstallXpiFromUrl: (String) -> Unit,
    private val onOpenInlinePdfReady: (fileUri: String, targetTabId: String?) -> Unit,
    private val onShowFileOpenError: (IncomingFileHandler.OpenFileResult) -> Unit,
    private val onOpenDownloadInBrowser: (uri: String, filename: String, mimeType: String?) -> Unit,
    private val onRequestStoragePermission: (String) -> Unit,
    private val onRequestNotificationPermissionIfNeeded: () -> Unit,
    private val onShowSnackbar: (String, Int) -> Unit,
    private val onStyleAndAnchorSnackbar: (Snackbar, Boolean) -> Unit,
) {
    private var pendingDownloadAction: (() -> Unit)? = null
    private var pendingDownloadCancel: (() -> Unit)? = null

    private val xpiResponseHandler: (WebResponse) -> Boolean = { response ->
        runCatching { response.body?.close() }
        onInstallXpiFromUrl(response.uri)
        true
    }

    fun ensureDownloadManager(): CorsacDownloadManager =
        CorsacApplication.from(activity).downloadManager.also { manager ->
            if (manager.onXpiResponse !== xpiResponseHandler) {
                manager.onXpiResponse = xpiResponseHandler
            }
        }

    fun onStoragePermissionResult(granted: Boolean) {
        val action = pendingDownloadAction
        val cancel = pendingDownloadCancel
        pendingDownloadAction = null
        pendingDownloadCancel = null
        if (granted) {
            action?.invoke()
        } else {
            cancel?.invoke()
            onShowSnackbar(
                activity.getString(R.string.download_permission_denied),
                Snackbar.LENGTH_SHORT,
            )
        }
    }

    fun onDestroy() {
        val app = CorsacApplication.from(activity)
        if (app.isDownloadManagerInitialized && app.downloadManager.onXpiResponse === xpiResponseHandler) {
            app.downloadManager.onXpiResponse = null
        }
        pendingDownloadCancel?.invoke()
        pendingDownloadCancel = null
        pendingDownloadAction = null
    }

    fun openDownloads() {
        if (activity.supportFragmentManager.findFragmentByTag(DownloadsFragment.TAG) != null) return
        DownloadsFragment.newInstance()
            .show(activity.supportFragmentManager, DownloadsFragment.TAG)
    }

    fun handleExternalResponse(response: WebResponse) {
        val contentType = response.headers.entries
            .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
            ?.value
        val contentDisposition = response.headers.entries
            .firstOrNull { it.key.equals("content-disposition", ignoreCase = true) }
            ?.value
        val isAttachment = contentDisposition
            ?.contains("attachment", ignoreCase = true) == true
        val isInlinePdf = IncomingFileHandler.normalizeMimeType(contentType) == "application/pdf" &&
            !isAttachment &&
            response.body != null
        if (isInlinePdf) {
            val targetTabId = activeTabIdProvider()
            val rawName = Uri.parse(response.uri).lastPathSegment ?: "document.pdf"
            scope.launch {
                val result = IncomingFileHandler.stageStream(
                    context = activity,
                    input = response.body!!,
                    rawFilename = rawName,
                    mimeType = "application/pdf",
                )
                if (activity.isDestroyed) return@launch
                when (result) {
                    is IncomingFileHandler.OpenFileResult.Ready -> {
                        onOpenInlinePdfReady(result.fileUri, targetTabId)
                    }
                    else -> onShowFileOpenError(result)
                }
            }
            return
        }
        val isXpi = CorsacDownloadManager.isXpiResponse(response.uri, contentType, contentDisposition)
        val startDownload = {
            onRequestNotificationPermissionIfNeeded()
            runWithStoragePermission(
                onCancel = { runCatching { response.body?.close() } },
            ) {
                val session = activeSessionProvider()
                val referer = session?.state?.url?.takeIf { it.isNotBlank() }
                val userAgent = session?.session?.settings?.userAgentOverride
                val isPrivate = isPrivateTab()
                scope.launch {
                    val outcome = ensureDownloadManager().handleExternalResponse(
                        response = response,
                        referer = referer,
                        userAgent = userAgent,
                        isPrivate = isPrivate,
                    )
                    if (outcome != null && !activity.isDestroyed) {
                        presentDownloadOutcome(outcome)
                    }
                }
            }
        }
        if (isXpi) {
            startDownload()
        } else {
            val (filename, resolvedMime) = CorsacDownloadManager.resolveExternalResponseMetadata(response)
            confirmDangerousDownloadIfNeeded(
                filename = filename,
                mimeType = resolvedMime,
                onCancel = { runCatching { response.body?.close() } },
                onProceed = startDownload,
            )
        }
    }

    fun retryDownload(url: String) {
        val filename = FilenameSanitizer.resolveFilename(url, null, null)
        confirmDangerousDownloadIfNeeded(filename = filename, mimeType = null) {
            onRequestNotificationPermissionIfNeeded()
            runWithStoragePermission {
                val session = activeSessionProvider()
                val referer = session?.state?.url?.takeIf { it.isNotBlank() }
                val userAgent = session?.session?.settings?.userAgentOverride
                val isPrivate = isPrivateTab()
                scope.launch {
                    val outcome = ensureDownloadManager().enqueueUrlDownload(
                        url = url,
                        referer = referer,
                        userAgent = userAgent,
                        isPrivate = isPrivate,
                    )
                    if (!activity.isDestroyed) {
                        presentDownloadOutcome(outcome)
                    }
                }
            }
        }
    }

    fun downloadImage(url: String) {
        val filename = FilenameSanitizer.resolveFilename(url, null, null)
        confirmDangerousDownloadIfNeeded(filename = filename, mimeType = null) {
            onRequestNotificationPermissionIfNeeded()
            runWithStoragePermission {
                val session = activeSessionProvider()
                val referer = session?.state?.url?.takeIf { it.isNotBlank() }
                val userAgent = session?.session?.settings?.userAgentOverride
                val isPrivate = isPrivateTab()
                scope.launch {
                    val outcome = ensureDownloadManager().enqueueImageDownload(
                        url = url,
                        referer = referer,
                        userAgent = userAgent,
                        isPrivate = isPrivate,
                    )
                    if (!activity.isDestroyed) {
                        presentDownloadOutcome(outcome)
                    }
                }
            }
        }
    }

    fun handleSavePageOffline() {
        val session = activeSessionProvider()
        val state = currentTabStateProvider()
        if (isHomeVisibleProvider() || session == null || !SavePageHelper.isSaveableUrl(state.url)) {
            onShowSnackbar(
                activity.getString(R.string.save_page_unavailable),
                Snackbar.LENGTH_SHORT,
            )
            return
        }
        onRequestNotificationPermissionIfNeeded()
        runWithStoragePermission {
            onShowSnackbar(
                activity.getString(R.string.save_page_saving),
                Snackbar.LENGTH_SHORT,
            )
            val isPrivate = isPrivateTab()
            scope.launch {
                val result = SavePageHelper.saveSessionOffline(
                    session = session.session,
                    url = state.url,
                    title = state.title,
                    downloadManager = ensureDownloadManager(),
                )
                if (activity.isDestroyed) return@launch
                when (result) {
                    is SavePageHelper.SaveResult.Saved -> {
                        val completed = result.outcome
                        val snackbar = Snackbar.make(
                            snackbarAnchorView(),
                            activity.getString(R.string.save_page_saved, completed.filename),
                            Snackbar.LENGTH_LONG,
                        ).setAction(R.string.action_open) {
                            onOpenDownloadInBrowser(
                                completed.contentUri,
                                completed.filename,
                                completed.mimeType,
                            )
                        }
                        onStyleAndAnchorSnackbar(snackbar, isPrivate)
                    }
                    is SavePageHelper.SaveResult.InsufficientStorage -> {
                        presentDownloadOutcome(result.outcome)
                    }
                    SavePageHelper.SaveResult.UnsupportedUrl -> {
                        onShowSnackbar(
                            activity.getString(R.string.save_page_unavailable),
                            Snackbar.LENGTH_SHORT,
                        )
                    }
                    is SavePageHelper.SaveResult.Failed -> {
                        onShowSnackbar(
                            activity.getString(R.string.save_page_failed),
                            Snackbar.LENGTH_SHORT,
                        )
                    }
                }
            }
        }
    }

    internal fun confirmDangerousDownloadIfNeeded(
        filename: String,
        mimeType: String?,
        onCancel: () -> Unit = {},
        onProceed: () -> Unit,
    ) {
        if (!CorsacDownloadManager.isDangerousDownload(filename, mimeType)) {
            onProceed()
            return
        }
        if (activity.isFinishing || activity.isDestroyed) {
            onCancel()
            return
        }
        var handled = false
        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.download_dangerous_title)
            .setMessage(activity.getString(R.string.download_dangerous_message, filename))
            .setPositiveButton(R.string.download_dangerous_confirm) { _, _ ->
                handled = true
                onProceed()
            }
            .setNegativeButton(R.string.action_cancel) { _, _ ->
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .setOnCancelListener {
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .setOnDismissListener {
                if (!handled) {
                    handled = true
                    onCancel()
                }
            }
            .show()
    }

    private fun confirmDangerousOpenIfNeeded(
        filename: String,
        mimeType: String?,
        onProceed: () -> Unit,
    ) {
        if (!CorsacDownloadManager.isDangerousDownload(filename, mimeType)) {
            onProceed()
            return
        }
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.download_open_dangerous_title)
            .setMessage(activity.getString(R.string.download_open_dangerous_message, filename))
            .setPositiveButton(R.string.download_open_dangerous_confirm) { _, _ ->
                onProceed()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    internal fun runWithStoragePermission(
        onCancel: (() -> Unit)? = null,
        action: () -> Unit,
    ) {
        if (!CorsacDownloadManager.needsStoragePermission(activity)) {
            action()
            return
        }
        pendingDownloadCancel?.invoke()
        pendingDownloadAction = action
        pendingDownloadCancel = onCancel
        onRequestStoragePermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    private fun presentDownloadOutcome(outcome: CorsacDownloadManager.DownloadOutcome) {
        onRequestNotificationPermissionIfNeeded()
        val isPrivate = isPrivateTab()
        when (outcome) {
            is CorsacDownloadManager.DownloadOutcome.Completed -> {
                val snackbar = Snackbar.make(
                    snackbarAnchorView(),
                    activity.getString(R.string.download_completed, outcome.filename),
                    Snackbar.LENGTH_LONG,
                ).setAction(R.string.action_open) {
                    confirmDangerousOpenIfNeeded(outcome.filename, outcome.mimeType) {
                        val intent = ensureDownloadManager().createOpenIntent(outcome.contentUri, outcome.mimeType)
                        try {
                            activity.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            onShowSnackbar(
                                activity.getString(R.string.download_no_app_to_open),
                                Snackbar.LENGTH_SHORT,
                            )
                        }
                    }
                }
                onStyleAndAnchorSnackbar(snackbar, isPrivate)
            }
            is CorsacDownloadManager.DownloadOutcome.Enqueued -> {
                val snackbar = Snackbar.make(
                    snackbarAnchorView(),
                    activity.getString(R.string.download_started, outcome.filename),
                    Snackbar.LENGTH_LONG,
                ).setAction(R.string.action_view_downloads) {
                    openDownloads()
                }
                onStyleAndAnchorSnackbar(snackbar, isPrivate)
            }
            is CorsacDownloadManager.DownloadOutcome.Paused,
            is CorsacDownloadManager.DownloadOutcome.Cancelled,
            -> Unit
            is CorsacDownloadManager.DownloadOutcome.Failed -> {
                onShowSnackbar(
                    activity.getString(R.string.download_failed, outcome.filename),
                    Snackbar.LENGTH_SHORT,
                )
            }
            is CorsacDownloadManager.DownloadOutcome.InsufficientStorage -> {
                onShowSnackbar(
                    activity.getString(R.string.download_insufficient_storage, outcome.filename),
                    Snackbar.LENGTH_LONG,
                )
            }
        }
    }
}
