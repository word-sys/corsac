<!-- SPDX-License-Identifier: MPL-2.0 -->
<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" width="128" height="128" alt="Corsac Browser Icon" />
</p>

<h1 align="center">Corsac</h1>

<p align="center">
  An independent, lightweight, zero-GMS, pure-XML <strong>Android 6.0+ (API 23)</strong> browser built on a custom API-23-patched <strong>Firefox ESR 153</strong> <code>GeckoView</code> engine with native <code>.xpi</code> WebExtensions support.
</p>

<p align="center">
  <code>Android 6.0+ (API 23)</code> &middot;
  <code>Firefox ESR 153</code> &middot;
  <code>armeabi-v7a &amp; arm64-v8a (16 KB)</code> &middot;
  <code>MPL-2.0</code> &middot;
  <code>Zero GMS / Zero Compose / Zero Telemetry</code>
</p>

---

## Overview

Corsac pairs a modern **Firefox ESR 153** `GeckoView` engine (`FIREFOX_153_9_0esr_RELEASE`, supported upstream through September 2027) with a compact, classic Android XML Views shell built specifically to stay fast and lean on memory-constrained hardware such as the Samsung Galaxy Note 4 (`SM-N910C`, 3 GB RAM, Android 6.0.1).

- **Custom API 23 Engine:** Upstream `esr153` is kept out of Git (`upstream/gecko/`, gitignored) and patched via an ordered 15-patch `MPL-2.0` stack ([patches/series](patches/series)) covering API 24–26+ Java/NDK/Rust guards, WebRender/GPU compatibility on Android 6.0.1, runtime memory defaults, and trimmed `omni.ja` assets (`-2.64 MiB` / `-23.1%`), compiled with **Clang `21.1.8` + Rust `1.94.1` (matching LLVM `21.1.8`) true Cross-Language LTO (`--enable-lto=cross`) and per-ABI Cross-PGO (`--enable-profile-use=cross`, `-O3`, Rust `opt-level=3`)**.
- **Zero-Bloat Shell & Theme Studio:** Standalone Android XML Views (`ViewBinding`, `RecyclerView`, `Room`, `PreferenceFragmentCompat`) with strict **`0dp` Ultra-Sharp** as the default, **10 curated built-in palettes** (Light, Dark, AMOLED Pure Black, Classic Gray, Nord, Catppuccin Mocha, Solarized Dark, Gruvbox Dark, Slate Blue, Follow system), a pure-XML **Theme Studio** with live preview & WCAG contrast guard, opt-in corner shapes (`Sharp 0dp`, `Subtle 4dp`, `Rounded 10dp`, `Pill 18dp`), toolbar density (`Compact` / `Standard` / `Comfortable`), and crisp `110–180 ms` motion tokens.
- **Zero Telemetry & Zero GMS:** No Jetpack Compose, no `android-components`, no Fenix code, no Glean/Nimbus/Pocket/FxA/WebAuthn-FIDO2, no Google Play Services, and no Firebase.
- **Dual-ABI Per-ABI Builds:** Separate lean APKs for both **32-bit `armeabi-v7a`** (legacy/3 GB RAM devices) and **64-bit `arm64-v8a`** (16 KB ELF page-aligned for Android 15+ and modern devices).

## Features

### Browser Chrome & Navigation
- **Configurable Dynamic Toolbar & Gestures:** Switch between **Top** and **Bottom** toolbar placement with scroll-hiding behavior, horizontal **URL bar swipe** tab switching, and **long-press Back/Forward** per-tab session history jumps (`TabHistoryPopup`).
- **Customizable `about:home` & Theme Studio:** Toggle brand wordmark, quick action chips, and Top Sites grid independently while keeping zero-Gecko cold start; customize colors, shapes (`0dp`–`18dp`), density, and card borders live in **Theme Studio** with encrypted `.corsac-backup` sync.
- **AwesomeScreen:** Fast URL/search overlay with `Top Sites`, `Bookmarks`, and `History` panels, live search suggestions, custom search engines, and a `Paste & Go` chip.
- **Custom Tabs & OAuth:** Custom Tabs service and activity supporting `https://` and custom-scheme OAuth redirects.
- **Local & Incoming File Support:** Safely open supported `file://` and `content://` documents (`html`, `xhtml`, `txt`, `xml`, `svg`, images, and inline PDFs via PDF.js) in new tabs, with strict private app-storage path blocking and API 23 runtime permission handling.
- **Real-Time Downloads:** Live `RUNNING` progress rows (byte count, transfer speed, progress bar) with inline **Pause / Resume** (HTTP `Range` `206` with clean fallback) and **Cancel** buttons plus silent ongoing progress notifications with Pause/Resume/Cancel actions.
- **Page Tools:** Find in Page, Request Desktop Site, Add to Home Screen, and Save as PDF / Print.

### Native WebExtensions (`.xpi` & AMO)
- Wired directly to `GeckoRuntime.getWebExtensionController()` for direct `.xpi` and AMO installs with native `Add extension?` permission confirmation prompts.
- Toolbar pinning with live blocked-request badges, overflow menu extension strip, expandable `0dp` `ExtensionPopupDialogFragment` sheets, and options/dashboard tabs opened via `WebExtension.TabDelegate`.
- Per-extension **Allow in private browsing** opt-in isolation, instant enable/disable without restart, local `.xpi` SAF sideloading, and clean uninstall.
- Verified end-to-end on Galaxy Note 4 with **uBlock Origin** (`1.78.0` / `1.78.2`), **Dark Reader** (`4.9.138`), and **Decentraleyes** (`3.0.3`).

### Memory-Aware Tabs, Containers & Private Browsing
- **Tab Containers & Auto-Sleep:** Lightweight containers (`Personal`, `Work`, `Social`, `Shopping`, `Disposable`, and custom containers) backed by `GeckoSessionSettings.contextId` isolation, plus configurable idle tab auto-sleep (`Off` / `15m` / `1h` / `6h`) and Data-Saver web-font/image controls.
- `TabStore` and `SessionPool` with a dynamic warm-session cap (`3` → `2` warm sessions on 3 GB devices when extensions are active), `onTrimMemory` suspension/restore, and persistent session restore (`tabs.json`).
- Full-screen grid `TabTrayFragment` with live tab search, container filter chips with count badges (`ALL (N)`), tab thumbnails, Normal/Private switch, `SLEEP` badges, and Undo Close.
- Isolated Private Browsing context with a persistent close-all notification and zero disk persistence of tabs, history, or site permission overrides.

### Privacy, Site Permissions & Reader Mode
- **Privacy & Network Hardening:** One-tap Privacy Profiles (`Standard` / `Hardened` / `Disposable`), Tracking Protection (`Off` / `Standard` / `Strict`), Cookie Policy, Query Parameter Stripping + Share/Copy clean links, Bounce Tracking Protection, Fingerprinting Protection + opt-in `resistFingerprinting`, DNS-over-HTTPS (Quad9, Cloudflare, AdGuard, custom URL), **SOCKS5 / HTTP Proxy** (Orbot `127.0.0.1:9050` preset + remote DNS), **Default-JS-Off** allowlist mode + opt-in **Hardened JS** (no JIT/Wasm), **IDN homograph warnings** & executable download confirmation, Private auto-close timeout (`Screen off` / `5m` / `15m`) & optional device screen-lock gating, **Protection summary** screen, passphrase-encrypted local backup (`.corsac-backup`), HTTPS-Only Mode, Safe Browsing opt-in (off by default), Private `FLAG_SECURE`, WebRTC IP policy, cross-origin Referer trimming, GPC, DNT, Clear Browsing Data, and Clear Data on Quit.
- **Default Site Permissions & Per-Site JavaScript:** Global policies (Notifications default to **Block**) backed by Room `site_permissions`, `"Remember this choice"` prompts (skipped in Private Browsing), per-origin JavaScript toggle, and padlock overrides.
- **Modern Android Compatibility:** Fullscreen HTML5 video display cutout handling (`shortEdges` on API 28+), API 33+ once-only `POST_NOTIFICATIONS` gating, explicit `android:exported` declarations, and `FLAG_IMMUTABLE` `PendingIntent`s.
- **Offline Data & Downloads:** Hierarchical Bookmarks with Netscape HTML export/import via SAF, History, Downloads with `FileProvider` open and `<input type="file">` picker, and `about:config` (with warning dialog).
- **Reader Mode:** Built-in `Readability.js` Reader Mode with `Light`, `Sepia`, and `Dark` themes and font/size controls.
- **Modern TLS:** Verified TLS 1.3 and bundled NSS root certificates on Android 6.0.1.

## Technical Specifications

| Key | Value |
| :--- | :--- |
| Application ID | `io.github.word_sys.corsac` |
| Current Release | `0.4.0-esr153` (`versionCode = 7`) |
| License | `MPL-2.0` ([LICENSE](LICENSE)) |
| Engine Base | Firefox ESR 153 (`FIREFOX_153_9_0esr_RELEASE`, commit `ddb95fa1bb32`) |
| Android SDK | `minSdk 23` / `targetSdk 34` / `compileSdk 35` |
| Target ABIs | `armeabi-v7a` (`arm-linux-androideabi`) &middot; `arm64-v8a` (`aarch64-linux-android`, 16 KB ELF aligned) |
| Build Toolchains | Android NDK `r29` · Mozilla Clang `21.1.8` · Rust `1.94.1` (LLVM `21.1.8`) · JDK `17` |
| Reference Hardware | Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`) &middot; Samsung Galaxy S10+ (`SM-G975F`, Android `12` / API `31`, `arm64-v8a`) |
| UI Stack | Pure Android XML Views, `ViewBinding`, `RecyclerView`, `Room`, `0dp` Ultra-Sharp default + opt-in Theme Studio |

## Verified `v0.4.0` Benchmarks (Galaxy S10+ & Galaxy Note 4)

Measured on R8-minified, non-debuggable per-ABI release APKs built with **Cross-Language LTO (`thin`) + native per-ABI Cross-PGO (`-O3`, Rust `opt-level=3`)**:

| Metric | Galaxy S10+ (`arm64-v8a`, Android 12) | Galaxy Note 4 (`armeabi-v7a`, Android 6.0.1 / API 23) |
| :--- | :--- | :--- |
| **Speedometer 3.1** (3 runs, clean 1-tab) | **`8.32`** median (`8.32 / 8.33 / 7.86`, `121.17 ms` geomean) | **`2.02`** median (`2.02 / 2.01 / 2.03`, `497.94 ms` geomean) |
| **vs. Firefox** | **`+0.53` (`+6.8%`)** vs. live Firefox `162.0.2` (`7.79` median) | **`+0.11` (`+5.7%`)** vs. Firefox `143.0.4` (`1.91`) |
| **vs. Corsac `v0.3.1`** | **`+1.33` (`+19.0%`)** vs. `6.99` | **`+0.05` (`+2.5%`)** vs. `1.97` |
| **Cold start** (`about:home`, 5 runs) | **`265 ms`** median (`252–279 ms`) | **`357 ms`** median (`355–357 ms`, 1 `am start` outlier) |
| **RAM — `idle-home` PSS** (1 proc) | **`50.46 MiB`** (`51,670 KB`) | **`61.84 MiB`** (`63,322 KB`, `1,487.58 MiB` free) |
| **RAM — `1-tab` PSS** (`example.com`) | `525.17 MiB` (`6` procs, Fission + prelaunch) | **`267.66 MiB`** (`4` procs, **`-38.1%`** vs. `v0.3.1`, `1,226.35 MiB` free) |
| **RAM — `5-tabs` PSS** *(incl. PDF.js, Gemini)* | `1,675.79 MiB` (`11` procs) | `681.43 MiB` (`5` procs, `892.92 MiB` free) |
| **APK size** (unsigned, compressed `.so`) | **`80.26 MiB`** (`84,154,864 B`, `ELF64_16KB_ALIGNMENT=PASS`) | **`77.74 MiB`** (`81,514,038 B`, `lib/arm/` `125.62 MiB` extracted) |
| **AMOLED / Theme Studio / Extensions QA** | **`PASS`** (`#000000` on all 5 dialogs, `154 px == 154 px` buttons) | **`PASS`** (`#000000` on all 5 dialogs, `176 px == 176 px` buttons) |
| **IME / WebGL2 / PDF.js / Reader / Downloads** | **`PASS`** (`Mali-G51` WebGL2, live progress + notifications) | **`PASS`** (Patch `0015` `contenteditable` + Gemini IME, IDN guard, `prefers-color-scheme` persistence) |
| **Logcat & Automated Gates** | **`0` crashes / `0` R8 / `0` `lmkd`** (`36,989` lines) | **`0` crashes / `0` API 23 errors / `0` `lmkd`** (`8,127` lines) · `332/332` unit tests · `0` `lintRelease` errors |

*Earlier `v0.1.0`–`v0.3.1` baselines (including `0%` background idle CPU, `LeakWatch` `24/24` zero-leak pass, and uBlock Origin / Dark Reader / Decentraleyes verification) remain recorded in [docs/PERFORMANCE_REPORT.md](docs/PERFORMANCE_REPORT.md), [docs/RELEASE_QA_v0.1.0.md](docs/RELEASE_QA_v0.1.0.md), and [docs/EXTENSIONS_QA.md](docs/EXTENSIONS_QA.md).*

## Installing a Release APK (`adb install`)

Choose the APK matching your device architecture (no universal APK — downloads stay lean):
- **`arm64-v8a`** — modern 64-bit Android phones and tablets (16 KB ELF aligned for Android 15+)
- **`armeabi-v7a`** — legacy 32-bit Android 6.0+ devices (e.g., Galaxy Note 4)

Verify checksums before installing:

```bash
sha256sum -c SHA256SUMS
# Optional signature check:
apksigner verify --verbose --print-certs corsac-0.4.0-esr153-arm64-v8a-release.apk
```

Install over ADB:

```bash
# Modern 64-bit device (fresh install)
adb install corsac-0.4.0-esr153-arm64-v8a-release.apk

# Legacy 32-bit device (fresh install)
adb install corsac-0.4.0-esr153-armeabi-v7a-release.apk

# In-place upgrade of an existing release install (same signing key)
adb install -r corsac-0.4.0-esr153-arm64-v8a-release.apk
```

> **Note:** Switching from a debug build to a signed release build requires `adb uninstall io.github.word_sys.corsac` first because the signing keys differ.

## Architecture & Repository Layout

- **Engine:** Upstream Mozilla `esr153` is fetched locally into `upstream/gecko/` (gitignored), patched via numbered Git patches under `patches/` ordered by `patches/series`, and exported as `app/libs/geckoview-corsac-armv7.aar`.
- **Shell:** Standalone Android XML Views shell under `app/` wired directly to GeckoView APIs and local Room persistence.

```text
corsac/
├── LICENSE                 # MPL-2.0 license text
├── README.md               # Project overview, features, benchmarks, and install guide
├── CHANGELOG.md            # Release history (Keep a Changelog)
├── upstream.env            # Pinned esr153 commit/tag, engine AAR hashes, and toolchain versions
├── mozconfig               # Single-ABI armeabi-v7a GeckoView-only build config
├── mozconfig-arm64         # Single-ABI arm64-v8a (16 KB aligned) GeckoView-only build config
├── patches/                # Ordered API 23 patch series (0001-*.patch + series)
├── scripts/                # Hygiene, fetch, patch, rebase, build, release, and audit scripts
├── docs/                   # Architecture, legal notices, build/release guides, and QA reports
└── app/                    # Standalone Android XML browser shell (minSdk 23)
```

## Building from Source

```bash
./scripts/verify-host-env.sh
./scripts/fetch-esr153.sh
./scripts/apply-patches.sh
./scripts/build-geckoview.sh --abi=armeabi-v7a
./scripts/build-geckoview.sh --abi=arm64-v8a
./scripts/audit-symbols.sh --abi=armeabi-v7a app/libs/geckoview-corsac-armv7.aar
./scripts/audit-symbols.sh --abi=arm64-v8a app/libs/geckoview-corsac-arm64.aar
./gradlew -PcorsacTargetAbi=arm64-v8a :app:assembleDebug

# Full signed per-ABI release pipeline (writes both APKs, SHA256SUMS, and MPL-2.0-SOURCE-OFFER.txt to dist/)
./scripts/build-release.sh
```

See [docs/BUILDING.md](docs/BUILDING.md) for prerequisites, environment variables, and reproducible Linux build steps.

## Documentation

- [docs/BUILDING.md](docs/BUILDING.md) — Reproducible Linux build guide from scratch
- [docs/REBASING_ESR153.md](docs/REBASING_ESR153.md) — Biweekly `esr153` security point-release rebase runbook
- [docs/PATCH_SERIES.md](docs/PATCH_SERIES.md) — Ordered API 23 GeckoView patch series reference
- [docs/PRIVACY_AUDIT.md](docs/PRIVACY_AUDIT.md) — Safe Browsing, zero-Google, and Note 4 network verification audit
- [docs/PERFORMANCE_REPORT.md](docs/PERFORMANCE_REPORT.md) — Note 4 profiling, RAM, APK size, and leak audit
- [docs/RELEASE_QA_v0.1.0.md](docs/RELEASE_QA_v0.1.0.md) — `v0.1.0` Release Candidate matrix, signatures, and `MPL-2.0` verification
- [docs/EXTENSIONS_QA.md](docs/EXTENSIONS_QA.md) — WebExtensions QA (uBlock Origin, Dark Reader, sideload, private isolation)
- [docs/RELEASING.md](docs/RELEASING.md) — Automated `gh` CLI and GitHub Actions release workflow
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — Shell and engine architecture overview
- [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) — Component licenses and attributions
- [CHANGELOG.md](CHANGELOG.md) — Release history

## License & Trademark Notice

Corsac is licensed under the Mozilla Public License Version 2.0 ([LICENSE](LICENSE)). Source files carry `SPDX-License-Identifier: MPL-2.0` headers.

Corsac is an independent project and is not affiliated with, sponsored by, or endorsed by the Mozilla Foundation or Mozilla Corporation. Official Firefox branding and trademarks are excluded.
