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

## Universal GPU Compatibility Matrix (`v0.5.0`)

| GPU Profile | Example Renderers | Key Safe Defaults |
| :--- | :--- | :--- |
| `LEGACY_ADRENO_3XX` | `Adreno (TM) 304/305/306/308/320/330` (`SM-P550`) | Default to **Software WebRender (`SWGL`)** in `Auto` mode (`SM-P550` verified glitch-free); manual Hardware WebRender override keeps `GL_QCOM_tiled_rendering` off, program-binary disk cache off, partial present & buffer age off, optimized shaders off, and safe Canvas2D fallback |
| `LEGACY_MALI_MIDGARD` | `Mali-T6xx / T7xx / T8xx` (`SM-N910C`) | Disable optimized shaders, partial present & buffer age; preserve verified Note 4 WebRender stability |
| `SWGL_FALLBACK_GPU` | `Mali-4xx`, `PowerVR Rogue G6110`/fence-sync, `Vivante GC7000UL` | Respect `GfxInfo.cpp` blocklists and allow Software WebRender fallback |
| `SAMSUNG_XCLIPSE` | `Samsung Xclipse 920/940` | Keep program binaries enabled, disable eager shader precaching (Bug 2007127) |
| `MODERN_GPU` | `Mali-G51/G76+`, `Adreno 5xx/6xx/7xx` (`SM-G975F`) | Full hardware WebRender, optimized shaders, buffer-age reuse, shader precaching (high-RAM tier) |

## Samsung Galaxy Tab A 9.7 S Pen (`SM-P550`) — `v0.5.0` Verification

- **Date (UTC):** `2026-12-30`
- **Serial:** `14da31450c78dd8e`
- **Build Under Test:** Corsac `armeabi-v7a` release build (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, `16` patches, R8-minified, debug-signed locally for QA)
- **OS / Display / RAM:** Android `7.1.1` (API `25`), `1024×768` landscape (`768×1024 @ 160 dpi`, `4:3`), `1,890 MiB` reported RAM (`Ultra-Low 2 GB` tier)

### `Engine diagnostics` Readout (`Auto` Mode)

```text
Target ABI & Android API : armeabi-v7a · API 25
Device Memory Class      : 1890 MiB · Tier: Ultra-Low 2 GB
GPU & GLES Driver        : Qualcomm · Adreno (TM) 306 · OpenGL ES 3.0 V@145.0 AU@ (GIT@I750f7f2fa6)
Graphics Mode & GPU Class: Auto -> Software WebRender · Legacy Adreno 3xx
Hardware AV1 Decoder     : Unavailable (software only)
Active Tuning Profile    : Ultra-Low 2 GB (mode: Auto (device-adaptive))
Content Isolation        : High-value origins (2) · 1 proc · Prelaunch off
JavaScript & Spectre JIT : Ion + Baseline + Wasm · Spectre mitigations active
SpiderMonkey GC & Nursery: Single-threaded · 256/8192 KiB
JS Bytecode Cache        : Performance (1 · 2 fetches, >=1 KiB)
WebRender & Visuals      : Buffer age: Off · Precache: Off · Backdrop: Off · Scroll anim: Off
```

### Root-Cause Discovery on `Adreno (TM) 306` (`V@145.0`)

Even with `patches/0016-universal-android-gpu-webrender-compat.patch` confirmed inside `libxul.so` (`FEATURE_FAILURE_ADRENO_3XX_OPTIMIZED_SHADERS` and `FEATURE_FAILED_CANVAS_2D_HW` both present), live testing under **Hardware WebRender** on `SM-P550` **still reproduced** the exact `v0.4.0` black-tile corruption:

- Toolbar ended at `Y = 78 px`.
- Content rendered cleanly for **exactly `512 px`** (`Y = 78` to `Y = 590 px`, covering `Tile 1`, `Tile 2`, and the top half of `Tile 3`–`Tile 4`).
- Below `Y = 590 px` (the WebRender `512 px` Picture Cache tile-row boundary), every tile rendered **solid pitch-black with 1–3 px colored slivers along the left edge**.
- Switching `LEGACY_ADRENO_3XX` to default to **Software WebRender (`SWGL`)** in `Auto` mode (`GpuCompatibilityDetector.kt`) completely eliminated the corruption across every test scenario, while keeping manual `Hardware WebRender` opt-in available in Settings (`Graphics compatibility mode`).

### Before vs. After Visual Verification (`SM-P550`)

| Scenario | `v0.4.0` (HW WebRender) | `v0.5.0` (`Auto` → SW WebRender) |
| :--- | :--- | :--- |
| Native XML chrome (`about:home`) | Clean | **Clean** (`1024×768` crisp toolbar, quick chips, Top Sites) |
| Local `/gpu_test.html` (Canvas2D + WebGL2 + 6 CSS `will-change` gradient/shadow tiles) | **Black tiles below `512 px`** (`Tile 3`–`Tile 6`) | **PASS (100% clean)** — Canvas2D (`Frame 120`), WebGL2 quad, all 6 tiles, and scrolled bottom footer sharp with zero artifacts; dynamic toolbar hid smoothly |
| Wikipedia (`en.wikipedia.org/wiki/Corsac_fox`) | Clean (static) | **PASS** — crisp text, photo, padlock, and Reader Mode icon |
| Inline PDF.js (`compressed.tracemonkey-pldi-09.pdf`) | Clean | **PASS** — crisp first page render |
| YouTube mobile (`m.youtube.com`) | Stale PDF.js frame at `+7s` | **PASS** — fresh YouTube UI with zero stale frame |
| Theme Studio (`AMOLED Pure Black`) | — | **PASS** — preview/buttons/cards switch immediately to pure black *(minor polish noted: underlying Settings row background & editor field keep light styling until reopened)* |
| Opt-in Tablet Tab Strip (`4:3`) | — | **PASS** — crisp `36 dp` horizontal strip across `4` tabs with active accent border & `+` button |
| Content process `:tab` `kill -9` test | — | **N/A (non-root)** — Android `7.1.1` shell returned `Operation not permitted` on killing non-debuggable app `:tab` PID `2905` |
| Physical hardware keyboard shortcuts | — | **N/A** — no USB/Bluetooth keyboard attached during tablet QA (covered by unit tests) |

### Logcat & Viewport Notes

- **QA Logcat (`3,941` lines):** `0` fatal crashes, `0` `lmkd` kills, `0` WebRender/`GFX1-` errors; `2` `EGL_BAD_ATTRIBUTE`, `1` `called unimplemented OpenGL ES API`, and `6` `Adreno-SC` GLSL lines emitted only during WebGL feature probing on `m.youtube.com` (down from `24` GPU/WebRender matches in `v0.4.0`).
- **Post-Benchmark Logcat (`41,700` lines):** `0` fatal crashes, `0` real `lmkd` kills (`21` `Killing ... corsac` entries were strictly `stop io.github.word_sys.corsac` from `am force-stop`/`pm clear`).
- **Viewport Scaling Note:** Fixed-width pages specifying `<meta name="viewport" content="width=850" />` without `initial-scale` (such as Speedometer 3.1) scale to `1024 / 850 = 1.205×` in landscape under standard Gecko `VIEWPORT_MODE_MOBILE`. Mobile viewport remains the default per product preference; normal `width=device-width` sites render at exact `1.0×`.

### `SM-P550` Memory & Cold-Start Comparison (`v0.5.0` vs. `v0.4.0`)

| Metric | `v0.4.0` (HW WebRender) | `v0.5.0` (`Auto` → SW WebRender) | Delta |
| :--- | ---: | ---: | ---: |
| Cold Start — restored `example.com` (median `TotalTime`) | `1,201 ms` (`max 1,789 ms`) | **`1,107 ms`** (`max 1,133 ms`) | **`-94 ms` (`-7.8%`)** |
| `1-tab` Total PSS (`example.com`, `4` procs) | `375,042 KB` (`366.25 MiB`) | **`211,874 KB` (`206.91 MiB`)** | **`-163,168 KB` (`-43.5%`)** |
| `3-tabs` Total PSS (`example.com`, Wikipedia, PDF.js, `4` procs) | `426,742 KB` (`416.74 MiB`) | **`370,095 KB` (`361.42 MiB`)** | **`-56,647 KB` (`-13.3%`)** |
