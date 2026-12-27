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

- **Custom API 23 Engine:** Upstream `esr153` is kept out of Git (`upstream/gecko/`, gitignored) and patched via an ordered 14-patch `MPL-2.0` stack ([patches/series](patches/series)) covering API 24–26+ Java/NDK/Rust guards, WebRender/GPU compatibility on Android 6.0.1, runtime memory defaults, and trimmed `omni.ja` assets (`-2.64 MiB` / `-23.1%`).
- **Zero-Bloat Shell:** Standalone Android XML Views (`ViewBinding`, `RecyclerView`, `Room`, `PreferenceFragmentCompat`) with strict **`0dp` ultra-sharp styling** (`0dp` corners/elevation, `1dp` dividers, `miter`/`square` icons, selectable **Ultra-Sharp Light**, **Ultra-Sharp Dark**, **AMOLED Pure Black**, **Classic Gray**, and **Follow system** themes, and crisp `110–180 ms` motion tokens).
- **Zero Telemetry & Zero GMS:** No Jetpack Compose, no `android-components`, no Fenix code, no Glean/Nimbus/Pocket/FxA/WebAuthn-FIDO2, no Google Play Services, and no Firebase.
- **Dual-ABI Per-ABI Builds:** Separate lean APKs for both **32-bit `armeabi-v7a`** (legacy/3 GB RAM devices) and **64-bit `arm64-v8a`** (16 KB ELF page-aligned for Android 15+ and modern devices).

## Features

### Browser Chrome & Navigation
- **Configurable Dynamic Toolbar:** Switch between **Top** and **Bottom** toolbar placement with scroll-hiding behavior that keeps `position: fixed` web bars aligned cleanly.
- **AwesomeScreen:** Fast URL/search overlay with `Top Sites`, `Bookmarks`, and `History` panels, live search suggestions, custom search engines, and a `Paste & Go` chip.
- **Custom Tabs & OAuth:** Custom Tabs service and activity supporting `https://` and custom-scheme OAuth redirects.
- **Local & Incoming File Support:** Safely open supported `file://` and `content://` documents (`html`, `xhtml`, `txt`, `xml`, `svg`, images, and inline PDFs via PDF.js) in new tabs, with strict private app-storage path blocking and API 23 runtime permission handling.
- **Page Tools:** Find in Page, Request Desktop Site, Add to Home Screen, and Save as PDF / Print.

### Native WebExtensions (`.xpi` & AMO)
- Wired directly to `GeckoRuntime.getWebExtensionController()` for direct `.xpi` and AMO installs with native `Add extension?` permission confirmation prompts.
- Toolbar pinning with live blocked-request badges, overflow menu extension strip, expandable `0dp` `ExtensionPopupDialogFragment` sheets, and options/dashboard tabs opened via `WebExtension.TabDelegate`.
- Per-extension **Allow in private browsing** opt-in isolation, instant enable/disable without restart, local `.xpi` SAF sideloading, and clean uninstall.
- Verified end-to-end on Galaxy Note 4 with **uBlock Origin** (`1.78.0` / `1.78.2`), **Dark Reader** (`4.9.138`), and **Decentraleyes** (`3.0.3`).

### Memory-Aware Tabs, Containers & Private Browsing
- **Tab Containers & Auto-Sleep:** Lightweight containers (`Personal`, `Work`, `Social`, `Shopping`, `Disposable`, and custom containers) backed by `GeckoSessionSettings.contextId` isolation, plus configurable idle tab auto-sleep (`Off` / `15m` / `1h` / `6h`) and Data-Saver web-font/image controls.
- `TabStore` and `SessionPool` with a dynamic warm-session cap (`3` → `2` warm sessions on 3 GB devices when extensions are active), `onTrimMemory` suspension/restore, and persistent session restore (`tabs.json`).
- Full-screen grid `TabTrayFragment` with tab thumbnails, Normal/Private switch, and Undo Close.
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
| Current Release | `0.3.0-esr153` (`versionCode = 5`) |
| License | `MPL-2.0` ([LICENSE](LICENSE)) |
| Engine Base | Firefox ESR 153 (`FIREFOX_153_9_0esr_RELEASE`, commit `ddb95fa1bb32`) |
| Android SDK | `minSdk 23` / `targetSdk 34` / `compileSdk 35` |
| Target ABIs | `armeabi-v7a` (`arm-linux-androideabi`) &middot; `arm64-v8a` (`aarch64-linux-android`, 16 KB ELF aligned) |
| Build Toolchains | Android NDK `r29` · Rust `1.96.1` · JDK `17` |
| Reference Hardware | Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`) &middot; Samsung Galaxy S10+ (`SM-G975F`, Android `12` / API `31`, `arm64-v8a`) |
| UI Stack | Pure Android XML Views, `ViewBinding`, `RecyclerView`, `Room`, `0dp` Ultra-Sharp design |

## Verified Benchmarks (Galaxy Note 4, `SM-N910C`, Android 6.0.1 / API 23)

Measured on the `v0.1.0-esr153` reference device (Exynos 5433 8-core, Mali-T760, 3 GB RAM, `armeabi-v7a`, Android `6.0.1` / API `23`):

| Metric | Verified Result | Details |
| :--- | :--- | :--- |
| Cold start (signed R8 release APK) | **`397 ms`** median | `386 / 397 / 432 ms` `TotalTime` (`406 ms` `WaitTime`) |
| Cold start (`releaseDebuggable`, `about:home`) | `522 ms` median | `90.7 MB` parent-only RSS, `0` Gecko child processes |
| RAM — `idle-home` PSS (`cap = 2`) | `313.87 MiB` | `321,405 KB` (`4` processes) |
| RAM — `1-tab` PSS (`cap = 2`) | `393.18 MiB` | `402,618 KB` (`4` processes) |
| RAM — `5-tabs` PSS (`cap = 2`) | `391.76 MiB` | `401,163 KB` (`5` processes) |
| RAM — `10-tabs` PSS (`cap = 2`) | `388.40 MiB` | `397,722 KB` (`5` processes) |
| RAM — `with-extensions` PSS | `405.87 MiB` | `415,609 KB` (`uBlock Origin` + `Dark Reader`, `5` processes, `0` OOM/`lmkd` kills) |
| Background idle CPU (`onStop()`) | **`0%`** | `top` / `dumpsys cpuinfo`; `~0.24%` of 8 cores via `/proc/<pid>/stat` |
| Memory leak stress test (`LeakWatch`) | **`PASS`** | `24/24` closed tabs collected, `0` leak suspects |
| R8 release APK size (`armeabi-v7a`, `v0.1.0`, `useLegacyPackaging = false`) | `137.76 MiB` signed | `144,452,020 B` (`v1` + `v2` signatures; `137.69 MiB` / `144,376,705 B` unsigned) |
| R8 release APK size (`v0.2.1`, compressed `.so` downloads) | **`76.42 MiB`** / **`79.78 MiB`** | Unsigned: `80,131,821 B` (`armeabi-v7a`, `-44.5%`) &middot; `83,652,167 B` (`arm64-v8a`, `-54.8%`, `16 KB` aligned) |
| Installed `/data/app` flash (`v0.1.0`, `useLegacyPackaging = false`) | `140.10 MiB` | `v0.2.1` enables `useLegacyPackaging = true` for smaller downloads (`~+65 MiB` extracted flash on API 23) |
| Verified WebExtensions | **`PASS`** | **uBlock Origin** (`1.78.0` / `1.78.2` from AMO), **Dark Reader** (`4.9.138` from AMO), **Decentraleyes** (`3.0.3` local `.xpi` SAF sideload + clean uninstall); Private Browsing opt-in isolation verified |
| Automated & Release QA | **`PASS`** | `18/18` Note 4 RC scenarios `PASS`, `MPL-2.0` source-offer (`16/16` checksums) `PASS`, `179/179` unit tests `PASS`, `8/8` Note 4 instrumentation tests `PASS`, `lintRelease` `0` errors |

See [docs/PERFORMANCE_REPORT.md](docs/PERFORMANCE_REPORT.md), [docs/RELEASE_QA_v0.1.0.md](docs/RELEASE_QA_v0.1.0.md), and [docs/EXTENSIONS_QA.md](docs/EXTENSIONS_QA.md) for full logs and methodology.

## Installing a Release APK (`adb install`)

Choose the APK matching your device architecture (no universal APK — downloads stay lean):
- **`arm64-v8a`** — modern 64-bit Android phones and tablets (16 KB ELF aligned for Android 15+)
- **`armeabi-v7a`** — legacy 32-bit Android 6.0+ devices (e.g., Galaxy Note 4)

Verify checksums before installing:

```bash
sha256sum -c SHA256SUMS
# Optional signature check:
apksigner verify --verbose --print-certs corsac-0.3.0-esr153-arm64-v8a-release.apk
```

Install over ADB:

```bash
# Modern 64-bit device (fresh install)
adb install corsac-0.3.0-esr153-arm64-v8a-release.apk

# Legacy 32-bit device (fresh install)
adb install corsac-0.3.0-esr153-armeabi-v7a-release.apk

# In-place upgrade of an existing release install (same signing key)
adb install -r corsac-0.3.0-esr153-arm64-v8a-release.apk
```

> **Note:** Switching from a debug build to a signed release build requires `adb uninstall io.github.word_sys.corsac` first because the signing keys differ.

### Automatic Updates (Obtainium)

Use **Obtainium** to track and install signed per-ABI updates directly from GitHub Releases without Google Play. See [docs/OBTAINIUM.md](docs/OBTAINIUM.md) for APK regex filters (`arm64-v8a` / `armeabi-v7a`) and ready-to-import JSON snippets.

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
- [docs/OBTAINIUM.md](docs/OBTAINIUM.md) — Obtainium auto-update setup and IzzyOnDroid fastlane metadata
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
