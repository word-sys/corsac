<!-- SPDX-License-Identifier: MPL-2.0 -->
# Corsac Architecture

## Dual-Layer Split

Corsac separates the browser engine from the Android UI shell with a strict artifact boundary:

- **Engine Layer (`esr153` GeckoView):** Upstream Mozilla `esr153` is fetched into gitignored `upstream/gecko/`, compiled strictly for single ABI `armeabi-v7a` (`arm-linux-androideabi`), and patched via numbered Git patches under `patches/` ordered by `patches/series`. The build exports local gitignored `app/libs/geckoview-corsac-armv7.aar`. Gecko source is never vendored into this repository.
- **Shell Layer (`app/`):** Standalone classic Fennec-era Android XML Views (`io.github.word_sys.corsac`, `minSdk 23`, `targetSdk 34`, `compileSdk 35`) built with `ViewBinding`, `RecyclerView`, `PreferenceFragmentCompat`, and Room SQLite.

## Non-Negotiable Prohibitions

- Zero Jetpack Compose
- Zero `android-components` and zero Fenix code
- Zero Glean telemetry, Nimbus experiments, Pocket, or FxA/Sync
- Zero non-target ABIs (`arm64-v8a`, `x86`, `x86_64`)
- Zero Mozilla/Firefox official branding or trademarks
- Zero IDE metadata or compiled `.aar`/`.apk` artifacts committed to Git

## Engine-First Gate (API 23 Floor)

Before any browser UI shell code begins:

1. Audit upstream API 26 changes (Bugzilla `1982312` and `1978592`) and restore `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` guards where required.
2. Verify every bundled `.so` against NDK API 23 Bionic exports using `scripts/audit-symbols.sh`.
3. Verify GeckoView bytecode against `android-23` APIs using `scripts/audit-dex-api23.sh`.
4. Boot-test `geckoview_example` on a Samsung Galaxy Note 4 (`armeabi-v7a`, 3 GB RAM, Android 6.0.1).

## Direct `WebExtensionController` Integration

Corsac wires native Firefox `.xpi` WebExtensions directly through `GeckoRuntime.getWebExtensionController()` without `android-components`:

- Installation via `controller.install()` (AMO URLs and local SAF `.xpi` copied to app cache) and `controller.installBuiltIn()` (bundled `corsac-reader`).
- Native `WebExtensionController.PromptDelegate` dialogs for install, update, and optional permission requests.
- `WebExtension.ActionDelegate` merging default and per-tab `browserAction`/`pageAction` state (icons, badges, titles).
- Secondary popup `GeckoSession` hosted inside `ExtensionPopupDialogFragment` with clean `onCloseRequest`, `onNewSession`, and teardown handling.
- `WebExtension.TabDelegate`, per-session `SessionTabDelegate`, and `controller.setTabActive()` tracking.
- Reference verification extensions: **uBlock Origin** and **Dark Reader**.

## 3 GB RAM `SessionPool` Eviction State Machine

To stay within 32-bit ARM address space and 3 GB RAM limits on Android 6:

- **Active:** Single currently displayed tab bound to `GeckoView` with `session.setActive(true)`.
- **Warm:** LRU pool capped dynamically at 2–3 live `GeckoSession` instances on `<= 3 GB` RAM devices.
- **Suspended:** On LRU eviction or `ComponentCallbacks2.onTrimMemory` pressure, serialize `GeckoSession.SessionState` atomically to `filesDir/sessions/` (strictly excluding Private Browsing tabs), mark `isSuspended = true`, and close the `GeckoSession`. Reselection recreates and restores the session seamlessly.
- **Thumbnails:** Downscaled `Bitmap.Config.RGB_565` cached in a bounded 4 MB `LruCache` with JPEG disk backing for normal tabs only.

## Package Layout (`app/src/main/java/io/github/word_sys/corsac/`)

| Package | Responsibility |
| :--- | :--- |
| `engine/` | `GeckoRuntime` lifecycle, `CorsacSession`, navigation/progress/content/permission/prompt/history delegates, fullscreen manager |
| `extensions/` | `WebExtensionController` manager, installer, prompt/action/tab delegates, `ReaderModeController` |
| `tabs/` | `TabModel`, `TabStore`, LRU `SessionPool`, `SessionStateSerializer`, `MemoryPressureManager`, `TabThumbnailManager`, private notification |
| `storage/` | Room database (bookmarks, history, downloads, site permissions), Netscape HTML codec, `SearchEngineStore`, `TopSitesStore`, `FaviconCache`, `SiteDataCleaner`, preferences |
| `downloads/` | `FilenameSanitizer`, `CorsacDownloadManager` (`onExternalResponse` bridge), completion `DownloadTracker` |
| `ui/` | `BrowserActivity`, toolbar, AwesomeScreen, tab tray, bookmarks/history/downloads/extensions managers, Reader Mode, Find-in-Page, Settings |
| `util/` | `UrlClassifier`, `ExternalAppIntentHandler`, `ShareHelper`, `HomeScreenShortcutHelper`, `PrintPdfHelper`, debug `LeakWatch` |
