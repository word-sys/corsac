// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.awesome

import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.room.Room
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.TestStateResetRule
import io.github.word_sys.corsac.databinding.ViewAwesomeScreenBinding
import io.github.word_sys.corsac.storage.BookmarkRepository
import io.github.word_sys.corsac.storage.CorsacDatabase
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.storage.HistoryRepository
import io.github.word_sys.corsac.storage.SearchEngineStore
import io.github.word_sys.corsac.storage.entity.BookmarkEntity
import io.github.word_sys.corsac.storage.entity.HistoryEntity
import io.github.word_sys.corsac.tabs.TabStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class AwesomeAutocompleteAndQuickActionsTest {
    @get:Rule
    val stateResetRule = TestStateResetRule()

    private lateinit var context: Context
    private lateinit var db: CorsacDatabase
    private lateinit var historyRepo: HistoryRepository
    private lateinit var bookmarkRepo: BookmarkRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        historyRepo = HistoryRepository(db.historyDao(), Dispatchers.Unconfined)
        bookmarkRepo = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun resolveInlineAutocompleteMatchesDomainSchemeWwwAndPathPrefixes() {
        val history = listOf(
            HistoryEntity(
                id = 1,
                url = "https://www.github.com/word-sys/corsac",
                title = "Corsac",
                visitCount = 5,
                lastVisitedAt = 10_000L,
                frecencyScore = 250.0,
            ),
        )

        val bare = AwesomeScreenController.resolveInlineAutocomplete("git", emptyList(), history)
        assertNotNull(bare)
        assertEquals("github.com", bare!!.completedText)
        assertEquals("hub.com", bare.completionSuffix)
        assertEquals("https://www.github.com/", bare.targetUrl)

        val mixedCase = AwesomeScreenController.resolveInlineAutocomplete("Git", emptyList(), history)
        assertNotNull(mixedCase)
        assertEquals("Github.com", mixedCase!!.completedText)
        assertTrue(mixedCase.completedText.startsWith("Git"))

        val withScheme = AwesomeScreenController.resolveInlineAutocomplete("https://git", emptyList(), history)
        assertNotNull(withScheme)
        assertEquals("https://github.com/", withScheme!!.completedText)

        val withWww = AwesomeScreenController.resolveInlineAutocomplete("www.git", emptyList(), history)
        assertNotNull(withWww)
        assertEquals("www.github.com", withWww!!.completedText)

        val withPath = AwesomeScreenController.resolveInlineAutocomplete("github.com/wo", emptyList(), history)
        assertNotNull(withPath)
        assertEquals("github.com/word-sys/corsac", withPath!!.completedText)
        assertEquals("https://www.github.com/word-sys/corsac", withPath.targetUrl)

        assertNull(AwesomeScreenController.resolveInlineAutocomplete("git hub", emptyList(), history))
        assertNull(AwesomeScreenController.resolveInlineAutocomplete("about:ho", emptyList(), history))
        assertNull(AwesomeScreenController.resolveInlineAutocomplete("git?q=1", emptyList(), history))
        assertFalse(AwesomeScreenController.isEligibleForInlineAutocomplete("two words"))
    }

    @Test
    fun resolveInlineAutocompleteOrdersByHistoryFrecencyAndBookmarkBoost() {
        val lowHistory = HistoryEntity(
            id = 1,
            url = "https://alpha-low.example/",
            title = "Low",
            visitCount = 1,
            lastVisitedAt = 1_000L,
            frecencyScore = 80.0,
        )
        val midHistory = HistoryEntity(
            id = 2,
            url = "https://alpha-mid.example/",
            title = "Mid",
            visitCount = 3,
            lastVisitedAt = 5_000L,
            frecencyScore = 150.0,
        )
        val topHistory = HistoryEntity(
            id = 3,
            url = "https://alpha-top.example/",
            title = "Top",
            visitCount = 10,
            lastVisitedAt = 9_000L,
            frecencyScore = 320.0,
        )
        val bookmark = BookmarkEntity(
            id = 10,
            parentId = BookmarkEntity.ROOT_FOLDER_ID,
            isFolder = false,
            title = "Bookmark",
            url = "https://alpha-bm.example/",
            position = 0,
            createdAt = 1_000L,
            updatedAt = 2_000L,
        )

        val histOnly = AwesomeScreenController.resolveInlineAutocomplete(
            "alpha",
            emptyList(),
            listOf(lowHistory, midHistory),
        )
        assertEquals("alpha-mid.example", histOnly?.completedText)

        val bmBeatsStaleHistory = AwesomeScreenController.resolveInlineAutocomplete(
            "alpha",
            listOf(bookmark),
            listOf(lowHistory, midHistory),
        )
        assertEquals("alpha-bm.example", bmBeatsStaleHistory?.completedText)

        val highFrecencyBeatsUnvisitedBookmark = AwesomeScreenController.resolveInlineAutocomplete(
            "alpha",
            listOf(bookmark),
            listOf(lowHistory, topHistory),
        )
        assertEquals("alpha-top.example", highFrecencyBeatsUnvisitedBookmark?.completedText)
    }

    @Test
    fun resolveInlineAutocompleteEnforcesPrivateModeIsolation() {
        val secretHistory = listOf(
            HistoryEntity(
                id = 1,
                url = "https://secretnews.org/",
                title = "Secret",
                visitCount = 15,
                lastVisitedAt = 10_000L,
                frecencyScore = 400.0,
            ),
        )
        val publicBookmark = listOf(
            BookmarkEntity(
                id = 2,
                parentId = BookmarkEntity.ROOT_FOLDER_ID,
                isFolder = false,
                title = "Docs",
                url = "https://developer.mozilla.org/",
                position = 0,
                createdAt = 1_000L,
                updatedAt = 1_000L,
            ),
        )

        assertNull(
            AwesomeScreenController.resolveInlineAutocomplete(
                "sec",
                emptyList(),
                secretHistory,
                isPrivate = true,
            ),
        )
        val bmResult = AwesomeScreenController.resolveInlineAutocomplete(
            "dev",
            publicBookmark,
            secretHistory,
            isPrivate = true,
        )
        assertEquals("developer.mozilla.org", bmResult?.completedText)
    }

    @Test
    fun repositoriesSearchDomainPrefixStrictlyMatchesHostPrefixesOnly() = runBlocking {
        historyRepo.recordVisit("https://github.com/word-sys/corsac", "Corsac")
        historyRepo.recordVisit("https://www.gitlab.com/explore", "GitLab")
        historyRepo.recordVisit("https://search.example/?q=github", "Search")
        bookmarkRepo.addBookmark("GitHub", "https://github.com/")
        bookmarkRepo.addBookmark("Search", "https://search.example/?q=gitlab")

        val histMatches = historyRepo.searchDomainPrefix("git", limit = 8)
        assertEquals(2, histMatches.size)
        assertTrue(histMatches.none { it.url.contains("search.example") })

        val bmMatches = bookmarkRepo.searchDomainPrefix("git", limit = 8)
        assertEquals(1, bmMatches.size)
        assertEquals("https://github.com/", bmMatches.first().url)
    }

    @Test
    fun currentPageQuickActionBarShowsOnWebUrlHidesOnHomeAndHandlesCopyShareEdit() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.setup()
        try {
            CorsacPreferences(activity).stripTrackingOnShareEnabled = true
            val binding = ViewAwesomeScreenBinding.inflate(LayoutInflater.from(activity))
            activity.setContentView(binding.root)
            val sharedCalls = mutableListOf<Pair<String?, String>>()
            val awesome = AwesomeScreenController(
                binding = binding,
                onNavigate = {},
                onShareCurrentUrl = { title, url -> sharedCalls.add(title to url) },
            )

            awesome.show("about:home")
            assertEquals(View.GONE, binding.awesomeCurrentPageBar.visibility)
            awesome.dismiss(animate = false)

            val trackedUrl = "https://example.com/post?utm_source=x&id=7"
            awesome.show(trackedUrl, currentTitle = "Post")
            assertEquals(View.VISIBLE, binding.awesomeCurrentPageBar.visibility)
            assertEquals("Post", binding.awesomeCurrentPageTitle.text.toString())
            assertEquals(trackedUrl, binding.awesomeCurrentPageUrl.text.toString())

            binding.awesomeBtnCopyUrl.performClick()
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertEquals(
                "https://example.com/post?id=7",
                clipboard.primaryClip?.getItemAt(0)?.text?.toString(),
            )
            assertFalse(awesome.isShowing)

            awesome.show(trackedUrl, currentTitle = "Post")
            binding.awesomeBtnShareUrl.performClick()
            assertEquals(listOf<Pair<String?, String>>("Post" to trackedUrl), sharedCalls)
            assertFalse(awesome.isShowing)

            awesome.show(trackedUrl, currentTitle = "Post")
            binding.awesomeBtnEditUrl.performClick()
            assertEquals(View.GONE, binding.awesomeCurrentPageBar.visibility)
            assertEquals(trackedUrl, binding.awesomeUrlInput.text?.toString())
            assertEquals(trackedUrl.length, binding.awesomeUrlInput.selectionStart)
            assertEquals(trackedUrl.length, binding.awesomeUrlInput.selectionEnd)
            assertTrue(awesome.isShowing)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun liveQueryInlineAutocompleteSelectsSuffixAndRespectsBackspaceAndPrivateMode() = runBlocking {
        historyRepo.recordVisit("https://github.com/word-sys/corsac", "Corsac")
        historyRepo.recordVisit("https://secretnews.org/latest", "Secret News")

        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply {
            setTheme(R.style.Theme_Corsac)
        }
        controller.setup()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            val binding = ViewAwesomeScreenBinding.inflate(LayoutInflater.from(activity))
            activity.setContentView(binding.root)
            val engineStore = SearchEngineStore(activity)
            val adapter = AwesomeAdapter(
                onNavigateUrl = {},
                onSwitchToTab = {},
                onSearchQuery = {},
                onInsertSuggestion = {},
            )
            var isPrivate = false
            val awesome = AwesomeScreenController(
                binding = binding,
                searchTemplateProvider = { engineStore.getActiveEngine().searchUrlTemplate },
                onNavigate = {},
            )
            awesome.connectLiveQueries(
                AwesomeScreenController.LiveQuerySources(
                    scope = scope,
                    adapter = adapter,
                    tabStore = TabStore(),
                    bookmarkRepository = bookmarkRepo,
                    historyRepository = historyRepo,
                    searchEngineProvider = { engineStore.getActiveEngine() },
                    searchSuggestionClient = SearchSuggestionClient(),
                    isPrivateProvider = { isPrivate },
                    suggestionsEnabledProvider = { false },
                    ioDispatcher = Dispatchers.Unconfined,
                    mainDispatcher = Dispatchers.Main.immediate,
                ),
            )

            awesome.show("about:home")
            binding.awesomeUrlInput.setText("git")
            binding.awesomeUrlInput.setSelection(3)
            TestStateResetRule.waitForMainLooperCondition(timeoutMs = 2_000L) {
                binding.awesomeUrlInput.text?.toString() == "github.com"
            }
            assertEquals("github.com", binding.awesomeUrlInput.text?.toString())
            assertEquals(3, binding.awesomeUrlInput.selectionStart)
            assertEquals(10, binding.awesomeUrlInput.selectionEnd)

            // Deleting back to "gi" should not re-trigger inline autocomplete immediately.
            binding.awesomeUrlInput.text?.delete(2, 10)
            waitForDebounce()
            assertEquals("gi", binding.awesomeUrlInput.text?.toString())

            // Private mode must not autocomplete history-only domains.
            isPrivate = true
            binding.awesomeUrlInput.setText("sec")
            binding.awesomeUrlInput.setSelection(3)
            waitForDebounce()
            assertEquals("sec", binding.awesomeUrlInput.text?.toString())
            assertEquals(2, historyRepo.listRecent(10).size)
        } finally {
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }

    private fun waitForDebounce() {
        Thread.sleep(220L)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }
}
