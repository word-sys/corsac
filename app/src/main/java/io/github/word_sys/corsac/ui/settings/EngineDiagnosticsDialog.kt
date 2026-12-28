// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import io.github.word_sys.corsac.BuildConfig
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogEngineDiagnosticsBinding
import io.github.word_sys.corsac.engine.GeckoRuntimeManager
import io.github.word_sys.corsac.storage.CorsacPreferences
import java.util.Locale
import org.mozilla.geckoview.GeckoRuntimeSettings

object EngineDiagnosticsDialog {
    data class DiagnosticRow(
        val label: String,
        val value: String,
        val highlight: Boolean,
    )

    data class DiagnosticsSnapshot(
        val modeLabel: String,
        val profileLabel: String,
        val buildStamp: String,
        val rows: List<DiagnosticRow>,
    )

    fun buildSnapshot(
        prefs: CorsacPreferences,
        tuning: GeckoRuntimeManager.EngineTuningProfile,
        totalMemBytes: Long,
        isLowRamDevice: Boolean,
        sdkInt: Int = Build.VERSION.SDK_INT,
        versionName: String = BuildConfig.VERSION_NAME,
        targetAbi: String = BuildConfig.TARGET_ABI,
        esrTag: String = BuildConfig.ESR_TAG,
        esrCommit: String = BuildConfig.ESR_COMMIT,
    ): DiagnosticsSnapshot {
        val modeLabel = when (prefs.enginePerformanceMode) {
            CorsacPreferences.PERF_MODE_MAX_SPEED -> "Maximum speed"
            CorsacPreferences.PERF_MODE_BALANCED -> "Balanced"
            CorsacPreferences.PERF_MODE_LOW_MEMORY -> "Low memory"
            else -> "Auto (device-adaptive)"
        }
        val profileLabel = when (tuning) {
            GeckoRuntimeManager.MODERN_HIGH_RAM_TUNING -> "Modern High-RAM"
            GeckoRuntimeManager.BALANCED_TUNING -> "Balanced"
            else -> "Legacy Low-RAM"
        }
        val buildStamp = "Mode: $modeLabel ($profileLabel)\n" +
            "Engine: $esrTag (${esrCommit.take(12)})\n" +
            "v$versionName ($targetAbi) · Zero GMS · Zero Telemetry"

        val totalRamMb = (totalMemBytes / (1024L * 1024L)).coerceAtLeast(0L)
        val memClass = if (isLowRamDevice) {
            "$totalRamMb MiB (low-RAM flag)"
        } else {
            "$totalRamMb MiB"
        }

        val isolationLabel = when (tuning.webContentIsolationStrategy) {
            GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING -> "Isolate everything (1)"
            GeckoRuntimeSettings.STRATEGY_ISOLATE_HIGH_VALUE -> "High-value origins (2)"
            else -> "Disabled (${tuning.webContentIsolationStrategy})"
        }
        val prelaunchLabel = if (tuning.processPrelaunchEnabled) "Prelaunch on" else "Prelaunch off"

        val jitLabel = if (prefs.hardenedJsNoJitEnabled) {
            "Hardened (JIT & Wasm off)"
        } else {
            "Ion + Baseline + Wasm"
        }
        val spectreLabel = if (prefs.hardenedJsNoJitEnabled) {
            "Spectre mitigations kept on"
        } else if (tuning.webContentIsolationStrategy == GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING) {
            "Spectre-free isolated JIT"
        } else {
            "Spectre mitigations active"
        }

        val bytecodeLabel = when (tuning.jsBytecodeCacheStrategy) {
            -1 -> "Eager (-1)"
            1 -> "Performance (1 · 2 fetches, >=1 KiB)"
            0 -> "Default (0 · 4 fetches, >=1 KiB)"
            else -> "Strategy ${tuning.jsBytecodeCacheStrategy}"
        }

        val backdropOn = tuning.backdropFilterEnabled && !prefs.reduceVisualEffectsEnabled
        val scrollAnimOn = tuning.scrollDrivenAnimationsEnabled && !prefs.reduceVisualEffectsEnabled
        val webRenderLabel = "Buffer age: ${onOff(tuning.webRenderAllowPartialPresentBufferAge)} · " +
            "Precache: ${onOff(tuning.webRenderPrecacheShaders)} · " +
            "Backdrop: ${onOff(backdropOn)} · " +
            "Scroll anim: ${onOff(scrollAnimOn)}"

        val diskLabel = if (tuning.diskCacheSmartSizeEnabled) {
            "Smart disk cache"
        } else {
            "${tuning.diskCacheCapacityKb / 1024} MiB fixed disk cache"
        }
        val cacheLabel = "Mem ${tuning.memoryCacheCapacityKb / 1024} MiB · " +
            "Img ${tuning.imageSurfaceCacheMaxKb / 1024} MiB · " +
            "Media ${tuning.mediaMemoryCacheMaxKb / 1024} MiB · " +
            diskLabel

        val styloLabel = if (tuning.styloThreads < 0) "Auto (big.LITTLE)" else "${tuning.styloThreads} threads"
        val gcMarkingLabel = if (tuning.jsGcParallelMarking) {
            "Parallel (${tuning.jsGcMaxParallelMarkingThreads}t >=${tuning.jsGcParallelMarkingThresholdMb} MiB)"
        } else {
            "Single-threaded"
        }

        val rows = listOf(
            DiagnosticRow(
                label = "Target ABI & Android API",
                value = "$targetAbi · API $sdkInt",
                highlight = targetAbi == "arm64-v8a",
            ),
            DiagnosticRow(
                label = "Device Memory Class",
                value = memClass,
                highlight = !isLowRamDevice && totalRamMb > 3276L,
            ),
            DiagnosticRow(
                label = "Active Tuning Profile",
                value = "$profileLabel (mode: $modeLabel)",
                highlight = profileLabel == "Modern High-RAM",
            ),
            DiagnosticRow(
                label = "Content Isolation & Processes",
                value = "$isolationLabel · ${tuning.domIpcProcessCount} proc · $prelaunchLabel",
                highlight = tuning.webContentIsolationStrategy == GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING,
            ),
            DiagnosticRow(
                label = "JavaScript & Spectre JIT",
                value = "$jitLabel · $spectreLabel",
                highlight = !prefs.hardenedJsNoJitEnabled &&
                    tuning.webContentIsolationStrategy == GeckoRuntimeSettings.STRATEGY_ISOLATE_EVERYTHING,
            ),
            DiagnosticRow(
                label = "SpiderMonkey GC & Nursery",
                value = "$gcMarkingLabel · ${tuning.jsNurseryMinKb}/${tuning.jsNurseryMaxKb} KiB",
                highlight = tuning.jsGcParallelMarking,
            ),
            DiagnosticRow(
                label = "JS Bytecode Cache",
                value = bytecodeLabel,
                highlight = tuning.jsBytecodeCacheStrategy != 0,
            ),
            DiagnosticRow(
                label = "WebRender & Visuals",
                value = webRenderLabel,
                highlight = tuning.webRenderAllowPartialPresentBufferAge,
            ),
            DiagnosticRow(
                label = "Memory & Disk Caches",
                value = cacheLabel,
                highlight = tuning.diskCacheSmartSizeEnabled,
            ),
            DiagnosticRow(
                label = "Canvas2D & Stylo",
                value = "Accelerated ${tuning.canvasAcceleratedCacheSizeMb} MiB (${tuning.canvasAcceleratedCacheItems} items) · Stylo: $styloLabel",
                highlight = tuning.canvasAcceleratedCacheSizeMb >= 256,
            ),
            DiagnosticRow(
                label = "Network & DNS",
                value = String.format(
                    Locale.ROOT,
                    "HTTP/3 on · DNS %d entries (%ds TTL) · Decode %d KiB",
                    tuning.dnsCacheEntries,
                    tuning.dnsCacheExpirationSeconds,
                    tuning.imageDecodeBytesAtATime / 1024,
                ),
                highlight = true,
            ),
            DiagnosticRow(
                label = "Engine Build",
                value = "$esrTag (${esrCommit.take(12)}) · Restart applies tuning changes",
                highlight = false,
            ),
        )

        return DiagnosticsSnapshot(
            modeLabel = modeLabel,
            profileLabel = profileLabel,
            buildStamp = buildStamp,
            rows = rows,
        )
    }

    fun show(activity: Activity): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val binding = DialogEngineDiagnosticsBinding.inflate(LayoutInflater.from(activity))
        val prefs = CorsacPreferences(activity)
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }
        val tuning = GeckoRuntimeManager.resolveDeviceTuningProfile(activity, prefs.enginePerformanceMode)
        val snapshot = buildSnapshot(
            prefs = prefs,
            tuning = tuning,
            totalMemBytes = memInfo.totalMem,
            isLowRamDevice = am?.isLowRamDevice ?: true,
        )

        val density = activity.resources.displayMetrics.density
        val hairlinePx = (1f * density).toInt().coerceAtLeast(1)
        val surfaceColor = ThemeController.resolveThemeColor(
            activity,
            R.attr.corsacChromeSurface,
            R.color.chrome_surface,
        )
        val dividerColor = ThemeController.resolveThemeColor(
            activity,
            R.attr.corsacChromeDivider,
            R.color.chrome_divider,
        )
        val primaryText = ThemeController.resolveThemeColor(
            activity,
            R.attr.corsacChromeTextPrimary,
            R.color.chrome_text_primary,
        )
        val secondaryText = ThemeController.resolveThemeColor(
            activity,
            R.attr.corsacChromeTextSecondary,
            R.color.chrome_text_secondary,
        )
        val secureColor = ContextCompat.getColor(activity, R.color.chrome_security_secure)

        binding.engineDiagnosticsStamp.text = activity.getString(
            R.string.engine_diagnostics_stamp,
            snapshot.modeLabel,
            snapshot.profileLabel,
            BuildConfig.ESR_TAG,
            BuildConfig.ESR_COMMIT.take(12),
            BuildConfig.VERSION_NAME,
            BuildConfig.TARGET_ABI,
        )
        binding.engineDiagnosticsStamp.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(surfaceColor)
            setStroke(hairlinePx, dividerColor)
        }

        val container = binding.engineDiagnosticsRows
        val rowPadV = (8 * density).toInt()
        snapshot.rows.forEachIndexed { index, row ->
            if (index > 0) {
                container.addView(
                    View(activity).apply {
                        setBackgroundColor(dividerColor)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            hairlinePx,
                        )
                    },
                )
            }
            val rowLayout = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, rowPadV, 0, rowPadV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            rowLayout.addView(
                TextView(activity).apply {
                    text = row.label
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(primaryText)
                },
            )
            rowLayout.addView(
                TextView(activity).apply {
                    text = row.value
                    textSize = 13f
                    setTextColor(if (row.highlight) secureColor else secondaryText)
                    setPadding(0, (2 * density).toInt(), 0, 0)
                },
            )
            container.addView(rowLayout)
        }

        return AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setView(binding.root)
            .setPositiveButton(R.string.action_close, null)
            .show()
    }

    private fun onOff(enabled: Boolean): String = if (enabled) "On" else "Off"
}
