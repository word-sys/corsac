// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.net.Uri
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

object BookmarkHtmlCodec {
    private const val MAX_NESTING_DEPTH = 64
    private const val JSON_FORMAT = "corsac-bookmarks"
    private const val JSON_VERSION = 1

    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val BLOCKED_SCHEMES = setOf(
        "javascript",
        "data",
        "vbscript",
        "file",
        "content",
        "about",
        "resource",
        "blob",
    )

    private val TAG_TOKEN_REGEX = Regex(
        """<\s*(/?)\s*([a-zA-Z][a-zA-Z0-9]*)\b([^>]*)>""",
        setOf(RegexOption.DOT_MATCHES_ALL),
    )
    private val ATTR_REGEX = Regex(
        """([a-zA-Z_:][a-zA-Z0-9_.:-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
    )
    private val NUMERIC_ENTITY_REGEX = Regex("""&#(x[0-9a-fA-F]+|[0-9]+);""")

    sealed class BookmarkNode {
        data class Folder(
            val title: String,
            val addedAtMs: Long,
            val updatedAtMs: Long,
            val children: List<BookmarkNode>,
        ) : BookmarkNode()

        data class Item(
            val title: String,
            val url: String,
            val addedAtMs: Long,
            val updatedAtMs: Long,
        ) : BookmarkNode()
    }

    fun isSafeBookmarkUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.contains('\u0000') || trimmed.contains('\r') || trimmed.contains('\n')) {
            return false
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme in BLOCKED_SCHEMES || scheme !in ALLOWED_SCHEMES) return false
        return !parsed.host.isNullOrBlank()
    }

    fun buildTree(
        entities: List<BookmarkEntity>,
        rootFolderId: Long = BookmarkEntity.ROOT_FOLDER_ID,
    ): BookmarkNode.Folder {
        val byParent = entities.groupBy { it.parentId }
        val byId = entities.associateBy { it.id }
        val rootEntity = byId[rootFolderId]
        val visited = HashSet<Long>()
        val children = buildChildren(rootFolderId, byParent, visited, depth = 0)
        val now = System.currentTimeMillis()
        return BookmarkNode.Folder(
            title = rootEntity?.title ?: BookmarkEntity.ROOT_FOLDER_TITLE,
            addedAtMs = rootEntity?.createdAt ?: now,
            updatedAtMs = rootEntity?.updatedAt ?: now,
            children = children,
        )
    }

    private fun buildChildren(
        parentId: Long,
        byParent: Map<Long, List<BookmarkEntity>>,
        visited: MutableSet<Long>,
        depth: Int,
    ): List<BookmarkNode> {
        if (depth >= MAX_NESTING_DEPTH || !visited.add(parentId)) return emptyList()
        val raw = byParent[parentId].orEmpty().sortedWith(
            compareBy<BookmarkEntity>({ !it.isFolder }, { it.position }, { it.createdAt }, { it.id }),
        )
        val out = ArrayList<BookmarkNode>(raw.size)
        for (entity in raw) {
            if (entity.isFolder) {
                val children = buildChildren(entity.id, byParent, visited, depth + 1)
                out.add(
                    BookmarkNode.Folder(
                        title = entity.title,
                        addedAtMs = entity.createdAt,
                        updatedAtMs = entity.updatedAt,
                        children = children,
                    ),
                )
            } else {
                val url = entity.url.orEmpty()
                if (isSafeBookmarkUrl(url)) {
                    out.add(
                        BookmarkNode.Item(
                            title = entity.title.ifBlank { url },
                            url = url,
                            addedAtMs = entity.createdAt,
                            updatedAtMs = entity.updatedAt,
                        ),
                    )
                }
            }
        }
        return out
    }

    suspend fun importIntoRepository(
        nodes: List<BookmarkNode>,
        repository: BookmarkRepository,
        targetParentId: Long = BookmarkEntity.ROOT_FOLDER_ID,
    ): Int = importNodesRecursive(nodes, repository, targetParentId, depth = 0)

    private suspend fun importNodesRecursive(
        nodes: List<BookmarkNode>,
        repository: BookmarkRepository,
        parentId: Long,
        depth: Int,
    ): Int {
        if (depth >= MAX_NESTING_DEPTH) return 0
        var count = 0
        for (node in nodes) {
            when (node) {
                is BookmarkNode.Folder -> {
                    val folder = repository.createFolder(title = node.title, parentId = parentId)
                    count += 1
                    count += importNodesRecursive(node.children, repository, folder.id, depth + 1)
                }
                is BookmarkNode.Item -> {
                    if (isSafeBookmarkUrl(node.url)) {
                        repository.addBookmark(
                            title = node.title.ifBlank { node.url },
                            url = node.url.trim(),
                            parentId = parentId,
                        )
                        count += 1
                    }
                }
            }
        }
        return count
    }

    fun exportHtml(entities: List<BookmarkEntity>): String = exportHtmlTree(buildTree(entities))

    fun exportHtmlTree(root: BookmarkNode.Folder): String {
        val sb = StringBuilder(1024)
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        sb.append("<!-- This is an automatically generated file.\n")
        sb.append("     It will be read and overwritten.\n")
        sb.append("     DO NOT EDIT! -->\n")
        sb.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        sb.append("<TITLE>").append(escapeHtml(root.title)).append("</TITLE>\n")
        sb.append("<H1>").append(escapeHtml(root.title)).append("</H1>\n")
        sb.append("<DL><p>\n")
        appendHtmlChildren(sb, root.children, indent = "    ", depth = 0)
        sb.append("</DL><p>\n")
        return sb.toString()
    }

    private fun appendHtmlChildren(
        sb: StringBuilder,
        children: List<BookmarkNode>,
        indent: String,
        depth: Int,
    ) {
        if (depth >= MAX_NESTING_DEPTH) return
        for (node in children) {
            when (node) {
                is BookmarkNode.Folder -> {
                    val addDate = (node.addedAtMs / 1000L).coerceAtLeast(0L)
                    val lastMod = (node.updatedAtMs / 1000L).coerceAtLeast(0L)
                    sb.append(indent)
                        .append("<DT><H3 ADD_DATE=\"").append(addDate)
                        .append("\" LAST_MODIFIED=\"").append(lastMod)
                        .append("\">")
                        .append(escapeHtml(node.title))
                        .append("</H3>\n")
                    sb.append(indent).append("<DL><p>\n")
                    appendHtmlChildren(sb, node.children, "$indent    ", depth + 1)
                    sb.append(indent).append("</DL><p>\n")
                }
                is BookmarkNode.Item -> {
                    if (!isSafeBookmarkUrl(node.url)) continue
                    val addDate = (node.addedAtMs / 1000L).coerceAtLeast(0L)
                    sb.append(indent)
                        .append("<DT><A HREF=\"").append(escapeHtml(node.url))
                        .append("\" ADD_DATE=\"").append(addDate)
                        .append("\">")
                        .append(escapeHtml(node.title.ifBlank { node.url }))
                        .append("</A>\n")
                }
            }
        }
    }

    fun parseHtml(
        html: String,
        defaultTimeMs: Long = System.currentTimeMillis(),
    ): List<BookmarkNode> {
        if (html.isBlank()) return emptyList()
        val rootChildren = mutableListOf<BookmarkNode>()
        val stack = ArrayDeque<FolderFrame>()
        stack.addLast(FolderFrame("Bookmarks", defaultTimeMs, defaultTimeMs, rootChildren))

        var pendingFolder: PendingFolder? = null
        var openFolderTitle: PendingFolder? = null
        var openFolderTitleStart = -1
        var openLink: PendingLink? = null
        var openLinkTitleStart = -1

        for (match in TAG_TOKEN_REGEX.findAll(html)) {
            val isClosing = match.groupValues[1] == "/"
            val tagName = match.groupValues[2].lowercase(Locale.ROOT)
            val attrText = match.groupValues[3]

            when {
                tagName == "h3" && !isClosing -> {
                    val attrs = parseAttributes(attrText)
                    val addMs = parseEpochSeconds(attrs["add_date"], defaultTimeMs)
                    val modMs = parseEpochSeconds(attrs["last_modified"], addMs)
                    openFolderTitle = PendingFolder(title = "", addedAtMs = addMs, updatedAtMs = modMs)
                    openFolderTitleStart = match.range.last + 1
                }
                tagName == "h3" && isClosing -> {
                    val pending = openFolderTitle
                    if (pending != null && openFolderTitleStart >= 0) {
                        val rawTitle = html.substring(openFolderTitleStart, match.range.first)
                        pendingFolder = pending.copy(
                            title = unescapeHtml(rawTitle).trim().ifEmpty { "Folder" },
                        )
                    }
                    openFolderTitle = null
                    openFolderTitleStart = -1
                }
                tagName == "dl" && !isClosing -> {
                    val pending = pendingFolder
                    pendingFolder = null
                    if (pending != null && stack.size <= MAX_NESTING_DEPTH) {
                        stack.addLast(
                            FolderFrame(
                                title = pending.title,
                                addedAtMs = pending.addedAtMs,
                                updatedAtMs = pending.updatedAtMs,
                                children = mutableListOf(),
                            ),
                        )
                    }
                }
                tagName == "dl" && isClosing -> {
                    if (stack.size > 1) {
                        val finished = stack.removeLast()
                        stack.last().children.add(
                            BookmarkNode.Folder(
                                title = finished.title,
                                addedAtMs = finished.addedAtMs,
                                updatedAtMs = finished.updatedAtMs,
                                children = finished.children,
                            ),
                        )
                    }
                    pendingFolder = null
                }
                tagName == "a" && !isClosing -> {
                    val attrs = parseAttributes(attrText)
                    val href = unescapeHtml(attrs["href"].orEmpty()).trim()
                    val addMs = parseEpochSeconds(attrs["add_date"], defaultTimeMs)
                    val modMs = parseEpochSeconds(attrs["last_modified"], addMs)
                    openLink = PendingLink(url = href, addedAtMs = addMs, updatedAtMs = modMs)
                    openLinkTitleStart = match.range.last + 1
                }
                tagName == "a" && isClosing -> {
                    val link = openLink
                    if (link != null && openLinkTitleStart >= 0 && isSafeBookmarkUrl(link.url)) {
                        val rawTitle = html.substring(openLinkTitleStart, match.range.first)
                        val title = unescapeHtml(rawTitle).trim().ifEmpty { link.url }
                        stack.last().children.add(
                            BookmarkNode.Item(
                                title = title,
                                url = link.url,
                                addedAtMs = link.addedAtMs,
                                updatedAtMs = link.updatedAtMs,
                            ),
                        )
                    }
                    openLink = null
                    openLinkTitleStart = -1
                }
            }
        }

        // Gracefully close any truncated nested folders so partial exports remain readable.
        while (stack.size > 1) {
            val finished = stack.removeLast()
            stack.last().children.add(
                BookmarkNode.Folder(
                    title = finished.title,
                    addedAtMs = finished.addedAtMs,
                    updatedAtMs = finished.updatedAtMs,
                    children = finished.children,
                ),
            )
        }
        return rootChildren
    }

    fun exportJson(
        entities: List<BookmarkEntity>,
        exportedAtMs: Long = System.currentTimeMillis(),
    ): String = exportJsonTree(buildTree(entities), exportedAtMs)

    fun exportJsonTree(
        root: BookmarkNode.Folder,
        exportedAtMs: Long = System.currentTimeMillis(),
    ): String {
        val doc = JSONObject()
        doc.put("format", JSON_FORMAT)
        doc.put("version", JSON_VERSION)
        doc.put("exportedAt", exportedAtMs)
        doc.put("root", encodeJsonFolder(root, depth = 0))
        return doc.toString(2)
    }

    private fun encodeJsonFolder(folder: BookmarkNode.Folder, depth: Int): JSONObject {
        val obj = JSONObject()
        obj.put("type", "folder")
        obj.put("title", folder.title)
        obj.put("addedAt", folder.addedAtMs)
        obj.put("updatedAt", folder.updatedAtMs)
        val arr = JSONArray()
        if (depth < MAX_NESTING_DEPTH) {
            for (child in folder.children) {
                when (child) {
                    is BookmarkNode.Folder -> arr.put(encodeJsonFolder(child, depth + 1))
                    is BookmarkNode.Item -> {
                        if (!isSafeBookmarkUrl(child.url)) continue
                        val item = JSONObject()
                        item.put("type", "bookmark")
                        item.put("title", child.title.ifBlank { child.url })
                        item.put("url", child.url)
                        item.put("addedAt", child.addedAtMs)
                        item.put("updatedAt", child.updatedAtMs)
                        arr.put(item)
                    }
                }
            }
        }
        obj.put("children", arr)
        return obj
    }

    fun parseJson(
        json: String,
        defaultTimeMs: Long = System.currentTimeMillis(),
    ): List<BookmarkNode> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val doc = JSONObject(json)
            val rootObj = doc.optJSONObject("root") ?: return@runCatching emptyList()
            val children = rootObj.optJSONArray("children") ?: return@runCatching emptyList()
            decodeJsonChildren(children, defaultTimeMs, depth = 0)
        }.getOrDefault(emptyList())
    }

    private fun decodeJsonChildren(
        array: JSONArray,
        defaultTimeMs: Long,
        depth: Int,
    ): List<BookmarkNode> {
        if (depth >= MAX_NESTING_DEPTH) return emptyList()
        val out = ArrayList<BookmarkNode>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val type = obj.optString("type").lowercase(Locale.ROOT)
            val addedAt = obj.optLong("addedAt", defaultTimeMs).takeIf { it > 0L } ?: defaultTimeMs
            val updatedAt = obj.optLong("updatedAt", addedAt).takeIf { it > 0L } ?: addedAt
            when (type) {
                "folder" -> {
                    val title = obj.optString("title").trim().ifEmpty { "Folder" }
                    val nested = obj.optJSONArray("children")
                        ?.let { decodeJsonChildren(it, defaultTimeMs, depth + 1) }
                        .orEmpty()
                    out.add(BookmarkNode.Folder(title, addedAt, updatedAt, nested))
                }
                "bookmark" -> {
                    val url = obj.optString("url").trim()
                    if (!isSafeBookmarkUrl(url)) continue
                    val title = obj.optString("title").trim().ifEmpty { url }
                    out.add(BookmarkNode.Item(title, url, addedAt, updatedAt))
                }
            }
        }
        return out
    }

    fun escapeHtml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun unescapeHtml(input: String): String {
        if (!input.contains('&')) return input
        val named = input
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        val withNumeric = NUMERIC_ENTITY_REGEX.replace(named) { match ->
            val raw = match.groupValues[1]
            val codePoint = if (raw.startsWith('x') || raw.startsWith('X')) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                match.value
            }
        }
        return withNumeric.replace("&amp;", "&")
    }

    private fun parseAttributes(attrText: String): Map<String, String> {
        if (attrText.isBlank()) return emptyMap()
        val attrs = HashMap<String, String>()
        for (match in ATTR_REGEX.findAll(attrText)) {
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            val value = match.groupValues[2]
                .ifEmpty { match.groupValues[3] }
                .ifEmpty { match.groupValues[4] }
            attrs[key] = value
        }
        return attrs
    }

    private fun parseEpochSeconds(raw: String?, fallbackMs: Long): Long {
        val seconds = raw?.trim()?.toLongOrNull() ?: return fallbackMs
        if (seconds <= 0L) return fallbackMs
        return if (seconds > 100_000_000_000L) seconds else seconds * 1000L
    }

    private data class PendingFolder(
        val title: String,
        val addedAtMs: Long,
        val updatedAtMs: Long,
    )

    private data class PendingLink(
        val url: String,
        val addedAtMs: Long,
        val updatedAtMs: Long,
    )

    private class FolderFrame(
        val title: String,
        val addedAtMs: Long,
        val updatedAtMs: Long,
        val children: MutableList<BookmarkNode>,
    )
}
