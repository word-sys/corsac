<!-- SPDX-License-Identifier: MPL-2.0 -->
# Galaxy Note 4 (Android 6.0.1) Hardware Bring-Up

## Device Under Test

| Field | Value |
| --- | --- |
| Model | `SM-N910C` |
| Device | `trelte` (Exynos 5433, Mali-T760) |
| Android Version | `6.0.1` |
| SDK / API Level | `23` |
| Primary ABI | `armeabi-v7a` |
| Build Fingerprint | `samsung/treltexx/trelte:6.0.1/MMB29K/N910CXXS2DRI2:user/release-keys` |
| Engine Base | `esr153` (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`) |
| `geckoview-corsac-armv7.aar` SHA-256 | `10eaef7303d45a71d63289eaad770b13b3786028d0c28399a92f9d11fc2a6117` |
| `geckoview_example-debug.apk` SHA-256 | `b881fafdcc0553f5bd831bbf8e8dbb4f5a90f72d0e26fd90d13f27e11340671e` |

## Step 047 — Cold Start & Dynamic Linker Verification

- **Verdict:** `PASS` (Cold Start)
- **Command:**
  `./scripts/device-smoke-test.sh --activity org.mozilla.geckoview_example.GeckoViewActivity --log-out /tmp/corsac-step047-logcat.txt upstream/obj-corsac-armv7/gradle/build/mobile/android/geckoview_example/outputs/apk/debug/geckoview_example-debug.apk org.mozilla.geckoview_example`
- **Install:** `153545414` bytes pushed in `22.092s` (`6.6 MB/s`), `Success`.
- **Launch Timing:** `ThisTime: 623 ms`, `TotalTime: 623 ms`, `WaitTime: 654 ms` (`Displayed org.mozilla.geckoview_example/.GeckoViewActivity: +623ms`).
- **Gecko Lifecycle:** `LAUNCHED` → `MOZGLUE_READY` → `LIBS_READY` → `JNI_READY` → `PROFILE_READY` → `RUNNING`.
- **Logcat Verdict:** `PASS` — `0` `UnsatisfiedLinkError`, `0` `NoSuchMethodError`, `0` `VerifyError`, `0` `NoClassDefFoundError`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `FATAL EXCEPTION`. Only benign API 23 linker warnings (`unused DT entry: type 0x24/0x23/0x25` for relative relocation tags) were observed.

### Live Processes (`adb shell ps`)

| PID | Process | RSS (kB) |
| ---: | --- | ---: |
| `7839` | `org.mozilla.geckoview_example` | `155344` |
| `7943` | `org.mozilla.geckoview_example:gpu_disable_art_image_` | `66336` |
| `8000` | `org.mozilla.geckoview_example:tab_disable_art_image_0` | `67944` |

## Step 048 — WebRender & OpenGL ES 3.0 GPU Stability Audit

- **Verdict:** `PASS` (Hardware WebRender rock-solid on Mali-T760; zero driver crashes, black frames, or tile flickering)
- **SurfaceFlinger GLES:** `ARM, Mali-T760, OpenGL ES 3.1 v1.r7p0-03rel0.e941a8f2c3f57b08b0aebce6b21d4902`
- **Display:** `1440x2560@59Hz scales:4.000000|1.000000 SDR` (`Window Device Pixel Ratios: 4`, `Target Frame Rate: 59`)

### `about:support` Graphics Summary

| Field | Value |
| --- | --- |
| `Compositing` | `WebRender` (Hardware WebRender) |
| `GPU Process` | Enabled & active (`GPUProcessPid: 7943`, unchanged across all stress tests) |
| `GL_VENDOR` | `ARM` (`EGL_VENDOR: ARM`, `EGL_VERSION: 1.4 Midgard-"r7p0-03rel0"`) |
| `GL_RENDERER` | `ARM -- Mali-T760` (`WebGL 1` & `WebGL 2`; unmasked JS: `Mali-T760, or similar`) |
| `GL_VERSION` | `OpenGL ES 3.1 v1.r7p0-03rel0.e941a8f2c3f57b08b0aebce6b21d4902` |
| `AzureCanvasBackend` / `AzureContentBackend` | `skia` |
| `Remote Processes` | `3` (`Web Content: 1 / 2`, `GPU: 1`, `Isolated Web Content: 1`) |

### Decision Log Highlights

| Feature | Decision |
| --- | --- |
| `HW_COMPOSITING` | `default` / `available` |
| `OPENGL_COMPOSITING` | `default` / `available` |
| `GPU_PROCESS` | `default` / `available` |
| `WEBRENDER` | `default` / `available` |
| `WEBRENDER_COMPOSITOR` | `default` / `disabled` (`Disabled by default`) |
| `WEBRENDER_PARTIAL` | `env` / `blocklisted` (`Blocklisted by gfxInfo`) |
| `WEBRENDER_SHADER_CACHE` | `default` / `available` |
| `WEBRENDER_OPTIMIZED_SHADERS` | `env` / `blocklisted` (`Blocklisted by gfxInfo`) |
| `WEBRENDER_SCISSORED_CACHE_CLEARS` | `default` / `available` |
| `WEBGPU` | `env` / `blocklisted` |
| `ACCELERATED_CANVAS2D` | `default` / `available` |
| `BACKDROP_FILTER` | `default` / `available` |
| `CANVAS_RENDERER_THREAD` | `default` / `available` |
| `HARDWARE_VIDEO_DECODING` | `default` / `available` (`VP8_HW_DECODE`, `H264_HW_DECODE`, `HEVC_HW_DECODE` available; `VP9_HW_DECODE`, `AV1_HW_DECODE` unavailable) |
| `HARDWARE_VIDEO_ENCODING` | `default` / `available` (`H264_HW_ENCODE` available) |

### Stress Test Results (CSS3 3D, Canvas 2D, WebGL 2.0 Cube, Rapid Fling Scroll)

- **Test Page:** Served over `adb reverse tcp:8765 tcp:8765` (`http://127.0.0.1:8765/`) with animated CSS3 3D perspective box, animated 2D Canvas, animated WebGL 2.0 rotating RGB cube, and 80 colored cards.
- **Result:** `WEBGL_OK=1`, `GL_VENDOR=ARM`, `GL_RENDERER=Mali-T760, or similar`, `GL_VERSION=WebGL 2.0`, `GL_ERR=0` across `540` rendered frames (`FRAMES_2D=540 FRAMES_GL=540`, ~35.8 FPS during initial 90 frames at `1440x2560`).
- **Visual Check:** Crisp CSS3 3D transforms, smooth 2D Canvas circle animation, sharp WebGL 2.0 cube shading, zero black frames, zero tile flickering, dynamic bottom toolbar hide/show intact across 5 down + 3 up rapid fling swipes.
- **Driver Errors / Crashes:** None. Main (`7839`), GPU (`7943`), and tab (`8000`, `10846`) processes remained live with `0` GL/EGL/WebRender errors in `adb logcat`.
- **Input for Step 049 (Patch `0013`):** Upstream `gfxInfo` already blocklists `WEBRENDER_PARTIAL` and `WEBRENDER_OPTIMIZED_SHADERS` on Mali-T760 `r7p0-03rel0`. Hardware WebRender is stable without needing software fallback; Patch `0013` only needs to codify explicit safety prefs (`gfx.webrender.all` / shader precision guard).

> Note: Loading `about:support` via external `ACTION_VIEW` intent is blocked by Gecko's null-principal policy (`Security Error: Content at moz-nullprincipal:{...} may not load or link to about:support`). Entering `about:support` directly in the address bar works cleanly and displays Corsac branding (`153.9.0esr`).

## Step 049 — Patch 0013: Note 4 GPU WebRender Compatibility

- **Verdict:** `PASS` (Hardware WebRender compatibility prefs codified and verified live on `SM-N910C`)
- **Patch:** `patches/0013-note4-gpu-webrender-compatibility.patch` (`patches/series` now contains `13` patches; `apply-patches.sh --check` OK)
- **Target File:** `mobile/android/app/geckoview-prefs.js`
  - `gfx.webrender.all = true`
  - `gfx.webrender.use-optimized-shaders = false`
  - `gfx.webrender.max-partial-present-rects = 0`
  - `gfx.webrender.allow-partial-present-buffer-age = false`
  - `gfx.webrender.program-binary-disk = true`
- **Artifacts:**
  - `app/libs/geckoview-corsac-armv7.aar`: `78,396,436` bytes, SHA-256 `25175e4c40782a3e3108137c7491712dfb6166a416e4e5163e6d93bafd3fe8d6` (`audit-aar: PASS`, verified inside `omni.ja` `defaults/pref/armeabi-v7a/geckoview-prefs.js`)
  - `geckoview_example-debug.apk`: `165,490,519` bytes, SHA-256 `437026fbd16ac852d47e14c40f3b1668b3631b176a2b9b997b23ce5cbc1beedc` (verified inside `omni.ja`)
- **Note 4 Re-verification:**
  - `device-smoke-test.sh`: `PASS` (`ThisTime: 608 ms`, `TotalTime: 608 ms`, `0` fatal signatures).
  - Live PIDs: `16186` (main), `16337` (GPU), `16395` (`:tab_disable_art_image_9`).
  - `about:support` Decision Log: `Compositing: WebRender`, `GPUProcessPid: 16337`, `WEBRENDER: user / force_enabled (Force enabled by pref)`, `WEBRENDER_PARTIAL: default / disabled (User disabled via pref)`, `WEBRENDER_OPTIMIZED_SHADERS: user / disabled (User disabled via pref)`, `WEBRENDER_SHADER_CACHE: default / available`.

## Step 050 — Modern JavaScript & WebAssembly Smoke Test

- **Verdict:** `PASS` (`0` renderer crashes, `0` fatal `logcat` signatures)

| Test Case | Result | Details |
| --- | --- | --- |
| `https://example.com` | `PASS` | Cold launch `474 ms`; multilingual UTF-8 text rendered cleanly. |
| `https://en.wikipedia.org/wiki/Samsung_Galaxy_Note_4` | `PASS` | Crisp mobile layout, typography, icons, and smooth rapid fling scrolling. |
| `https://github.com/trending` | `PASS` | Navigation, filters, and trending repository cards rendered and scrolled cleanly. |
| `https://webassembly.org/` | `PASS` | Public WebAssembly landing page loaded cleanly. |
| WebAssembly `.wasm` micro-demo (`adb reverse tcp:8766`) | `PASS` | `WASM_OK=1`, `fib(30)=832040`, linear memory `store`/`load` `0x1337beef`, `compile_ms=43.00`, `exec_ms=21.00`. |
| Modern JS (ES2023/ES2024) | `PASS` | `ES2024_OK=1` (`BigInt=true`, `toSorted=true`, `Object.groupBy=true`, `Promise.withResolvers=true`, `structuredClone=true`). |
| DOM Interaction & Keyboard Input (`adb reverse tcp:8767`) | `PASS` | `DOM_KBD_OK=1`, `input="corsac"` entered via input tap/text and verified on button click. |
| Fling Scrolling & Pinch-to-Zoom (`APZ`) | `PASS` | `about:support` confirms `touch input enabled; autoscroll enabled; smooth pinch`; rapid vertical flings on Wikipedia and GitHub stayed responsive. |
| Renderer Stability (`adb logcat`) | `PASS` | `ZERO_FATAL_SIGNATURES` (`0` `SIGSEGV`, `SIGILL`, `FATAL EXCEPTION`, `UnsatisfiedLinkError`, `NoSuchMethodError`, `onCrash`, `onKill`). |

- **Live Processes (`adb shell ps`):** `19393` (main), `19466` (GPU), `19519` (`:tab_disable_art_image_6`), `20045` (`:tab_disable_art_image_22`).
- **Observed Responsiveness:** Snappy page loads, crisp WQHD (`1440x2560`) font/vector rendering, and fast ARMv7 WebAssembly execution (`fib(30)` in `21 ms`).

## Step 051 — HTML5 Video & OpenSL ES Audio Playback Verification

- **Verdict:** `PASS` (Hardware H.264/AAC via `MediaCodec`, software VP9/Opus via `FFVPX`, `cubeb` `OpenSL` ES audio, zero AAudio crashes)

| Test Case | Decoder Path | Result | Details |
| --- | --- | --- | --- |
| H.264 720p + AAC (61.3s) | Hardware `MediaCodec` (`OMX.Exynos.avc.dec` + `OMX.SEC.aac.dec`) | `PASS` | `1280x720`, `total=1806`, `dropped=0`, `ready=4`, `seek_ok=2` (+5s/-5s flush & resume), `AudioFlinger` 48 kHz `pcm16` (`writeErrors=0 underruns=0`). |
| VP9 720p + Opus (61.1s) | Software `FFVPX` (`libmozavcodec.so` / `libgkcodecs.so`) | `PASS` | `yuv420p`, `1280x720`, `total=1798`, `dropped=0`, `ready=4`, `seek_ok=2` (+5s/-5s stop/re-init/resume), true-color rendering confirmed visually. |
| Audio Backend (`cubeb` / `OpenSL`) | `cubeb_opensl.cpp` (`Android version 23`) | `PASS` | `Rate 48000, channels 2, format 2, latency in frames 4800`, `Audio output latency: 60ms`, `Cubeb stream init playback success`, zero AAudio crashes. |
| Live `https://m.youtube.com` | GeckoView | `PASS` | Mobile YouTube shell loaded cleanly; `YT_ZERO_FATAL_SIGNATURES`. |

### API 23 Bug Found & Fixed (Folded into Patch `0010`)

- **Symptom:** Initial VP9+Opus run failed with `NS_ERROR_DOM_MEDIA_FATAL_ERR - Error no decoder found for audio/opus` (`FFVPX: unable to load library /data/app/.../libmozavutil.so`, `Link result: NoProvidedLib`).
- **Root Cause:** On Android 6.0.1 (API 23) with `extractNativeLibs="false"`, Bionic's `dladdr()` returns `".../base.apk"` without `"!/lib/armeabi-v7a/<soname>"` (added in API 24), breaking `PR_GetLibraryFilePathname()`.
- **Fix:** Updated `nsprpub/pr/src/linking/prlink.c` in `patches/0010-audit-and-shim-bionic-api24-26-cpp-symbols.patch` to resolve `MOZ_ANDROID_LIBDIR/<name>` when `dli_fname` ends in `.apk`. Rebuilt `.aar` (`78,396,632` bytes, SHA-256 `10eaef7303d45a71d63289eaad770b13b3786028d0c28399a92f9d11fc2a6117`, `audit-symbols: PASS`, `audit-aar: PASS`) and `geckoview_example-debug.apk` (`165,490,519` bytes, SHA-256 `b881fafdcc0553f5bd831bbf8e8dbb4f5a90f72d0e26fd90d13f27e11340671e`, cold start `591 ms`).

## Step 052 — Multi-Tab & 3 GB RAM Baseline Measurement

- **Verdict:** `PASS` (5 simultaneous heavy tabs settled with `~567.5 MiB` combined `TOTAL PSS`, `~1.1 GiB` free + cached device RAM remaining, `0` OOM kills or crashes)
- **Open Tabs Verified:** `5` (`tabs_button` text = `"5"`):
  1. `https://en.wikipedia.org/wiki/Samsung_Galaxy_Note_4`
  2. `https://github.com/trending`
  3. `https://developer.mozilla.org/en-US/docs/Web/API`
  4. `https://news.ycombinator.com/`
  5. `https://www.bbc.com/news`
- **GC Settle Wait:** `10s` after loading tab 5.

### Per-Process `dumpsys meminfo` (kB)

| PID | Process | `TOTAL PSS` | Private Dirty | `Native Heap` | `Graphics` | `Swap` |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| `26056` | `org.mozilla.geckoview_example` | `175,914` | `147,688` | `0`* | `43,236` | `6,172` |
| `26130` | `org.mozilla.geckoview_example:gpu_disable_art_image_` | `81,688` | `71,732` | `0`* | `41,616` | `6,428` |
| `26184` | `org.mozilla.geckoview_example:tab_disable_art_image_39` | `15,926` | `12,232` | `0`* | `0` | `6,556` |
| `26245` | `org.mozilla.geckoview_example:tab_disable_art_image_33` | `43,737` | `37,004` | `0`* | `0` | `6,548` |
| `26369` | `org.mozilla.geckoview_example:tab_disable_art_image_12` | `80,245` | `72,972` | `0`* | `0` | `6,548` |
| `26482` | `org.mozilla.geckoview_example:tab_disable_art_image_9` | `46,759` | `40,236` | `0`* | `0` | `6,544` |
| `26583` | `org.mozilla.geckoview_example:tab_disable_art_image_10` | `24,526` | `19,044` | `0`* | `0` | `6,544` |
| `26683` | `org.mozilla.geckoview_example:tab_disable_art_image_30` | `112,330` | `98,628` | `0`* | `0` | `6,552` |
| **Combined** | **8 processes** | **`581,125` (~`567.5 MiB`)** | **`499,536`** | **`0`*** | **`84,852` (~`82.9 MiB`)** | **`51,892` (~`50.7 MiB`)** |

\*Android 6 `dumpsys meminfo` reports `Native Heap: 0` for Gecko because allocations go through `mozjemalloc` and are accounted in `Private Dirty` / `TOTAL PSS`. Total `Dalvik Heap` / `Heap Alloc` across the summary row was `31,146` kB (main), `18,480` kB (GPU), and `7,703`–`8,043` kB per `:tab` process.

### Device `/proc/meminfo` & Stability

- `MemTotal: 2,896,008 kB` | `MemFree: 110,996 kB` | `Cached: 1,025,936 kB`
- `SwapTotal: 1,572,860 kB` | `SwapFree: 1,247,432 kB` | `SwapCached: 64,152 kB`
- `logcat` Crash / OOM Check: `0` `OutOfMemoryError`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `FATAL EXCEPTION`, `0` `onCrash` / `onKill`.

## Step 053 — TLS 1.3 & Bundled NSS Root CA Verification

- **Verdict:** `PASS` (Bundled NSS root store validates modern ISRG Root X1 & TLS 1.3 independently of Android 6.0.1's expired system trust store, and rejects expired certificates)

| Endpoint | Expected | Result | Details |
| --- | --- | --- | --- |
| `https://valid-isrgrootx1.letsencrypt.org/` | Valid ISRG Root X1 | `DNS RETIRED` | Returned `ERROR_CATEGORY_URI : ERROR_UNKNOWN_HOST`; substituted active Let's Encrypt ISRG Root X1 endpoints below. |
| `https://helloworld.letsencrypt.org/` | Valid ISRG Root X1 | `PASS` | Redirected to `https://letsencrypt.org/helloworld/`, loaded `"Hello World, Let's Encrypt"`, `Security status changed to 1`. |
| `https://letsencrypt.org/` | Valid ISRG Root X1 | `PASS` | Loaded cleanly, `Security status changed to 1`. |
| `https://tls-v1-2.badssl.com:1012/` | Valid TLS 1.2 | `PASS` | Loaded `"tls-v1-2.badssl.com"`. |
| `https://tls13.1d.pw/` | Active `TLS 1.3` | `PASS` | Rendered `"Successfully connected"` / `"TLS 1.3 OK;"`, `Security status changed to 1`. |
| `https://www.howsmyssl.com/a/check` | Valid TLS handshake | `PASS` | Connected with `Security status changed to 1` (`Load nss start` / `Load nss done`). |
| `https://expired.badssl.com/` | Rejected | `PASS` | Properly blocked: `ERROR_CATEGORY_SECURITY : ERROR_SECURITY_BAD_CERT` (`error category=2 error=50`, `Security status changed to 0`). |

- **Crash / Linker Check:** `0` `SIGSEGV`, `SIGILL`, `FATAL EXCEPTION`, or `UnsatisfiedLinkError`.

## Step 054 — `WebExtensionController` Initialization Check

- **Verdict:** `PASS` (`GeckoRuntime.getWebExtensionController()` initialized cleanly on Android 6.0.1 with zero API 23 errors)
- **Cold Start Timing:** `ThisTime: 477 ms`, `TotalTime: 477 ms`, `WaitTime: 484 ms`.
- **Live Processes (`adb shell ps`):** `28940` (main), `29012` (GPU), `29067` (`:tab_disable_art_image_18`).
- **Logcat Evidence:**
  - `addons.xpi WARN Force scan SCOPE_ALL locations on empty XPIStates locations data` (normal initial scan for `geckoview_example` without built-in addons JSON).
  - Strict error scan: `ZERO_WEBEXT_ERRORS` (`0` `NoSuchMethodError`, `0` `NoClassDefFoundError`, `0` `SecurityException`, `0` `java.nio.file`, `0` `VerifyError`, `0` `UnsatisfiedLinkError`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `FATAL EXCEPTION`).
- **Profile Resolution (`run-as org.mozilla.geckoview_example`):** Profile `files/mozilla/mnqvlwlj.default/` created and populated cleanly with `extensions.json` (`32` bytes), `prefs.js` (`6,691` bytes), `content-prefs.sqlite`, `storage.sqlite`, and `storage/`.
- **API 23 Guard Note:** Patch `0007` replaced `List.of(...)` in `WebExtension.<clinit>()` with `Collections.unmodifiableList(Arrays.asList(...))` during Step 041, preventing an API 23 `NoSuchMethodError` on class initialization.

## Step 055 — Engine-First Gate Sign-Off

### Phase 4 Summary (`SM-N910C`, Android 6.0.1 / API 23, `armeabi-v7a`)

| Gate Criterion | Status | Summary |
| --- | --- | --- |
| Cold Start | `PASS` | `477–623 ms` cold launch, `GeckoThread: RUNNING`, `0` fatal signatures. |
| Linker / Symbol & Bytecode Cleanliness | `PASS` | `audit-symbols`: `11/11` OK; `audit-dex-api23`: `0` unguarded (`1267` classes); `audit-aar`: `minSdk=23`, `armeabi-v7a`, `res=clean`; `apply-patches`: `13/13` OK; API 23 `PR_GetLibraryFilePathname` `dladdr()` fix folded into Patch `0010`. |
| WebRender / GPU | `PASS` | Hardware `WebRender` on `ARM -- Mali-T760` (`OpenGL ES 3.1 v1.r7p0-03rel0`), active `GPUProcessPid`, `540` WebGL 2.0/Canvas2D/CSS3D frames with `GL_ERR=0`, Patch `0013` prefs verified. |
| Modern JS & WebAssembly | `PASS` | `ES2024_OK=1`, `WASM_OK=1` (`fib(30)=832040` in `21 ms`, linear memory OK), `DOM_KBD_OK=1`, live `example.com`, Wikipedia, GitHub Trending, and `webassembly.org` verified. |
| HTML5 Video & OpenSL ES Audio | `PASS` | 61.3s H.264 720p+AAC (`OMX.Exynos.avc.dec` `1806/0` frames, `seek_ok=2`), 61.1s VP9 720p+Opus (`FFVPX` `1798/0` frames, `seek_ok=2`), `cubeb_opensl.cpp` 48 kHz / 60 ms latency, `0` AAudio crashes, live `m.youtube.com` OK. |
| 5-Tab 3 GB RAM Baseline | `PASS` | `581,125 kB` (`~567.5 MiB`) combined `TOTAL PSS` across 8 processes, `~1.1 GiB` free + cached RAM remaining, `0` OOM kills. |
| TLS 1.3 & Bundled NSS Root CA | `PASS` | Let's Encrypt ISRG Root X1 validated independently of API 23 trust store, `TLS 1.3 OK;`, `expired.badssl.com` rejected (`ERROR_SECURITY_BAD_CERT`). |
| `WebExtensionController` Init | `PASS` | Clean cold init on `files/mozilla/mnqvlwlj.default/`, `ZERO_WEBEXT_ERRORS`. |

### Frozen Engine Artifact

| Field | Value |
| --- | --- |
| Artifact | `app/libs/geckoview-corsac-armv7.aar` |
| Size (bytes) | `78,396,632` |
| SHA-256 | `10eaef7303d45a71d63289eaad770b13b3786028d0c28399a92f9d11fc2a6117` |
| Upstream Base | `FIREFOX_153_9_0esr_RELEASE` (`ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`) |
| Patch Series | `13` patches (`patches/0001`–`patches/0013`) |

**ENGINE-FIRST GATE: APPROVED**

Phase 5 standalone Android XML UI shell development is now unlocked.

---

## Phase 6: Fennec XML Chrome, AwesomeScreen & Ultra-Sharp Design System (Step 088)

**Date (UTC):** `2026-12-22T13:47Z`
**Device:** Samsung Galaxy Note 4 `SM-N910C` (`trelte`, Android `6.0.1` / API `23`, `armeabi-v7a`, ADB `4100fe9fe4b813f3`)
**APK:** `app/build/outputs/apk/debug/app-debug.apk` (`152,310,147` bytes, SHA-256 `d9737f590b300957b1c016630b41a50a92690c708088c76adb408369c003fe4f`)

### Verified Results

| Check | Status | Details |
| --- | --- | --- |
| Unit Tests (`:app:testDebugUnitTest`) | `PASS` | `20/20` passed (`SearchEngineStoreTest` `5/5`, `ExternalAppIntentHandlerTest` `7/7`, `UrlClassifierTest` `8/8`). |
| Device Smoke Test & Cold Start | `PASS` | `device-smoke-test: PASS`, `TotalTime: 496 ms`, `WaitTime: 503 ms`, `0` fatal signatures, `sdkVersion:'23'`, `native-code: 'armeabi-v7a'`. |
| Runtime Dependency Fix | `PASS` | Added `org.yaml:snakeyaml:2.2` in `app/build.gradle.kts` (missing POM metadata from local GeckoView AAR caused `NoClassDefFoundError: Lorg/yaml/snakeyaml/LoaderOptions` in `DebugConfig.fromFile`). |
| `SecurityInfoDialog` | `PASS` | Sharp `0dp` dialog rendered `example.com`, `Secure HTTPS`, subject/issuer/TLS protocol (`Cloudflare TLS Issuing ECC CA 3`, `SHA256withECDSA`), Tracking Protection switch (`ON`), `Clear cookies & site data`, and `Close`. |
| `BrowserOverflowMenu` (Top & Bottom) | `PASS` | Sharp `0dp` `PopupWindow` (`1dp` `chrome_divider` border, `0dp` elevation). Opens downward below top toolbar and upward above bottom toolbar (`New tab` at `[384,420][1408,596]`, `Settings` at `[384,2384][1408,2560]`). |
| `AwesomeScreen` & Home Panel | `PASS` | Sharp `0dp` focused URL box (`chrome_accent` border), flat 3-tab strip (`Top Sites`, `Bookmarks`, `History`) with `2dp` active underline, compact `32dp` square `0dp` Top Sites rows (`Wikipedia`, `DuckDuckGo`, `GitHub`, `Example`), empty states (`No bookmarks yet`, `No browsing history yet`). |
| Live Search Suggestions | `PASS` | Typing `"corsac fox"` returned 5 live DuckDuckGo suggestions (`corsac fox`, `corsac fox lifespan`, `corsac fox diet`, `corsac fox adaptations`, `corsac fox predators`). |
| Top / Bottom Toolbar Placement | `PASS` | Top mode: toolbar `[0,96][1440,312]`, divider flush at bottom `[0,308][1440,312]`. Bottom mode: toolbar `[0,2344][1440,2560]`, edge strip flush at top `[0,2344][1440,2352]`, divider `[0,2344][1440,2348]`. |
| Light / Dark Theme Switching | `PASS` | Switching `Light -> Dark -> Light` via `ThemeManager` recreated `BrowserActivity` while retaining the live `GeckoSession` (`Samsung Galaxy Note 4 - Wikipedia` stayed loaded); synced `GeckoRuntimeSettings.preferredColorScheme`. Default on API < 29 is `LIGHT`. |
| Dynamic Toolbar Scroll-Hiding | `PARTIAL` | `DynamicToolbarController` wired to `setDynamicToolbarMaxHeight` / `setVerticalClipping` / `ScrollDelegate` and resets cleanly on `onNewIntent`; during `uiautomator dump`, Note 4 Wikipedia `browser_toolbar` bounds remained `[0,96][1440,312]` (GeckoView `ScrollDelegate.onScrollChanged` did not hide the bar via synthetic `adb input swipe`). |
| Swipe-to-Refresh | `PASS` | Themed with `chrome_surface_elevated` / `chrome_accent` (deliberate framework exception: built-in circular spinner); pull-to-refresh at top completes cleanly with `0` crashes. |
| Sharp Launcher & Vector Icons | `PASS` | All 5 legacy API 23 `0dp` sharp-square PNGs regenerated (`mdpi` `48x48`, `hdpi` `72x72`, `xhdpi` `96x96`, `xxhdpi` `144x144`, `xxxhdpi` `192x192`), adaptive + monochrome XMLs updated, zero `android:roundIcon`, all 13 in-app vector icons use straight geometry with `square` caps and `miter` joins. |

### Open Follow-Up (Non-Blocking)
- Tune `DynamicToolbarController` scroll-hiding sensitivity / `onScrollChanged` behavior on Note 4 hardware once interactive touch testing is done (kept outside Phase 7 scope).

---

## Phase 7: Tab Management & 3 GB RAM Memory-Aware Session Pool (Step 101)

**Date (UTC):** `2026-12-22T14:36Z`
**Device:** Samsung Galaxy Note 4 `SM-N910C` (`trelte`, Android `6.0.1` / API `23`, `armeabi-v7a`, ADB `4100fe9fe4b813f3`)
**APK:** `app/build/outputs/apk/debug/app-debug.apk` (`152,321,863` bytes, SHA-256 `7caed2d2767944b7ac1f2951b4ccdd42f90a8cf99ada7321ec1c0e59a8a560fd`)

### API 23 Hardware Bug Found & Fixed During Step 101
- **Issue:** Initial test hit a deterministic `SIGSEGV (fault addr 0x20)` on the `Renderer` thread inside `io.github.word_sys.corsac:gpu_disable_art_image_` whenever `TabThumbnailManager.capture()` called `GeckoView.capturePixels()`. Mozilla `esr153`'s `UiCompositorControllerParent::RecvRequestScreenPixels` allocates an `AndroidHardwareBuffer` (`AHardwareBuffer`, API 26+), which does not exist on Android 6.0.1 (API 23).
- **Fix (`:app` only; zero `upstream/` edits):** Guarded `geckoView.capturePixels()` with `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` in `TabThumbnailManager.kt`. On API 23–25, normal tabs render a flat `0dp` `240x300` `Bitmap.Config.RGB_565` preview card using semantic theme tokens and persist it atomically as JPEG (`quality = 72`) under `cacheDir/thumbs/`; private tabs never persist thumbnails to disk. Skipped capture on blank / `about:blank` / `about:home` / `about:newtab` URLs. Also guarded `BrowserActivity.switchToTab()` to call `setActive(true)` only when `isActivityStarted`.

### Verified Results

| Check | Status | Details |
| --- | --- | --- |
| Unit Tests (`:app:testDebugUnitTest`) | `PASS` | `33/33` passed (`SearchEngineStoreTest` `5/5`, `SessionPoolTest` `6/6`, `TabStoreTest` `7/7`, `ExternalAppIntentHandlerTest` `7/7`, `UrlClassifierTest` `8/8`). |
| Cold Start (`about:home` Zero Content-Process RAM) | `PASS` | `ThisTime: 524 ms`, `TotalTime: 524 ms`, `WaitTime: 533 ms`; native `HomeView` (`Corsac` wordmark, 4 quick chips, `tab_counter_text="1"`) rendered with **1 process only** (`io.github.word_sys.corsac`, `82,624 kB` RSS; `0` Gecko `:tab` or `:gpu` processes spawned). |
| 12 Distinct Web Pages (9 Normal + 3 Private) | `PASS` | Loaded 9 normal tabs (`example.com`, `iana.org/domains/reserved`, `info.cern.ch`, Wikipedia `Corsac_fox`, `Samsung_Galaxy_Note_4`, `Android_Marshmallow`, `Firefox`, `Privacy`, `Gecko_(software)`) and 3 private tabs (`Cryptography`, `Linux`, `Encryption`) via `TabTrayFragment` UI. |
| Visual Tab Tray & Thumbnails | `PASS` | 2-column `0dp` tile grid rendered real `RGB_565` JPEG thumbnails (`thumb_*.jpg`, ~3.3–3.7 KB each in `cache/thumbs/`) for normal tabs only, zero private thumbnails, and `Tab suspended to save memory` indicator on LRU-evicted background tabs. |
| Private Browsing Isolation & Notification | `PASS` | `tabs.json` contained exactly `9` normal tabs and `0` private URLs/IDs. Ongoing notification `id=1001` (`color=0xff2b1b3d`, `ic_private_mask`, `vis=SECRET`, action `"Close private tabs"`) active while private tabs existed. |
| `am send-trim-memory RUNNING_CRITICAL` | `PASS` | Evicted background warm content process (`tab_disable_art_image_25`, `70,508 kB`), reduced combined `TOTAL PSS` by `67,435 kB` (`-65.9 MiB` / `-14.8%`), zero crashes. |
| Suspended Tab Tap-to-Restore | `PASS` | Tapped suspended `Example Domain` tile in `TabTrayFragment`; restored seamlessly (`url_display = 'example.com'`, `tab_counter_text = '9'`). |
| Undo Close Tab Snackbar | `PASS` | Closing a tab showed `"Tab closed"` / `"Undo"` snackbar; tapping `"Undo"` within 6s restored `www.iana.org/domains/reserved` and preserved count (`8` after earlier expired close committed). |
| Kill & Relaunch Persistence + Private Wipe | `PASS` | After `am force-stop` + relaunch (`526 ms`), normal tabs returned (`tab_counter_text = '8'`, `en.wikipedia.org/wiki/Firefox`), Private tray showed `"No private tabs"`, and notification `id=1001` was no longer active (only historical entry in `mArchive`). |
| Crash / Linker / Fatal Audit | `PASS` | `ZERO_FATAL_SIGNATURES` (`0` `FATAL EXCEPTION`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `NoSuchMethodError`, `0` `NoClassDefFoundError`, `0` `UnsatisfiedLinkError`). |

### `dumpsys meminfo` — Before vs After `am send-trim-memory RUNNING_CRITICAL`

| Process | Before Trim `TOTAL PSS` (kB) | After Trim `TOTAL PSS` (kB) | Delta (kB) |
| --- | ---: | ---: | ---: |
| `io.github.word_sys.corsac` (main) | `199,737` | `199,826` | `+89` |
| `:gpu_disable_art_image_` | `83,819` | `82,663` | `-1,156` |
| `:tab_disable_art_image_14` | `17,548` | `19,167` | `+1,619` |
| `:utility_disable_art_image_` | `11,442` | `11,774` | `+332` |
| `:tab_disable_art_image_15` | `72,855` | `75,044` | `+2,189` |
| `:tab_disable_art_image_25` (evicted) | `70,508` | `0` (terminated) | `-70,508` |
| **Combined Total** | **`455,909` (`445.2 MiB`)** | **`388,474` (`379.4 MiB`)** | **`-67,435` (`-65.9 MiB`, `-14.8%`)** |

**Phase 7 Note 4 Verification: PASS**

---

## Phase 7.5: Firefox 143 Drop-In Replacement Gate (Step 101.6)

**Date (UTC):** `2026-12-22T18:40Z`
**Device:** Samsung Galaxy Note 4 `SM-N910C` (`trelte`, Android `6.0.1` / API `23`, `armeabi-v7a`, ADB `4100fe9fe4b813f3`)
**APK:** `app/build/outputs/apk/debug/app-debug.apk` (`152,326,750` bytes, SHA-256 `d771f1fbe65b48a65c7075bef674486701ea94e3a8da4f476f4f85b9777ee36a`)

### Verified Results

| Check | Status | Details |
| --- | --- | --- |
| Unit Tests (`:app:testDebugUnitTest`) | `PASS` | `48/48` passed (`CustomTabIntentTest` `5/5`, `ExternalIntentTest` `10/10`, `SearchEngineStoreTest` `5/5`, `SessionPoolTest` `6/6`, `TabStoreTest` `7/7`, `ExternalAppIntentHandlerTest` `7/7`, `UrlClassifierTest` `8/8`). |
| Default Browser & Resolver Eligibility | `PASS` | Single `ACTION_VIEW` entry `io.github.word_sys.corsac/.ui.IntentReceiverActivity` registered beside Chrome, Samsung Internet, and Firefox 143 (`dumpsys package`, API 23; no `cmd package`). Unqualified `ACTION_VIEW https://example.com/` routed directly to `BrowserActivity` (`Corsac` set as default browser). |
| Cold & Warm `ACTION_VIEW` (`onNewIntent`) | `PASS` | Cold `https://example.com/` (`ThisTime: 398 ms`, `WaitTime: 533 ms`, `tab_counter_text=1`, `url_display=example.com`) → warm `https://www.iana.org/domains/reserved` (`tab_counter_text=2`, `url_display=www.iana.org/domains/reserved`) → warm `--ez corsac.open_in_active_tab true` `https://example.com/` (`tab_counter_text=2`, `url_display=example.com`). |
| `CustomTabsService` Registration | `PASS` | Pure Kotlin `ICustomTabsService` Binder contract (`CorsacCustomTabsService`) registered under `android.support.customtabs.action.CustomTabsService` alongside Chrome, Samsung Internet, and Firefox 143 (low-RAM warmup guard + hint-only `mayLaunchUrl`; zero extra deps, zero `tools:overrideLibrary`). |
| Ultra-Sharp `CustomTabActivity` Overlay & `"Open in Corsac"` Handoff | `PASS` | `ACTION_VIEW https://info.cern.ch/` with `EXTRA_SESSION=true` and `TOOLBAR_COLOR=-15592942` routed via `IntentReceiverActivity` to `CustomTabActivity` (`custom_tab_domain=info.cern.ch`, `btn_close`/`btn_security`/`btn_share`/`btn_menu` present, contrast-checked toolbar). Tapping `btn_menu` opened sharp `0dp` `PopupWindow` (`Open in Corsac`, `Copy link`, `Share`, `Desktop site`); tapping `"Open in Corsac"` finished `CustomTabActivity` and handed off cleanly to `BrowserActivity` (`url_display=info.cern.ch`, `tab_counter_text=3`). |
| `ACTION_SEND` (`text/plain`) | `PASS` | `"Check https://example.com/send-gate"` extracted URL and opened `example.com/send-gate` (`tab_counter_text=4`). |
| `ACTION_PROCESS_TEXT` (`"Search with Corsac"`) | `PASS` | `"corsac browser"` classified via `UrlClassifier` and opened `duckduckgo.com/?q=corsac+browser&ia=web` (`tab_counter_text=5`). |
| Crash / Linker / Fatal Audit | `PASS` | `ZERO_FATAL_SIGNATURES` (`0` `FATAL EXCEPTION`, `0` `Fatal signal`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `UnsatisfiedLinkError`, `0` `NoSuchMethodError`, `0` `ANR`). |

> Note: Third-party calling apps installed on device (`org.telegram.messenger.web`, `com.fsck.k9`) can bind directly to `CorsacCustomTabsService` and launch `CustomTabActivity` through `IntentReceiverActivity` (no private user conversations were opened during automated verification).

**Phase 7.5 Firefox 143 Replacement Gate: PASS**

### Zero-GMS OAuth2 / WebAuthn Crash Fix (Option 1 — Runtime Prefs)

- **Issue Observed on Note 4:** K-9 Mail → Add Account → Gmail (OAuth2) bound `CorsacCustomTabsService`, launched `CustomTabActivity`, and loaded `https://accounts.google.com/v3/signin/identifier?...&redirect_uri=com.fsck.k9%3A%2Foauth2redirect&client_id=<REDACTED>&login_hint=<REDACTED>&state=<REDACTED>...`. When Google Sign-In probed WebAuthn/Passkeys, GeckoView's `WebAuthnTokenManager` threw `NoClassDefFoundError: [Lcom/google/android/gms/fido/fido2/api/common/Algorithm;` across JNI → `SIGSEGV (fault addr 0x0)` → `WIN DEATH` back to K-9 Mail.
- **Zero-GMS Resolution (Option 1):** Removed `com.google.android.gms:play-services-fido` completely (`0` `com.google.android.gms` / `com.google.firebase` artifacts in `debugRuntimeClasspath` and `releaseRuntimeClasspath`; guarded in `scripts/check-repo-hygiene.sh`). Wrote `corsac-geckoview-config.yaml` via `GeckoRuntimeSettings.Builder.configFilePath(...)` in `GeckoRuntimeManager.kt` (works in both debug and release builds via `org.yaml:snakeyaml:2.2`) to disable `security.webauth.webauthn`, `security.webauth.webauthn_enable_android_fido2`, `security.webauth.webauthn_enable_android_fido2.residentkey`, and `security.webauth.enable_conditional_mediation`, so Google Sign-In falls back cleanly to password/2FA without invoking `WebAuthnTokenManager`.
- **OAuth Redirect Fix:** Extended `ExternalAppIntentHandler` to accept generic RFC 3986 custom app schemes (both double-slash `app.example://oauth2redirect?...` and single-slash `app.example:/oauth2redirect?...`) while keeping browser/payload schemes blocked, and passed verified `android-app://` caller package from `IntentReceiverActivity` into `CustomTabActivity` for seamless return redirects.
- **Separate Upstream API 23 Bug Found (`patches/0014` Candidate):** Once Option 1 eliminated the `WebAuthnTokenManager` crash, `accounts.google.com` stayed alive past the WebAuthn probe and hit an unguarded API 25 field inside the frozen `geckoview-corsac-armv7.aar`: `org.mozilla.geckoview.GeckoEditable.onCreateInputConnection` line `2103` threw `java.lang.NoSuchFieldError: No instance field contentMimeTypes of type [Ljava/lang/String; in class Landroid/view/inputmethod/EditorInfo;` when the page focused an input with empty `typeHint`. Not touched in this `:app`-only turn; requires a one-line `Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1` guard in `GeckoEditable.java` (`patches/0014`, optionally alongside a `WebAuthnTokenManager` guard) on the next `esr153` engine rebuild.

Phase 8 (`Step 102`) is now unlocked.

---

## Phase 8: Bookmarks, History, Downloads & Storage (Step 117)

**Date (UTC):** `2026-12-22T20:03Z`
**Device:** Samsung Galaxy Note 4 `SM-N910C` (`trelte`, Android `6.0.1` / API `23`, `armeabi-v7a`, ADB `4100fe9fe4b813f3`)
**APK:** `app/build/outputs/apk/debug/app-debug.apk` (`150,531,893` bytes, SHA-256 `8aea27053aa5c0fda17f9731ffcb1d44ac516f3ceb836b1b3710b2308f960578`)

### Verified Results

| Check | Status | Details |
| --- | --- | --- |
| Unit Tests (`:app:testDebugUnitTest`) | `PASS` | `68/68` passed across `10` suites (including `StorageRepositoriesTest` `6/6` and `BookmarkHtmlCodecTest` `4/4`; caught and fixed `HistoryRepository.recordVisit()` frecency clock calculation bug). |
| Cold Start & Live `example.com` | `PASS` | `ThisTime: 553 ms`, `TotalTime: 553 ms`, `WaitTime: 570 ms`; `corsac.db` initialized cleanly in WAL mode. |
| Bookmark Star Toggle & Quick Edit Snackbar | `PASS` | Overflow menu `Bookmark page` star inserted `Example Domain` (`https://example.com/`), displayed sharp `"Bookmarked"` / `"Edit"` snackbar, and flipped menu action description to `"Remove bookmark"`. |
| Nested Folders, Breadcrumbs & SAF `bookmarks.html` Round-Trip | `PASS` | Created `Phase8Root` → `NestedChild` with breadcrumb `Bookmarks / Phase8Root / NestedChild`. Exported Netscape HTML `corsac-bookmarks.html` (`568` bytes) to `/storage/emulated/0/Download/` via API 23 SAF DocumentsUI, deleted `Phase8Root` via confirmation dialog, and re-imported `corsac-bookmarks.html` via SAF Open picker; `corsac.db` restored `Phase8Root` (`id=5, parentId=1`), `NestedChild` (`id=6, parentId=5`), and `Example Domain`. |
| History Recording, `:visited` Delegate & `HistoryFragment` | `PASS` | Visited `https://www.iana.org/domains/reserved` and reloaded `https://example.com/`; `corsac.db` `history` table persisted `visitCount` and `frecencyScore`; `HistoryFragment` rendered `Today` group with both URLs. |
| `AwesomeScreen` Live Queries | `PASS` | Typing `"iana"` returned both `History` (`https://www.iana.org/domains/reserved`) and live `Search with DuckDuckGo` suggestions. |
| Real HTTPS Download & API 23 `WRITE_EXTERNAL_STORAGE` Prompt | `PASS` | Loaded `https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf` (PDF.js inline viewer) and tapped `Download` → `Downloaded dummy.pdf` (`13,264` bytes) with `Open` snackbar and `COMPLETED` `FileProvider` row. After revoking `WRITE_EXTERNAL_STORAGE` + `READ_EXTERNAL_STORAGE` (`STORAGE` group), tapping `Download` triggered the API 23 runtime permission dialog (`Allow Corsac to access photos, media and files on your device?`); tapping `Allow` resumed the download automatically with collision rename `dummy (1).pdf` (`13,264` bytes). |
| `blob:` Download | `PASS` | Tapped `<a download="corsac-blob.txt">` backed by `URL.createObjectURL(new Blob(...))`; saved `corsac-blob.txt` (`22` bytes, `"Corsac Phase 8 blob OK"`) and recorded `COMPLETED` row with `content://io.github.word_sys.corsac.fileprovider/downloads/corsac-blob.txt`. |
| `DownloadsFragment` & `FileProvider` `ACTION_VIEW` | `PASS` | Rendered all 3 `COMPLETED` rows (`corsac-blob.txt`, `dummy (1).pdf`, `dummy.pdf`) with status badge, formatted size, and host metadata. Tapping `corsac-blob.txt` launched `com.android.htmlviewer/.HTMLViewerActivity` with `ACTION_VIEW`, `dat=content://io.github.word_sys.corsac.fileprovider/downloads/corsac-blob.txt`, `typ=text/plain`, `flg=0x10000001` (`FLAG_ACTIVITY_NEW_TASK \| FLAG_GRANT_READ_URI_PERMISSION`); `0` `FileUriExposedException`. |
| `SiteDataCleaner` & Clear History | `PASS` | Triggered `SecurityInfoDialog` `"Clear cookies & site data"` on `example.com` (`0` errors/exceptions). `HistoryFragment` → `Clear` → `All time` emptied `corsac.db` `history` table (`HISTORY_AFTER_CLEAR: 0`). |
| Crash / Linker / Fatal Audit | `PASS` | `ZERO_FATAL_SIGNATURES` (`0` `FATAL EXCEPTION`, `0` `Fatal signal`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `NoSuchMethodError`, `0` `NoClassDefFoundError`, `0` `UnsatisfiedLinkError`, `0` `FileUriExposedException`, `0` `ANR`). |

**Phase 8 Note 4 Verification: PASS**

Phase 9 (`Step 118`) is now unlocked.

---

## Phase 10: Polish, Reader Mode, Find in Page & Settings (Step 156)

**Date (UTC):** `2026-12-24T07:19Z`
**Device:** Samsung Galaxy Note 4 `SM-N910C` (`trelte`, Android `6.0.1` / API `23`, `armeabi-v7a`, ADB `4100fe9fe4b813f3`)
**APK:** `app/build/outputs/apk/debug/app-debug.apk` (`150,783,270` bytes, SHA-256 `70e02291f06a5a570f9f5613f7f388d7a7d8cfb656ac33b18cce326df5a9bfaa`)

### Issue Found & Fixed During Bring-Up

- **Reader Mode `nativeMessaging` App Name Schema Bug:** On initial verification, `btn_reader` never appeared and `menu_reader_mode` remained disabled on `en.wikipedia.org/wiki/Corsac_fox`, `en.wikipedia.org/wiki/Fennec_fox`, and `paulgraham.com/avg.html`. Root cause: GeckoView's WebExtension schema (`toolkit/components/extensions/schemas/runtime.json`) enforces `^\w+(\.\w+)*$` on `browser.runtime.connectNative` / `sendNativeMessage`, rejecting `"corsac-reader"` due to the hyphen (silently caught by `try/catch`). Renamed `NATIVE_APP` from `"corsac-reader"` to `"corsacReader"` in `ReaderModeController.kt`, `assets/extensions/corsac-reader/content.js`, and `assets/extensions/corsac-reader/background.js`, bumped `manifest.json` from `1.0.0` to `1.0.1` so AddonManager upgrades cached built-in installs, and added `readerNativeAppMatchesGeckoSchema` in `ExtensionLogicTest.kt`.
- **`about:config` Infinite Spinner (`kBaselineSystemCSP`):** Opening `about:config` showed only its loading spinner because upstream Gecko `esr153` attaches `kBaselineSystemCSP` (`script-src chrome: resource: moz-src:`) when `security.chrome_baseline_csp.enabled` is `true`, blocking inline `onload`/`onclick`/`oninput` handlers in `mobile/shared/chrome/geckoview/config.xhtml` (`IsExemptedFromBaselineSystemCSP` missed Android `about:config`). Added `security.chrome_baseline_csp.enabled: false` to `GeckoRuntimeManager.buildRuntimeConfigYaml` (same setting Thunderbird uses in `StaticPrefList.yaml`) and added `runtimeConfigYamlDisablesBaselineChromeCspAndWebAuthn` in `CorsacPreferencesListenerTest.kt`. *(Optional future `patches/0014` candidate: exempt Android `about:config` directly in `IsExemptedFromBaselineSystemCSP` on the next `esr153` engine rebuild.)*

### Verified Results

| Check | Status | Details |
| --- | --- | --- |
| Local Audits & Tests (Post-Fix) | `PASS` | `audit-xml-api23: OK`, `check-repo-hygiene: OK`, `check-license-headers: OK (149 files checked)`, `./gradlew :app:assembleDebug :app:testDebugUnitTest` (`BUILD SUCCESSFUL`). |
| Reader Mode Extraction & Appearance | `PASS` | Cold launch `https://en.wikipedia.org/wiki/Corsac_fox` (`ThisTime: 631 ms`). `btn_reader` appeared cleanly; toggling extracted the article cleanly. Opened `ReaderAppearanceDialog` (`menu_reader_appearance`): verified Light, Sepia, and Dark themes visually (`screencap`), toggled `Serif` (`selected="true"`), zoomed font `18 px` → `22 px` via `A+`, restored `Light` / `Sans-serif` / `18 px`, and exited cleanly back to `en.wikipedia.org/wiki/Corsac_fox`. *(Minor polish note: URL bar displays `data:text/html;charset...` with warning triangle while in Reader Mode.)* |
| Find in Page | `PASS` | On `en.wikipedia.org/wiki/Corsac_fox`, searching `"fox"` stepped Next `2/53` and Prev `1/53` (and on `Fennec_fox`, `2/99` ↔ `1/99` with active/passive highlights verified visually). Closed cleanly. |
| Request Desktop Site | `PASS` | Toggled `Desktop site` ON; desktop Wikipedia layout with infobox & sidebar verified visually and `menu_desktop_site_checkbox` confirmed `checked="true"`. Toggled back OFF. |
| Share Chooser | `PASS` | Overflow `Share` action launched `android/com.android.internal.app.ChooserActivity`; dismissed cleanly with Back. |
| Add to Home Screen | `PASS` | Opened sharp `dialog_add_shortcut` with Wikipedia favicon preview, editable title (`Corsac fox - Wikipedia`), and URL preview; tapping `Add` delivered `com.android.launcher.action.INSTALL_SHORTCUT` to `com.sec.android.app.launcher`. |
| Save as PDF to Downloads | `PASS` | Overflow `Save as PDF` → chooser → Android 6 SAF `DocumentsUI` (`Download` folder) wrote `Corsac_fox_-_Wikipedia.pdf` (`2,766,401` bytes, verified `%PDF-1.7` header via `dd`). Test PDF removed afterward. |
| Settings: App Dark Mode vs Web Color Scheme | `PASS` | `SettingsActivity` rendered all 5 categories (`Appearance & general`, `Search`, `Privacy & security`, `Advanced`, `About & license`). Switching `App theme` to `Dark` updated native chrome to `#2A2A2E` / `#E8923A` with sharp `0dp` switches while `Website color scheme` stayed `Light` independently (restored `Light` afterward). |
| Live Tracking Protection & Site Permissions | `PASS` | In `Privacy & security`, `Tracking protection` switched live `Strict` → `Standard` → `Strict` with zero crash/restart. `Site permissions` confirmed default policies: `Notifications=Block`, `Location=Ask`, `Camera=Ask`, `Microphone=Ask`, `Autoplay (with sound)=Block`, `Autoplay (muted)=Allow`, `Persistent storage=Ask`. |
| `about:config` | `PASS` | In `Advanced`, `Engine preferences (about:config)` opened warning dialog (`Open about:config?`); tapping `Continue` opened `about:config` cleanly in a Corsac browser tab (`Font size` slider also confirmed disabled while `Automatic font sizing` is `ON`). After the `security.chrome_baseline_csp.enabled: false` fix, verified full pref list rendered (`accessibility.AOM.enabled`, `accessibility.accesskeycausesactivation`, etc.), `Toggle` / `Reset` buttons worked live, filtering `"aboutConfig"` returned `general.aboutConfig.enable` = `true`, and logcat showed `ZERO_CSP_ERRORS` and `ZERO_FATAL_SIGNATURES`. |
| `about:license` & Third-Party Notices | `PASS` | `About & license` showed `0.1.0-esr153 (1)`, `Gecko esr153 (ddb95fa1bb)`, `armeabi-v7a`, `MPL-2.0`, and repository URL. `Third-party notices` dialog rendered bundled notices (including Readability `v0.6.0` and `MPL-2.0` source-offer policy); `Gecko license (about:license)` opened cleanly in a Corsac browser tab (verified visually). |
| Clear Data on Quit | `PASS` | Verified `files/sessions/` held `tabs.json` (`2,009` bytes) + 5 `state_*.json` files. Enabled `Clear data on quit` with `Open tabs` checked; overflow `Quit` appeared and tapping it finished `BrowserActivity` (`mLastPausedActivity ... t8 f`), returned focus to Launcher, cleared all 5 `state_*.json` files and shrank `tabs.json` to `23` bytes; relaunch opened fresh `about:home` (`tab_counter_text=1`, `ThisTime: 168 ms`). Restored `pref_clear_on_quit=false` afterward. |
| Crash / Linker / Fatal Audit | `PASS` | `ZERO_FATAL_SIGNATURES` (`0` `FATAL EXCEPTION`, `0` `Fatal signal`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `UnsatisfiedLinkError`, `0` `NoSuchMethodError`, `0` `NoClassDefFoundError`, `0` `FileUriExposedException`, `0` `ANR in io.github.word_sys.corsac`). |

**Phase 10 Note 4 Verification: PASS**

Phase 11 (`Step 157`) is now unlocked.

