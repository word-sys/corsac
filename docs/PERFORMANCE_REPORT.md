# Corsac Performance & Verification Report

## Step 159 — R8 Minified APK Verification (`releaseDebuggable`)

- **Date (UTC):** `2026-12-24T09:06:38Z`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **APK Under Test:** `app/build/outputs/apk/releaseDebuggable/app-releaseDebuggable.apk`
  - **Size:** `146,980,716` bytes (`-3,819,405` bytes / `-3.64 MiB` vs `app/build/outputs/apk/debug/app-debug.apk` at `150,800,121` bytes)
  - **SHA-256:** `5ef00acabff936707025c0252a0ca8382e1a9e7c6c5fc470d4d904d33b561ce1`
- **Build-Type Caveat:** `releaseDebuggable` inherits `release` (`isMinifyEnabled = true`, `isShrinkResources = true`, `proguard-android-optimize.txt` + `app/proguard-rules.pro`) with `isDebuggable = true` for local profiling without a release keystore. AGP runs full R8 tree-shaking and resource shrinking (`minifyReleaseDebuggableWithR8`), while disabling code optimization and obfuscation when `isDebuggable = true`.
- **Smoke Test (`scripts/device-smoke-test.sh`):** Exit `0` — `device-smoke-test: PASS (io.github.word_sys.corsac running on API 23, 0 fatal signatures)`.

### Exercised Flows (Galaxy Note 4, API 23)

| Flow | Evidence Observed | Status |
| :--- | :--- | :--- |
| Cold start | `am start -W -n io.github.word_sys.corsac/.ui.BrowserActivity` → `ThisTime: 618 ms`, `TotalTime: 618 ms`, `WaitTime: 626 ms` | PASS |
| Multi-tab browsing | Opened `https://example.com` and `https://en.wikipedia.org/wiki/Corsac_fox` alongside initial `DuckDuckGo` tab (3 tabs in `TabTrayFragment`); switched between `Example Domain` and `Corsac fox - Wikipedia` cleanly (`tab_counter_text = 3`) | PASS |
| Downloads | `DownloadsFragment` rendered Room `DownloadDao` entries (`corsac-blob.txt`, `dummy (1).pdf`, `dummy.pdf`) with zero Room/R8 errors | PASS |
| Bookmarks, HTML export & History | `BookmarksFragment` rendered `Phase8Root` folder and `Example Domain` bookmarks; SAF `Export HTML` saved `/storage/emulated/0/Download/corsac-bookmarks.html` (`648` bytes, valid `<!DOCTYPE NETSCAPE-Bookmark-file-1>`, deleted afterward); `HistoryFragment` rendered Room `HistoryDao` entries | PASS |
| Reader Mode | Entered Reader Mode on `Corsac fox - Wikipedia`, rendered article cleanly, opened `ReaderAppearanceDialog` via long-press on `btn_reader`, toggled `Sepia` + `Serif`, dismissed dialog, exited Reader Mode | PASS |
| Find in Page | Searched `fox` on `Corsac fox - Wikipedia`; Next → `2/53`, Prev → `1/53`, closed Find bar cleanly | PASS |
| Settings (`PreferenceFragmentCompat` & XML reflection) | Verified `SettingsActivity` root and all 5 sub-screens: `Appearance & general`, `Search`, `Privacy & security` → `Site permissions`, `Advanced`, `About & license` → `about:license` and `Third-party notices` dialog | PASS |
| uBlock Origin popup | Installed `uBlock Origin` `1.78.0` active on `en.wikipedia.org`; opened popup in `ExtensionPopupDialogFragment` (`Blocked on this page: 3 (30%)`, `Domains connected: 2 out of 2`, `Blocked since install: 291 (18%)`, crisp `0dp` chrome, zero blank screen or crash) | PASS |
| Dark Reader AMO install, popup & sliders | Dark Reader was not pre-installed on the device profile, so installed `Dark Reader` `4.9.138` live from AMO (`addons.mozilla.org/en-US/android/addon/darkreader/`) via Corsac's native confirmation dialog; opened popup in `ExtensionPopupDialogFragment` on `example.com` (re-themed dark); adjusted Brightness (`72%` → `123%` → `100%`) and Contrast (`127%` → `100%`) cleanly without crash or premature dismiss | PASS |

### Logcat R8 Reflection & Crash Audit

- **Lines inspected:** `11,048` (`adb logcat -d` covering all 9 flows above after `logcat -c`)
- **Pattern scanned:** `ClassNotFoundException|NoSuchMethodException|NoSuchFieldException|VerifyError|UnsatisfiedLinkError|NoClassDefFoundError|FATAL EXCEPTION|SIGSEGV|SIGILL|ANR in io\.github\.word_sys\.corsac`
- **Matches:** `0` (`ZERO_R8_OR_FATAL_HITS`; zero `E/(AndroidRuntime|Corsac|GeckoRuntime|GeckoSession|GeckoView|WebExtension)` lines)
- **Changes to `app/proguard-rules.pro`:** None required.

### Result

`R8 releaseDebuggable Note 4 Verification: PASS`
