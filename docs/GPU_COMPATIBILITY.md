<!-- SPDX-License-Identifier: MPL-2.0 -->
# Android GPU & Device Compatibility Report

This document tracks real-hardware GPU diagnostics, WebRender/GLES driver quirks, baseline measurements, and the universal compatibility matrix used by Corsac across legacy and modern Android devices (`minSdk = 23`, `armeabi-v7a` and `arm64-v8a`).

## Samsung Galaxy Tab A 9.7 S Pen (`SM-P550`) — `v0.4.0` Baseline

- **Date (UTC):** `2026-12-30`
- **Serial:** `14da31450c78dd8e`
- **Build Under Test:** Corsac `0.4.0-esr153` (`versionCode = 7`, `armeabi-v7a`, signed release)
- **OS / API:** Android `7.1.1` (API `25`), fingerprint `samsung/gt5note10wifixx/gt5note10wifi:7.1.1/NMF26X/P550XXU1CRG1:user/release-keys`
- **SoC / Display:** Snapdragon 410 (32-bit `armeabi-v7a`), `768×1024 @ 160dpi` (`sw768dp`, 4:3 tablet)
- **Total RAM:** `1,936,056 kB` (`1.85 GiB`) — **2 GB RAM class** (`MemFree: 36,684 kB`, `Cached: 1,031,528 kB` at idle)

### `SurfaceFlinger` & EGL/GLES Driver Fingerprint

```text
GLES: Qualcomm, Adreno (TM) 306, OpenGL ES 3.0 V@145.0 AU@ (GIT@I750f7f2fa6)
EGL 1.4 QUALCOMM build: Nondeterministic_AU_msm8916_32_LA.BR.1.2.9_RB1__release_AU (I750f7f2fa6)
OpenGL ES Shader Compiler Version: XE031.09.00.03 (Build Date: 02/18/17 Sat)
```

Notable exposed extensions directly affecting WebRender:
- `GL_QCOM_tiled_rendering` *(present — known WebRender tile corruption trigger on `Adreno 3xx`)*
- `GL_OES_get_program_binary` *(present — known unreliable/failing program binaries on `Adreno 3xx` per Mozilla Bug 1615574)*
- `EGL_KHR_partial_update` *(present — partial present blocked on `Adreno 3xx` per Mozilla Bug 1695771)*
- `GL_QCOM_writeonly_rendering`, `GL_QCOM_binning_control`, `GL_AMD_program_binary_Z400`
- WebGL probe reported: `WebGL2 | Qualcomm | Adreno (TM) 330, or similar | WebGL 2.0`

### Reproduced `v0.4.0` Visual Glitches & Logcat Findings

| Scenario | Result | Observed Behavior |
| :--- | :--- | :--- |
| Native XML chrome (`about:home`) | **Clean** | Crisp toolbar, quick chips, Top Sites, Tab Tray (`4:3`) |
| Local GPU test (`/gpu-test`: CSS tiled grid + Canvas2D + WebGL2) | **GLITCH REPRODUCED** | `Canvas2D Frame 120`, WebGL2 quad, and `Tile 1`–`Tile 2` rendered cleanly, while **`Tile 3`–`Tile 6` (scrolled CSS gradient + `border-radius` + `box-shadow` + `will-change: transform` tiles) rendered solid pitch-black with 1px colored edge slivers on the left** |
| Wikipedia (`en.wikipedia.org/wiki/Corsac_fox`) | **Clean (static)** | Rendered cleanly after 3 scroll swipes settled |
| Inline PDF.js (`compressed.tracemonkey-pldi-09.pdf`) | **Clean** | First page rendered crisply |
| YouTube mobile (`m.youtube.com`) | **Slow / Stale frame** | Still showing previous PDF.js frame at `+7s` (Tab Tray thumbnail showed YouTube skeleton loading) |

Key logcat GPU/EGL excerpts (`5,297` lines, `24` GPU/WebRender matches; `0` fatal crashes or `lmkd` kills during short capture):

```text
W Adreno-EGL: <qeglDrvAPI_eglCreateContext:2456>: EGL_BAD_ATTRIBUTE
E libEGL  : called unimplemented OpenGL ES API
E Adreno-SC: <CPPShInfoLogMsg:842>: GLSL line 2: Error: extension 'GL_EXT_shader_texture_lod' is not supported
E Adreno-SC: <CPPShInfoLogMsg:842>: GLSL line 2: Error: extension 'GL_EXT_draw_buffers' is not supported
```

### `v0.4.0` Baseline Cold-Start & Memory Benchmarks (`SM-P550`)

- **Cold Start (`scripts/bench-cold-start.sh`, `5` runs, with restored session):**
  - `TotalTime`: **`min=1182 median=1201 max=1789 ms`** (runs: `1789 / 1189 / 1201 / 1182 / 1225 ms`)
  - `WaitTime`: **`min=1216 median=1237 max=1840 ms`**
- **Memory (`scripts/bench-memory.sh`):**

| Scenario | Processes | Total PSS | Total RSS | Max VSZ |
| :--- | ---: | ---: | ---: | ---: |
| `initial-restored` *(1 restored YouTube tab)* | `4` | `253,267 KB` (`247.33 MiB`) | `393,116 KB` (`383.90 MiB`) | `1,472,768 KB` (`1,438.25 MiB`) |
| `1-tab` (`example.com`) | `4` | `375,042 KB` (`366.25 MiB`) | `566,480 KB` (`553.20 MiB`) | `1,540,780 KB` (`1,504.67 MiB`) |
| `3-tabs` (`example.com`, Wikipedia, PDF.js) | `4` | `426,742 KB` (`416.74 MiB`) | `636,172 KB` (`621.26 MiB`) | `1,539,692 KB` (`1,503.61 MiB`) |

## Confirmed Root Causes (Universal Android GPU Compatibility)

1. **Global WebRender & program-binary forcing (`patches/0013-note4-gpu-webrender-compatibility.patch`):** Forces `gfx.webrender.all = true` (bypassing Mozilla's `GfxInfo.cpp` blocklists for Mali-4xx, PowerVR Rogue, and Vivante) and `gfx.webrender.program-binary-disk = true` (conflicting with `GfxInfo.cpp` Bug 1615574, which blocks program binaries on all `Adreno (TM) 3xx` GPUs).
2. **`GL_QCOM_tiled_rendering` only disabled on `Adreno 308` (`gfx/wr/webrender/src/device/gl.rs:1980`):** Upstream only disables `GL_QCOM_tiled_rendering` for `Adreno (TM) 308`, leaving `Adreno (TM) 306` (`SM-P550`) and other `Adreno 3xx` parts exposed to tile corruption and black rectangles (Mozilla Bugs 1843749 & 1847319).
3. **Unconditional accelerated Canvas2D forcing (`GeckoRuntimeManager.kt`):** Emits `gfx.canvas.accelerated: true` and `gfx.canvas.accelerated.async-present: true` unconditionally across every GPU family regardless of blocklist status.
4. **No 2 GB Ultra-Low-RAM tier (`SessionPool` / `EngineTuningProfile`):** Devices with `<= 2.2 GiB` RAM share the 3 GB cache and warm-session limits tuned for Galaxy Note 4.

## Planned Universal GPU Compatibility Matrix (`v0.5.0`)

| GPU Profile | Example Renderers | Key Safe Defaults |
| :--- | :--- | :--- |
| `LEGACY_ADRENO_3XX` | `Adreno (TM) 304/305/306/308/320/330` (`SM-P550`) | Disable `GL_QCOM_tiled_rendering`, disable program-binary disk cache, disable partial present & buffer age, disable optimized shaders, safe Canvas2D fallback |
| `LEGACY_MALI_MIDGARD` | `Mali-T6xx / T7xx / T8xx` (`SM-N910C`) | Disable optimized shaders, partial present & buffer age; preserve verified Note 4 WebRender stability |
| `SWGL_FALLBACK_GPU` | `Mali-4xx`, `PowerVR Rogue G6110`/fence-sync, `Vivante GC7000UL` | Respect `GfxInfo.cpp` blocklists and allow Software WebRender fallback |
| `SAMSUNG_XCLIPSE` | `Samsung Xclipse 920/940` | Keep program binaries enabled, disable eager shader precaching (Bug 2007127) |
| `MODERN_GPU` | `Mali-G51/G76+`, `Adreno 5xx/6xx/7xx` (`SM-G975F`) | Full hardware WebRender, optimized shaders, buffer-age reuse, shader precaching (high-RAM tier) |
