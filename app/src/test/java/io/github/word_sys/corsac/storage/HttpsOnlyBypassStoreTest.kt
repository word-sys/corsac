// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpsOnlyBypassStoreTest {
    @Test
    fun isHttpsOnlyActiveMatchesAllModesForNormalAndPrivateTabs() {
        assertFalse(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_OFF, false))
        assertFalse(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_OFF, true))

        assertFalse(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_PRIVATE, false))
        assertTrue(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_PRIVATE, true))

        assertTrue(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_ALWAYS, false))
        assertTrue(HttpsOnlyBypassStore.isHttpsOnlyActive(CorsacPreferences.HTTPS_ONLY_ALWAYS, true))
    }

    @Test
    fun normalizeHostAndIsHttpUrlHandleValidAndInvalidInputs() {
        assertEquals("example.lan", HttpsOnlyBypassStore.normalizeHost("HTTP://Example.LAN:8080/status"))
        assertEquals("example.com", HttpsOnlyBypassStore.normalizeHost("https://example.com./path"))
        assertEquals("192.168.1.1", HttpsOnlyBypassStore.normalizeHost("192.168.1.1:80"))
        assertEquals("::1", HttpsOnlyBypassStore.normalizeHost("http://[::1]:8080/"))
        assertEquals("::1", HttpsOnlyBypassStore.normalizeHost("[::1]:8080"))

        assertNull(HttpsOnlyBypassStore.normalizeHost(null))
        assertNull(HttpsOnlyBypassStore.normalizeHost(""))
        assertNull(HttpsOnlyBypassStore.normalizeHost("about:home"))
        assertNull(HttpsOnlyBypassStore.normalizeHost("file:///sdcard/test.html"))
        assertNull(HttpsOnlyBypassStore.normalizeHost("moz-extension://abc/page.html"))
        assertNull(HttpsOnlyBypassStore.normalizeHost("bad host/path"))

        assertTrue(HttpsOnlyBypassStore.isHttpUrl("http://router.local/"))
        assertTrue(HttpsOnlyBypassStore.isHttpUrl("HTTP://192.168.0.1:8080"))
        assertFalse(HttpsOnlyBypassStore.isHttpUrl("https://example.com"))
        assertFalse(HttpsOnlyBypassStore.isHttpUrl("http://"))
        assertFalse(HttpsOnlyBypassStore.isHttpUrl("about:config"))
    }

    @Test
    fun normalAndPrivateBypassSetsStayIsolatedAndClearCleanly() {
        val store = HttpsOnlyBypassStore()

        assertEquals("normal.lan", store.recordBypass("http://NORMAL.lan/page", isPrivate = false))
        assertEquals("secret.lan", store.recordBypass("http://secret.lan/login", isPrivate = true))
        assertNull(store.recordBypass("about:home", isPrivate = false))

        assertTrue(store.isBypassed("normal.lan", isPrivate = false))
        assertFalse(store.isBypassed("normal.lan", isPrivate = true))
        assertTrue(store.isBypassed("http://secret.lan", isPrivate = true))
        assertFalse(store.isBypassed("secret.lan", isPrivate = false))

        store.clearPrivate()
        assertFalse(store.isBypassed("secret.lan", isPrivate = true))
        assertTrue(store.isBypassed("normal.lan", isPrivate = false))

        store.recordBypass("shared.lan", isPrivate = false)
        store.recordBypass("shared.lan", isPrivate = true)
        store.clearHost("http://SHARED.lan:80/test")
        assertFalse(store.isBypassed("shared.lan", isPrivate = false))
        assertFalse(store.isBypassed("shared.lan", isPrivate = true))

        assertTrue(store.removeBypass("normal.lan", isPrivate = false))
        assertFalse(store.removeBypass("normal.lan", isPrivate = false))

        store.recordBypass("a.lan", isPrivate = false)
        store.recordBypass("b.lan", isPrivate = true)
        store.clearAll()
        assertTrue(store.snapshot(isPrivate = false).isEmpty())
        assertTrue(store.snapshot(isPrivate = true).isEmpty())
    }
}
