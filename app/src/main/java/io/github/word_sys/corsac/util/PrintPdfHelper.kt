// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.appcompat.app.AlertDialog
import io.github.word_sys.corsac.R
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession

object PrintPdfHelper {
    const val PDF_MIME_TYPE = "application/pdf"
    private const val DEFAULT_BASE_NAME = "corsac-page"
    private const val MAX_BASE_NAME_LENGTH = 64
    private const val BUFFER_SIZE = 8192
    private const val PRINT_CACHE_DIR = "print_pdf"
    private val INVALID_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val WHITESPACE_RUN = Regex("\\s+")

    fun isExportableUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        return !trimmed.equals("about:home", ignoreCase = true) &&
            !trimmed.equals("about:newtab", ignoreCase = true) &&
            !trimmed.equals("about:blank", ignoreCase = true)
    }

    fun suggestPdfFilename(title: String?, url: String?): String {
        val base = sanitizeBaseName(title, url)
        return if (base.lowercase(Locale.ROOT).endsWith(".pdf")) base else "$base.pdf"
    }

    fun buildPrintJobName(appName: String, title: String?, url: String?): String {
        val label = sanitizeBaseName(title, url).removeSuffix(".pdf").ifBlank { DEFAULT_BASE_NAME }
        val cleanApp = appName.trim().ifBlank { "Corsac" }
        return "$cleanApp - $label"
    }

    private fun sanitizeBaseName(title: String?, url: String?): String {
        val preferred = title?.trim()?.takeIf { it.isNotEmpty() }
            ?: url?.let { UrlClassifier.formatDisplayUrl(it) }?.takeIf { it.isNotBlank() }
            ?: DEFAULT_BASE_NAME
        val cleaned = preferred
            .replace(INVALID_FILENAME_CHARS, " ")
            .replace(WHITESPACE_RUN, "_")
            .trim('.', '_', ' ', '-')
            .take(MAX_BASE_NAME_LENGTH)
            .trim('.', '_', ' ', '-')
        return cleaned.ifEmpty { DEFAULT_BASE_NAME }
    }

    fun copyStreamSafely(input: InputStream, output: OutputStream): Long {
        var totalBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                totalBytes += read
            }
            output.flush()
            return totalBytes
        } finally {
            try {
                output.close()
            } finally {
                input.close()
            }
        }
    }

    suspend fun exportSessionToUri(
        context: Context,
        session: GeckoSession,
        targetUri: Uri,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): Result<Long> {
        val appContext = context.applicationContext
        val pdfStream = try {
            awaitPdfStream(session.saveAsPdf())
        } catch (err: Throwable) {
            return Result.failure(err)
        }
        return withContext(ioDispatcher) {
            runCatching {
                val outputStream = try {
                    appContext.contentResolver.openOutputStream(targetUri)
                        ?: throw IllegalStateException("Could not open destination URI for PDF export")
                } catch (err: Throwable) {
                    runCatching { pdfStream.close() }
                    throw err
                }
                copyStreamSafely(pdfStream, outputStream)
            }
        }
    }

    fun printSession(
        activity: Activity,
        session: GeckoSession,
        title: String?,
        url: String?,
        onError: (String) -> Unit,
    ) {
        session.saveAsPdf().accept(
            { pdfStream ->
                if (pdfStream == null) {
                    onError(activity.getString(R.string.print_failed))
                    return@accept
                }
                if (activity.isFinishing || activity.isDestroyed) {
                    runCatching { pdfStream.close() }
                    return@accept
                }
                val started = printPdfStream(activity, pdfStream, title, url)
                if (!started) {
                    onError(activity.getString(R.string.print_failed))
                }
            },
            {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    onError(activity.getString(R.string.print_failed))
                }
            },
        )
    }

    fun printPdfStream(
        activity: Activity,
        pdfStream: InputStream,
        title: String?,
        url: String?,
        onFinished: ((Boolean) -> Unit)? = null,
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            runCatching { pdfStream.close() }
            return false
        }
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            runCatching { pdfStream.close() }
            return false
        }
        val docName = suggestPdfFilename(title, url)
        val jobName = buildPrintJobName(activity.getString(R.string.app_name), title, url)
        val adapter = StreamingPdfPrintDocumentAdapter(
            appContext = activity.applicationContext,
            documentName = docName,
            initialPdfStream = pdfStream,
            onFinished = onFinished,
        )
        return try {
            printManager.print(jobName, adapter, null)
            true
        } catch (_: Throwable) {
            adapter.dispose()
            false
        }
    }

    fun createPrintDelegate(
        activityProvider: () -> Activity?,
        titleProvider: () -> String?,
        urlProvider: () -> String?,
    ): GeckoSession.PrintDelegate = object : GeckoSession.PrintDelegate {
        override fun onPrint(session: GeckoSession) {
            val activity = activityProvider() ?: return
            printSession(
                activity = activity,
                session = session,
                title = titleProvider(),
                url = urlProvider(),
                onError = {},
            )
        }

        override fun onPrintWithStatus(pdfStream: InputStream): GeckoResult<Boolean> {
            val activity = activityProvider()
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                runCatching { pdfStream.close() }
                return GeckoResult.fromValue(false)
            }
            val result = GeckoResult<Boolean>()
            val started = printPdfStream(
                activity = activity,
                pdfStream = pdfStream,
                title = titleProvider(),
                url = urlProvider(),
                onFinished = { completed -> result.complete(completed) },
            )
            if (!started) {
                result.complete(false)
            }
            return result
        }
    }

    fun showPdfOrPrintDialog(
        activity: Activity,
        onSavePdf: () -> Unit,
        onPrint: () -> Unit,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val items = arrayOf(
            activity.getString(R.string.pdf_action_save),
            activity.getString(R.string.pdf_action_print),
        )
        AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.pdf_print_dialog_title)
            .setItems(items) { _, index ->
                when (index) {
                    0 -> onSavePdf()
                    1 -> onPrint()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private suspend fun awaitPdfStream(result: GeckoResult<InputStream>): InputStream =
        suspendCancellableCoroutine { cont ->
            result.accept(
                { stream ->
                    if (!cont.isActive) {
                        runCatching { stream?.close() }
                        return@accept
                    }
                    if (stream != null) {
                        cont.resume(stream)
                    } else {
                        cont.resumeWithException(IllegalStateException("saveAsPdf returned null stream"))
                    }
                },
                { error ->
                    if (cont.isActive) {
                        cont.resumeWithException(error ?: IllegalStateException("saveAsPdf failed"))
                    }
                },
            )
        }

    private class StreamingPdfPrintDocumentAdapter(
        private val appContext: Context,
        private val documentName: String,
        initialPdfStream: InputStream,
        private val onFinished: ((Boolean) -> Unit)?,
    ) : PrintDocumentAdapter() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var sourceStream: InputStream? = initialPdfStream
        private var spooledFile: File? = null
        private var writeJob: Job? = null
        private var completed = false
        private var finishedNotified = false

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(documentName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback?,
        ) {
            if (destination == null || cancellationSignal?.isCanceled == true) {
                runCatching { destination?.close() }
                callback?.onWriteCancelled()
                return
            }
            writeJob?.cancel()
            cancellationSignal?.setOnCancelListener {
                writeJob?.cancel()
                callback?.onWriteCancelled()
            }
            writeJob = scope.launch {
                var out: OutputStream? = null
                try {
                    val file = ensureSpooledFile()
                    out = FileOutputStream(destination.fileDescriptor)
                    FileInputStream(file).use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback?.onWriteCancelled()
                                return@launch
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                    completed = true
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (err: Throwable) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback?.onWriteCancelled()
                    } else {
                        callback?.onWriteFailed(err.message)
                    }
                } finally {
                    runCatching { out?.close() }
                    runCatching { destination.close() }
                }
            }
        }

        override fun onFinish() {
            dispose()
            super.onFinish()
        }

        fun dispose() {
            writeJob?.cancel()
            writeJob = null
            scope.cancel()
            runCatching { sourceStream?.close() }
            sourceStream = null
            spooledFile?.let { file ->
                runCatching { file.delete() }
            }
            spooledFile = null
            if (!finishedNotified) {
                finishedNotified = true
                onFinished?.invoke(completed)
            }
        }

        private fun ensureSpooledFile(): File {
            spooledFile?.takeIf { it.exists() }?.let { return it }
            val stream = sourceStream
                ?: throw IllegalStateException("PDF source stream is no longer available")
            sourceStream = null
            val dir = File(appContext.cacheDir, PRINT_CACHE_DIR)
            if (!dir.exists() && !dir.mkdirs()) {
                runCatching { stream.close() }
                throw IllegalStateException("Could not create print cache directory")
            }
            val file = File(dir, "${UUID.randomUUID()}.pdf")
            try {
                val out = FileOutputStream(file)
                copyStreamSafely(stream, out)
            } catch (err: Throwable) {
                runCatching { file.delete() }
                throw err
            }
            spooledFile = file
            return file
        }
    }
}
