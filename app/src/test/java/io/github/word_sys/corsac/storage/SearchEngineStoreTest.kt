// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SearchEngineStoreTest {
    private lateinit var store: SearchEngineStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("corsac_search_engines", 0).edit().clear().commit()
        store = SearchEngineStore(context)
    }

    @Test
    fun defaultsToDuckDuckGoAndBundlesFourEngines() {
        val all = store.getAllEngines()
        assertEquals(4, all.size)
        assertEquals(
            listOf("duckduckgo", "google", "startpage", "wikipedia"),
            all.map { it.id },
        )
        assertEquals("duckduckgo", store.getActiveEngine().id)
    }

    @Test
    fun buildsEncodedSearchAndSuggestionUrls() {
        val ddg = store.getActiveEngine()
        assertEquals("https://duckduckgo.com/?q=corsac+fox", ddg.buildSearchUrl("corsac fox"))
        assertEquals(
            "https://duckduckgo.com/ac/?q=corsac+fox&type=list",
            ddg.buildSuggestionUrl("corsac fox"),
        )
    }

    @Test
    fun persistsActiveEngineSelectionAndRejectsUnknownId() {
        assertTrue(store.setActiveEngine("wikipedia"))
        assertFalse(store.setActiveEngine("nonexistent"))

        val reloaded = SearchEngineStore(RuntimeEnvironment.getApplication())
        assertEquals("wikipedia", reloaded.getActiveEngine().id)
    }

    @Test
    fun validatesCustomTemplatesStrictly() {
        assertNull(store.addCustomEngine("MissingPlaceholder", "https://example.com/?q=test"))
        assertNull(store.addCustomEngine("BadScheme", "javascript:alert('%s')"))
        assertNull(store.addCustomEngine("   ", "https://example.com/?q=%s"))
        assertNull(
            store.addCustomEngine(
                "BadSuggest",
                "https://example.com/?q=%s",
                "ftp://example.com/?q=%s",
            ),
        )
        assertTrue(store.getCustomEngines().isEmpty())
    }

    @Test
    fun supportsCustomEngineCrudAndFallbackOnDelete() {
        val added = store.addCustomEngine(
            name = "MySearch",
            searchUrlTemplate = "https://search.example.org/?q=%s",
            suggestionUrlTemplate = "https://search.example.org/suggest?q=%s",
        )
        assertNotNull(added)
        assertTrue(added!!.isCustom)

        val reloaded = SearchEngineStore(RuntimeEnvironment.getApplication())
        assertEquals(5, reloaded.getAllEngines().size)
        assertTrue(reloaded.setActiveEngine(added.id))
        assertEquals("MySearch", reloaded.getActiveEngine().name)

        val updated = reloaded.updateCustomEngine(
            id = added.id,
            name = "MySearch Pro",
            searchUrlTemplate = "https://pro.example.org/?query=%s",
            suggestionUrlTemplate = null,
        )
        assertNotNull(updated)
        assertEquals("MySearch Pro", reloaded.getActiveEngine().name)
        assertNull(reloaded.getActiveEngine().suggestionUrlTemplate)

        assertFalse(reloaded.removeCustomEngine("google"))
        assertTrue(reloaded.removeCustomEngine(added.id))
        assertEquals("duckduckgo", reloaded.getActiveEngine().id)
        assertTrue(reloaded.getCustomEngines().isEmpty())
    }

    @Test
    fun keepsCustomEngineCacheCoherentAcrossInstances() {
        val context = RuntimeEnvironment.getApplication()
        val other = SearchEngineStore(context)
        assertEquals(0, store.getCustomEngines().size)

        val added = other.addCustomEngine("Second", "https://second.example.org/?q=%s")
        assertNotNull(added)
        assertEquals(listOf(added!!.id), store.getCustomEngines().map { it.id })

        assertTrue(other.removeCustomEngine(added.id))
        assertTrue(store.getCustomEngines().isEmpty())
    }
}
