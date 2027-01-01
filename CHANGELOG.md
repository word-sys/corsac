# Changelog

All notable changes to Corsac are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

> Corsac is an independent open-source browser licensed under the Mozilla Public License 2.0 (`MPL-2.0`), built on a clean Firefox ESR 153 GeckoView base. It is not affiliated with, endorsed by, or sponsored by Mozilla.

## [Unreleased]

## [0.6.0] - 2027-01-01

### Added

#### Native Privacy, Media & Zero-Bloat Usability
- **Native Cookie Banner Auto-Reject:** Wired ESR 153's built-in `cookiebanners.service.mode` and `cookiebanners.service.mode.privateBrowsing` (`Off` / `Reject only` / `Reject or accept`) in Settings → Privacy with `0 MiB` extension RAM overhead, integrated into Privacy Profiles and `.corsac-backup`.
- **Link Long-Press Background & Container Actions:** Added **Open in background tab** (with `"Tab opened · SWITCH"` snackbar leaving the active tab intact) and **Open in container…** (disabled in Private tabs) to `WebContextMenuDialog`.
- **AwesomeScreen Quick Actions & Local Inline Autocomplete:** Added a compact current-page action bar (`Copy` / `Share` / `Edit`) when opening `AwesomeScreen` from a web page, plus zero-network local inline domain autocomplete ranked by Bookmarks and History frecency (strictly isolated from Private mode).
- **Fullscreen HTML5 Video Picture-in-Picture (API 26+):** Added `Build.VERSION_CODES.O`–guarded `PictureInPictureParams` entry on user-leave-hint during fullscreen HTML5 video playback (toggleable in Settings → Appearance; cleanly hidden on Android 6.0–7.1 / API 23–25).
- **Global & Per-Site Autoplay Policy:** Wired GeckoView native `VALUE_AUTOPLAY_AUDIBLE` / `VALUE_AUTOPLAY_INAUDIBLE` into global Privacy defaults and per-origin overrides (`Allow` / `Block Audio` / `Block Audio & Video`) inside `SecurityInfoDialog` (session-only in Private Browsing).
- **Reader Mode Native Text-to-Speech (API 23+):** Added zero-dependency Android `TextToSpeech` playback (**Listen to article**) inside Reader Mode with play/pause/stop and playback speed controls, releasing TTS automatically on Reader exit or tab close.
- **Power-User Tab & Privacy Controls:** Added **Sleep background tabs** in Tab Tray overflow (immediately suspending inactive, unpinned, non-media tabs for instant RAM relief), **Bookmark all tabs** and **Export open tabs** (Markdown / URL list via share sheet or SAF), and an opt-in **Burn session** panic action (with confirmation) wiping open/private tabs, history, cookies, site storage, cache, and favicons before exiting cleanly.
- **Downloads v2 & Encrypted Backup v2:** Added a custom SAF download folder picker, inline **Retry** for failed/cancelled downloads, live search bar, and status filter chips (`All` / `Active` / `Completed` / `Failed`) in `DownloadsFragment`. Upgraded `.corsac-backup` (`SCHEMA_VERSION = 2`, backward-compatible with `v0.3.x`–`v0.5.x` archives) to include **Pinned Tabs** and an installed add-on ID manifest offering one-tap AMO reinstall after restore.

### Improved

#### True 2-Stage CS-PGO Engine (`engine-esr153-ddb95fa1bb32-v0.6.0`), Startup Split & Runtime Efficiency
- **Dual-ABI 17-Patch CS-PGO Rebuild:** Added `Patch 0017` enabling Android Stage-2 CS-PGO `.profraw` dumping (`CORSAC_CS_PROFILE_GENERATE`) and rebuilt both `armeabi-v7a` (`79,533,593 B`) and 16 KB ELF-aligned `arm64-v8a` (`82,723,277 B`) GeckoView AARs with true 2-stage CS-PGO (`100%` Rust PGO coverage preserved: `16,725` `arm64-v8a` / `16,733` `armeabi-v7a` functions), `Cross-ThinLTO`, `ExtTSP`, `arm64-v8a` Machine Function Splitting, `-fomit-frame-pointer`, LLD native `--call-graph-profile-sort`, and unused subsystem stripping (`--disable-webspeech --disable-parental-controls`).
- **Lazy Cold Start & R8 Startup DEX Split:** Deferred `CorsacDatabase` and `ExtensionManager` initialization off cold-home `onCreate()`, applied saved toolbar position once, converted `GeckoView` in `activity_browser.xml` to a lazy `<ViewStub>` on `about:home`, enabled AGP 8.7.3 R8 DEX startup optimization (`baselineProfiles/startup-prof.txt`, `DEX_COUNT=2`), and refreshed `app/src/main/baseline-prof.txt`.
- **ESR 153 Runtime Prefs & App RAM/Battery Cleanup:** Added navigation stencil caching, async script speculation, adaptive disk-cache chunk caps, `dom.ipc.keepProcessesAlive.web: 0` on 2–3 GB tiers, `surfacecache` discard tuning, background timer/video throttling (`media.suspend-bkgnd-video.enabled: true`), tighter GC allocation thresholds, a shared timeout-capable `CorsacExecutors` IO pool (`allowCoreThreadTimeOut(true)`), silent `TabStore` serialized-state updates, SHA-256 `SessionStateSerializer` write dedupe, change-gated toolbar/back callbacks, and RAM-tier bitmap caches with `RGB_565` monograms.
- **Verified Two-Device Benchmarks:**
  - **Galaxy S10+ (`arm64-v8a`, Android 12):** **`8.70`** Speedometer 3.1 median (`8.68 / 8.74 / 8.70`, peak iteration **`9.25`**, **`+0.24` / `+2.8%`** vs. `v0.5.0`'s `8.46`, **`+0.01`** vs. live Firefox `8.69`), **`240 ms`** clean cold start (`-4.4%` vs. `v0.5.0`), **`1,224.54 ms`** cold-link FCP (`-2.0%` vs. `v0.5.0`), **`0.00%`** median scroll jank (`p50=9.0 ms`), **`54.33 MiB`** `idle-home` PSS (`-5.7%`), **`1,262.43 MiB`** `5-tabs` PSS (**`-13.4%`** vs. `v0.5.0`, dropping **`-41.5%`** to `738.62 MiB` after **Sleep background tabs**).
  - **Galaxy Note 4 (`armeabi-v7a`, Android 6.0.1 / API 23):** **`2.05`** Speedometer 3.1 median (`2.07 / 2.05 / 2.05`, mean `2.06`, `TodoMVC-jQuery` **`-94.1 ms`** vs. `v0.5.0`), **`420 ms`** clean cold start (`-3.4%` vs. `v0.5.0`), **`407 ms`** restored cold start (`-8.5%` vs. `v0.5.0`), **`581.53 MiB`** `5-tabs` PSS (**`-3.4%`** PSS / **`-16.7%`** RSS vs. `v0.5.0`), and **`+93.08 MiB`** free RAM reclaimed via **Sleep background tabs**.

### Fixed
- **Home Downloads Chip, Reader URL & Theme Studio Refresh:** Routed the `about:home` Downloads chip directly to `DownloadsFragment`, displayed the clean original article host/URL (with Reader indicator and preserved copy/share URL) during Reader Mode, and refreshed Theme Studio editor inputs and parent `SettingsActivity` immediately on palette switch.
- **CI Reliability:** Added Gradle/Robolectric jar caching with transient HTTP `429` retry handling in CI and replaced fixed `Thread.sleep` waits in unit tests with deterministic main-looper condition polling.

## [0.5.0] - 2026-12-31

### Added

#### Universal GPU Compatibility & 2 GB RAM Tier
- **Patch `0016` & `GpuCompatibilityDetector`:** Added automatic GPU classification across legacy Adreno 3xx, Mali Midgard/Utgard, PowerVR, Vivante, Tegra, and modern GPUs, paired with a **Graphics compatibility** override selector in Settings → Advanced and live GPU, AV1, and RAM-tier readouts in `Engine Diagnostics`.
- **`ULTRA_LOW_RAM_TUNING` (2 GB Devices):** Added a dedicated tuning profile for devices with `<= 2.2 GiB` RAM capping warm content sessions to `1` and tightening JS nursery and image cache budgets.

#### Reliability, Crash Recovery & Android 15/16 (`targetSdk = 35`)
- **Tab Crash/Kill Recovery & Loop Guard:** Added graceful `onCrash`/`onKill` recovery with `SessionRestoreGuard` crash-loop protection, a zero-telemetry local crash/OOM inspector (`LocalCrashInspector` using Android 11+ `ApplicationExitInfo`), and a low-storage download preflight guard.
- **Android 15/16 Edge-to-Edge & Predictive Back:** Bumped `targetSdk` to `35` (preserving `minSdk = 23`), wired `WindowInsetsCompat` edge-to-edge padding across all activities and all 5 full-screen `DialogFragment`s, added `WindowInsetsAnimationCompat` IME glide for bottom-docked toolbars, and migrated back handling to `OnBackPressedDispatcher`.

#### Daily-Driver Usability
- **Background Media Playback:** Added opt-in background media playback with API-23-safe `MediaStyle` lock-screen notification controls (`BackgroundMediaController` + `MediaActionReceiver`).
- **Offline Save Page:** Added **Save page offline** snapshot support (`SavePageHelper`) writing self-contained files to `Downloads` and reopening cleanly inside Corsac.
- **Gestures, Tab Tray & Quick Menus:** Added vertical toolbar pull-to-tab-tray, Tab Counter long-press quick menu (`TabCounterMenuPopup`), horizontal Tab Tray swipe-to-close with Undo, gesture haptics, **Recently Closed Tabs** (last 10 normal tabs, zero Private tabs), and **Pin Tab** (exempt from auto-sleep, swipe-close, and Close All).
- **Tablet & Hardware Keyboard Support:** Added desktop-class hardware keyboard shortcuts (`Ctrl+T/W/L/F/R/Tab`, `Alt+←/→`), split-screen/multi-window session preservation, and an opt-in pure-XML tablet tab strip (`sw600dp` / landscape).
- **Reader, Selection & Per-Site Controls:** Added Reader Mode dark-palette auto-matching and estimated reading time (`~N min read`), floating web text-selection `"Search with <Engine>"` (`CorsacSelectionActionDelegate`), per-origin zoom memory with URL-bar override badge, per-origin custom User-Agent override, one-tap **Clear data for this site**, and AwesomeScreen one-tap search engine switcher chips.
- **Benchmark Harness:** Added `scripts/bench-scroll-jank.sh` (`gfxinfo` frame percentiles) and `scripts/bench-cold-link.sh` (monotonic `ACTION_VIEW` cold-launch-to-FCP).

### Improved

#### Broadened Cross-PGO, LLD Layout & ExtTSP/MFS Engine (`engine-esr153-ddb95fa1bb32-v0.5.0`)
- **Dual-ABI 16-Patch Rebuild:** Rebuilt both `armeabi-v7a` (`79,390,522 B`) and 16 KB ELF-aligned `arm64-v8a` (`82,669,775 B`) GeckoView AARs with broadened real-world Cross-PGO profiles (`16,725` `arm64-v8a` / `16,733` `armeabi-v7a` Rust functions profiled), safe LLD layout flags (`--icf=safe`, `-z keep-text-section-prefix`, `--pack-dyn-relocs=android`, `-O2`), ExtTSP block placement, `arm64-v8a` Machine Function Splitting, and an API 23 `DT_RELR` guard in `scripts/audit-aar.sh`.
- **Runtime, Network & Shader Cache Hardening:** Added hardware `MediaCodec` AV1 decoder gating (disabling AV1 where software-only), zero-IPC process detection, `ACTION_VIEW` cold-link fast path, URL-bar-tap `warmUp()`, `setPriorityHint`, adaptive BFCache depth, HTTP 103 Early Hints with local-only touch-down preconnect, `128 MiB` SpiderMonkey nursery on high-RAM 64-bit devices, and explicit `shader-cache` protection in `cacheDir` cleanups.
- **Startup, Flash I/O & ART Profile Tuning:** Added lazy per-tab `state_<id>.json` cold-start loading, unchanged-state `fsync` skip and coalesced `TabManager.persistAsync()`, non-blocking startup non-theme pref preloading, throttled `FaviconCache` sweeps with reused `GeckoWebExecutor`, `resourceConfigurations += listOf("en")`, and a refreshed ART Baseline Profile (`app/src/main/baseline-prof.txt`).
- **Verified Three-Device Benchmarks:**
  - **Galaxy S10+ (`arm64-v8a`, Android 12):** **`8.46`** Speedometer 3.1 median (`8.49 / 8.46 / 8.17`, peak iteration **`9.03`** — **`+0.14` / `+1.7%`** vs. `v0.4.0`'s `8.32` and **exact tie** with live Firefox `162.0.2`'s `8.46`), **`251 ms`** clean cold start, **`1,249.12 ms`** cold-link FCP, **`0.00%`** median scroll jank (`p50=8.0 ms`), `57.60 MiB` `idle-home` PSS.
  - **Galaxy Note 4 (`armeabi-v7a`, Android 6.0.1 / API 23):** **`2.06`** Speedometer 3.1 median (`2.14 / 2.06 / 2.06`, **`+0.04` / `+2.0%`** vs. `v0.4.0`'s `2.02`), **`435 ms`** clean cold start (`-16.7%` vs. `v0.1.0`), **`445 ms`** restored cold start (`-23.7%` vs. `v0.1.0`), **`274.54 MiB`** `1-tab` PSS (`-30.2%` vs. `v0.1.0`), **`508.44 MiB`** with `uBlock Origin` + `Dark Reader` (13 tabs open).
  - **Galaxy Tab A 9.7 (`SM-P550`, `Adreno 306`, 2 GB RAM, 4:3):** **100% glitch-free** rendering via automatic Software WebRender, **`206.91 MiB`** `1-tab` PSS (**`-43.5%`** vs. `v0.4.0`), **`361.42 MiB`** `3-tabs` PSS (**`-13.3%`** vs. `v0.4.0`), **`1,107 ms`** restored cold start (**`-7.8%`** vs. `v0.4.0`), **`5.92%`** median scroll jank (`p50=9.0 ms`), **`1.06`** Speedometer 3.1 median.

### Fixed
- **Adreno 3xx Tile Corruption (`SM-P550`):** Defaulted `LEGACY_ADRENO_3XX` to Software WebRender (`SWGL`) in `Auto` mode alongside `Patch 0016` (manual Hardware WebRender override preserved), eliminating solid-black tile corruption below the `512 px` picture-cache row boundary.
- **Live OS Dark-Mode Sync & Multi-DPI Polish:** Synced live `Follow system` OS theme changes without restart, shortened `BROWSE ADD-ONS` so `640 dpi` (`Note 4`) `Extensions` buttons never ellipsize (`176 px == 176 px`), improved Theme Studio dark `SwitchCompat` contrast, and refined `sw600dp` 4:3 tablet spacing.
- **Tab Stacking & UA/Desktop Conflict Fixes:** Fixed cold-start `EXTRA_OPEN_IN_ACTIVE_TAB` tab stacking in `TabManager.restoreOrCreateInitialTab()` / `BrowserActivity` and cleared conflicting custom User-Agent overrides when toggling `Request Desktop Site`.
- **Deterministic CI & Autofill Verification:** Added shared `TestStateResetRule` eliminating cross-suite Robolectric state leakage, and verified live **Bitwarden** Autofill on Galaxy S10+ (`docs/AUTOFILL_QA.md`).

## [0.4.0] - 2026-12-29

### Added

#### Theme Studio, Curated Palettes & Multi-Shape UI
- **5 New Curated Built-In Palettes (10 Total):** Added WCAG-AA-verified **Nord**, **Catppuccin Mocha**, **Solarized Dark**, **Gruvbox Dark**, and **Slate Blue** alongside Follow system, Ultra-Sharp Light, Ultra-Sharp Dark, AMOLED Pure Black, and Classic Gray.
- **Pure-XML Theme Studio (`ThemeStudioFragment`):** Added a live Theme Gallery & Custom Theme Studio accessible from Settings → Appearance & general with an interactive mini-browser preview card, preset/custom swatch carousel, RGB/HSL/hex token editor with live WCAG contrast warning badge, duplicate/delete/reset, and SAF JSON export/import.
- **Opt-In Runtime Shapes & Toolbar Density (`CorsacDrawableFactory`):** Added **`UiShapeStyle`** (`Sharp 0dp` default, `Subtle 4dp`, `Rounded 10dp`, `Pill 18dp`), **`ToolbarDensity`** (`Compact` / `Standard` / `Comfortable`), and **Show card borders** toggle applied live across toolbars, chips, cards, popups, dialogs, and switches via `ThemeApplier` and `ResolvedThemeTokens`.
- **Encrypted Backup Sync:** Extended `.corsac-backup` export/import (`BackupRepository`) with `customThemes`, `appTheme`, `uiShapeStyle`, `toolbarDensity`, `showCardBorders`, and `about:home` layout toggles while staying backward-compatible with `v0.3.x` archives.

#### Daily-Driver UX & Real-Time Downloads
- **Horizontal URL Bar Swipe Tab Switching:** Swipe left/right on the address bar to move between open tabs in the same privacy mode (toggleable in Appearance settings, default on).
- **Long-Press Back/Forward Session History Sheet:** Added per-tab history snapshots (`SessionHistoryDelegate` + `TabHistoryPopup`) to jump directly across back/forward entries from the overflow menu.
- **Tab Tray Live Search & Container Badges:** Added a toggleable live search bar in `TabTrayFragment` (auto-shown at `>= 4` tabs) and themed container chips showing `ALL (N)` and per-container counts.
- **Customizable `about:home` Layout:** Added independent Appearance toggles to show/hide the brand wordmark, quick action chips, and Top Sites grid while keeping zero-Gecko cold start.
- **Real-Time Download Progress & Controls:** Inserted `RUNNING` rows immediately on download start with live throttled progress (`downloadedBytes`, `totalBytes`, speed), inline **Pause / Resume** (HTTP `Range` `206` with clean restart fallback) and **Cancel** buttons in `DownloadsFragment`, active system `DownloadManager` polling, and ongoing silent progress notifications with Pause/Resume/Cancel actions (`DownloadNotificationController` + `DownloadActionReceiver`).
- **Engine Diagnostics & Speedometer 3.1 Runner:** Added read-only `Engine Diagnostics` dialog in Settings and reusable `scripts/bench-speedometer.sh` (with single-tab isolation, warmup, and cooldown).

### Improved

#### Cross-Language LTO + Per-ABI Cross-PGO Engine (`engine-esr153-ddb95fa1bb32-v0.4.0`)
- **LLVM 21 Toolchain Match:** Pinned **Rust `1.94.1`** alongside **Mozilla Clang `21.1.8`** so both compilers emit matching LLVM `21.1.8` bitcode.
- **True Cross-Language LTO & Per-ABI Cross-PGO:** Upgraded `mozconfig`, `mozconfig-arm64`, and `scripts/build-geckoview-pgo.sh` to `--enable-lto=cross` (`thin`) and per-ABI `--enable-profile-generate=cross` / `--enable-profile-use=cross` covering both C++ and Rust (Stylo CSS + WebRender).
- **Native Device PGO Profiles:**
  - `arm64-v8a` (Galaxy S10+): `18` `.profraw` files, `483,781` functions (`7,044` Rust), `57.46B` executed counts, `391 KiB` jarlog; `libxul.so` shrunk **`-5.12 MiB`** uncompressed (`159.49 → 147.22 MiB`), hash-mismatch warnings dropped `20,221 → 94` (**`-99.54%`**).
  - `armeabi-v7a` (Galaxy Note 4): `11` `.profraw` files, `482,655` functions (`16,733` Rust), `27.73B` executed counts, `391 KiB` jarlog; `libxul.so` shrunk **`-1.67 MiB`** uncompressed (`119.94 → 112.71 MiB`), hash-mismatch warnings dropped to `93`.
- **Modern Isolation, SpiderMonkey GC & Shell Hot Paths:** Enabled `dom.ipc.processCount = 4`, `dom.ipc.processPrelaunch.enabled = true`, `fission.webContentIsolationStrategy = 1` (unlocking Spectre-free isolated content), `gc_parallel_marking`, `self_hosted_cache`, `baselinejit.offthread_compilation_strategy = 3`, `64/128/32 MiB` caches, WebRender buffer-age reuse, and Canvas2D cache capping on legacy 3 GB devices; optimized `ThemeController` (`ThreadLocal<TypedValue>`), `BrowserToolbarView`, and `HomeView` hot paths, and refreshed `app/src/main/baseline-prof.txt`.
- **Verified Speedometer 3.1 Wins vs. Firefox on Both Devices:**
  - **Galaxy S10+ (`arm64-v8a`):** **`8.32`** median (`8.32 / 8.33 / 7.86`) vs. Firefox `162.0.2` live **`7.79`** (**`+0.53` / `+6.8%`**; **`+1.33` / `+19.0%`** vs. `v0.3.1`'s `6.99`); cold start median **`265 ms`**; `idle-home` **`50.46 MiB` PSS**.
  - **Galaxy Note 4 (`armeabi-v7a`, Android 6.0.1):** **`2.02`** median (`2.02 / 2.01 / 2.03`) vs. Firefox `143.0.4` **`1.91`** (**`+0.11` / `+5.7%`**; **`+0.05` / `+2.5%`** vs. `v0.3.1`'s `1.97`); cold start median **`357 ms`**; `1-tab` **`267.66 MiB` PSS** (**`-164.82 MiB` / `-38.1%`** vs. `v0.3.1`).

### Fixed
- **AMOLED & Active Palette Propagation:** Replaced hardcoded `R.style.Theme_Corsac` in all 5 full-screen `DialogFragment`s (`Extensions`, `TabTray`, `Bookmarks`, `History`, `Downloads`), bottom sheets, popups, and dialogs with active palette styling and system bar tinting — pixel-verified `(0, 0, 0)` on both S10+ and Note 4.
- **Extensions Menu Button Sizing & Visual Alignment:** Replaced mismatched `TextView`/`Button` controls in `fragment_extensions.xml` with equal-height, equal-baseline buttons (`INSTALL .XPI` and `BROWSE ADD-ONS (AMO)`: exact `154 px` == `154 px` on S10+, `176 px` == `176 px` on Note 4, `0 px` delta) and normalized row/overflow menu spacing and WCAG contrast across all themes.
- **High-DPI Drawable Double-Scaling (`CorsacDrawableFactory`):** Switched cache-hit and cache-miss paths to `state.newDrawable().mutate()` (without `Resources`) to prevent Android from multiplying already-scaled pixel stroke widths and corner radii by `densityDpi / 160` (`2.625×` on S10+, `4×` on `xxxhdpi`) and prevent `setSize()` callers from mutating cached `ConstantState` entries.
- **Website Color Scheme Cold-Start Reset:** Worked around upstream `GeckoRuntimeSettings.Builder.build()` omitting `mPreferredColorScheme` by calling `settings.setPreferredColorScheme(...)` after `builder.build()` in `GeckoRuntimeManager.buildRuntimeSettings(...)`. Verified `Dark` and `Light` persist across `am force-stop` and cold reopen on Android 6.0.1.

## [0.3.1] - 2026-12-27

### Fixed
- **API 23–24 Rich-Text / `contenteditable` Crash (`Patch 0015`):** Guarded `EditorInfo.contentMimeTypes` assignment behind `Build.VERSION_CODES.N_MR1` (`API 25`) in `GeckoEditable.onCreateInputConnection`, preventing `java.lang.NoSuchFieldError` crashes when tapping rich-text prompt inputs (e.g., Gemini, ChatGPT, Notion, Gmail) on Android 6.0.1–7.0.
- **Bytecode-Offset API 23 Audit:** Upgraded `scripts/audit-dex-api23.sh` to verify that every API `> 23` reference occurs strictly after an `SDK_INT` guard instruction (`pc > earliest_guard_pc`) instead of only checking method-wide presence.

### Improved
- **Shell UI Hot-Path Zero-Allocation Rendering:** Added diff-caching in `BrowserToolbarView.render(state)` and `HomeView.render(...)`, reused `ColorStateList` / `GradientDrawable` instances (preventing redundant `Uri.parse`, `IdnUrlGuard.inspectUrl`, `SpannableString`, and icon updates during page-load progress ticks), cached `containersById` for `O(1)` lookup in `TabTrayFragment`, and enabled `setHasFixedSize(true)` with tuned `setItemViewCacheSize` on `HomeView`, `TabTrayFragment`, `AwesomeScreenController`, and `BrowserActivity` `RecyclerView`s.
- **Engine Fluidity, JS Bytecode Cache & Image Decode Tuning:** Extended `GeckoRuntimeManager.EngineTuningProfile` with `dom.script_loader.bytecode_cache.strategy` (`1` legacy / `-1` eager modern), `image.mem.decode_bytes_at_a_time` (`32768` legacy / `65536` modern), `browser.cache.memory.max_entry_size` (`2048` KiB legacy / `5120` KiB modern), `network.dnsCacheEntries` (`1600` / `2000`), `network.dnsCacheExpiration` (`300` s), `gfx.webrender.precache-shaders` (`true` on modern GPUs), and pinned `nglayout.initialpaint.delay: 5`.
- **Dual-ABI Clang 21 C++ PGO + ThinLTO + `-O3` Engine Rebuild:** Added `scripts/build-geckoview-pgo.sh` (3-stage C++-only IR PGO without `=cross` to avoid the LLVM 21/22 Rust mismatch, paired with `--enable-lto=thin`, `--enable-optimize="-O3"`, `RUSTC_OPT_LEVEL=3`, and `--with-pgo-jarlog`). Profiled on Galaxy Note 4 (`SM-N910C`: `6` `.profraw` files, `402,496` functions, `2,456,029` blocks, `10.85B` total counts, `391 KiB` jarlog), shrinking uncompressed `libxul.so` by `480 KiB` (`armeabi-v7a`) and `1.09 MiB` (`arm64-v8a`) while preserving `ELF64_16KB_ALIGNMENT=PASS` on `arm64-v8a`.

### Removed
- Removed third-party store metadata files to keep release distribution focused on GitHub Releases.

## [0.3.0] - 2026-12-27

### Added

#### Differentiation & Daily-Driver Privacy
- **Lightweight Tab Containers (`GeckoSessionSettings.contextId`):** Added `Personal`, `Work`, `Social`, `Shopping`, `Disposable`, and custom containers with isolated session contexts, disposable auto-clear on close, toolbar/tray indicators, container filter chips, and one-tap Clear container data.
- **One-Tap Privacy Profiles:** Added `Standard`, `Hardened`, and `Disposable` presets in Privacy settings with live `Custom` drift detection and instant runtime updates.
- **Share & Copy-Link Tracking Stripping:** Added `UrlTrackingSanitizer` (default on) stripping known tracking parameters (`utm_*`, `fbclid`, `gclid`, `si`, etc.) across share intents, URL bar copy, context menu (`Copy clean link`), and Custom Tabs.
- **Idle Tab Auto-Sleep & Data Saver:** Added configurable background tab idle sleep (`Off` / `15m` / `1h` / `6h`) with `SLEEP` badge in Tab Tray, plus Data-Saver prefs for downloadable web fonts (`gfx.downloadable_fonts.enabled`) and image loading (`Allow all` / `First-party only` / `Block all`).
- **Passphrase-Encrypted Local Backup:** Added zero-cloud, API-23-safe `PBKDF2-HMAC-SHA256` + `AES/GCM/NoPadding` `.corsac-backup` export/import via SAF covering bookmarks, custom search engines, containers, site permissions, and curated preferences.

#### Hardened Security
- **Default-JS-Off Mode & Hardened JS:** Added global default JavaScript toggle (`Allow` / `Block — allowlist per site`) backed by bidirectional `SiteJavaScriptStore`, plus opt-in JIT-less / no-Wasm **Hardened JavaScript** (`javascript.options.{ion,baselinejit,blinterp,wasm}: false`).
- **SOCKS5 / HTTP Proxy Support:** Added `Direct / System`, `Orbot SOCKS5 (127.0.0.1:9050)`, `Custom SOCKS5`, and `Custom HTTP(S)` proxy configuration with validation, bypass list, enforced remote DNS on SOCKS5, and active proxy badge in `SecurityInfoDialog`.
- **Anti-Phishing UI Guards:** Added API-23-safe `IdnUrlGuard` flagging invalid punycode, invisible/bidi characters, mixed-script, and whole-script Cyrillic/Greek lookalike domains (displaying raw punycode and `0dp` warning banner), plus confirmation dialogs before downloading or opening executable/installer files (`.apk`, `.apks`, `.xapk`, `.dex`, `.sh`, `.jar`).
- **Private Tab Auto-Close & Keyguard Lock:** Added `Off` / `On screen off` / `5m` / `15m` Private tab auto-close (`ProcessLifecycleOwner` + dynamic `ACTION_SCREEN_OFF` receiver registered only while Private tabs exist) and optional device screen-lock gating (`KeyguardManager.createConfirmDeviceCredentialIntent`) for Private tabs and encrypted backups.
- **Protection Summary:** Added read-only `Protection summary` dialog in Privacy settings showing live security posture and zero-GMS/telemetry build stamp.

### Improved

#### Performance, Lean `omni.ja` & ThinLTO + `-O3` Engine
- **Lazy Overlay Inflation:** Converted `find_in_page` and `awesome_screen` in `activity_browser.xml` to lazy `<ViewStub>` elements and removed unconditional cold-start `IdleHandler` wiring.
- **ART Baseline Profile + `androidx.profileinstaller`:** Added `app/src/main/baseline-prof.txt` and `androidx.profileinstaller:1.4.1` so sideloaded GitHub Releases APKs install and consume `assets/dexopt/baseline.prof` on Android 7–15+ (`scripts/audit-apk.sh` enforces `BASELINE_PROFILE=PRESENT`).
- **Adaptive GPU, Scrolling & Legacy eMMC Tuning:** Extended `EngineTuningProfile` to disable `layout.css.backdrop-filter.enabled` and `layout.css.scroll-driven-animations.enabled` and cap disk cache (`50 MiB`, `smart_size: false`) on legacy/low-RAM devices (`armeabi-v7a` / API `< 28`), plus opt-in `Reduce visual effects` toggle for modern devices (`network.http.http3.enable: true` pinned).
- **Trimmed `assets/omni.ja` (`Patch 0014`):** Guarded desktop/unused ML, translations (`cld-worker.js{.mem}`), certificate viewer (`pkijs.js`), DevTools compatibility dataset (`css-properties.json` with `try/catch` fallback), and 45 non-English hyphenation dictionaries out of Android `omni.ja`, cutting stored `omni.ja` from `11.39 MiB` (`2,276` entries) to **`8.76 MiB`** (`2,169` entries, **`-2.64 MiB` / `-23.1%`**).
- **Dual-ABI ThinLTO + `-O3` Engine Rebuild:** Rebuilt both `armeabi-v7a` and 16 KB ELF-aligned `arm64-v8a` GeckoView AARs with `--enable-optimize="-O3"`, `RUSTC_OPT_LEVEL=3`, and `--enable-lto=thin` (`-Wl,--thinlto-jobs=4`; automatic `rust.mk` `-Clto` for Rust 1.96.1 while Clang 21.1.8 runs ThinLTO on C++).

## [0.2.1] - 2026-12-25

### Changed
- **APK Size Optimization (`useLegacyPackaging = true`):** Compressed native GeckoView `.so` libraries inside the APK, cutting unsigned APK download size from `137.80 MiB` → **`76.42 MiB`** (`-44.5%`) on `armeabi-v7a` and `176.43 MiB` → **`79.78 MiB`** (`-54.8%`) on `arm64-v8a` with zero engine recompile (`ELF64_16KB_ALIGNMENT=PASS` preserved; trades `~65 MiB` extra installed flash on API 23 for extracted `.so` libs).
- **Packaging, R8 & Icon Cleanup:** Enabled `android.r8.optimizedResourceShrinking=true`, disabled `vcsInfo` and `dependenciesInfo`, stripped release `Log.v`/`d`/`i` calls (preserving `Log.w`/`e`), excluded `60` `META-INF/*.version` files and `kotlin/**` metadata (keeping `META-INF/services/**` intact for coroutines), and converted all `10/10` `mipmap-*/ic_launcher*.png` icons to lossless WebP (`97,240 B → 51,616 B`, `-46.9%`).
- **Device-Adaptive GeckoView Tuning:** Added `EngineTuningProfile` in `GeckoRuntimeManager` so `arm64-v8a` API 28+ devices with `> 3.2 GiB` non-low-RAM memory get `dom.ipc.processCount = 2`, `32/64/16 MiB` caches, WebRender optimized shaders, and `max-partial-present-rects = 1`, while keeping verified `LEGACY_LOW_RAM_TUNING` defaults on `armeabi-v7a`, API < 28, and low-RAM devices.

### Improved
- **Cold-Start I/O Elimination:** Extended `CorsacPreferences.preloadDefaultPrefsOnIo` to warm `corsac_top_sites` and `corsac_search_engines` off the main thread; moved `filesDir`/`cacheDir` resolution lazily off the main thread in `SessionStateSerializer`, `TabThumbnailManager`, `FaviconCache`, and `GeckoRuntimeManager.getOrCreate()`; moved `TabThumbnailManager.pruneOrphans` filename resolution onto its background executor; scheduled `prewarmRuntimeConfigOnIo` during deferred idle startup.
- **In-Memory Caching:** Added raw-string-keyed volatile caches to `TopSitesStore` and `SearchEngineStore` (plus bundled-first lookup in `getActiveEngine()`), an in-memory YAML/file cache in `GeckoRuntimeManager`, and a bounded `256 KiB` monogram bitmap `LruCache` in `FaviconCache`.

### Verified
- `210/210` unit tests `PASS`, `lintRelease` `0` errors, `audit-xml-api23: OK`, `check-license-headers: OK (174 files)`, `check-repo-hygiene: OK`, `audit-apk: PASS` for both `armeabi-v7a` (`76.42 MiB`) and `arm64-v8a` (`79.78 MiB`, `ELF64_16KB_ALIGNMENT=PASS`).

## [0.2.0] - 2026-12-25

### Added

#### Dual-ABI Per-ABI Releases (`arm64-v8a` + `armeabi-v7a`) & 16 KB Alignment
- Built matching `geckoview-corsac-arm64.aar` (`81,916,862` B) from the exact same `esr153` patch series (`patches/series`) with Android 15+ 16 KB ELF `PT_LOAD` page alignment (`-Wl,-z,max-page-size=16384`, `minSdk = 23`).
- Added automated 16 KB ELF64 `PT_LOAD` alignment checks in `scripts/audit-aar.sh` and `scripts/audit-apk.sh`, plus AArch64 API 23 sysroot checks in `scripts/audit-symbols.sh`.
- Extended `scripts/build-release.sh`, `scripts/publish-release.sh`, `scripts/generate-mpl-source-manifest.sh`, and `.github/workflows/release.yml` to build, sign, audit, and publish separate lean per-ABI APKs (`armeabi-v7a` and `arm64-v8a`) instead of an oversized universal APK.

#### Selectable Lightweight Themes
- Migrated all chrome surfaces, drawables, and layouts to pure-XML semantic theme attributes (`?attr/corsacChrome*`) and lightweight theme overlays — zero Compose or extra dependencies, strict `0dp` Ultra-Sharp design system preserved.
- Added selectable **Ultra-Sharp Light**, **Ultra-Sharp Dark**, **AMOLED Pure Black** (`#000000`), **Classic Gray** (`#DCDCD8`), and **Follow system** palettes in Settings → Appearance & general with instant same-polarity and `Follow system` Activity recreation.

#### Modern Android Compatibility (API 28–35)
- Added fullscreen HTML5 video display cutout handling (`LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` on API 28+, restored on exit) in `FullscreenManager`.
- Added API 33+ once-only `POST_NOTIFICATIONS` runtime permission gating (`NotificationPermissionHelper`) for Private tabs and downloads.
- Added `ModernAndroidCompatibilityTest` verifying explicit `android:exported` on every manifest component, `FLAG_IMMUTABLE` `PendingIntent` usage on API 31+, display cutout transitions on API 28+, and `POST_NOTIFICATIONS` gating on API 33+.

#### Release & CI Tooling
- Pinned both prebuilt engine AARs (`geckoview-corsac-armv7.aar` and `geckoview-corsac-arm64.aar`) on pre-release `engine-esr153-ddb95fa1bb32` in `upstream.env`.
- Added Ubuntu `gh 2.4.0` compatibility to `scripts/publish-release.sh` and `scripts/upload-engine-aar.sh` (capability check for `--verify-tag` + `gh api` lookup/`PATCH`).
- Updated `.github/workflows/release.yml` to skip cleanly with a `::notice::` on tag pushes when cloud signing secrets are absent, while keeping `workflow_dispatch` strict.

### Fixed
- Aligned `Standard` and `Strict` Enhanced Tracking Protection presets with Firefox Android (`EtpCategory`, `STP`, `CRYPTOMINING`, `FINGERPRINTING`, `EMAIL`, `strictSocialTrackingProtection`, `cookiePurging`) and dropped `AntiTracking.CONTENT` (`content-track-digest256`) from `Strict` so third-party WebGL2 and CDN assets work cleanly.
- Preloaded legacy `corsac_theme` preferences on the background `CorsacPrefsIO` thread, eliminating the cold-start `ThemeController.readLegacyThemeValue` `StrictModeDiskReadViolation`.

### Verified
- Verified on **Samsung Galaxy S10+ (`SM-G975F`, Android 12 / API 31)** running native 64-bit `arm64-v8a` (`primaryCpuAbi=arm64-v8a`, `ELF64_16KB_ALIGNMENT=PASS`, `WebGL2` on `ARM -- Mali-G76`, all 5 themes including `#000000` AMOLED and `#DCDCD8` Classic Gray, `0` crashes) alongside `208/208` unit tests, `0` `lintRelease` errors, and both `armeabi-v7a` and `arm64-v8a` API 23 engine audits.

## [0.1.1] - 2026-12-25

### Added

#### Privacy & Security Hardening
- **DNS-over-HTTPS (DoH / TRR):** Added mode selector (`Off`, `Increased — DoH first`, `Max — Strict DoH only` with captive-portal warning, `Disabled`), provider presets (Quad9, Cloudflare, Cloudflare Security, AdGuard DNS, and validated `https://` custom URL), and excluded domains list persisted across restarts.
- **Per-Site HTTPS-Only HTTP Bypass:** Added session-scoped `Continue to HTTP (This Session)` action on `error.html` for HTTP-only sites under `HTTPS-Only` mode, with `Re-enable HTTPS-Only` revocation in `SecurityInfoDialog` (strictly session-only in Private Browsing).
- **Query Parameter Stripping & Bounce Tracking Protection:** Added independent Privacy settings controls wired live to GeckoView `ContentBlocking.Settings` (`Off` / `Private tabs only` / `Always` query stripping; `Off` / `Standby` / `Enabled` bounce tracking purge).
- **Fingerprinting Protection & Opt-In RFP:** Added live `Fingerprinting protection` (`Off` / `Private tabs only` / `Always`) in Privacy settings plus opt-in `Strict fingerprinting resistance (RFP)` (`privacy.resistFingerprinting`) with breakage warning dialog in Advanced settings.
- **Safe Browsing Opt-In Controls & Privacy Audit:** Disabled Safe Browsing by default (`SafeBrowsing.NONE`, V5/global cache/real-time/remote downloads off) with opt-in `Safe Browsing protection` and dependent `Real-time Safe Browsing checks` toggles, plus [docs/PRIVACY_AUDIT.md](docs/PRIVACY_AUDIT.md) recording zero Google/Play Services/Firebase/telemetry endpoints on Galaxy Note 4.
- **Private `FLAG_SECURE`, WebRTC Policy & Referer Trimming:** Added dynamic `FLAG_SECURE` on Private tabs and Private Tab Tray (`Block screenshots in Private tabs`, default on), `WebRTC IP handling` (`Enabled` / `Disable non-proxied UDP` / `Disabled`), and `Cross-origin Referer trimming` (`Full URL` / `Scheme, host, port, and path` / `Origin only`).
- **Per-Site JavaScript Toggle:** Added per-origin `JavaScript` switch in `SecurityInfoDialog` synced with `Site permissions` (`Saved site exceptions`) and kept strictly in memory during Private Browsing.

### Fixed
- Guarded `tabManager` initialization in `BrowserActivity.applyAppearancePreferences()` before applying privacy status/navigation bar tint on cold start.

### Verified
- Verified end-to-end on Samsung Galaxy Note 4 (`SM-N910C`, Android 6.0.1 / API 23): `197/197` unit tests, `0` `lintRelease` errors, live DoH (`TRR = true`), query parameter stripping, HTTPS-Only bypass & revoke, `FLAG_SECURE` state transitions, per-site JS isolation, and `0` crashes.

## [0.1.0] - 2026-12-25

### Added

#### Engine & Compatibility (`esr153`, API 23)
- Custom API-23-patched single-ABI (`armeabi-v7a`) GeckoView engine built from Firefox ESR 153 (`FIREFOX_153_9_0esr_RELEASE`, commit `ddb95fa1bb32`) targeting `minSdk = 23`, `targetSdk = 34`, and `compileSdk = 35`.
- Ordered 13-patch `MPL-2.0` series (`patches/series`) guarding API 24–26+ Java, NDK, and Rust calls, adding Android 6.0.1 WebRender/GPU compatibility, and pinning runtime memory/Fission defaults.
- Zero-Google, zero-telemetry build: stripped Glean/Nimbus/Pocket/FxA/WebAuthn-FIDO2, with zero Google Play Services or Firebase dependencies.
- Verified NSS root certificates and TLS 1.3 connectivity on Android 6.0.1.

#### Ultra-Sharp Pure XML Browser Shell
- Compact classic Fennec-style Android XML Views shell (`ViewBinding`, `RecyclerView`, `PreferenceFragmentCompat`) with zero Jetpack Compose and zero `android-components`.
- Strict `0dp` Ultra-Sharp design system (`0dp` corners and elevation, `1dp` dividers, `miter`/`square` icons, Light/Dark/System themes, and crisp `110–180 ms` motion tokens).
- Configurable Top or Bottom toolbar with scroll-hiding dynamic toolbar support.
- AwesomeScreen with `Top Sites`, `Bookmarks`, and `History` panels, live search suggestions, and Paste & Go chip.
- Custom Tabs service and activity with OAuth redirect handling (`https://` and custom-scheme redirects).
- Safe opening of supported local/incoming `file://` and `content://` files (including inline PDFs via PDF.js and private app-storage path blocking).

#### Memory-Aware Tabs & Private Browsing
- `TabStore` and `SessionPool` with dynamic RAM- and extension-aware warm-session cap (`3` → `2` warm sessions on 3 GB devices when extensions are active), `onTrimMemory` suspension, and persistent session restore (`tabs.json`).
- Full-screen grid `TabTrayFragment` with Normal/Private switch, tab thumbnails, and Undo Close.
- Isolated Private Browsing context with persistent close-all notification and zero disk persistence of tabs, history, or site permission overrides.

#### Local Storage, Productivity & Settings
- Offline Room database for hierarchical Bookmarks (Netscape HTML export/import via SAF), History, Downloads (with `FileProvider` open and `<input type="file">` picker), and Site Permissions (global defaults including silent Notification blocking plus per-site padlock overrides).
- Built-in Readability Reader Mode with Light, Sepia, and Dark themes and typography controls.
- Find in Page, Request Desktop Site, Add to Home Screen, and Save as PDF / Print.
- Plain-XML Settings covering Appearance & General, Search, Privacy & Security (Tracking Protection, Cookie Policy, HTTPS-Only Mode, GPC, DNT, Site Permissions, Clear Browsing Data), Advanced (including `about:config` warning), and About & License (`about:license` and Third-Party Notices).

#### Native WebExtensions
- Built-in `WebExtensionController` supporting direct `.xpi` and AMO installs with native permission confirmation prompts, toolbar pinning, ultra-sharp `ExtensionPopupDialogFragment` sheets, and options pages opened in new tabs.
- Verified end-to-end on Galaxy Note 4 with **uBlock Origin `1.78.0`** and **Dark Reader `4.9.138`**.

#### Performance & Galaxy Note 4 (`SM-N910C`, Android 6.0.1) Verification Highlights
- **Cold-start median:** `522 ms` (`about:home`, `0` Gecko processes, `90.7 MB` RSS) and `583 ms` (restored `https://example.com` tab).
- **Multi-process RAM (calibrated `cap = 2` with uBlock Origin + Dark Reader):** `1-tab` `393.18 MiB`, `5-tabs` `391.76 MiB` (`-62.98 MiB` vs `cap = 3`), `10-tabs` `388.40 MiB` (`-29.06 MiB` vs `cap = 3`), and `with-extensions` `405.87 MiB` (`0` `lmkd`/OOM kills).
- **R8 release APK:** `137.69 MiB` (`144,376,705 B`, `DEX_COUNT = 1`, `libxul.so` `111.22 MiB` uncompressed, `useLegacyPackaging = false` saving `64.96 MiB` installed `/data/app` flash at `140.10 MiB`).
- **Stability & quality gates:** `LeakWatch` `24/24` collected (`0` leaks), background idle CPU `0%` in `top`/`dumpsys cpuinfo` (`~0.24%` of 8 cores via `/proc/stat`), debug `StrictMode` clean, `8/8` API 23 instrumentation smoke tests, `179/179` unit tests, `0` `lintRelease` errors, and SPDX/hygiene checks (`162/162` OK).
- **Reproducible release & rebase tooling:** `scripts/rebase-esr.sh` (with `--dry-run`), `scripts/bump-version.sh`, env-var-only release signing, `scripts/build-release.sh` (with v1/v2 `apksigner verify` and `SHA256SUMS`), and `scripts/generate-mpl-source-manifest.sh`.

[Unreleased]: https://github.com/word-sys/corsac/compare/v0.4.0...HEAD
[0.4.0]: https://github.com/word-sys/corsac/compare/v0.3.1...v0.4.0
[0.3.1]: https://github.com/word-sys/corsac/compare/v0.3.0...v0.3.1
[0.3.0]: https://github.com/word-sys/corsac/compare/v0.2.1...v0.3.0
[0.2.1]: https://github.com/word-sys/corsac/compare/v0.2.0...v0.2.1
[0.2.0]: https://github.com/word-sys/corsac/compare/v0.1.1...v0.2.0
[0.1.1]: https://github.com/word-sys/corsac/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/word-sys/corsac/releases/tag/v0.1.0
