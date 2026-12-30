// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.intent

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object IncomingFileHandler {
    const val STAGED_DIR_NAME = "opened_files"
    const val MAX_STAGED_FILE_BYTES = 64L * 1024L * 1024L
    const val DEFAULT_STALE_AGE_MS = 24L * 60L * 60L * 1000L
    val PROTECTED_CACHE_SUBDIRS: Set<String> = setOf(
        "shader-cache",
        "com.android.opengl.shaders_cache",
        "mozilla",
    )
    private const val MAX_FILENAME_LENGTH = 120
    private const val DEFAULT_FILENAME_BASE = "document"
    private const val COPY_BUFFER_BYTES = 16 * 1024

    val SUPPORTED_MIME_TYPES: Set<String> = setOf(
        "application/pdf",
        "text/html",
        "application/xhtml+xml",
        "text/plain",
        "text/xml",
        "application/xml",
        "image/svg+xml",
        "image/png",
        "image/jpeg",
        "image/gif",
        "image/webp",
    )

    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "pdf",
        "html",
        "htm",
        "xhtml",
        "txt",
        "xml",
        "svg",
        "png",
        "jpg",
        "jpeg",
        "gif",
        "webp",
    )

    private val MIME_TO_EXTENSION: Map<String, String> = mapOf(
        "application/pdf" to "pdf",
        "text/html" to "html",
        "application/xhtml+xml" to "xhtml",
        "text/plain" to "txt",
        "text/xml" to "xml",
        "application/xml" to "xml",
        "image/svg+xml" to "svg",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif",
        "image/webp" to "webp",
    )

    private val EXTENSION_TO_MIME: Map<String, String> = mapOf(
        "pdf" to "application/pdf",
        "html" to "text/html",
        "htm" to "text/html",
        "xhtml" to "application/xhtml+xml",
        "txt" to "text/plain",
        "xml" to "text/xml",
        "svg" to "image/svg+xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "gif" to "image/gif",
        "webp" to "image/webp",
    )

    private val DATA_USER_PKG_REGEX = Regex("^/data/user/\\d+/([^/]+)(?:/.*)?$")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val CONTROL_CHARS_REGEX = Regex("[\\u0000-\\u001F\\u007F]")

    sealed class OpenFileResult {
        data class Ready(
            val fileUri: String,
            val displayName: String,
            val mimeType: String?,
            val stagedDir: File? = null,
        ) : OpenFileResult()

        data class NeedsReadPermission(
            val file: File,
            val mimeType: String?,
        ) : OpenFileResult()

        object BlockedPrivateStorage : OpenFileResult()
        object UnsupportedType : OpenFileResult()
        object FileNotFound : OpenFileResult()
        object TooLarge : OpenFileResult()
        object Failed : OpenFileResult()
    }

    fun isFileOrContentViewIntent(intent: Intent?): Boolean {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return false
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false
        val uri = intent.data ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        return scheme == "file" || scheme == "content"
    }

    fun normalizeMimeType(raw: String?): String? =
        raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    fun extensionForMime(mime: String?): String? =
        normalizeMimeType(mime)?.let { MIME_TO_EXTENSION[it] }

    fun mimeForExtension(ext: String?): String? =
        ext?.trim()?.trimStart('.')?.lowercase(Locale.ROOT)?.let { EXTENSION_TO_MIME[it] }

    fun extractExtension(filenameOrPath: String?): String? {
        if (filenameOrPath.isNullOrBlank()) return null
        val name = filenameOrPath.substringAfterLast('/').substringAfterLast('\\')
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return null
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun isSupportedFile(mimeType: String?, filenameOrPath: String?): Boolean {
        val normalizedMime = normalizeMimeType(mimeType)
        if (normalizedMime != null) {
            return normalizedMime in SUPPORTED_MIME_TYPES
        }
        val ext = extractExtension(filenameOrPath) ?: return false
        return ext in SUPPORTED_EXTENSIONS
    }

    fun sanitizeFilename(rawName: String?, mimeType: String?): String {
        val withoutQuery = rawName
            ?.substringBefore('?')
            ?.substringBefore('#')
            .orEmpty()
        val leaf = withoutQuery
            .replace('\\', '/')
            .substringAfterLast('/')
        val cleaned = CONTROL_CHARS_REGEX.replace(leaf, "")
            .replace("..", "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .trim('.')

        val fallbackExt = extensionForMime(mimeType)
        val rawBase: String
        val rawExt: String?
        val dot = cleaned.lastIndexOf('.')
        if (dot > 0 && dot < cleaned.lastIndex) {
            rawBase = cleaned.substring(0, dot).trim().trim('.')
            rawExt = cleaned.substring(dot + 1).lowercase(Locale.ROOT)
                .filter { it.isLetterOrDigit() }
                .takeIf { it.isNotEmpty() }
        } else {
            rawBase = cleaned
            rawExt = null
        }

        val safeBase = rawBase.ifEmpty { DEFAULT_FILENAME_BASE }
            .replace(Regex("[^A-Za-z0-9._()\\- ]"), "_")
            .trim()
            .trim('.')
            .ifEmpty { DEFAULT_FILENAME_BASE }

        val finalExt = when {
            rawExt != null && rawExt in SUPPORTED_EXTENSIONS -> {
                if (fallbackExt != null && mimeForExtension(rawExt) != normalizeMimeType(mimeType)) {
                    fallbackExt
                } else {
                    rawExt
                }
            }
            fallbackExt != null -> fallbackExt
            else -> null
        }

        val suffix = if (finalExt != null) ".$finalExt" else ""
        val maxBaseLen = (MAX_FILENAME_LENGTH - suffix.length).coerceAtLeast(1)
        val trimmedBase = safeBase.take(maxBaseLen).trim().trim('.').ifEmpty { DEFAULT_FILENAME_BASE }
        return "$trimmedBase$suffix"
    }

    fun isPathWithinAnyRoot(canonicalPath: String, blockedRoots: Collection<String>): Boolean {
        val normalizedTarget = canonicalPath.trimEnd('/')
        if (normalizedTarget.isEmpty()) return false
        for (rawRoot in blockedRoots) {
            val root = rawRoot.trimEnd('/')
            if (root.isEmpty()) continue
            if (normalizedTarget == root || normalizedTarget.startsWith("$root/")) {
                return true
            }
        }
        return false
    }

    fun isPrivateAppStoragePath(context: Context, rawPath: String): Boolean {
        val pkg = context.packageName
        val roots = collectPrivateRoots(context)
        val candidates = listOf(
            canonicalizePath(rawPath),
            collapseDotSegments(rawPath),
        )
        for (candidate in candidates) {
            val userMatch = DATA_USER_PKG_REGEX.matchEntire(candidate)
            if (userMatch != null && userMatch.groupValues[1] == pkg) {
                return true
            }
            if (isPathWithinAnyRoot(candidate, roots)) {
                return true
            }
        }
        return false
    }

    fun isInsideStagedDir(context: Context, rawPath: String): Boolean {
        val stagedRoot = canonicalizePath(File(context.cacheDir, STAGED_DIR_NAME).path)
        return isPathWithinAnyRoot(canonicalizePath(rawPath), listOf(stagedRoot))
    }

    fun needsReadStoragePermission(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT !in Build.VERSION_CODES.M..32) return false
        val appOwnedRoots = buildList {
            add(canonicalizePath(context.cacheDir.path))
            add(canonicalizePath(context.filesDir.path))
            context.externalCacheDir?.let { add(canonicalizePath(it.path)) }
            context.getExternalFilesDir(null)?.let { add(canonicalizePath(it.path)) }
        }
        if (isPathWithinAnyRoot(canonicalizePath(file.path), appOwnedRoots)) {
            return false
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) != PackageManager.PERMISSION_GRANTED
    }

    suspend fun resolveIncomingUri(
        context: Context,
        uri: Uri,
        intentMimeType: String?,
        allowInternalStaged: Boolean = false,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): OpenFileResult {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return OpenFileResult.UnsupportedType
        return when (scheme) {
            "file" -> resolveFileUri(context, uri, intentMimeType, allowInternalStaged)
            "content" -> resolveContentUri(context, uri, intentMimeType, ioDispatcher)
            else -> OpenFileResult.UnsupportedType
        }
    }

    private fun resolveFileUri(
        context: Context,
        uri: Uri,
        intentMimeType: String?,
        allowInternalStaged: Boolean,
    ): OpenFileResult {
        val rawPath = uri.path ?: return OpenFileResult.FileNotFound
        if (rawPath.isBlank() || rawPath.contains('\u0000') || rawPath.contains('\r') || rawPath.contains('\n')) {
            return OpenFileResult.FileNotFound
        }
        if (!(allowInternalStaged && isInsideStagedDir(context, rawPath)) &&
            isPrivateAppStoragePath(context, rawPath)
        ) {
            return OpenFileResult.BlockedPrivateStorage
        }
        val normalizedIntentMime = normalizeMimeType(intentMimeType)
        if (!isSupportedFile(normalizedIntentMime, rawPath)) {
            return OpenFileResult.UnsupportedType
        }
        val file = File(rawPath)
        if (needsReadStoragePermission(context, file)) {
            return OpenFileResult.NeedsReadPermission(file, normalizedIntentMime)
        }
        if (!file.isFile || !file.canRead()) {
            return OpenFileResult.FileNotFound
        }
        val resolvedMime = normalizedIntentMime ?: mimeForExtension(extractExtension(file.name))
        return OpenFileResult.Ready(
            fileUri = Uri.fromFile(file).toString(),
            displayName = file.name,
            mimeType = resolvedMime,
            stagedDir = null,
        )
    }

    private suspend fun resolveContentUri(
        context: Context,
        uri: Uri,
        intentMimeType: String?,
        ioDispatcher: CoroutineDispatcher,
    ): OpenFileResult = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        val resolverMime = runCatching { normalizeMimeType(resolver.getType(uri)) }.getOrNull()
        val normalizedIntentMime = normalizeMimeType(intentMimeType)

        var displayName: String? = null
        var reportedSize = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (reportedSize > MAX_STAGED_FILE_BYTES) {
            return@withContext OpenFileResult.TooLarge
        }

        val nameCandidate = displayName ?: uri.lastPathSegment
        val effectiveMime = resolverMime
            ?: normalizedIntentMime
            ?: mimeForExtension(extractExtension(nameCandidate))

        if (!isSupportedFile(effectiveMime, nameCandidate)) {
            return@withContext OpenFileResult.UnsupportedType
        }

        val input = try {
            resolver.openInputStream(uri)
        } catch (_: FileNotFoundException) {
            return@withContext OpenFileResult.FileNotFound
        } catch (_: SecurityException) {
            return@withContext OpenFileResult.FileNotFound
        } catch (_: Throwable) {
            return@withContext OpenFileResult.Failed
        } ?: return@withContext OpenFileResult.FileNotFound

        input.use { stream ->
            stageStreamInternal(
                cacheDir = context.cacheDir,
                input = stream,
                rawFilename = nameCandidate,
                mimeType = effectiveMime,
                maxBytes = MAX_STAGED_FILE_BYTES,
            )
        }
    }

    suspend fun stageStream(
        context: Context,
        input: InputStream,
        rawFilename: String?,
        mimeType: String?,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        maxBytes: Long = MAX_STAGED_FILE_BYTES,
    ): OpenFileResult = withContext(ioDispatcher) {
        input.use { stream ->
            stageStreamInternal(
                cacheDir = context.cacheDir,
                input = stream,
                rawFilename = rawFilename,
                mimeType = mimeType,
                maxBytes = maxBytes,
            )
        }
    }

    private fun stageStreamInternal(
        cacheDir: File,
        input: InputStream,
        rawFilename: String?,
        mimeType: String?,
        maxBytes: Long,
    ): OpenFileResult {
        val normalizedMime = normalizeMimeType(mimeType)
        val safeName = sanitizeFilename(rawFilename, normalizedMime)
        val rootDir = File(cacheDir, STAGED_DIR_NAME)
        val stagedDir = File(rootDir, UUID.randomUUID().toString())
        if (!stagedDir.exists() && !stagedDir.mkdirs()) {
            return OpenFileResult.Failed
        }
        val destFile = File(stagedDir, safeName)
        return try {
            var totalRead = 0L
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            FileOutputStream(destFile).use { out ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    totalRead += read
                    if (totalRead > maxBytes) {
                        stagedDir.deleteRecursively()
                        return OpenFileResult.TooLarge
                    }
                    out.write(buffer, 0, read)
                }
                out.flush()
            }
            if (totalRead <= 0L) {
                stagedDir.deleteRecursively()
                return OpenFileResult.FileNotFound
            }
            OpenFileResult.Ready(
                fileUri = Uri.fromFile(destFile).toString(),
                displayName = safeName,
                mimeType = normalizedMime ?: mimeForExtension(extractExtension(safeName)),
                stagedDir = stagedDir,
            )
        } catch (_: IOException) {
            stagedDir.deleteRecursively()
            OpenFileResult.Failed
        } catch (_: Throwable) {
            stagedDir.deleteRecursively()
            OpenFileResult.Failed
        }
    }

    fun isProtectedShaderCachePath(file: File): Boolean {
        val paths = listOf(
            collapseDotSegments(file.path),
            canonicalizePath(file.path),
        )
        return paths.any { path ->
            path.split('/').any { segment ->
                segment.isNotEmpty() && segment.lowercase(Locale.ROOT) in PROTECTED_CACHE_SUBDIRS
            }
        }
    }

    fun cleanupStaleFiles(cacheDir: File, maxAgeMs: Long = DEFAULT_STALE_AGE_MS, nowMs: Long = System.currentTimeMillis()) {
        val rootDir = File(cacheDir, STAGED_DIR_NAME)
        if (!rootDir.exists() || !rootDir.isDirectory) return
        val cutoff = nowMs - maxAgeMs
        rootDir.listFiles()?.forEach { child ->
            if (!isProtectedShaderCachePath(child) && child.lastModified() <= cutoff) {
                runCatching { child.deleteRecursively() }
            }
        }
    }

    fun cleanupStagedFileForUrl(cacheDir: File, url: String?) {
        if (url.isNullOrBlank()) return
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return
        if (!parsed.scheme.equals("file", ignoreCase = true)) return
        val path = parsed.path ?: return
        val rootCanonical = canonicalizePath(File(cacheDir, STAGED_DIR_NAME).path)
        val fileCanonical = canonicalizePath(path)
        if (!isPathWithinAnyRoot(fileCanonical, listOf(rootCanonical))) return
        if (isProtectedShaderCachePath(File(fileCanonical))) return
        val parentDir = File(fileCanonical).parentFile ?: return
        val parentCanonical = canonicalizePath(parentDir.path)
        if (isProtectedShaderCachePath(parentDir)) return
        if (parentCanonical != rootCanonical && isPathWithinAnyRoot(parentCanonical, listOf(rootCanonical))) {
            runCatching { parentDir.deleteRecursively() }
        }
    }

    fun friendlyDisplayName(cacheDir: File, url: String): String? {
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        if (!parsed.scheme.equals("file", ignoreCase = true)) return null
        val path = parsed.path ?: return null
        val name = File(path).name.takeIf { it.isNotBlank() } ?: return null
        val stagedRoot = canonicalizePath(File(cacheDir, STAGED_DIR_NAME).path)
        return if (isPathWithinAnyRoot(canonicalizePath(path), listOf(stagedRoot))) {
            name
        } else {
            name
        }
    }

    // Explicit /data/data and /data/user/0 paths supplement Context storage getters as a security denylist.
    @SuppressLint("SdCardPath")
    private fun collectPrivateRoots(context: Context): List<String> {
        val pkg = context.packageName
        val candidates = mutableListOf<String>()
        context.applicationInfo?.dataDir?.let { candidates.add(it) }
        candidates.add(context.filesDir.path)
        candidates.add(context.cacheDir.path)
        context.noBackupFilesDir?.let { candidates.add(it.path) }
        context.getDatabasePath("corsac.db").parentFile?.let { candidates.add(it.path) }
        candidates.add("/data/data/$pkg")
        candidates.add("/data/user/0/$pkg")
        return candidates.flatMap { listOf(it.trimEnd('/'), canonicalizePath(it)) }.distinct()
    }

    private fun collapseDotSegments(rawPath: String): String {
        val parts = rawPath.replace('\\', '/').split('/')
        val stack = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "", "." -> continue
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
    }

    private fun canonicalizePath(rawPath: String): String {
        val lexical = collapseDotSegments(rawPath)
        return runCatching { collapseDotSegments(File(lexical).canonicalPath) }
            .getOrElse { lexical }
    }
}
