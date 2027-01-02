// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.Looper
import io.github.word_sys.corsac.storage.CorsacPreferences
import io.github.word_sys.corsac.util.CorsacExecutors
import java.util.Locale

enum class GpuProfile {
    LEGACY_ADRENO_3XX,
    LEGACY_MALI_MIDGARD,
    SWGL_FALLBACK_GPU,
    SAMSUNG_XCLIPSE,
    MODERN_GPU,
}

data class GpuInfo(
    val vendor: String,
    val renderer: String,
    val version: String,
    val profile: GpuProfile,
    val probed: Boolean,
)

data class GpuRuntimePolicy(
    val forceSoftwareWebRender: Boolean,
    val forceHardwareWebRender: Boolean = false,
    val webRenderOptimizedShaders: Boolean,
    val webRenderPrecacheShaders: Boolean,
    val disableProgramBinaryDisk: Boolean,
    val webRenderMaxPartialPresentRects: Int,
    val webRenderAllowPartialPresentBufferAge: Boolean,
    val canvasAccelerated: Boolean,
    val canvasAcceleratedAsyncPresent: Boolean,
    val webRenderPboUploads: Boolean = false,
)

object GpuCompatibilityDetector {
    private const val PREFS_NAME = "corsac_gpu_compat_cache"
    private const val KEY_FINGERPRINT = "build_fingerprint"
    private const val KEY_VENDOR = "gl_vendor"
    private const val KEY_RENDERER = "gl_renderer"
    private const val KEY_VERSION = "gl_version"

    private val probeLock = Any()
    private val gpuProbeExecutor
        get() = CorsacExecutors.io

    @Volatile
    private var memoryCache: Pair<String, GpuInfo>? = null

    fun classifyRenderer(vendor: String, renderer: String, version: String): GpuProfile {
        val r = renderer.trim().lowercase(Locale.US)
        val v = version.trim().lowercase(Locale.US)
        if (r.isEmpty()) {
            return GpuProfile.MODERN_GPU
        }
        val isPowerVrFenceSyncCrash =
            (r.contains("powervr rogue g6200") ||
                r.contains("powervr rogue g6430") ||
                r.contains("powervr rogue gx6250")) &&
                (v.contains("3283119") ||
                    v.contains("3443629") ||
                    v.contains("3573678") ||
                    v.contains("3830101"))
        val isGles2Only = v.contains("opengl es 2.") && !v.contains("opengl es 3.")
        return when {
            r.contains("mali-4") ||
                r.contains("powervr rogue g6110") ||
                r.contains("vivante gc7000ul") ||
                r.contains("vivante gc1000") ||
                r.contains("adreno 200") ||
                r.contains("adreno 205") ||
                isPowerVrFenceSyncCrash ||
                isGles2Only -> GpuProfile.SWGL_FALLBACK_GPU
            r.contains("adreno (tm) 3") || r.startsWith("adreno 3") -> GpuProfile.LEGACY_ADRENO_3XX
            r.contains("mali-t") -> GpuProfile.LEGACY_MALI_MIDGARD
            r.contains("xclipse") -> GpuProfile.SAMSUNG_XCLIPSE
            else -> GpuProfile.MODERN_GPU
        }
    }

    fun resolvePolicy(
        profile: GpuProfile,
        tuning: GeckoRuntimeManager.EngineTuningProfile,
        graphicsMode: String = CorsacPreferences.GRAPHICS_MODE_AUTO,
    ): GpuRuntimePolicy {
        val normalizedMode = CorsacPreferences.normalizeGraphicsCompatibilityMode(graphicsMode)
        if (normalizedMode == CorsacPreferences.GRAPHICS_MODE_SOFTWARE) {
            return GpuRuntimePolicy(
                forceSoftwareWebRender = true,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = false,
                webRenderPrecacheShaders = false,
                disableProgramBinaryDisk = true,
                webRenderMaxPartialPresentRects = 0,
                webRenderAllowPartialPresentBufferAge = false,
                canvasAccelerated = false,
                canvasAcceleratedAsyncPresent = false,
                webRenderPboUploads = false,
            )
        }
        val autoPolicy = when (profile) {
            // Hardware WebRender on SM-P550 (Adreno 306, OpenGL ES 3.0 V@145.0) renders solid
            // black tiles below 512px even with GL_QCOM_tiled_rendering, program binaries, partial
            // present, and optimized shaders disabled. Default Adreno 3xx to Software WebRender
            // in Auto mode; users can still opt into Hardware WebRender manually in Settings.
            GpuProfile.LEGACY_ADRENO_3XX -> GpuRuntimePolicy(
                forceSoftwareWebRender = true,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = false,
                webRenderPrecacheShaders = false,
                disableProgramBinaryDisk = true,
                webRenderMaxPartialPresentRects = 0,
                webRenderAllowPartialPresentBufferAge = false,
                canvasAccelerated = false,
                canvasAcceleratedAsyncPresent = false,
            )
            GpuProfile.LEGACY_MALI_MIDGARD -> GpuRuntimePolicy(
                forceSoftwareWebRender = false,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = false,
                webRenderPrecacheShaders = false,
                disableProgramBinaryDisk = false,
                webRenderMaxPartialPresentRects = 0,
                webRenderAllowPartialPresentBufferAge = false,
                canvasAccelerated = true,
                canvasAcceleratedAsyncPresent = false,
            )
            GpuProfile.SWGL_FALLBACK_GPU -> GpuRuntimePolicy(
                forceSoftwareWebRender = true,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = false,
                webRenderPrecacheShaders = false,
                disableProgramBinaryDisk = true,
                webRenderMaxPartialPresentRects = 0,
                webRenderAllowPartialPresentBufferAge = false,
                canvasAccelerated = false,
                canvasAcceleratedAsyncPresent = false,
            )
            // Disable eager shader precache on Samsung Xclipse per upstream Bug 2007127.
            GpuProfile.SAMSUNG_XCLIPSE -> GpuRuntimePolicy(
                forceSoftwareWebRender = false,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = tuning.webRenderOptimizedShaders,
                webRenderPrecacheShaders = false,
                disableProgramBinaryDisk = false,
                webRenderMaxPartialPresentRects = tuning.webRenderMaxPartialPresentRects,
                webRenderAllowPartialPresentBufferAge = tuning.webRenderAllowPartialPresentBufferAge,
                canvasAccelerated = true,
                canvasAcceleratedAsyncPresent = true,
                webRenderPboUploads = true,
            )
            GpuProfile.MODERN_GPU -> GpuRuntimePolicy(
                forceSoftwareWebRender = false,
                forceHardwareWebRender = false,
                webRenderOptimizedShaders = tuning.webRenderOptimizedShaders,
                webRenderPrecacheShaders = tuning.webRenderPrecacheShaders,
                disableProgramBinaryDisk = false,
                webRenderMaxPartialPresentRects = tuning.webRenderMaxPartialPresentRects,
                webRenderAllowPartialPresentBufferAge = tuning.webRenderAllowPartialPresentBufferAge,
                canvasAccelerated = true,
                canvasAcceleratedAsyncPresent = true,
                webRenderPboUploads = true,
            )
        }
        return if (normalizedMode == CorsacPreferences.GRAPHICS_MODE_HARDWARE) {
            autoPolicy.copy(
                forceSoftwareWebRender = false,
                forceHardwareWebRender = true,
            )
        } else {
            autoPolicy
        }
    }

    fun getInMemoryCached(fingerprint: String = Build.FINGERPRINT.orEmpty()): GpuInfo? {
        val cached = memoryCache ?: return null
        return if (fingerprint.isNotEmpty() && cached.first == fingerprint) cached.second else null
    }

    fun detectOrLoad(context: Context): GpuInfo = detectOrLoad(
        context = context.applicationContext,
        fingerprint = Build.FINGERPRINT.orEmpty(),
        prober = ::probeEglOffscreen,
    )

    internal fun detectOrLoad(
        context: Context,
        fingerprint: String,
        prober: () -> Triple<String, String, String>?,
    ): GpuInfo {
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
                val savedRenderer = prefs.getString(KEY_RENDERER, "").orEmpty()
                if (fingerprint.isNotEmpty() && savedFingerprint == fingerprint && savedRenderer.isNotEmpty()) {
                    val savedVendor = prefs.getString(KEY_VENDOR, "").orEmpty()
                    val savedVersion = prefs.getString(KEY_VERSION, "").orEmpty()
                    val info = GpuInfo(
                        vendor = savedVendor,
                        renderer = savedRenderer,
                        version = savedVersion,
                        profile = classifyRenderer(savedVendor, savedRenderer, savedVersion),
                        probed = true,
                    )
                    memoryCache = fingerprint to info
                    return@synchronized info
                }
                val probed = prober()
                if (probed != null && probed.second.isNotEmpty()) {
                    val (vendor, renderer, version) = probed
                    val info = GpuInfo(
                        vendor = vendor,
                        renderer = renderer,
                        version = version,
                        profile = classifyRenderer(vendor, renderer, version),
                        probed = true,
                    )
                    if (fingerprint.isNotEmpty()) {
                        prefs.edit()
                            .putString(KEY_FINGERPRINT, fingerprint)
                            .putString(KEY_VENDOR, vendor)
                            .putString(KEY_RENDERER, renderer)
                            .putString(KEY_VERSION, version)
                            .apply()
                        memoryCache = fingerprint to info
                    }
                    info
                } else {
                    GpuInfo(
                        vendor = "",
                        renderer = "",
                        version = "",
                        profile = GpuProfile.MODERN_GPU,
                        probed = false,
                    )
                }
            }
        }
        return if (isMainThread()) {
            gpuProbeExecutor.submit<GpuInfo> { loadOrProbe() }.get()
        } else {
            loadOrProbe()
        }
    }

    internal fun probeEglOffscreen(): Triple<String, String, String>? {
        if (isMainThread()) {
            return null
        }
        var display: EGLDisplay? = null
        var context: EGLContext? = null
        var surface: EGLSurface? = null
        var initialized = false
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == null || display == EGL14.EGL_NO_DISPLAY) {
                return null
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return null
            }
            initialized = true
            val configAttribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0 || configs[0] == null
            ) {
                return null
            }
            val config = configs[0]!!
            val pbufferAttribs = intArrayOf(
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE,
            )
            surface = EGL14.eglCreatePbufferSurface(display, config, pbufferAttribs, 0)
            if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
                return null
            }
            val es3Attribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, es3Attribs, 0)
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                val es2Attribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, es2Attribs, 0)
            }
            if (context == null || context == EGL14.EGL_NO_CONTEXT) {
                return null
            }
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return null
            }
            val glVendor = GLES20.glGetString(GLES20.GL_VENDOR)?.trim().orEmpty()
            val glRenderer = GLES20.glGetString(GLES20.GL_RENDERER)?.trim().orEmpty()
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION)?.trim().orEmpty()
            return if (glRenderer.isNotEmpty()) Triple(glVendor, glRenderer, glVersion) else null
        } catch (_: Throwable) {
            return null
        } finally {
            if (initialized && display != null && display != EGL14.EGL_NO_DISPLAY) {
                try {
                    EGL14.eglMakeCurrent(
                        display,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_SURFACE,
                        EGL14.EGL_NO_CONTEXT,
                    )
                } catch (_: Throwable) {
                }
                if (surface != null && surface != EGL14.EGL_NO_SURFACE) {
                    try {
                        EGL14.eglDestroySurface(display, surface)
                    } catch (_: Throwable) {
                    }
                }
                if (context != null && context != EGL14.EGL_NO_CONTEXT) {
                    try {
                        EGL14.eglDestroyContext(display, context)
                    } catch (_: Throwable) {
                    }
                }
                try {
                    EGL14.eglTerminate(display)
                } catch (_: Throwable) {
                }
            }
        }
    }

    internal fun resetCacheForTesting() {
        synchronized(probeLock) {
            memoryCache = null
        }
    }

    private fun isMainThread(): Boolean =
        Looper.myLooper() != null && Looper.myLooper() == Looper.getMainLooper()
}
