// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.preference.ListPreference
import androidx.preference.PreferenceManager
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.ui.settings.AdvancedSettingsFragment
import io.github.word_sys.corsac.ui.settings.SettingsActivity
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23], application = Application::class)
class MediaCodecCapabilityDetectorTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        clearCaches()
    }

    @After
    fun tearDown() {
        clearCaches()
    }

    private fun clearCaches() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        context.getSharedPreferences(CODEC_CACHE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        MediaCodecCapabilityDetector.resetCacheForTesting()
    }

    @Test
    fun classifiesHardwareAndSoftwareAv1DecodersAcrossApi23AndApi29Plus() {
        val encoder = CodecDescriptor(
            name = "c2.qti.av1.encoder",
            isEncoder = true,
            supportedTypes = listOf("video/av01"),
            isSoftwareOnly = false,
        )
        val avcDecoder = CodecDescriptor(
            name = "c2.qti.avc.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/avc", "video/x-vnd.on2.vp9"),
            isSoftwareOnly = false,
        )
        val swGoogle = CodecDescriptor(
            name = "OMX.google.av1.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
        )
        val swC2Android = CodecDescriptor(
            name = "c2.android.av1.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
        )
        val swDav1d = CodecDescriptor(
            name = "c2.android.av1-dav1d.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
        )
        val swFfmpeg = CodecDescriptor(
            name = "OMX.ffmpeg.av1.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
        )
        val swVendorFlag = CodecDescriptor(
            name = "c2.qti.av1.sw.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
        )
        val hwQti = CodecDescriptor(
            name = "c2.qti.av1.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
            isSoftwareOnly = false,
        )
        val hwExynos = CodecDescriptor(
            name = "OMX.Exynos.av1.dec",
            isEncoder = false,
            supportedTypes = listOf("VIDEO/AV01"),
            isSoftwareOnly = false,
        )
        val vendorMarkedSoftwareOnApi29 = CodecDescriptor(
            name = "c2.exynos.av1.decoder",
            isEncoder = false,
            supportedTypes = listOf("video/av01"),
            isSoftwareOnly = true,
        )

        assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(encoder, sdkInt = 34))
        assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(avcDecoder, sdkInt = 34))

        // API 23-28: software prefix heuristics.
        for (sdk in listOf(23, 28)) {
            assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(swGoogle, sdkInt = sdk))
            assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(swC2Android, sdkInt = sdk))
            assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(swDav1d, sdkInt = sdk))
            assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(swFfmpeg, sdkInt = sdk))
            assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(swVendorFlag, sdkInt = sdk))
            assertTrue(MediaCodecCapabilityDetector.isHardwareAv1Decoder(hwQti, sdkInt = sdk))
            assertTrue(MediaCodecCapabilityDetector.isHardwareAv1Decoder(hwExynos, sdkInt = sdk))
        }

        // API 29+: trust MediaCodecInfo.isSoftwareOnly when present.
        assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(vendorMarkedSoftwareOnApi29, sdkInt = 29))
        assertFalse(MediaCodecCapabilityDetector.isHardwareAv1Decoder(vendorMarkedSoftwareOnApi29, sdkInt = 34))
        assertTrue(MediaCodecCapabilityDetector.isHardwareAv1Decoder(hwQti, sdkInt = 29))
        assertTrue(MediaCodecCapabilityDetector.isHardwareAv1Decoder(hwExynos, sdkInt = 34))

        assertNull(
            MediaCodecCapabilityDetector.findHardwareAv1DecoderName(
                listOf(encoder, avcDecoder, swGoogle, swDav1d, vendorMarkedSoftwareOnApi29),
                sdkInt = 31,
            ),
        )
        assertEquals(
            "c2.qti.av1.decoder",
            MediaCodecCapabilityDetector.findHardwareAv1DecoderName(
                listOf(swDav1d, encoder, hwQti, hwExynos),
                sdkInt = 31,
            ),
        )
    }

    @Test
    fun cachesByBuildFingerprintAndInvalidatesOnOtaChangeAndProbesOffMainThread() {
        val probeCount = AtomicInteger(0)
        val ranOnMainThread = AtomicBoolean(true)

        val prober: () -> MediaCodecCapabilities = {
            probeCount.incrementAndGet()
            ranOnMainThread.set(
                Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper(),
            )
            MediaCodecCapabilities(
                hasHardwareAv1Decoder = true,
                hardwareAv1DecoderName = "c2.qti.av1.decoder",
                probed = true,
            )
        }

        val first = MediaCodecCapabilityDetector.detectOrLoad(context, "fp-1", prober)
        assertEquals(1, probeCount.get())
        assertFalse("MediaCodecList probe must run off the main thread", ranOnMainThread.get())
        assertTrue(first.hasHardwareAv1Decoder)
        assertEquals("c2.qti.av1.decoder", first.hardwareAv1DecoderName)
        assertNotNull(MediaCodecCapabilityDetector.getInMemoryCached("fp-1"))

        // Second call hits in-memory cache.
        val second = MediaCodecCapabilityDetector.detectOrLoad(context, "fp-1", prober)
        assertEquals(1, probeCount.get())
        assertEquals(first, second)

        // Clearing memory cache reloads from SharedPreferences without re-probing.
        MediaCodecCapabilityDetector.resetCacheForTesting()
        val fromDisk = MediaCodecCapabilityDetector.detectOrLoad(context, "fp-1", prober)
        assertEquals(1, probeCount.get())
        assertEquals(first, fromDisk)

        // New Build.FINGERPRINT invalidates cache and re-probes.
        val afterOta = MediaCodecCapabilityDetector.detectOrLoad(context, "fp-2") {
            probeCount.incrementAndGet()
            MediaCodecCapabilities(
                hasHardwareAv1Decoder = false,
                hardwareAv1DecoderName = null,
                probed = true,
            )
        }
        assertEquals(2, probeCount.get())
        assertFalse(afterOta.hasHardwareAv1Decoder)
        assertNull(afterOta.hardwareAv1DecoderName)
    }

    @Test
    fun runtimeConfigYamlGatesAv1OnHardwareSupportAndRespectsAlwaysOverride() {
        assertEquals(
            CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
            CorsacPreferences.normalizeAv1VideoCodecPolicy("unknown"),
        )
        assertEquals(
            CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
            CorsacPreferences.normalizeAv1VideoCodecPolicy(null),
        )
        assertEquals(
            CorsacPreferences.AV1_POLICY_ALWAYS,
            CorsacPreferences.normalizeAv1VideoCodecPolicy(CorsacPreferences.AV1_POLICY_ALWAYS),
        )

        val hwOnlyNoHw = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            hasHardwareAv1Decoder = false,
            av1VideoCodecPolicy = CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
        )
        assertTrue(hwOnlyNoHw.contains("  media.av1.enabled: false\n"))

        val hwOnlyWithHw = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            hasHardwareAv1Decoder = true,
            av1VideoCodecPolicy = CorsacPreferences.AV1_POLICY_HARDWARE_ONLY,
        )
        assertTrue(hwOnlyWithHw.contains("  media.av1.enabled: true\n"))

        val alwaysNoHw = GeckoRuntimeManager.buildRuntimeConfigYaml(
            sendDoNotTrack = false,
            hasHardwareAv1Decoder = false,
            av1VideoCodecPolicy = CorsacPreferences.AV1_POLICY_ALWAYS,
        )
        assertTrue(alwaysNoHw.contains("  media.av1.enabled: true\n"))
    }

    @Test
    fun advancedSettingsExposesAv1PreferenceWithHardwareOnlyDefault() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val activity = controller.get()
        activity.openSubScreen(AdvancedSettingsFragment(), activity.getString(R.string.settings_advanced_title))
        activity.supportFragmentManager.executePendingTransactions()

        val fragment = activity.supportFragmentManager
            .findFragmentById(R.id.settings_container) as AdvancedSettingsFragment
        val pref = fragment.findPreference<ListPreference>(CorsacPreferences.KEY_AV1_VIDEO_CODEC)
        assertNotNull(pref)
        assertEquals(CorsacPreferences.AV1_POLICY_HARDWARE_ONLY, pref!!.value)

        assertTrue(pref.callChangeListener(CorsacPreferences.AV1_POLICY_ALWAYS))
        pref.value = CorsacPreferences.AV1_POLICY_ALWAYS
        assertEquals(CorsacPreferences.AV1_POLICY_ALWAYS, CorsacPreferences(context).av1VideoCodecPolicy)

        controller.pause().stop().destroy()
    }

    companion object {
        private const val CODEC_CACHE_PREFS = "corsac_media_codec_cache"
    }
}
