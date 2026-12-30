// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import android.os.Looper
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.util.Locale
import java.util.concurrent.Executors

data class CodecDescriptor(
    val name: String,
    val isEncoder: Boolean,
    val supportedTypes: List<String>,
    val isSoftwareOnly: Boolean? = null,
)

data class MediaCodecCapabilities(
    val hasHardwareAv1Decoder: Boolean,
    val hardwareAv1DecoderName: String?,
    val probed: Boolean,
)

object MediaCodecCapabilityDetector {
    private const val PREFS_NAME = "corsac_media_codec_cache"
    private const val KEY_FINGERPRINT = "build_fingerprint"
    private const val KEY_HAS_HW_AV1_DECODER = "has_hw_av1_decoder"
    private const val KEY_HW_AV1_CODEC_NAME = "hw_av1_codec_name"
    private const val MIME_AV1 = "video/av01"

    private val probeLock = Any()
    private val mediaCodecExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "CorsacMediaCodecIO").apply {
            isDaemon = true
        }
    }

    @Volatile
    private var memoryCache: Pair<String, MediaCodecCapabilities>? = null

    fun isLikelySoftwareCodecName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.US)
        return lower.startsWith("omx.google.") ||
            lower.startsWith("c2.android.") ||
            lower.startsWith("omx.ffmpeg.") ||
            lower.startsWith("c2.ffmpeg.") ||
            lower.contains(".sw.")
    }

    fun isHardwareAv1Decoder(
        codec: CodecDescriptor,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        if (codec.isEncoder) return false
        val supportsAv1 = codec.supportedTypes.any { it.equals(MIME_AV1, ignoreCase = true) }
        if (!supportsAv1) return false
        return if (sdkInt >= Build.VERSION_CODES.Q && codec.isSoftwareOnly != null) {
            !codec.isSoftwareOnly
        } else {
            !isLikelySoftwareCodecName(codec.name)
        }
    }

    fun findHardwareAv1DecoderName(
        codecs: Iterable<CodecDescriptor>,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String? = codecs.firstOrNull { isHardwareAv1Decoder(it, sdkInt) }?.name

    fun resolveAv1Enabled(
        policy: String,
        hasHardwareAv1Decoder: Boolean,
    ): Boolean = if (
        CorsacPreferences.normalizeAv1VideoCodecPolicy(policy) == CorsacPreferences.AV1_POLICY_ALWAYS
    ) {
        true
    } else {
        hasHardwareAv1Decoder
    }

    fun getInMemoryCached(fingerprint: String = Build.FINGERPRINT.orEmpty()): MediaCodecCapabilities? {
        val cached = memoryCache ?: return null
        return if (fingerprint.isNotEmpty() && cached.first == fingerprint) cached.second else null
    }

    fun detectOrLoad(context: Context): MediaCodecCapabilities = detectOrLoad(
        context = context.applicationContext,
        fingerprint = Build.FINGERPRINT.orEmpty(),
        prober = ::probeMediaCodecs,
    )

    internal fun detectOrLoad(
        context: Context,
        fingerprint: String,
        prober: () -> MediaCodecCapabilities,
    ): MediaCodecCapabilities {
        val fastHit = memoryCache
        if (fastHit != null && fingerprint.isNotEmpty() && fastHit.first == fingerprint) {
            return fastHit.second
        }
        val loadOrProbe = {
            synchronized(probeLock) {
                val lockedHit = memoryCache
                if (lockedHit != null && fingerprint.isNotEmpty() && lockedHit.first == fingerprint) {
                    return@synchronized lockedHit.second
                }
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val savedFingerprint = prefs.getString(KEY_FINGERPRINT, "").orEmpty()
                if (fingerprint.isNotEmpty() && savedFingerprint == fingerprint && prefs.contains(KEY_HAS_HW_AV1_DECODER)) {
                    val savedHasHw = prefs.getBoolean(KEY_HAS_HW_AV1_DECODER, false)
                    val savedName = prefs.getString(KEY_HW_AV1_CODEC_NAME, null)?.takeIf { it.isNotEmpty() }
                    val caps = MediaCodecCapabilities(
                        hasHardwareAv1Decoder = savedHasHw,
                        hardwareAv1DecoderName = savedName,
                        probed = true,
                    )
                    memoryCache = fingerprint to caps
                    return@synchronized caps
                }
                val probed = prober()
                if (probed.probed && fingerprint.isNotEmpty()) {
                    prefs.edit()
                        .putString(KEY_FINGERPRINT, fingerprint)
                        .putBoolean(KEY_HAS_HW_AV1_DECODER, probed.hasHardwareAv1Decoder)
                        .putString(KEY_HW_AV1_CODEC_NAME, probed.hardwareAv1DecoderName.orEmpty())
                        .apply()
                    memoryCache = fingerprint to probed
                }
                probed
            }
        }
        return if (isMainThread()) {
            mediaCodecExecutor.submit<MediaCodecCapabilities> { loadOrProbe() }.get()
        } else {
            loadOrProbe()
        }
    }

    internal fun probeMediaCodecs(): MediaCodecCapabilities = runCatching {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.map { info ->
            CodecDescriptor(
                name = info.name,
                isEncoder = info.isEncoder,
                supportedTypes = info.supportedTypes.toList(),
                isSoftwareOnly = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    null
                },
            )
        }
        val hwName = findHardwareAv1DecoderName(codecs)
        MediaCodecCapabilities(
            hasHardwareAv1Decoder = hwName != null,
            hardwareAv1DecoderName = hwName,
            probed = true,
        )
    }.getOrElse {
        MediaCodecCapabilities(
            hasHardwareAv1Decoder = false,
            hardwareAv1DecoderName = null,
            probed = false,
        )
    }

    internal fun resetCacheForTesting() {
        synchronized(probeLock) {
            memoryCache = null
        }
    }

    private fun isMainThread(): Boolean =
        Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()
}
