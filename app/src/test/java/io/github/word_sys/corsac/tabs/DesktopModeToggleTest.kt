// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.tabs

import android.app.Application
import io.github.word_sys.corsac.engine.CorsacSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSessionSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DesktopModeToggleTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private class RecordingSession(tab: TabModel) : CorsacSession(
        tabId = tab.id,
        isPrivate = tab.isPrivate,
        contextId = if (tab.isPrivate) PRIVATE_CONTEXT_ID else null,
        desktopMode = tab.isDesktopMode,
    ) {
        var fakeOpen = true
        val reloadBypassCalls = mutableListOf<Boolean>()
        val loadedUrls = mutableListOf<String>()

        override val isOpen: Boolean
            get() = fakeOpen

        override fun open(runtime: GeckoRuntime) {
            fakeOpen = true
        }

        override fun close() {
            fakeOpen = false
        }

        override fun setActive(active: Boolean) {}

        override fun loadUrl(url: String) {
            loadedUrls.add(url)
            updateState { it.copy(url = url) }
        }

        override fun reload(bypassCache: Boolean) {
            reloadBypassCalls.add(bypassCache)
        }
    }

    private fun createManager(
        persistCounter: MutableList<Int> = mutableListOf(),
    ): Pair<TabManager, MutableMap<String, RecordingSession>> {
        val store = TabStore()
        val sessions = mutableMapOf<String, RecordingSession>()
        val pool = SessionPool(
            tabStore = store,
            maxWarmSessions = 5,
            sessionFactory = { tab ->
                RecordingSession(tab).also { sessions[tab.id] = it }
            },
            sessionOpener = { session, _ ->
                (session as RecordingSession).fakeOpen = true
            },
        )
        val serializer = SessionStateSerializer(tempDir.newFolder())
        val thumbnails = TabThumbnailManager(tempDir.newFolder())
        val manager = TabManager(
            tabStore = store,
            sessionPool = pool,
            serializer = serializer,
            thumbnailManager = thumbnails,
            runtimeProvider = { error("runtime not used in fake session test") },
            runIo = { task ->
                persistCounter.add(1)
                task()
            },
        )
        return manager to sessions
    }

    @Test
    fun toggleDesktopMode_updatesSettingsStateAndReloadsBypassingCache() {
        val (manager, sessions) = createManager()
        val tab = manager.createTab(url = "https://example.com", select = true)
        val session = manager.sessionPool.acquire(tab, runtime = null, activeTabId = tab.id)
        session.loadUrl("https://example.com")

        val enabled = manager.toggleDesktopMode(tab.id)!!
        assertTrue(enabled.isDesktopMode)
        assertTrue(session.state.isDesktopMode)
        assertEquals(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP, session.session.settings.userAgentMode)
        assertEquals(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP, session.session.settings.viewportMode)
        assertEquals(listOf(true), sessions[tab.id]!!.reloadBypassCalls)

        val disabled = manager.toggleDesktopMode(tab.id)!!
        assertFalse(disabled.isDesktopMode)
        assertFalse(session.state.isDesktopMode)
        assertEquals(GeckoSessionSettings.USER_AGENT_MODE_MOBILE, session.session.settings.userAgentMode)
        assertEquals(GeckoSessionSettings.VIEWPORT_MODE_MOBILE, session.session.settings.viewportMode)
        assertEquals(listOf(true, true), sessions[tab.id]!!.reloadBypassCalls)
    }

    @Test
    fun toggleDesktopMode_isIsolatedPerTab() {
        val (manager, sessions) = createManager()
        val tabA = manager.createTab(url = "https://a.example", select = true)
        val tabB = manager.createTab(url = "https://b.example", select = false)
        val sessionA = manager.sessionPool.acquire(tabA, runtime = null, activeTabId = tabA.id)
        val sessionB = manager.sessionPool.acquire(tabB, runtime = null, activeTabId = tabA.id)
        sessionA.loadUrl("https://a.example")
        sessionB.loadUrl("https://b.example")

        manager.toggleDesktopMode(tabA.id)

        assertTrue(manager.tabStore.getTab(tabA.id)!!.isDesktopMode)
        assertEquals(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP, sessionA.session.settings.userAgentMode)
        assertEquals(listOf(true), sessions[tabA.id]!!.reloadBypassCalls)

        assertFalse(manager.tabStore.getTab(tabB.id)!!.isDesktopMode)
        assertEquals(GeckoSessionSettings.USER_AGENT_MODE_MOBILE, sessionB.session.settings.userAgentMode)
        assertTrue(sessions[tabB.id]!!.reloadBypassCalls.isEmpty())
    }

    @Test
    fun toggleDesktopMode_onAboutHome_updatesFlagWithoutReloading() {
        val (manager, sessions) = createManager()
        val tab = manager.createTab(url = "about:home", select = true)
        manager.sessionPool.acquire(tab, runtime = null, activeTabId = tab.id)

        val updated = manager.toggleDesktopMode(tab.id)!!
        assertTrue(updated.isDesktopMode)
        assertTrue(sessions[tab.id]!!.reloadBypassCalls.isEmpty())
    }

    @Test
    fun setDesktopMode_persistsNormalTabButNotPrivateTab() {
        val persistCalls = mutableListOf<Int>()
        val (manager, _) = createManager(persistCalls)
        val normal = manager.createTab(url = "https://normal.example", isPrivate = false, select = true)
        val priv = manager.createTab(url = "https://private.example", isPrivate = true, select = false)
        persistCalls.clear()

        manager.setDesktopMode(normal.id, true)
        assertEquals(1, persistCalls.size)

        manager.setDesktopMode(priv.id, true)
        assertEquals(1, persistCalls.size)
        assertTrue(manager.tabStore.getTab(priv.id)!!.isDesktopMode)
    }

    @Test
    fun acquireWarmSession_syncsDesktopModeUpdatedWhileBackgrounded() {
        val (manager, _) = createManager()
        val tab = manager.createTab(url = "https://sync.example", select = true)
        val session = manager.sessionPool.acquire(tab, runtime = null, activeTabId = tab.id)
        manager.tabStore.update(tab.id) { it.copy(isDesktopMode = true) }

        val reacquired = manager.sessionPool.acquire(
            manager.tabStore.getTab(tab.id)!!,
            runtime = null,
            activeTabId = tab.id,
        )
        assertTrue(reacquired === session)
        assertTrue(reacquired.state.isDesktopMode)
        assertEquals(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP, reacquired.session.settings.userAgentMode)
    }
}
