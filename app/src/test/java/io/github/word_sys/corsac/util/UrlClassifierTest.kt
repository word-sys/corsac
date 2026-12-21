// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlClassifierTest {

    @Test
    fun classifiesExplicitSchemesAsUrls() {
        val urls = listOf(
            "http://example.com",
            "https://example.com/path?a=1",
            "about:support",
            "data:text/html,<h1>Hi</h1>",
            "view-source:https://example.com",
            "resource://android/assets/error.html",
        )
        for (input in urls) {
            val result = UrlClassifier.classify(input)
            assertEquals(UrlClassifier.Classification.Url(input), result)
        }
    }

    @Test
    fun classifiesLocalhostAsHttpUrl() {
        assertEquals(
            UrlClassifier.Classification.Url("http://localhost"),
            UrlClassifier.classify("localhost"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("http://localhost:8080/api"),
            UrlClassifier.classify("localhost:8080/api"),
        )
    }

    @Test
    fun classifiesIpv4AndRejectsInvalidIpv4() {
        assertEquals(
            UrlClassifier.Classification.Url("http://127.0.0.1"),
            UrlClassifier.classify("127.0.0.1"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("http://192.168.1.1:8080/login"),
            UrlClassifier.classify("192.168.1.1:8080/login"),
        )
        assertTrue(UrlClassifier.classify("999.1.1.1") is UrlClassifier.Classification.Search)
    }

    @Test
    fun classifiesBracketedIpv6() {
        assertEquals(
            UrlClassifier.Classification.Url("http://[::1]"),
            UrlClassifier.classify("[::1]"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("http://[2001:db8::1]:8443/status"),
            UrlClassifier.classify("[2001:db8::1]:8443/status"),
        )
    }

    @Test
    fun classifiesHostWithPortAndRejectsInvalidPort() {
        assertEquals(
            UrlClassifier.Classification.Url("http://devbox:3000"),
            UrlClassifier.classify("devbox:3000"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("https://example.com:443"),
            UrlClassifier.classify("example.com:443"),
        )
        assertTrue(UrlClassifier.classify("devbox:99999") is UrlClassifier.Classification.Search)
    }

    @Test
    fun classifiesBareDomainsAndRejectsDecimals() {
        assertEquals(
            UrlClassifier.Classification.Url("https://example.com"),
            UrlClassifier.classify("example.com"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("https://en.wikipedia.org/wiki/Corsac_fox"),
            UrlClassifier.classify("en.wikipedia.org/wiki/Corsac_fox"),
        )
        assertEquals(
            UrlClassifier.Classification.Url("https://xn--nxasmq6b.com"),
            UrlClassifier.classify("xn--nxasmq6b.com"),
        )
        assertTrue(UrlClassifier.classify("3.14") is UrlClassifier.Classification.Search)
        assertTrue(UrlClassifier.classify("v1.2") is UrlClassifier.Classification.Search)
    }

    @Test
    fun classifiesSearchQueriesWithEncoding() {
        val result = UrlClassifier.classify(
            "corsac fox & habitat",
            "https://example.search/?q=%s",
        )
        assertEquals(
            UrlClassifier.Classification.Search(
                query = "corsac fox & habitat",
                url = "https://example.search/?q=corsac+fox+%26+habitat",
            ),
            result,
        )
    }

    @Test
    fun formatsDisplayUrls() {
        assertEquals("example.com", UrlClassifier.formatDisplayUrl("https://example.com/"))
        assertEquals("example.com/path", UrlClassifier.formatDisplayUrl("http://example.com/path/"))
        assertEquals("about:support", UrlClassifier.formatDisplayUrl("about:support"))
        assertEquals("", UrlClassifier.formatDisplayUrl("about:home"))
        assertEquals("", UrlClassifier.formatDisplayUrl("   "))
    }
}
