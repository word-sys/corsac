# Changelog

All notable changes to Corsac are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

> Corsac is an independent open-source browser licensed under the Mozilla Public License 2.0 (`MPL-2.0`), built on a clean Firefox ESR 153 GeckoView base. It is not affiliated with, endorsed by, or sponsored by Mozilla.

## [Unreleased]

## [0.1.1] - 2026-12-25

### Added

#### Privacy & Security Hardening (`P1`–`P7`)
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

[Unreleased]: https://github.com/word-sys/corsac/compare/v0.1.1...HEAD
[0.1.1]: https://github.com/word-sys/corsac/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/word-sys/corsac/releases/tag/v0.1.0
