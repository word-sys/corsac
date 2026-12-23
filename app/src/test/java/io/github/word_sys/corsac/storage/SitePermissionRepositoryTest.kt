// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class SitePermissionRepositoryTest {
    private lateinit var db: CorsacDatabase
    private lateinit var repo: SitePermissionRepository
    private var nowMs: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        nowMs = 1_700_000_000_000L
        db = CorsacDatabase.createInMemory(RuntimeEnvironment.getApplication())
        repo = SitePermissionRepository(db.sitePermissionDao(), clock = { nowMs })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun normalizeOriginHandlesUrlsDefaultPortsCustomPortsAndInvalidSchemes() {
        assertEquals("https://example.com", SitePermissionRepository.normalizeOrigin("HTTPS://Example.COM:443/path?a=1"))
        assertEquals("http://example.com", SitePermissionRepository.normalizeOrigin("http://example.com:80/foo"))
        assertEquals("https://example.com:8443", SitePermissionRepository.normalizeOrigin("https://example.com:8443/app"))
        assertEquals("example.com", SitePermissionRepository.normalizeOrigin(" Example.Com "))
        assertNull(SitePermissionRepository.normalizeOrigin(""))
        assertNull(SitePermissionRepository.normalizeOrigin("   "))
        assertNull(SitePermissionRepository.normalizeOrigin("about:home"))
        assertNull(SitePermissionRepository.normalizeOrigin("data:text/html,hi"))
        assertNull(SitePermissionRepository.normalizeOrigin("javascript:alert(1)"))
        assertNull(SitePermissionRepository.normalizeOrigin("ftp://example.com"))
    }

    @Test
    fun upsertLookupUpdateAndSortedListingWork() = runBlocking {
        val inserted = repo.setPermission("https://Example.com/page", "notifications", false)
        assertNotNull(inserted)
        assertEquals("https://example.com", inserted?.origin)
        assertEquals(false, repo.isAllowed("https://example.com", "notifications"))

        nowMs += 5_000L
        repo.setPermission("https://example.com", "notifications", true)
        repo.setPermission("https://example.com", "geolocation", false)
        repo.setPermission("https://alpha.example", "autoplay_audible", true)

        val updated = repo.getPermission("https://example.com", "notifications")
        assertEquals(true, updated?.allowed)
        assertEquals(nowMs, updated?.updatedAt)

        val forExample = repo.listForOrigin("https://example.com")
        assertEquals(listOf("geolocation", "notifications"), forExample.map { it.permissionType })

        val all = repo.listAll()
        assertEquals(
            listOf(
                "https://alpha.example" to "autoplay_audible",
                "https://example.com" to "geolocation",
                "https://example.com" to "notifications",
            ),
            all.map { it.origin to it.permissionType },
        )
    }

    @Test
    fun deletePermissionRemovesOnlyTargetEntry() = runBlocking {
        repo.setPermission("https://example.com", "notifications", true)
        repo.setPermission("https://example.com", "geolocation", false)

        assertTrue(repo.deletePermission("https://example.com", "notifications"))
        assertFalse(repo.deletePermission("https://example.com", "notifications"))
        assertNull(repo.isAllowed("https://example.com", "notifications"))
        assertEquals(false, repo.isAllowed("https://example.com", "geolocation"))
    }

    @Test
    fun deleteOriginAndDeleteForHostRespectWildcardEscaping() = runBlocking {
        repo.setPermission("http://sub_1.example", "notifications", true)
        repo.setPermission("https://sub_1.example", "geolocation", false)
        repo.setPermission("https://sub_1.example:8443", "autoplay_audible", true)
        repo.setPermission("https://subX1.example", "notifications", true)
        repo.setPermission("https://other.example", "notifications", false)

        assertEquals(3, repo.deleteForHost("sub_1.example"))
        assertEquals(true, repo.isAllowed("https://subX1.example", "notifications"))
        assertEquals(false, repo.isAllowed("https://other.example", "notifications"))

        assertEquals(1, repo.deleteOrigin("https://subX1.example"))
        assertEquals(listOf("https://other.example"), repo.listAll().map { it.origin })
    }

    @Test
    fun clearAllRemovesEveryPermission() = runBlocking {
        repo.setPermission("https://a.example", "notifications", false)
        repo.setPermission("https://b.example", "geolocation", true)

        assertEquals(2, repo.clearAll())
        assertTrue(repo.listAll().isEmpty())
    }
}
