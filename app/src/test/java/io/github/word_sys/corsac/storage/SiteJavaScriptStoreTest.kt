// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import androidx.room.Room
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class SiteJavaScriptStoreTest {
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository
    private lateinit var store: SiteJavaScriptStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        val directExecutor = Executor { it.run() }
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
        repo = SitePermissionRepository(db.sitePermissionDao(), ioDispatcher = Dispatchers.Unconfined)
        store = SiteJavaScriptStore(repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun normalModePersistsBlockResetsOnAllowAndPreloads(): Unit = runBlocking {
        assertTrue(store.isJavascriptAllowed("https://example.com/page", isPrivate = false))

        assertEquals(
            "https://example.com",
            store.setJavascriptAllowed("https://example.com/page", allowed = false, isPrivate = false),
        )
        assertFalse(store.isJavascriptAllowed("https://example.com/other", isPrivate = false))
        assertTrue(store.isJavascriptAllowed("https://other.example/", isPrivate = false))
        assertEquals(false, repo.isAllowed("https://example.com", SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT))

        val reloaded = SiteJavaScriptStore(repo)
        reloaded.preload()
        assertFalse(reloaded.isJavascriptAllowed("https://example.com", isPrivate = false))
        assertTrue(reloaded.isJavascriptAllowed("https://other.example", isPrivate = false))

        store.setJavascriptAllowed("https://example.com", allowed = true, isPrivate = false)
        assertTrue(store.isJavascriptAllowed("https://example.com", isPrivate = false))
        assertNull(repo.isAllowed("https://example.com", SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT))
    }

    @Test
    fun privateOverridesStayInMemoryAndNeverTouchRoom(): Unit = runBlocking {
        assertEquals(
            "https://secret.example",
            store.setJavascriptAllowed("https://secret.example/app", allowed = false, isPrivate = true),
        )
        assertFalse(store.isJavascriptAllowed("https://secret.example", isPrivate = true))
        assertTrue(store.isJavascriptAllowed("https://secret.example", isPrivate = false))
        assertTrue(repo.listAll().isEmpty())

        store.setJavascriptAllowed("https://normal.example", allowed = false, isPrivate = false)
        store.clearPrivate()
        assertTrue(store.isJavascriptAllowed("https://secret.example", isPrivate = true))
        assertFalse(store.isJavascriptAllowed("https://normal.example", isPrivate = false))

        // Private mode inherits a normal block until explicitly overridden in private.
        assertFalse(store.isJavascriptAllowed("https://normal.example", isPrivate = true))
        store.setJavascriptAllowed("https://normal.example", allowed = true, isPrivate = true)
        assertTrue(store.isJavascriptAllowed("https://normal.example", isPrivate = true))
        assertFalse(store.isJavascriptAllowed("https://normal.example", isPrivate = false))
    }

    @Test
    fun internalSchemesAndClearMethodsWorkCorrectly(): Unit = runBlocking {
        assertTrue(store.isJavascriptAllowed("about:config", isPrivate = false))
        assertTrue(store.isJavascriptAllowed("file:///sdcard/page.html", isPrivate = false))
        assertTrue(store.isJavascriptAllowed("moz-extension://id/popup.html", isPrivate = false))
        assertNull(store.setJavascriptAllowed("about:config", allowed = false, isPrivate = false))

        store.setJavascriptAllowed("https://example.com:8443", allowed = false, isPrivate = false)
        store.setJavascriptAllowed("https://keep.example", allowed = false, isPrivate = false)
        store.clearHost("example.com")
        assertTrue(store.isJavascriptAllowed("https://example.com:8443", isPrivate = false))
        assertFalse(store.isJavascriptAllowed("https://keep.example", isPrivate = false))

        store.clearAll()
        assertTrue(store.isJavascriptAllowed("https://keep.example", isPrivate = false))
    }

    @Test
    fun defaultBlockAllowlistModeWorksForNormalAndPrivateTabs(): Unit = runBlocking {
        assertFalse(store.isJavascriptAllowed("https://untrusted.example", isPrivate = false, defaultAllowed = false))
        assertTrue(store.isJavascriptAllowed("about:config", isPrivate = false, defaultAllowed = false))
        assertTrue(store.isJavascriptAllowed("file:///sdcard/doc.html", isPrivate = false, defaultAllowed = false))

        store.setJavascriptAllowed(
            "https://trusted.example/app",
            allowed = true,
            isPrivate = false,
            defaultAllowed = false,
        )
        assertTrue(store.isJavascriptAllowed("https://trusted.example", isPrivate = false, defaultAllowed = false))
        assertFalse(store.isJavascriptAllowed("https://other.example", isPrivate = false, defaultAllowed = false))
        assertEquals(true, repo.isAllowed("https://trusted.example", SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT))

        val reloaded = SiteJavaScriptStore(repo)
        reloaded.preload()
        assertTrue(reloaded.isJavascriptAllowed("https://trusted.example", isPrivate = false, defaultAllowed = false))
        assertFalse(reloaded.isJavascriptAllowed("https://other.example", isPrivate = false, defaultAllowed = false))

        store.setJavascriptAllowed(
            "https://trusted.example",
            allowed = false,
            isPrivate = false,
            defaultAllowed = false,
        )
        assertNull(repo.isAllowed("https://trusted.example", SiteJavaScriptStore.PERMISSION_TYPE_JAVASCRIPT))
        assertFalse(store.isJavascriptAllowed("https://trusted.example", isPrivate = false, defaultAllowed = false))

        store.setJavascriptAllowed(
            "https://private-trusted.example",
            allowed = true,
            isPrivate = true,
            defaultAllowed = false,
        )
        assertTrue(store.isJavascriptAllowed("https://private-trusted.example", isPrivate = true, defaultAllowed = false))
        assertFalse(store.isJavascriptAllowed("https://private-trusted.example", isPrivate = false, defaultAllowed = false))
        assertTrue(repo.listAll().isEmpty())
        store.clearPrivate()
        assertFalse(store.isJavascriptAllowed("https://private-trusted.example", isPrivate = true, defaultAllowed = false))
    }

    @Test
    fun runtimeConfigYamlTogglesJitAndWasmPrefs() {
        val defaultYaml = io.github.word_sys.corsac.engine.GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
        )
        assertTrue(defaultYaml.contains("  javascript.options.ion: true\n"))
        assertTrue(defaultYaml.contains("  javascript.options.baselinejit: true\n"))
        assertTrue(defaultYaml.contains("  javascript.options.blinterp: true\n"))
        assertTrue(defaultYaml.contains("  javascript.options.wasm: true\n"))

        val hardenedYaml = io.github.word_sys.corsac.engine.GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            hardenedJsNoJit = true,
        )
        assertTrue(hardenedYaml.contains("  javascript.options.ion: false\n"))
        assertTrue(hardenedYaml.contains("  javascript.options.baselinejit: false\n"))
        assertTrue(hardenedYaml.contains("  javascript.options.blinterp: false\n"))
        assertTrue(hardenedYaml.contains("  javascript.options.wasm: false\n"))
    }
}
