// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.content.Context
import android.net.Uri
import io.github.word_sys.corsac.R
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtension.InstallException
import org.mozilla.geckoview.WebExtensionController

class ExtensionInstaller(
    private val extensionManager: ExtensionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    sealed class InstallResult {
        data class Success(val extension: WebExtension) : InstallResult()
        object Cancelled : InstallResult()
        data class Failure(
            val errorCode: Int?,
            val message: String,
            val cause: Throwable? = null,
        ) : InstallResult()
    }

    suspend fun installFromUrl(context: Context, url: String): InstallResult {
        val cleanUrl = url.trim()
        val scheme = runCatching { Uri.parse(cleanUrl).scheme?.lowercase(Locale.ROOT) }.getOrNull()
        if (scheme != "http" && scheme != "https") {
            return InstallResult.Failure(
                errorCode = null,
                message = context.getString(R.string.ext_install_error_generic),
            )
        }
        return try {
            val result = withContext(mainDispatcher) {
                extensionManager.controller.install(cleanUrl)
            }
            val extension = awaitExtension(result)
            extensionManager.upsertExtension(extension)
            InstallResult.Success(extension)
        } catch (err: Throwable) {
            mapThrowable(context, err)
        }
    }

    suspend fun installFromUri(context: Context, safUri: Uri): InstallResult {
        val appContext = context.applicationContext
        val tempFile = withContext(ioDispatcher) {
            copySafUriToTempFile(appContext, safUri)
        }
        if (tempFile == null) {
            return InstallResult.Failure(
                errorCode = InstallException.ErrorCodes.ERROR_FILE_ACCESS,
                message = appContext.getString(R.string.ext_install_error_file_access),
            )
        }
        if (tempFile.length() <= 0L || tempFile.length() > MAX_XPI_BYTES) {
            withContext(NonCancellable + ioDispatcher) { tempFile.delete() }
            return InstallResult.Failure(
                errorCode = InstallException.ErrorCodes.ERROR_CORRUPT_FILE,
                message = appContext.getString(R.string.ext_install_error_corrupt),
            )
        }
        return try {
            val fileUri = Uri.fromFile(tempFile).toString()
            val result = withContext(mainDispatcher) {
                extensionManager.controller.install(
                    fileUri,
                    WebExtensionController.INSTALLATION_METHOD_FROM_FILE,
                )
            }
            val extension = awaitExtension(result)
            extensionManager.upsertExtension(extension)
            InstallResult.Success(extension)
        } catch (err: Throwable) {
            mapThrowable(appContext, err)
        } finally {
            withContext(NonCancellable + ioDispatcher) {
                tempFile.delete()
            }
        }
    }

    suspend fun installBuiltIn(context: Context, assetPath: String): InstallResult {
        val trimmed = assetPath.trim().trimStart('/')
        if (trimmed.isEmpty()) {
            return InstallResult.Failure(
                errorCode = null,
                message = context.getString(R.string.ext_install_error_generic),
            )
        }
        val normalized = if (trimmed.endsWith("/") ||
            trimmed.lowercase(Locale.ROOT).endsWith(".xpi")
        ) {
            trimmed
        } else {
            "$trimmed/"
        }
        val uri = "resource://android/assets/$normalized"
        return try {
            val result = withContext(mainDispatcher) {
                extensionManager.controller.installBuiltIn(uri)
            }
            val extension = awaitExtension(result)
            extensionManager.upsertExtension(extension)
            InstallResult.Success(extension)
        } catch (err: Throwable) {
            mapThrowable(context, err)
        }
    }

    private fun copySafUriToTempFile(context: Context, safUri: Uri): File? {
        val dir = File(context.cacheDir, XPI_CACHE_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null
        val tempFile = File(dir, "${UUID.randomUUID()}.xpi")
        return try {
            val input = context.contentResolver.openInputStream(safUri) ?: return null
            var total = 0L
            input.use { stream ->
                FileOutputStream(tempFile).use { out ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_XPI_BYTES) {
                            break
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            if (total > MAX_XPI_BYTES) {
                tempFile.delete()
                return File(dir, "oversized_sentinel").also {
                    // Signal corrupt/oversized via zero-length sentinel cleaned up by caller.
                    it.createNewFile()
                }
            }
            tempFile
        } catch (_: Throwable) {
            tempFile.delete()
            null
        }
    }

    private suspend fun awaitExtension(result: GeckoResult<WebExtension>): WebExtension =
        suspendCancellableCoroutine { cont ->
            result.accept(
                { extension ->
                    if (!cont.isActive) return@accept
                    if (extension != null) {
                        cont.resume(extension)
                    } else {
                        cont.resumeWithException(IllegalStateException("Install returned null extension"))
                    }
                },
                { error ->
                    if (cont.isActive) {
                        cont.resumeWithException(error ?: IllegalStateException("Extension install failed"))
                    }
                },
            )
        }

    private fun mapThrowable(context: Context, error: Throwable): InstallResult {
        val installException = error as? InstallException
        val code = installException?.code
        if (code == InstallException.ErrorCodes.ERROR_USER_CANCELED) {
            return InstallResult.Cancelled
        }
        return InstallResult.Failure(
            errorCode = code,
            message = formatInstallError(context, error),
            cause = error,
        )
    }

    companion object {
        const val XPI_MIME_TYPE = "application/x-xpinstall"
        const val XPI_CACHE_DIR = "xpi_install"
        private const val AMO_HOST = "addons.mozilla.org"
        private const val MAX_XPI_BYTES = 64L * 1024L * 1024L

        fun isAmoXpiUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            if (url.contains('\u0000') || url.contains('\r') || url.contains('\n')) return false
            val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return false
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "https") return false
            val host = parsed.host?.lowercase(Locale.ROOT) ?: return false
            if (host != AMO_HOST) return false
            val path = parsed.encodedPath?.lowercase(Locale.ROOT) ?: return false
            return path.endsWith(".xpi")
        }

        fun isXpinstallMimeType(contentTypeHeader: String?): Boolean {
            val normalized = contentTypeHeader
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase(Locale.ROOT)
            return normalized == XPI_MIME_TYPE
        }

        fun isExtensionInstallResponse(url: String?, contentTypeHeader: String?): Boolean =
            isXpinstallMimeType(contentTypeHeader) || isAmoXpiUrl(url)

        fun formatInstallError(context: Context, error: Throwable?): String {
            val code = (error as? InstallException)?.code
            val resId = when (code) {
                InstallException.ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED ->
                    R.string.ext_install_error_unsigned
                InstallException.ErrorCodes.ERROR_INCOMPATIBLE,
                InstallException.ErrorCodes.ERROR_UNEXPECTED_ADDON_VERSION,
                -> R.string.ext_install_error_incompatible
                InstallException.ErrorCodes.ERROR_CORRUPT_FILE,
                InstallException.ErrorCodes.ERROR_INCORRECT_HASH,
                InstallException.ErrorCodes.ERROR_INCORRECT_ID,
                -> R.string.ext_install_error_corrupt
                InstallException.ErrorCodes.ERROR_NETWORK_FAILURE,
                InstallException.ErrorCodes.ERROR_INVALID_DOMAIN,
                -> R.string.ext_install_error_network
                InstallException.ErrorCodes.ERROR_BLOCKLISTED,
                InstallException.ErrorCodes.ERROR_SOFT_BLOCKED,
                InstallException.ErrorCodes.ERROR_ADMIN_INSTALL_ONLY,
                -> R.string.ext_install_error_blocklisted
                InstallException.ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE,
                InstallException.ErrorCodes.ERROR_UNEXPECTED_ADDON_TYPE,
                -> R.string.ext_install_error_unsupported
                InstallException.ErrorCodes.ERROR_FILE_ACCESS ->
                    R.string.ext_install_error_file_access
                InstallException.ErrorCodes.ERROR_USER_CANCELED ->
                    R.string.ext_install_cancelled
                else -> R.string.ext_install_error_generic
            }
            return context.getString(resId)
        }
    }
}
