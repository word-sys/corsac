// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdnUrlGuardTest {
    @Test
    fun plainAsciiDomainsAreSafe() {
        val result = IdnUrlGuard.inspectHost("example.com")
        assertFalse(result.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.NONE, result.reason)
        assertEquals("example.com", result.asciiHost)

        val sub = IdnUrlGuard.inspectHost("sub.github.com.")
        assertFalse(sub.isSuspicious)
        assertEquals("sub.github.com", sub.asciiHost)
    }

    @Test
    fun mixedCyrillicAndLatinIsFlagged() {
        // Leading 'а' is Cyrillic U+0430.
        val unicode = IdnUrlGuard.inspectHost("\u0430pple.com")
        assertTrue(unicode.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.MIXED_SCRIPTS, unicode.reason)
        assertTrue(unicode.asciiHost.startsWith("xn--"))

        val punycode = IdnUrlGuard.inspectHost("xn--pple-43d.com")
        assertTrue(punycode.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.MIXED_SCRIPTS, punycode.reason)
    }

    @Test
    fun mixedGreekAndLatinIsFlagged() {
        // 'ο' is Greek U+03BF.
        val result = IdnUrlGuard.inspectHost("g\u03BFogle.com")
        assertTrue(result.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.MIXED_SCRIPTS, result.reason)
    }

    @Test
    fun wholeScriptCyrillicConfusableIsFlagged() {
        // All-Cyrillic "аррӏе.com" -> xn--80ak6aa92e.com
        val punycode = IdnUrlGuard.inspectHost("xn--80ak6aa92e.com")
        assertTrue(punycode.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.WHOLE_SCRIPT_CONFUSABLE, punycode.reason)
        assertEquals("xn--80ak6aa92e.com", punycode.asciiHost)

        val unicode = IdnUrlGuard.inspectHost("\u0430\u0440\u0440\u04CF\u0435.com")
        assertTrue(unicode.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.WHOLE_SCRIPT_CONFUSABLE, unicode.reason)
        assertEquals("xn--80ak6aa92e.com", unicode.asciiHost)
    }

    @Test
    fun wholeScriptGreekConfusableIsFlagged() {
        // Greek ορα (U+03BF U+03C1 U+03B1)
        val result = IdnUrlGuard.inspectHost("\u03BF\u03C1\u03B1.com")
        assertTrue(result.isSuspicious)
        assertEquals(IdnUrlGuard.Reason.WHOLE_SCRIPT_CONFUSABLE, result.reason)
    }

    @Test
    fun legitimateSingleScriptIdnsAreAllowed() {
        val munich = IdnUrlGuard.inspectHost("m\u00FCnchen.de")
        assertFalse(munich.isSuspicious)

        val munichPunycode = IdnUrlGuard.inspectHost("xn--mnchen-3ya.de")
        assertFalse(munichPunycode.isSuspicious)

        val moscow = IdnUrlGuard.inspectHost("\u043C\u043E\u0441\u043A\u0432\u0430.\u0440\u0444")
        assertFalse(moscow.isSuspicious)

        val japanese = IdnUrlGuard.inspectHost("\u65E5\u672C\u8A9E.jp")
        assertFalse(japanese.isSuspicious)

        val exampleJp = IdnUrlGuard.inspectHost("\u4F8B\u3048.jp")
        assertFalse(exampleJp.isSuspicious)

        val greece = IdnUrlGuard.inspectHost("\u03B5\u03BB\u03BB\u03AC\u03B4\u03B1.gr")
        assertFalse(greece.isSuspicious)
    }

    @Test
    fun inspectUrlHandlesSchemesAndIpLiterals() {
        val flagged = IdnUrlGuard.inspectUrl("https://xn--80ak6aa92e.com/login")
        assertNotNull(flagged)
        assertTrue(flagged!!.isSuspicious)
        assertEquals("xn--80ak6aa92e.com", flagged.asciiHost)

        val withUserAndPort = IdnUrlGuard.inspectUrl("https://user:pass@xn--80ak6aa92e.com:8443/path")
        assertNotNull(withUserAndPort)
        assertTrue(withUserAndPort!!.isSuspicious)
        assertEquals("xn--80ak6aa92e.com", withUserAndPort.asciiHost)

        assertNull(IdnUrlGuard.inspectUrl("about:home"))
        assertNull(IdnUrlGuard.inspectUrl("file:///sdcard/a.pdf"))
        assertNull(IdnUrlGuard.inspectUrl(""))

        assertFalse(IdnUrlGuard.inspectUrl("http://127.0.0.1:8080/")!!.isSuspicious)
        assertFalse(IdnUrlGuard.inspectUrl("http://[::1]:8080/")!!.isSuspicious)
    }

    @Test
    fun dangerousDownloadExtensionsAndMimeTypesMatch() {
        assertTrue(IdnUrlGuard.isDangerousDownload("app.apk", null))
        assertTrue(IdnUrlGuard.isDangerousDownload("APP.APKS", null))
        assertTrue(IdnUrlGuard.isDangerousDownload("bundle.xapk.", null))
        assertTrue(IdnUrlGuard.isDangerousDownload("classes.dex", null))
        assertTrue(IdnUrlGuard.isDangerousDownload("install.sh", null))
        assertTrue(IdnUrlGuard.isDangerousDownload("tool.jar", null))

        assertTrue(IdnUrlGuard.isDangerousDownload("download", "application/vnd.android.package-archive"))
        assertTrue(IdnUrlGuard.isDangerousDownload("download", "application/x-sh; charset=utf-8"))
        assertTrue(IdnUrlGuard.isDangerousDownload("download", "application/java-archive"))

        assertFalse(IdnUrlGuard.isDangerousDownload("report.pdf", "application/pdf"))
        assertFalse(IdnUrlGuard.isDangerousDownload("image.png", "image/png"))
        assertFalse(IdnUrlGuard.isDangerousDownload("addon.xpi", "application/x-xpinstall"))
        assertFalse(IdnUrlGuard.isDangerousDownload("notes.apk.txt", "text/plain"))
    }
}
