// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class BookmarkHtmlCodecTest {

    private lateinit var sourceDb: CorsacDatabase
    private lateinit var targetDb: CorsacDatabase
    private lateinit var sourceRepo: BookmarkRepository
    private lateinit var targetRepo: BookmarkRepository
    private var nowMs: Long = BASE_TIME_MS

    @Before
    fun setUp() {
        nowMs = BASE_TIME_MS
        val app = RuntimeEnvironment.getApplication()
        sourceDb = CorsacDatabase.createInMemory(app)
        targetDb = CorsacDatabase.createInMemory(app)
        sourceRepo = BookmarkRepository(sourceDb.bookmarkDao(), clock = { nowMs })
        targetRepo = BookmarkRepository(targetDb.bookmarkDao(), clock = { nowMs })
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun htmlExportAndImportRoundTripPreservesUnicodeAndNestedSubfolders() = runBlocking {
        seedRichTree(sourceRepo)
        val html = BookmarkHtmlCodec.exportHtml(sourceRepo.listAll())

        assertTrue(html.startsWith("<!DOCTYPE NETSCAPE-Bookmark-file-1>"))
        assertTrue(html.contains("&amp;"))
        assertTrue(html.contains("&lt;Tag&gt;"))

        val parsed = BookmarkHtmlCodec.parseHtml(html, defaultTimeMs = BASE_TIME_MS)
        val importedCount = BookmarkHtmlCodec.importIntoRepository(parsed, targetRepo)
        assertEquals(6, importedCount)

        val expectedTree = BookmarkHtmlCodec.buildTree(sourceRepo.listAll())
        val actualTree = BookmarkHtmlCodec.buildTree(targetRepo.listAll())
        assertTreeStructureEquals(expectedTree.children, actualTree.children)
    }

    @Test
    fun jsonExportAndImportRoundTripIsLossless() = runBlocking {
        seedRichTree(sourceRepo)
        val json = BookmarkHtmlCodec.exportJson(sourceRepo.listAll(), exportedAtMs = BASE_TIME_MS)

        val parsed = BookmarkHtmlCodec.parseJson(json, defaultTimeMs = 1L)
        assertEquals(2, parsed.size)
        val firstFolder = parsed[0] as BookmarkHtmlCodec.BookmarkNode.Folder
        assertEquals(BASE_TIME_MS, firstFolder.addedAtMs)
        assertEquals(BASE_TIME_MS, firstFolder.updatedAtMs)

        val importedCount = BookmarkHtmlCodec.importIntoRepository(parsed, targetRepo)
        assertEquals(6, importedCount)

        val expectedTree = BookmarkHtmlCodec.buildTree(sourceRepo.listAll())
        val actualTree = BookmarkHtmlCodec.buildTree(targetRepo.listAll())
        assertTreeStructureEquals(expectedTree.children, actualTree.children)
    }

    @Test
    fun parseHtmlAndJsonRejectUnsafeSchemesAndMalformedInputs() {
        val html = """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <DL><p>
                <DT><H3>Mixed</H3>
                <DL><p>
                    <DT><A HREF="https://safe.example/">Safe</A>
                    <DT><A HREF="javascript:alert(1)">Bad JS</A>
                    <DT><A HREF="data:text/html,&lt;script&gt;">Bad Data</A>
                    <DT><A HREF="file:///etc/passwd">Bad File</A>
                    <DT><A HREF="about:config">Bad About</A>
        """.trimIndent()
        val parsedHtml = BookmarkHtmlCodec.parseHtml(html, defaultTimeMs = BASE_TIME_MS)
        assertEquals(1, parsedHtml.size)
        val folder = parsedHtml[0] as BookmarkHtmlCodec.BookmarkNode.Folder
        assertEquals("Mixed", folder.title)
        assertEquals(1, folder.children.size)
        assertEquals("https://safe.example/", (folder.children[0] as BookmarkHtmlCodec.BookmarkNode.Item).url)

        val json = """
            {
              "format": "corsac-bookmarks",
              "version": 1,
              "root": {
                "type": "folder",
                "title": "Bookmarks",
                "children": [
                  {"type": "bookmark", "title": "OK", "url": "https://ok.example/"},
                  {"type": "bookmark", "title": "JS", "url": "javascript:void(0)"},
                  {"type": "bookmark", "title": "Data", "url": "data:text/plain,bad"},
                  {"type": "bookmark", "title": "File", "url": "file:///tmp/a"},
                  {"type": "bookmark", "title": "About", "url": "about:home"}
                ]
              }
            }
        """.trimIndent()
        val parsedJson = BookmarkHtmlCodec.parseJson(json, defaultTimeMs = BASE_TIME_MS)
        assertEquals(1, parsedJson.size)
        assertEquals("https://ok.example/", (parsedJson[0] as BookmarkHtmlCodec.BookmarkNode.Item).url)

        assertTrue(BookmarkHtmlCodec.parseJson("{not valid json").isEmpty())
        assertTrue(BookmarkHtmlCodec.parseJson("").isEmpty())
        assertTrue(BookmarkHtmlCodec.parseHtml("   ").isEmpty())
    }

    @Test
    fun unescapeHtmlHandlesNamedDecimalHexAndInvalidEntities() {
        val raw = "A &amp; B &lt;C&gt; &quot;D&quot; &#39;E&#39; &apos;F&apos; &#65; &#x1F98A; &#99999999;"
        assertEquals("A & B <C> \"D\" 'E' 'F' A \uD83E\uDD8A &#99999999;", BookmarkHtmlCodec.unescapeHtml(raw))
    }

    private suspend fun seedRichTree(repo: BookmarkRepository) {
        val root = repo.ensureRootFolder()
        val refs = repo.createFolder("Café — Références", root.id)
        val jp = repo.createFolder("日本語", refs.id)
        repo.addBookmark(
            title = "R&D <Tag> \"One\" 'Two'",
            url = "https://example.com/search?a=1&b=2",
            parentId = refs.id,
        )
        repo.addBookmark(
            title = "Ελληνικά",
            url = "https://el.example.org/wiki",
            parentId = jp.id,
        )
        val reading = repo.createFolder("Reading", root.id)
        repo.addBookmark(
            title = "Top Item",
            url = "http://reading.example/item",
            parentId = reading.id,
        )
    }

    private fun assertTreeStructureEquals(
        expected: List<BookmarkHtmlCodec.BookmarkNode>,
        actual: List<BookmarkHtmlCodec.BookmarkNode>,
    ) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            when {
                e is BookmarkHtmlCodec.BookmarkNode.Folder &&
                    a is BookmarkHtmlCodec.BookmarkNode.Folder -> {
                    assertEquals(e.title, a.title)
                    assertTreeStructureEquals(e.children, a.children)
                }
                e is BookmarkHtmlCodec.BookmarkNode.Item &&
                    a is BookmarkHtmlCodec.BookmarkNode.Item -> {
                    assertEquals(e.title, a.title)
                    assertEquals(e.url, a.url)
                }
                else -> throw AssertionError("Mismatched node types at index $i: $e vs $a")
            }
        }
    }

    companion object {
        private const val BASE_TIME_MS = 1_760_000_000_000L
    }
}
