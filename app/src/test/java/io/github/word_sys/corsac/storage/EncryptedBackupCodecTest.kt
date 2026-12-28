// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.storage

import android.app.Application
import android.content.Context
import androidx.preference.PreferenceManager
import androidx.room.Room
import java.util.Arrays
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.Dispatchers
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
class EncryptedBackupCodecTest {
    private lateinit var context: Context
    private lateinit var db: CorsacDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(SearchEngineStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ContainerStore.PREFS_NAME, 0).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun encryptDecryptRoundTripPreservesUtf8AndDefaultIterationCountIsStrong() {
        assertTrue(EncryptedBackupCodec.DEFAULT_ITERATIONS >= 100_000)
        val payload = "{\"note\":\"Corsac fox — çğıöşü 日本語\",\"items\":[1,2,3]}"
        val pass = "correct-horse-battery-staple".toCharArray()
        val envelope = EncryptedBackupCodec.encrypt(payload, pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)
        val decrypted = EncryptedBackupCodec.decrypt(envelope, pass)
        assertEquals(payload, decrypted)
    }

    @Test(expected = AEADBadTagException::class)
    fun wrongPassphraseFailsAuthentication() {
        val envelope = EncryptedBackupCodec.encrypt(
            "secret-data",
            "right-pass".toCharArray(),
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )
        EncryptedBackupCodec.decrypt(envelope, "wrong-pass".toCharArray())
    }

    @Test(expected = AEADBadTagException::class)
    fun tamperedCiphertextFailsAuthentication() {
        val pass = "tamper-test".toCharArray()
        val envelope = EncryptedBackupCodec.encrypt(
            "important-payload",
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )
        envelope[envelope.lastIndex] = (envelope[envelope.lastIndex].toInt() xor 0xFF).toByte()
        EncryptedBackupCodec.decrypt(envelope, pass)
    }

    @Test(expected = AEADBadTagException::class)
    fun tamperedHeaderAadFailsAuthentication() {
        val pass = "aad-test".toCharArray()
        val envelope = EncryptedBackupCodec.encrypt(
            "header-bound",
            pass,
            iterations = EncryptedBackupCodec.MIN_ITERATIONS,
        )
        // Flip a byte inside the salt/IV header range (AAD-protected).
        envelope[16] = (envelope[16].toInt() xor 0x01).toByte()
        EncryptedBackupCodec.decrypt(envelope, pass)
    }

    @Test(expected = EncryptedBackupCodec.InvalidBackupFormatException::class)
    fun invalidMagicThrowsInvalidBackupFormat() {
        val junk = ByteArray(80) { 0x42 }
        EncryptedBackupCodec.decrypt(junk, "passphrase".toCharArray())
    }

    @Test
    fun backupRepositoryRoundTripsAllUserData() = runBlocking {
        val bookmarkRepo = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined)
        val permRepo = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined)
        val engineStore = SearchEngineStore(context)
        val containerStore = ContainerStore(context)
        val prefs = CorsacPreferences(context)

        val folder = bookmarkRepo.createFolder("Reading")
        bookmarkRepo.addBookmark("Example", "https://example.com", folder.id)
        val customEngine = engineStore.addCustomEngine("KagiTest", "https://kagi.example/?q=%s")!!
        engineStore.setActiveEngine(customEngine.id)
        containerStore.addCustomContainer("Banking", colorIndex = 3, isDisposable = false)
        permRepo.setPermission("https://example.com", "javascript", false)
        prefs.httpsOnlyMode = CorsacPreferences.HTTPS_ONLY_ALWAYS
        prefs.blockWebFontsEnabled = true
        prefs.enginePerformanceMode = CorsacPreferences.PERF_MODE_MAX_SPEED
        prefs.imageLoadingPolicy = CorsacPreferences.IMAGES_FIRST_PARTY

        val repo = BackupRepository(
            bookmarkRepository = bookmarkRepo,
            sitePermissionRepository = permRepo,
            searchEngineStore = engineStore,
            containerStore = containerStore,
            preferences = prefs,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val pass = "strong-backup-pass".toCharArray()
        val envelope = repo.exportEncrypted(pass, iterations = EncryptedBackupCodec.MIN_ITERATIONS)

        // Reset into a completely fresh storage state.
        db.close()
        db = Room.inMemoryDatabaseBuilder(context, CorsacDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(SearchEngineStore.PREFS_NAME, 0).edit().clear().commit()
        context.getSharedPreferences(ContainerStore.PREFS_NAME, 0).edit().clear().commit()

        val freshRepo = BackupRepository(
            bookmarkRepository = BookmarkRepository(db.bookmarkDao(), Dispatchers.Unconfined),
            sitePermissionRepository = SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined),
            searchEngineStore = SearchEngineStore(context),
            containerStore = ContainerStore(context),
            preferences = CorsacPreferences(context),
            ioDispatcher = Dispatchers.Unconfined,
        )
        val summary = freshRepo.importEncrypted(envelope, pass)
        Arrays.fill(pass, '\u0000')

        assertEquals(2, summary.bookmarksImported) // folder + bookmark
        assertEquals(1, summary.searchEnginesImported)
        assertEquals(1, summary.containersImported)
        assertEquals(1, summary.sitePermissionsImported)
        assertTrue(summary.preferencesApplied > 20)

        assertEquals(CorsacPreferences.HTTPS_ONLY_ALWAYS, CorsacPreferences(context).httpsOnlyMode)
        assertTrue(CorsacPreferences(context).blockWebFontsEnabled)
        assertEquals(CorsacPreferences.PERF_MODE_MAX_SPEED, CorsacPreferences(context).enginePerformanceMode)
        assertEquals(CorsacPreferences.IMAGES_FIRST_PARTY, CorsacPreferences(context).imageLoadingPolicy)
        assertEquals("KagiTest", SearchEngineStore(context).getActiveEngine().name)
        assertEquals(6, ContainerStore(context).getAllContainers().size)
        assertEquals(
            false,
            SitePermissionRepository(db.sitePermissionDao(), Dispatchers.Unconfined)
                .isAllowed("https://example.com", "javascript"),
        )
    }
}
