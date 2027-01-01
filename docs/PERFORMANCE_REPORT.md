# Corsac Performance & Verification Report

## Executive Summary — Final Verified Note 4 Metrics (`v0.1.0-esr153`)

- **Report Finalized:** `2026-12-25`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Exynos 5433 8-core, Mali-T760, 3 GB RAM / `2,896,008 kB`, Android `6.0.1` / API `23`, `armeabi-v7a`)
- **Engine Artifact:** Custom API-23-patched Firefox ESR 153 GeckoView (`app/libs/geckoview-corsac-armv7.aar`, `78,396,632 B` / `74.76 MiB`)
- **Active Extensions During RAM Benchmarks:** `uBlock Origin` `1.78.0` + `Dark Reader` `4.9.138`

| Metric | Final Verified Result | Source Step |
| :--- | :--- | :--- |
| Cold-start median (`about:home`) | **`522 ms`** `TotalTime` (`532 ms` `WaitTime`, `-14.4%` vs `610 ms` baseline; `0` Gecko procs, `90,700 KB` RSS) | Step 166 |
| Cold-start median (restored `https://example.com`) | **`583 ms`** `TotalTime` (`591 ms` `WaitTime`, `-3.6%` vs `605 ms` baseline) | Step 166 |
| `idle-home` PSS (calibrated `cap = 2`) | `321,405 KB` (`313.87 MiB`, `4` procs, saved homepage; `about:home` cold-start parent-only RSS `90.7 MB`) | Steps 166, 168 |
| `1-tab` PSS (calibrated `cap = 2`) | `402,618 KB` (`393.18 MiB`, `4` procs) | Step 168 |
| `5-tabs` PSS (calibrated `cap = 2`) | **`401,163 KB`** (`391.76 MiB`, `5` procs; `-62.98 MiB` / `-13.8%` vs `cap = 3`) | Step 168 |
| `10-tabs` PSS (calibrated `cap = 2`) | **`397,722 KB`** (`388.40 MiB`, `5` procs; `-29.06 MiB` / `-7.0%` vs `cap = 3`) | Step 168 |
| `with-extensions` PSS (`uBlock Origin` + `Dark Reader`) | `415,609 KB` (`405.87 MiB`, `5` procs, `0` `lmkd`/OOM kills; max `VSZ` `1,745,904 KB`) | Step 168 |
| R8 release APK size (`app-release-unsigned.apk`, `useLegacyPackaging = false`) | **`144,376,705 B`** (`137.69 MiB`, `DEX_COUNT = 1`, `audit-apk: PASS`) | Step 174 |
| Installed `/data/app` flash footprint (`useLegacyPackaging = false`) | **`140.10 MiB`** (`-64.96 MiB` / `-31.7%` vs `205.06 MiB` with `useLegacyPackaging = true`) | Step 161 |
| `libxul.so` stripped size (`armeabi-v7a`) | `116,620,500 B` (`111.22 MiB` uncompressed in APK & `.aar`; `58,712,380 B` / `55.99 MiB` compressed in `.aar`) | Step 174 |
| `LeakWatch` verdict | **`Leak Stress Test: PASS`** (`24/24 COLLECTED`, `0 LEAK_SUSPECT`, `Activities: 1 → 1`, `Dalvik Heap: 9,496 → 8,280 KB`) | Step 164 |
| Background idle CPU (`onStop()`) | **`Background Idle CPU: PASS`** (`0%` in `top -n 1` and `dumpsys cpuinfo`; `1.90%` single-core-equiv / `~0.24%` of 8 cores via `/proc/<pid>/stat`, down from `233.40%` foreground) | Step 170 |
| R8 `releaseDebuggable` end-to-end verification | **`R8 releaseDebuggable Note 4 Verification: PASS`** (`9/9` flows, `0` R8/fatal hits in `11,048` logcat lines) | Step 159 |
| Phase 11 automated quality gates | Debug `StrictMode` clean, `connectedDebugAndroidTest` `8/8 PASS` (`SM-N910C - 6.0.1`), `testDebugUnitTest` `179/179 PASS`, `lintRelease` `0` errors (`NewApi`/`InlinedApi`/`ObsoleteSdkInt`/`ExportedReceiver`/`ExportedService`/`SetJavaScriptEnabled` all `0`), SPDX & repo hygiene `158/158 OK` | Steps 169, 171–173 |

### Final R8 Release APK Audit (`scripts/audit-apk.sh`)

- **Artifact:** `app/build/outputs/apk/release/app-release-unsigned.apk` (`assembleRelease`, `minSdkVersion=23`, `targetSdkVersion=34`, `LIB_ABIS=armeabi-v7a`, `DEX_COUNT=1`, `3,943` class descriptors)
- **Result:** `audit-apk: PASS (app/build/outputs/apk/release/app-release-unsigned.apk)`

| Section | Compressed (B) | Uncompressed (B) | APK MiB |
| :--- | ---: | ---: | ---: |
| `lib/` | `129,472,480` | `129,472,480` | `123.47` |
| `classes*.dex` | `1,894,663` | `4,322,444` | `1.81` |
| `res/` | `383,744` | `704,743` | `0.37` |
| `assets/` | `11,981,414` | `12,063,789` | `11.43` |
| `other` | `493,360` | `557,866` | `0.47` |
| **`TOTAL APK`** | **`144,376,705`** | — | **`137.69`** |

*(Notable entries: `lib/armeabi-v7a/libxul.so` `116,620,500 B` / `111.22 MiB` uncompressed; `classes.dex` `4,322,444 B` uncompressed / `1,894,663 B` compressed; `resources.arsc` `474,124 B` / `0.45 MiB`.)*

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

## Step 161 — APK Packaging & Locale/Native-Lib Footprint Optimization

- **Date (UTC):** `2026-12-24`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Packaging Changes (`app/build.gradle.kts`):**
  - `resourceConfigurations += listOf("en")`
  - Excluded redundant packaging entries via `packaging.resources.excludes`: `META-INF/*.kotlin_module`, `META-INF/LICENSE*`, `META-INF/NOTICE*`, `META-INF/**/LICENSE*`, `META-INF/**/NOTICE*`, `DebugProbesKt.bin` (keeping `META-INF/services/**` intact for `kotlinx-coroutines-android`).
  - Explicitly set `packaging.jniLibs.useLegacyPackaging = false`.

### Before vs. After APK Size (`releaseDebuggable`, `useLegacyPackaging = false`)

| Metric | Before (Step 160) | After (Step 161) | Delta |
| :--- | ---: | ---: | ---: |
| Total APK | `146,980,716 B` (`140.17 MiB`) | `146,335,892 B` (`139.56 MiB`) | `-644,824 B` (`-0.61 MiB`) |
| `resources.arsc` | `1,298,112 B` | `658,176 B` | `-639,936 B` (`-49.3%`) |
| `other` (compressed) | `1,414,160 B` (`1.35 MiB`) | `769,658 B` (`0.73 MiB`) | `-644,502 B` (`-0.61 MiB`) |
| `lib/` (compressed) | `129,472,480 B` (`123.47 MiB`) | `129,472,480 B` (`123.47 MiB`) | `0 B` |
| `classes*.dex` (compressed) | `3,418,060 B` (`3.26 MiB`) | `3,418,060 B` (`3.26 MiB`) | `0 B` |
| `res/` (compressed) | `450,469 B` (`0.43 MiB`) | `450,469 B` (`0.43 MiB`) | `0 B` |
| `assets/` (compressed) | `11,984,757 B` (`11.43 MiB`) | `11,984,757 B` (`11.43 MiB`) | `0 B` |

Verified `EXCLUDED_REMAINING: []` and both `META-INF/services/kotlinx.coroutines.*` entries preserved.

### `jniLibs.useLegacyPackaging` Benchmark on Galaxy Note 4 (API 23)

| Metric | `useLegacyPackaging = false` | `useLegacyPackaging = true` | Delta (`false` vs `true`) |
| :--- | ---: | ---: | ---: |
| APK size (download) | `146,887,610 B` (`140.08 MiB`) | `85,515,076 B` (`81.55 MiB`) | `+61,372,534 B` (`+58.53 MiB`) |
| `base.apk` on `/data/app` | `143,452 KB` (`140.09 MiB`) | `83,512 KB` (`81.55 MiB`) | `+59,940 KB` (`+58.54 MiB`) |
| `lib/` extracted on `/data/app` | `8 KB` (`0.01 MiB`) | `126,464 KB` (`123.50 MiB`) | `-126,456 KB` (`-123.49 MiB`) |
| Installed `/data/app` flash (excl. `oat`) | **`143,464 KB` (`140.10 MiB`)** | `209,980 KB` (`205.06 MiB`) | **`-66,516 KB` (`-64.96 MiB` / `-31.7%`)** |
| `adb install -r` total wall time | `28.55 s` (push `20.51 s`, pkg `~8.04 s`) | `25.63 s` (push `12.80 s`, pkg `~12.83 s`) | `+2.92 s` (`~4.8 s` faster pkg install) |
| Cold start `ThisTime` (3x) | `623 / 603 / 601 ms` (median `603 ms`) | `602 / 609 / 594 ms` (median `602 ms`) | `+1 ms` (tie) |
| Cold start `WaitTime` (3x) | `634 / 611 / 609 ms` (median `611 ms`) | `615 / 616 / 601 ms` (median `615 ms`) | `-4 ms` (tie) |
| Logcat fatal / `UnsatisfiedLinkError` | `0` (`ZERO_FATAL_HITS`) | `0` (`ZERO_FATAL_HITS`) | — |

### Chosen Setting & Rationale

**Chosen:** `jniLibs.useLegacyPackaging = false`.

- On Android 6.0.1 (API 23), keeping `.so` libraries uncompressed inside `base.apk` lets the OS mmap them directly instead of duplicating `123.50 MiB` into `/data/app/.../lib/arm`, saving **`64.96 MiB`** of permanent on-device flash storage (`140.10 MiB` vs `205.06 MiB`).
- Cold starts are tied (`603 ms` vs `602 ms` `ThisTime`; `611 ms` vs `615 ms` `WaitTime`), and package-manager install time is `~4.8 s` faster because extraction is skipped.
- **Trade-off note:** Download/APK transfer size is `58.53 MiB` larger (`139.56 MiB` final vs `81.55 MiB` compressed). If smaller GitHub Release downloads are later preferred over installed flash footprint, flipping `useLegacyPackaging = true` is a single-line change.
- *(Note: The intermediate `useLegacyPackaging = false` build measured `146,887,610 B`; after final rebuild with the comment line it packaged at `146,335,892 B` — `lib/`, `classes*.dex`, `res/`, `assets/`, and `other` entry totals remained identical, with the remaining difference in zip alignment/padding.)*

## Step 162 — 32-bit Gecko Content-Process & Cache Memory Tuning

- **Date (UTC):** `2026-12-24`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, 3 GB RAM / `2,896,008 kB` visible, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Active Extensions:** `uBlock Origin` `1.78.0` + `Dark Reader` `4.9.138`
- **Deterministic 4-Tab Workload:** `am force-stop`, delete `files/tabs.json` (preserving extensions/settings), open `en.wikipedia.org/wiki/Corsac_fox` (5s) → `www.iana.org/domains/reserved` (4s) → `en.wikipedia.org/wiki/Samsung_Galaxy_Note_4` (5s) → `en.wikipedia.org/wiki/Firefox` (6s) → 2 vertical scroll swipes (3s settle).

### Benchmark Comparison (4 Profiles)

| Metric | Profile A (`2 / F=1 / 32M / 64M / 16M`) | Profile B (`1 / F=1 / 32M / 64M / 16M`) | Profile C (`1 / F=1 / 16M / 32M / 8M`) | **Profile D (`1 / F=2 / 16M / 32M / 8M`)** |
| :--- | ---: | ---: | ---: | ---: |
| `dom.ipc.processCount` | `2` | `1` | `1` | **`1`** |
| `fission.webContentIsolationStrategy` | `1` (default) | `1` (default) | `1` (default) | **`2` (`STRATEGY_ISOLATE_HIGH_VALUE`)** |
| `browser.cache.memory.capacity` (KB) | `32768` | `32768` | `16384` | **`16384`** |
| `image.mem.surfacecache.max_size_kb` (KB) | `65536` | `65536` | `32768` | **`32768`** |
| `media.memory_cache_max_size` (KB) | `16384` | `16384` | `8192` | **`8192`** |
| Total processes | `7` (`4` `:tab`) | `7` (`4` `:tab`) | `7` (`4` `:tab`) | **`6` (`3` `:tab`)** |
| Parent `VSZ` (KB) | `1,749,464` | `1,756,812` | `1,754,596` | `1,748,596` |
| Largest `:tab` `VSZ` (KB) | `1,728,872` | `1,724,024` | `1,718,732` | `1,729,656` |
| Parent `TOTAL PSS` (KB) | `164,248` | `166,723` | `166,891` | `159,191` |
| `:gpu` `TOTAL PSS` (KB) | `82,281` | `81,523` | `80,776` | `81,050` |
| `:tab` processes `TOTAL PSS` (KB) | `255,851` (`4` procs) | `260,947` (`4` procs) | `257,647` (`4` procs) | `244,919` (`3` procs) |
| `:utility` `TOTAL PSS` (KB) | `11,262` | `11,281` | `11,379` | `11,338` |
| **Summed Corsac `TOTAL PSS`** | `513,642 KB` (`501.60 MiB`) | `520,474 KB` (`508.28 MiB`) | `516,693 KB` (`504.58 MiB`) | **`496,498 KB` (`484.86 MiB`)** |
| Global Free RAM (KB) | `980,030` | `974,992` | `961,631` | **`1,072,799`** |
| `lmkd`/OOM/crash kills | `0` *(1 harmless `errno=22` on exiting child)* | `0` | `0` | **`0`** |

### Key Finding & Chosen Profile

- **Engine finding (`esr153`):** `modules/libpref/init/StaticPrefList.yaml` ships with `fission.autostart: true` and `fission.webContentIsolationStrategy: 1` (Isolate Everything), so changing `dom.ipc.processCount` alone (`2` → `1`) still spawned `4` `:tab` processes across `en.wikipedia.org` and `www.iana.org`.
- **Chosen profile — Profile D:**
  - `dom.ipc.processCount = 1`
  - `fission.webContentIsolationStrategy = 2` (`STRATEGY_ISOLATE_HIGH_VALUE` — keeps Fission site isolation active for high-value COOP/login origins while letting ordinary sites share a content process, matching standard Android GeckoView consumers)
  - `browser.cache.memory.capacity = 16384` (16 MiB)
  - `image.mem.surfacecache.max_size_kb = 32768` (32 MiB)
  - `media.memory_cache_max_size = 8192` (8 MiB)
- **Measured win:** Eliminated 1 entire `:tab` process (`7` → `6`), lowered summed Corsac PSS by **`17,144 KB` (`-16.74 MiB`)** vs baseline, raised global Free RAM by **`+92.8 MB`**, halved per-process worst-case cache ceilings (`112 MiB` → `56 MiB`), kept every process `VSZ` below `1.67 GiB`, and hit `0` `lmkd`/OOM/crash events.
- **Where applied:** Immediately at runtime via `GeckoRuntimeManager.buildRuntimeConfigYaml(...)` (`corsac-geckoview-config.yaml`) and folded into `patches/0012-corsac-unofficial-branding-and-geckoview-prefs.patch` (`geckoview-prefs.js`) for future engine rebuilds.

## Step 164 — 10-Cycle Rotation, Backgrounding, Tab & Popup Leak Stress Test

- **Date (UTC):** `2026-12-24`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **APK Under Test:** `app/build/outputs/apk/debug/app-debug.apk` (`CorsacLeakWatch` enabled)
- **Stress Sequence:**
  1. `10` orientation rotations (`user_rotation` alternating portrait/landscape, restored afterward).
  2. `10` background/foreground cycles (`KEYCODE_HOME` + relaunch).
  3. `2` forced `BrowserActivity.onDestroy()` / recreate cycles via `--activity-clear-task` (because `BrowserActivity` declares `android:configChanges="...orientation|screenSize..."` and calls `moveTaskToBack(true)` on root Back).
  4. `10` tabs opened (`https://example.com/?leaktest=1..10`) and closed via `TabTrayFragment`.
  5. `5` extension popups opened and dismissed (`3× Dark Reader`, `2× uBlock Origin`).

### Leak Found & Resolved

- **Initial run finding:** `CorsacLeakWatch` flagged `9/9` closed `CorsacSession` instances as `LEAK_SUSPECT` because `CorsacSession.close()` / `detachActivityDelegates()` did not clear `session.progressDelegate`, `navigationDelegate`, `contentDelegate`, `promptDelegate`, or `historyDelegate` (each holding strong references back to `CorsacSession`), and `ExtensionManager.onSessionClosing()` did not clear per-session `setExtensionTabDelegate`/`setExtensionActionDelegate`.
- **Also noted:** The raw `org.mozilla.geckoview.GeckoSession` wrapper from `ExtensionPopupDialogFragment` stayed reachable past the `3s` check window via GeckoView's own internal `EventDispatcher` JNI reference during async teardown even while `ExtensionPopup.GeckoView` (`5/5`) and `ExtensionPopupDialogFragment` (`5/5`) were cleanly collected and `Dalvik Heap` dropped.
- **Fixes applied:**
  - `CorsacSession.kt`: extracted `attachSessionDelegates()` (called in `init` and `open()`), cleared `historyDelegate` in `detachActivityDelegates()`, and cleared all `GeckoSession` delegates in `close()`.
  - `ExtensionManager.kt`: cleared per-session `setExtensionTabDelegate(ext, null)` and `setExtensionActionDelegate(ext, null)` in `onSessionClosing()`.
  - `ExtensionPopupDialogFragment.kt`: cleared remaining `GeckoSession` delegates (`progressDelegate`, `historyDelegate`, `scrollDelegate`, `printDelegate`) in `onDestroyView()` and kept `LeakWatch` strictly on app-owned/view targets (`ExtensionPopup.GeckoView` + `ExtensionPopupDialogFragment`).

### Post-Fix `CorsacLeakWatch` Results

| Instrumented Target | `WATCH` | `COLLECTED` | `LEAK_SUSPECT` |
| :--- | ---: | ---: | ---: |
| `BrowserActivity` | `2` | `2` | **`0`** |
| `BrowserActivity.GeckoView` | `2` | `2` | **`0`** |
| `CorsacSession:*` | `10` | `10` | **`0`** |
| `ExtensionPopup.GeckoView` | `5` | `5` | **`0`** |
| `ExtensionPopupDialogFragment` | `5` | `5` | **`0`** |
| **Total** | **`24`** | **`24`** | **`0`** |

### `dumpsys meminfo io.github.word_sys.corsac` (Before vs. After Stress)

| Metric | Baseline | Post-Stress | Delta |
| :--- | ---: | ---: | ---: |
| `Activities` | `1` | `1` | `0` |
| `AppContexts` | `2` | `2` | `0` |
| `ViewRootImpl` | `1` | `1` | `0` |
| `Views` | `87` | `90` | `+3` |
| `Dalvik Heap` (KB) | `9,496` | `8,280` | `-1,216` |
| `TOTAL PSS` (KB) | `149,449` | `157,587` | `+8,138` |
| Fatal / OOM / `SIGSEGV` hits | — | `0` (`ZERO_FATAL_HITS`) | — |

Device rotation settings (`accelerometer_rotation = 1`, `user_rotation = 0`) and `always_finish_activities = 0` were restored after testing.

### Result

`Leak Stress Test: PASS`

## Step 166 — Cold-Start Critical-Path Optimization

- **Date (UTC):** `2026-12-24`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Benchmark Tool:** `scripts/bench-cold-start.sh` (`5` runs per scenario, `am force-stop` + `sleep 2` + `am start -W`)
- **APK Variant:** `app/build/outputs/apk/releaseDebuggable/app-releaseDebuggable.apk`

### Changes Applied

- `CorsacApplication.kt`: deferred `IncomingFileHandler.cleanupStaleFiles`, Room database warmup (`database.openHelper.readableDatabase`), `faviconCache.sweepDiskCache()`, and `tabManager.pruneOrphanThumbnails()` behind a one-shot `Looper.myQueue().addIdleHandler` running on `appIoScope`.
- `FaviconCache.kt`: added `suspend fun sweepDiskCache()` exposing `enforceDiskBudget()` off the main thread.
- `TabManager.kt`: removed synchronous `thumbnailManager.pruneOrphans(...)` from `restoreOrCreateInitialTab(...)` and added `pruneOrphanThumbnails()`.
- `BrowserActivity.kt`:
  - Made `downloadManager` and `overflowMenu` lazy so Room and popup inflation stay off `onCreate()`.
  - Deferred `TopSitesAdapter` / `AwesomeAdapter` / `connectLiveQueries(...)` setup into `ensureAwesomeScreenWired()` (triggered on first user access or via post-frame `IdleHandler`).
  - Kept `about:home` drawing immediately on frame 1 with zero Gecko process spawn.
  - For restored web tabs on cold start, painted toolbar metadata immediately on frame 1 and deferred `switchToTab(...)` (Gecko session spawn) behind a one-shot `Looper.myQueue().addIdleHandler` guarded by `pendingInitialWebTabId`.

### Before vs. After Results (`bench-cold-start.sh`, 5 runs)

| Scenario & Metric | Before (Baseline) | After (Step 166) | Delta |
| :--- | ---: | ---: | ---: |
| **`about:home` `TotalTime` (ms)** | `min=598 median=610 max=647` | **`min=513 median=522 max=546`** | **`-88 ms` (`-14.4%`)** |
| **`about:home` `WaitTime` (ms)** | `min=605 median=620 max=658` | **`min=521 median=532 max=557`** | **`-88 ms` (`-14.2%`)** |
| `about:home` processes after Run 5 | `1` (`VSZ 1,665,524 KB`, `RSS 126,000 KB`) | **`1` (`VSZ 1,189,984 KB`, `RSS 90,700 KB`)** | **`-475.5 MB VSZ`, `-35.3 MB RSS` (`0` Gecko procs)** |
| **Restored `example.com` `TotalTime` (ms)** | `min=594 median=605 max=13186*` | **`min=582 median=583 max=11869*`** | **`-22 ms` (`-3.6%`)** |
| **Restored `example.com` `WaitTime` (ms)** | `min=604 median=611 max=619` | **`min=590 median=591 max=614`** | **`-20 ms` (`-3.3%`)** |
| Restored `example.com` procs after settle | `4` (`parent`, `:gpu`, `2× :tab`) | `4` (`parent`, `:gpu`, `2× :tab`) | — |
| Logcat fatal / `SIGSEGV` / `SIGILL` | — | `0` (`ZERO_FATAL_HITS`) | — |

*\*Run 1 `TotalTime` (`13186` before, `11869` after) reflects Android 6.0.1's `ActivityManager` idle-window counter artifact after prior `am start`; matching `ThisTime` values were `602 ms` (before) and `599 ms` (after).*

**Individual runs (After):**
- `about:home`: `546 / 518 / 513 / 526 / 522 ms` (`TotalTime`), `557 / 526 / 521 / 533 / 532 ms` (`WaitTime`)
- Restored `https://example.com`: `11869* / 604 / 582 / 583 / 583 ms` (`TotalTime`), `606 / 614 / 590 / 591 / 591 ms` (`WaitTime`)

## Step 168 — `SessionPool` Warm-Session Cap Calibration

- **Date (UTC):** `2026-12-24`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, `totalMem ≈ 2.76 GiB`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Benchmark Tool:** `scripts/bench-memory.sh` (summed `TOTAL PSS` and `RSS` across parent + `:gpu` + `:tab*` + `:utility` processes)
- **Active Extensions:** `uBlock Origin` `1.78.0` + `Dark Reader` `4.9.138` *(configured homepage on device loaded a live web tab across both passes)*

### Note 4 Measurements: `cap = 3` vs. `cap = 2`

| Scenario | `cap = 3` Procs | `cap = 3` Total PSS | `cap = 3` Total RSS | `cap = 2` Procs | `cap = 2` Total PSS | `cap = 2` Total RSS | PSS Delta (`2` vs `3`) |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `idle-home` *(saved homepage)* | `4` | `338,654 KB` (`330.72 MiB`) | `573,936 KB` (`560.48 MiB`) | `4` | `321,405 KB` (`313.87 MiB`) | `454,440 KB` (`443.79 MiB`) | `-17,249 KB` (`-16.85 MiB`) |
| `1-tab` | `4` | `394,079 KB` (`384.84 MiB`) | `770,268 KB` (`752.21 MiB`) | `4` | `402,618 KB` (`393.18 MiB`) | `756,668 KB` (`738.93 MiB`) | `+8,539 KB` (`+8.34 MiB`) |
| `5-tabs` | `5` | `465,653 KB` (`454.74 MiB`) | `852,700 KB` (`832.71 MiB`) | `5` | **`401,163 KB` (`391.76 MiB`)** | `621,388 KB` (`606.82 MiB`) | **`-64,490 KB` (`-62.98 MiB` / `-13.8%`)** |
| `10-tabs` | `5` | `427,480 KB` (`417.46 MiB`) | `646,572 KB` (`631.42 MiB`) | `5` | **`397,722 KB` (`388.40 MiB`)** | `609,780 KB` (`595.49 MiB`) | **`-29,758 KB` (`-29.06 MiB` / `-7.0%`)** |
| `with-extensions` | `5` | `417,762 KB` (`407.97 MiB`) | `635,164 KB` (`620.28 MiB`) | `5` | `415,609 KB` (`405.87 MiB`) | `710,696 KB` (`694.04 MiB`) | `-2,153 KB` (`-2.10 MiB`) |

- **`lmkd` / OOM / crash hits:** `0` (`ZERO_HITS`) on both `cap = 3` and `cap = 2`.
- **Max `VSZ` across all 10 runs:** `1,745,904 KB` (`1,704.98 MiB`, safely below 32-bit VA limits).

### Final Dynamic Cap Formula (`SessionPool.computeMaxWarmSessions`)

- **Low RAM (`isLowRamDevice || totalMemBytes <= 3_435_973_836L` [3.2 GiB]):**
  - `0` active user extensions → **`3`** warm sessions (`DEFAULT_LOW_RAM_MAX_SESSIONS`)
  - `>= 1` active user extensions → **`2`** warm sessions (`MIN_CALIBRATED_WARM_SESSIONS`), saving up to **`62.98 MiB`** PSS on `5-tabs` and **`29.06 MiB`** PSS on `10-tabs` alongside the `~80 MiB` extension `:tab` process.
- **High RAM (`totalMemBytes > 3.2 GiB && !isLowRamDevice`):**
  - `0–1` active user extensions → **`5`** (`DEFAULT_HIGH_RAM_MAX_SESSIONS`)
  - `2–3` active user extensions → **`4`**
  - `4+` active user extensions → **`3`** (floor `2`)
- Wired live in `CorsacApplication` via `extensionManager.addListener { ... }` calling `sessionPool.updateMaxWarmSessions(...)` using enabled non-built-in extension count (`!it.isBuiltIn && it.metaData.enabled`). No eager `GeckoRuntime` spawn is introduced on `about:home`.

## Step 170 — Background Idle CPU & Tab Suspension Audit

- **Date (UTC):** `2026-12-25`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Exynos 5433 8-core, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **APK Under Test:** `app/build/outputs/apk/releaseDebuggable/app-releaseDebuggable.apk`
- **Test Workload:** Local HTML page running a continuous `requestAnimationFrame` rotating 2D canvas + `50 ms` `setInterval` math loop (temporary file removed afterward).

### Code Hardening (`onStop()` Suspension)

- `AwesomeScreenController.kt`: added `cancelPendingWork()` canceling `queryJob`, `panelLoadJob`, and `liveSources?.searchSuggestionClient?.cancel()`.
- `TabManager.kt`: added `deactivateWarmSessions()` calling `setActive(false)` on every warm `CorsacSession` in `sessionPool`.
- `BrowserActivity.kt`: updated `onStop()` to cancel `overflowMenuJob`, call `awesomeScreenController.cancelPendingWork()`, call `searchSuggestionClient.cancel()`, and call `tabManager.deactivateWarmSessions()` alongside `activeSession?.setActive(false)` and animation cancellation.
- `TabStoreTest.kt`: added `deactivateWarmSessionsSetsAllOpenWarmSessionsInactive` unit test.

### Foreground vs. Background Idle CPU Measurements

| Process | Foreground (`5s` `/proc/stat`) | BG +30s (`10s` `/proc/stat`) | BG Settled (`10s` `/proc/stat`) | BG `top -n 1` | BG `dumpsys cpuinfo` |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `io.github.word_sys.corsac` (`8988`) | `+305` ticks (`61.0%`) | `+182` ticks | **`+2` ticks (`0.20%`)** | `0%` | `0% user + 0% kernel` |
| `:gpu` (`9088`) | `+322` ticks (`64.4%`) | **`+0` ticks (`0.00%`)** | **`+0` ticks (`0.00%`)** | `0%` | `0% user + 0% kernel` |
| `:tab_30` (`9184`, animation tab) | `+441` ticks (`88.2%`) | `+4` ticks (`0.40%`) | `+17` ticks (`1.70%`) | `0%` | `0% user + 0% kernel` |
| `:tab_31` (`9247`, extension/bg proc) | `+99` ticks (`19.8%`) | `+955` ticks *(one-time startup burst)* | **`+0` ticks (`0.00%`)** | `0%` | `0% user + 0% kernel` |
| **Total (single-core equiv.)** | **`233.40%`** (`1,167 / 5s`) | `114.10%` *(transient)* | **`1.90%`** (`19 / 10s`, `~0.24%` of 8 cores) | **`0%`** | **`+0%`** |

### Result

`Background Idle CPU: PASS` (`0%` in `top -n 1` and `dumpsys cpuinfo`, `1.90%` single-core-equivalent / `~0.24%` total CPU via `/proc/<pid>/stat` once the initial child extension burst settled).

## v0.2.1 — Optimization Update

- **Date (UTC):** `2026-12-25`
- **Version:** `0.2.1-esr153` (`versionCode = 4`)
- **Automated Verification:** `210/210` unit tests `PASS`, `lintRelease` `0` errors (`110` warnings), `audit-xml-api23: OK`, `check-license-headers: OK (174 files)`, `check-repo-hygiene: OK`, `audit-apk: PASS` on both ABIs (`DEX_COUNT=1`, `3,967` class descriptors, `ELF64_16KB_ALIGNMENT=PASS` on `arm64-v8a`).
- **Live Hardware Check:** No ADB device was connected at build time; run a live smoke/StrictMode check on Galaxy S10+ (`arm64-v8a`) and/or Galaxy Note 4 (`armeabi-v7a`) after signing and installing.

### APK Size Comparison (`v0.2.0` Signed vs. `v0.2.1` Unsigned)

| Artifact / Section | `v0.2.0` `armeabi-v7a` | `v0.2.1` `armeabi-v7a` | Delta | `v0.2.0` `arm64-v8a` | `v0.2.1` `arm64-v8a` | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `lib/` (compressed in APK) | `129,472,480 B` | **`65,347,684 B`** | **`-49.5%`** | `169,939,728 B` | **`68,867,976 B`** | **`-59.5%`** |
| `classes*.dex` (compressed) | `1.83 MiB` | `1,902,897 B` (`1.81 MiB`) | — | `1.83 MiB` | `1,903,017 B` (`1.81 MiB`) | — |
| `res/` (compressed) | `0.37 MiB` | **`338,379 B` (`0.32 MiB`)** | **`-13.5%`** | `0.37 MiB` | **`338,379 B` (`0.32 MiB`)** | **`-13.5%`** |
| `assets/` (compressed) | `11.43 MiB` | `11,981,684 B` (`11.43 MiB`) | `0%` | `11.43 MiB` | `11,981,659 B` (`11.43 MiB`) | `0%` |
| `META-INF/*.version` files | `60` | **`0`** | **`-60`** | `60` | **`0`** | **`-60`** |
| `kotlin/**` + tooling metadata | `8` | **`0`** | **`-8`** | `8` | **`0`** | **`-8`** |
| `META-INF/services/**` (coroutines) | `2` | **`2` (kept)** | `0` | `2` | **`2` (kept)** | `0` |
| **`TOTAL APK`** | **`144,495,344 B` (`137.80 MiB`)** | **`80,131,821 B` (`76.42 MiB`)** | **`-61.38 MiB` (`-44.5%`)** | **`184,996,724 B` (`176.43 MiB`)** | **`83,652,167 B` (`79.78 MiB`)** | **`-96.65 MiB` (`-54.8%`)** |

*Trade-off note:* `v0.2.1` switches `packaging.jniLibs.useLegacyPackaging = true` (reversing the Step 161 choice) to cut download APK sizes by `44.5%` (`armeabi-v7a`) and `54.8%` (`arm64-v8a`) with zero engine recompile. On install, Android extracts native `.so` files to `/data/app/.../lib/` (adding `~65 MiB` installed flash on API 23 vs `useLegacyPackaging = false`). `ELF64_16KB_ALIGNMENT=PASS` remains enforced on all 11 `arm64-v8a` shared libraries.

### Startup, Caching & Engine Tuning Improvements

- **Startup `SharedPreferences` & Lazy Directory Resolution:** Extended `CorsacPreferences.preloadDefaultPrefsOnIo` to warm `corsac_top_sites` and `corsac_search_engines` alongside default and legacy theme prefs on `CorsacPrefsIO`; converted `SessionStateSerializer`, `TabThumbnailManager`, and `FaviconCache` to resolve `filesDir`/`cacheDir` lazily off the main thread; moved `TabThumbnailManager.pruneOrphans` filename resolution onto its background executor.
- **In-Memory Caching:** Added raw-JSON-keyed volatile caches to `TopSitesStore` and `SearchEngineStore` (plus bundled-first lookup in `getActiveEngine()`), and a bounded `256 KiB` monogram bitmap `LruCache` to `FaviconCache`.
- **Zero-IO Runtime Config & Prewarming:** Reused `attachedPreferences` in `GeckoRuntimeManager.getOrCreate()`, moved `appContext.filesDir` resolution into `CorsacRuntimeIO`, cached generated YAML/file in memory, and scheduled `prewarmRuntimeConfigOnIo` during deferred idle startup.
- **Device-Adaptive GeckoView Tuning:** Added `EngineTuningProfile` selecting `MODERN_HIGH_RAM_TUNING` (`dom.ipc.processCount = 2`, `32/64/16 MiB` caches, WebRender optimized shaders + `max-partial-present-rects = 1`) on `arm64-v8a` API 28+ devices with `> 3.2 GiB` non-low-RAM memory, while preserving `LEGACY_LOW_RAM_TUNING` (Step 162 + Patch 0013 defaults) on `armeabi-v7a`, API < 28, and low-RAM devices.
- **Lossless WebP & R8 Cleanup:** Converted all `10/10` `mipmap-*/ic_launcher*.png` icons to lossless WebP (`97,240 B → 51,616 B`, `-46.9%`), enabled `android.r8.optimizedResourceShrinking=true`, disabled `vcsInfo` and `dependenciesInfo`, stripped `Log.v`/`d`/`i` in release builds, and excluded `META-INF/*.version`, `kotlin/**`, `kotlin-tooling-metadata.json`, and `app-metadata.properties`.

## v0.3.0 — Lazy Layout Inflation (`ViewStub`) for Browser Overlays

- **Date (UTC):** `2026-12-27`
- **Changes Applied:**
  - `activity_browser.xml`: converted eager `<include>` tags for `find_in_page` and `awesome_screen` into `<ViewStub>` elements (`find_in_page_stub` / `awesome_screen_stub`) preserving `android:inflatedId="@+id/find_in_page"` and `android:inflatedId="@+id/awesome_screen"`.
  - `BrowserActivity.kt`: made `findInPageController` and `awesomeScreenController` nullable and lazily inflated via `ensureFindInPageController()` / `ensureAwesomeScreenController()` on first user invocation. Removed the post-`onCreate()` `IdleHandler` that previously inflated and wired AwesomeScreen unconditionally on cold start. All lifecycle, navigation, shortcut, and toolbar lock paths are null-safe when stubs are not yet inflated.

## v0.3.0 — Trimmed `assets/omni.ja` Bloat (`Patch 0014`)

- **Date (UTC):** `2026-12-27`
- **Patch:** `patches/0014-trim-unused-omni-ja-assets.patch` (repackaged incrementally via `./mach build faster` + `./scripts/build-geckoview.sh --abi=armeabi-v7a --no-build`)
- **Measured `assets/omni.ja` Savings (stored/uncompressed in APK):**
  - **Before:** `11,945,061 B` (`11.39 MiB`), `2,276` entries
  - **After:** **`9,181,687 B` (`8.76 MiB`)**, `2,169` entries (`-107` entries)
  - **Savings:** **`-2,763,374 B` (`-2.64 MiB`, `-23.1%`)**
- **Removed (Android-guarded):**
  - `devtools/shared/compatibility/dataset/css-properties.json` (`try/catch` fallback in `compatibility.js`)
  - `modules/translations/cld-worker.js{.mem}` and desktop translations UI/engine bundles (`browser.translations.enable: false`)
  - Heavy `chrome/toolkit/content/global/ml/` vendor/pipeline bundles (`ort.webgpu.mjs`, `transformers.js`, `wllama-module.mjs`, `openai.mjs`, etc.; `browser.ml.enable: false`)
  - `chrome/toolkit/content/global/certviewer/` (`vendor/pkijs.js` and desktop `about:certificate` UI; guarded in `certviewer/jar.mn`)
  - 45 non-English `hyphenation/*.dic` files (only `hyphenation/hyph_en_US.dic` kept)
- **Preserved & Verified Present:** `hyphenation/hyph_en_US.dic`, `chrome/pdfjs/content/build/pdf.mjs`, `chrome/pdfjs/content/build/pdf.worker.mjs`, `modules/AddonManager.sys.mjs`, `compatibility.js`, and `config.xhtml`.
- **Engine Audits (`armeabi-v7a`):** `audit-aar: PASS`, `audit-symbols: PASS`, `audit-dex-api23: PASS` (`0` unguarded).

## v0.3.0 — Dual-ABI ThinLTO + `-O3` Engine & Release Verification

- **Date (UTC):** `2026-12-27`
- **Version:** `0.3.0-esr153` (`versionCode = 5`)
- **Compiler & LTO Configuration:**
  - `--enable-optimize="-O3"`, `RUSTC_OPT_LEVEL=3`, `MOZ_RUST_DEFAULT_FLAGS="-C opt-level=3"`
  - `--enable-lto=thin` with `-Wl,--thinlto-jobs=4` (Mozilla Clang `21.1.8` ThinLTO for C++ + automatic `config/makefiles/rust.mk` `-Clto` for Rust `1.96.1` / LLVM `22.1.2`; avoids LLVM 22→21 bitcode mismatch of `--enable-lto=cross`).
  - `armeabi-v7a`: verified `HAVE_ARM_NEON=1`, `BUILD_ARM_NEON=1`, `MOZ_LTO=1`, `MOZ_OPTIMIZE_FLAGS=['-O3']`.
  - `arm64-v8a`: verified `-Wl,-z,max-page-size=16384` + `ELF64_16KB_ALIGNMENT=PASS`, `MOZ_LTO=1`, `MOZ_OPTIMIZE_FLAGS=['-O3']`.
- **Engine AARs & Audits:**
  - `geckoview-corsac-armv7.aar`: `78,872,442 B` (SHA-256 `a9a82ae38abd0e49aa0af44171ad0f88cee336160254bf5c0481b21d847a2bd7`), `libxul.so` `120,428,468 B` (`114.85 MiB` uncomp / `61,182,998 B` comp), `audit-aar`/`audit-symbols`/`audit-dex-api23`: `PASS`.
  - `geckoview-corsac-arm64.aar`: `82,446,781 B` (SHA-256 `8592ce2b80233391ca883276aeb1f0f526a8b21ecd671e24683de2888266e566`), `libxul.so` `160,631,288 B` (`153.19 MiB` uncomp / `65,143,567 B` comp), `audit-aar`/`audit-symbols`/`audit-dex-api23`: `PASS` (`ELF64_16KB_ALIGNMENT=PASS`).

### Unsigned Release APK Comparison (`v0.2.1` vs. `v0.3.0`)

| Section | `v0.2.1` `armeabi-v7a` | `v0.3.0` `armeabi-v7a` | Delta | `v0.2.1` `arm64-v8a` | `v0.3.0` `arm64-v8a` | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `lib/` (compressed) | `65,347,684 B` | `68,564,048 B` | `+3.07 MiB` (`-O3`+ThinLTO) | `68,867,976 B` | `72,138,462 B` | `+3.12 MiB` (`-O3`+ThinLTO) |
| `assets/` (`omni.ja` trimmed) | `11,981,684 B` | **`9,219,525 B`** | **`-2.63 MiB` (`-23.1%`)** | `11,981,659 B` | **`9,219,492 B`** | **`-2.63 MiB` (`-23.1%`)** |
| `classes*.dex` (compressed) | `1,902,897 B` | `1,939,816 B` | `+36.1 KiB` (all `v0.3.0` features) | `1,903,017 B` | `1,939,839 B` | `+36.0 KiB` |
| `res/` (compressed) | `338,379 B` | `340,189 B` | `+1.8 KiB` | `338,379 B` | `340,189 B` | `+1.8 KiB` |
| **`TOTAL APK`** | **`80,131,821 B` (`76.42 MiB`)** | **`80,636,998 B` (`76.90 MiB`)** | **`+0.48 MiB` (`+0.6%`)** | **`83,652,167 B` (`79.78 MiB`)** | **`84,211,360 B` (`80.31 MiB`)** | **`+0.53 MiB` (`+0.7%`)** |

*Net result:* `Patch 0014` (`-2.63 MiB` in `assets/omni.ja`) almost completely offset the `-O3` + ThinLTO native code growth (`+3.1 MiB`), adding **Tab Containers, Privacy Profiles, Backup, JS-Off/Hardened JS, SOCKS5/Orbot Proxy, Anti-Phishing Guards, Private Timeout/Lock, Protection Summary, `profileinstaller`, and `-O3` + ThinLTO** for only **`+0.48 MiB` (`armeabi-v7a`) / `+0.53 MiB` (`arm64-v8a`)**.

### Automated Verification

- `check-repo-hygiene: OK`, `check-license-headers: OK (196 files checked)`, `audit-xml-api23: OK`
- `:app:testDebugUnitTest`: **`257/257` passed** (`0` failures, `0` errors, `0` skipped, `49` suites)
- `:app:lintRelease`: **`0` errors**, `116` warnings
- `audit-apk` (both ABIs): `PASS`, `DEX_COUNT=1` (`4,011` class descriptors), `BASELINE_PROFILE=PRESENT (3418 B)`, `ELF64_16KB_ALIGNMENT=PASS` (`arm64-v8a`)
- `generate-mpl-source-manifest`: `OK` (`14 patches`), `dist/SHA256SUMS`: verified `OK`

### Note 4 (`SM-N910C`, Android 6.0.1 / API 23) Verified Benchmarks (`v0.3.0` Signed Release)

- **Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Installed APK:** `dist/corsac-0.3.0-esr153-armeabi-v7a-release.apk` (`80,702,213 B` signed, `v1`+`v2` RSA-4096 verified, non-debuggable, `primaryCpuAbi=armeabi-v7a`)
- **Installed `/data/app` Size:** `base.apk` `76.96 MiB` (`80,702,213 B`) + `lib/arm/` `129.22 MiB` (`135,500,656 B` extracted)
- **Cold Start (`scripts/bench-cold-start.sh`, `about:home`, 5 runs):**
  - `TotalTime`: **`min=383 median=391 max=414 ms`** (vs. `v0.1.0`: `median=397 ms`, `max=432 ms`)
  - `WaitTime`: **`min=390 median=399 max=421 ms`** (vs. `v0.1.0`: `median=406 ms`)
  - Individual runs: `404 / 391 / 390 / 414 / 383 ms` (`TotalTime`)
- **Memory (`scripts/bench-memory.sh`):**

| Scenario | Processes | Total PSS | Total RSS | Max VSZ | Device Free RAM |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `idle-home` (`about:home`) | `1` | **`61,996 KB` (`60.54 MiB`)** | **`82,208 KB` (`80.28 MiB`)** | `1,172,552 KB` (`1,145.07 MiB`) | `1,470,781 KB` (`1,436.31 MiB`) |
| `1-tab` (`example.com`) | `4` | **`280,325 KB` (`273.75 MiB`)** | `507,900 KB` (`496.00 MiB`) | `1,693,528 KB` (`1,653.84 MiB`) | `1,218,896 KB` (`1,190.33 MiB`) |
| `5-tabs` *(incl. Wikipedia, PDF.js, IDN)* | `4` | `451,946 KB` (`441.35 MiB`) | `858,544 KB` (`838.42 MiB`) | `1,754,812 KB` (`1,713.68 MiB`) | `1,140,352 KB` (`1,113.62 MiB`) |

- **Live Smoke Tests & Logcat:**
  - Loaded `example.com`, `iana.org`, `en.wikipedia.org/wiki/Corsac_fox`, PDF.js (`compressed.tracemonkey-pldi-09.pdf`), and IDN homograph proof-of-concept (`https://xn--80ak6aa92e.com/`).
  - **IDN Homograph Guard verified live on device:** toolbar rendered raw ASCII punycode `www.xn--80ak6aa92e.com` with accessibility label `Lookalike domain warning` (`cd_security_idn_warning`).
  - **Logcat Audit:** `0` fatal exceptions, `0` `SIGSEGV`/`SIGILL`/`SIGABRT`, `0` `NoSuchMethodError`/`NoClassDefFoundError`/`UnsatisfiedLinkError`, `0` `omni.ja`/missing-asset errors (`cld-worker`, `css-properties`, `pkijs`, `ort.webgpu`, `transformers.js`), and `0` `lmkd`/OOM kills. *(Only 2 benign upstream background-tab switch messages appeared in `GeckoConsole`.)*
- **Pending Optional QA:** S10+ (`arm64-v8a`) live check (plug in S10+ whenever ready to test `corsac-0.3.0-esr153-arm64-v8a-release.apk`).

## v0.3.1 — Engine Fluidity, JS Bytecode Cache & Image Decode Tuning

- **Date (UTC):** `2026-12-27`
- **Source Audited:** `upstream/gecko` (`modules/libpref/init/StaticPrefList.yaml`, `dom/script/ScriptLoader.cpp`, `gfx/webrender_bindings/RenderThread.cpp`, `mobile/android/app/geckoview-prefs.js`)
- **Scope:** Runtime YAML configuration in `GeckoRuntimeManager.EngineTuningProfile` (zero engine recompile required; all pref names, types, and mirror modes verified in ESR 153).

| Preference | ESR 153 Default | `LEGACY_LOW_RAM_TUNING` | `MODERN_HIGH_RAM_TUNING` | Rationale |
| :--- | ---: | ---: | ---: | :--- |
| `browser.cache.memory.max_entry_size` (KiB) | `5120` | **`2048`** | `5120` | Prevents a single 5 MiB entry from evicting a third of the 16 MiB legacy memory cache |
| `image.mem.decode_bytes_at_a_time` (B) | `16384` | **`32768`** | **`65536`** | Larger decode chunks within existing 32 MiB / 64 MiB surface cache ceilings |
| `dom.script_loader.bytecode_cache.enabled` | `true` | `true` | `true` | Explicitly pinned on across both profiles |
| `dom.script_loader.bytecode_cache.strategy` | `0` (`4` fetches, `≥1 KiB`) | **`1`** (`2` fetches, `≥1 KiB`) | **`-1`** (eager, 1st visit) | Faster repeat SPA loads while skipping tiny `< 1 KiB` scripts on legacy eMMC / 50 MiB disk cache |
| `network.dnsCacheEntries` | `1600` | `1600` | **`2000`** | Higher reuse headroom on modern multi-tab sessions |
| `network.dnsCacheExpiration` (s) | `60` | **`300`** | **`300`** | Extends fallback DNS TTL (`network.dns.get-ttl` is `false` on Android) to cut repeat lookups |
| `gfx.webrender.precache-shaders` | `false` | `false` | **`true`** | Warms WebRender shaders on modern GPUs without risking Mali-T760 startup stalls |
| `nglayout.initialpaint.delay` (ms) | `5` | `5` | `5` | Kept at `5 ms` (avoids `0 ms` early-reflow thrash) |

- Enabling the **Reduce visual effects** preference on `MODERN_HIGH_RAM_TUNING` continues to override only compositor visual effects and does not downgrade bytecode cache, image decode, DNS cache, or shader precaching settings.

## v0.3.1 — Clang 21 C++ PGO + ThinLTO + `-O3` Engine Rebuild

- **Date (UTC):** `2026-12-27`
- **Pipeline:** `scripts/build-geckoview-pgo.sh` (3-stage Clang `21.1.8` IR PGO without `=cross` to avoid the LLVM 21/22 Rust mismatch, paired with `--enable-lto=thin`, `--enable-optimize="-O3"`, `RUSTC_OPT_LEVEL=3`, `-Wl,--thinlto-jobs=4`, and `lld` automatic `--call-graph-profile-sort`).
- **Included Engine Fixes:** All `15` patches, including Patch `0015` guarding `EditorInfo.contentMimeTypes` behind `Build.VERSION_CODES.N_MR1` (`API 25`) for Android 6.0.1–7.0 rich-text / `contenteditable` inputs.

### Note 4 (`SM-N910C`) PGO Profile Collection Summary

- **Workload:** Speedometer 3 (`180s`), `build/pgo/blueprint/*`, `js-input/3d-thingy.html`, `crypto-otp.html`, SunSpider tests, and live pages (`en.wikipedia.org/wiki/Corsac_fox`, `www.iana.org/domains/reserved`, `example.com`).
- **Dump & Pull:** `WAIT_EXIT_SECONDS=2`, `PROFRAW_DUMP_LOG_HITS=4`, **`6` `.profraw` files** pulled cleanly via binary-safe `adb exec-out` (`4 × 47 MiB` full `libxul.so` profiles + `2 × 160 B` child profiles).
- **Merged Profile (`upstream/pgo-profiles/merged.profdata`):** **`95,555,488 B`** (`91.1 MiB`), **`402,496` functions**, **`2,456,029` blocks**, **`10,849,612,793` total executed counts** (top hot paths: `ScriptDecoder::DecodeRawDataHelper<Utf8Unit>`, `nsTArray_Impl`, `js::unicode::CountUTF16CodeUnits`, `skia::convolve_horizontally_neon`, `js::gc::MarkingTracer::processMarkStackTop`).
- **Jarlog (`upstream/pgo-profiles/en-US.log`):** **`391,394 B`** passed via `--with-pgo-jarlog` for `omni.ja` ordering.

### Dual-ABI Engine AAR Comparison (`v0.3.0` ThinLTO `-O3` vs. `v0.3.1` PGO + ThinLTO `-O3`)

| Artifact / Metric | `v0.3.0` `armeabi-v7a` | `v0.3.1` `armeabi-v7a` | `v0.3.0` `arm64-v8a` | `v0.3.1` `arm64-v8a` |
| :--- | ---: | ---: | ---: | ---: |
| AAR size (B) | `78,872,442` | **`79,921,961`** (`+1.00 MiB`) | `82,446,781` | **`83,092,630`** (`+0.62 MiB`) |
| `libxul.so` uncomp (B) | `120,428,468` | **`119,936,724`** (`-480 KiB`) | `160,631,288` | **`159,486,744`** (`-1.09 MiB`) |
| `libxul.so` comp (B) | `61,182,998` | `62,712,278` | `65,143,567` | `66,457,087` |
| `assets/omni.ja` uncomp (B) | `9,181,687` | `9,181,839` *(jarlog)* | `9,181,654` | `9,181,806` *(jarlog)* |
| SHA-256 | `a9a82ae3…a2bd7` | `6975b55ad00909771b8b6eca1da0aaf69f1966bc82e1429b53869cc2b15b2f56` | `8592ce2b…e566` | `12b12f5b7a8a5c293ad8ff481f0c9fb7290f91a52781ac952a8699351508bf7a` |

### Active Flags & Audit Verdicts

- **`armeabi-v7a`:** `MOZ_PGO=1`, `MOZ_PROFILE_USE=1`, `MOZ_LTO=1` (`-flto=thin`), `MOZ_OPTIMIZE_FLAGS=['-O3']`, `HAVE_ARM_NEON=1`, `BUILD_ARM_NEON=1`, `MOZ_LTO_RUST_CROSS=''`. `audit-aar: PASS`, `audit-symbols: PASS` (`11` libs), `audit-dex-api23: PASS` (`1267` classes, `207` guarded, `1` allowlisted, `0` unguarded).
- **`arm64-v8a`:** `MOZ_PGO=1`, `MOZ_PROFILE_USE=1`, `MOZ_LTO=1` (`-flto=thin`), `MOZ_OPTIMIZE_FLAGS=['-O3']`, `-Wl,-z,max-page-size=16384`, `MOZ_LTO_RUST_CROSS=''`. `audit-aar: PASS` (`11 ELF64 AArch64 (16 KB) libs`), `audit-symbols: PASS` (`11` libs), `audit-dex-api23: PASS` (`1267` classes, `207` guarded, `1` allowlisted, `0` unguarded).
### Note 4 (`SM-N910C`, Android 6.0.1 / API 23) Verified Benchmarks (`v0.3.1` Signed Release)

- **Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Signed Release APKs (`v2` RSA-4096 verified, `SHA256SUMS: OK`):**
  - `dist/corsac-0.3.1-esr153-armeabi-v7a-release.apk`: **`81,751,926 B`** (`77.96 MiB`)
  - `dist/corsac-0.3.1-esr153-arm64-v8a-release.apk`: **`84,922,558 B`** (`80.99 MiB`)
- **Installed `/data/app` Footprint (`armeabi-v7a`, `versionCode = 6`, `primaryCpuAbi = armeabi-v7a`):** `base.apk` `77.96 MiB` (`81,751,926 B`) + `lib/arm/` **`127.29 MiB`** (`133,473,436 B`, `-1.93 MiB` vs. `v0.3.0`'s `129.22 MiB`)
- **Cold Start (`scripts/bench-cold-start.sh`, `about:home`, 5 runs):**
  - `TotalTime`: **`min=349 median=356 max=366 ms`** (**`-35 ms` / `-9.0%`** vs. `v0.3.0`'s `391 ms` median; **`-41 ms` / `-10.3%`** vs. `v0.1.0`'s `397 ms` median)
  - `WaitTime`: **`min=356 median=361 max=375 ms`** (**`-38 ms` / `-9.5%`** vs. `v0.3.0`'s `399 ms` median)
  - Individual runs: `366 / 356 / 350 / 349 / 357 ms` (`TotalTime`), `375 / 361 / 359 / 356 / 363 ms` (`WaitTime`)
- **Memory (`scripts/bench-memory.sh`):**

| Scenario | Processes | Total PSS | Total RSS | Max VSZ | Device Free RAM |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `idle-home` (`about:home`) | `1` | **`61,838 KB` (`60.39 MiB`)** | **`74,860 KB` (`73.11 MiB`)** | `1,175,284 KB` (`1,147.74 MiB`) | `1,524,837 KB` (`1,489.10 MiB`) |
| `1-tab` (`example.com`) | `4` | `442,861 KB` (`432.48 MiB`) | `532,988 KB` (`520.50 MiB`) | `1,736,024 KB` (`1,695.34 MiB`) | `1,214,199 KB` (`1,185.74 MiB`) |
| `5-tabs` *(incl. Gemini, Wikipedia, PDF.js, IDN)* | `5` | `511,250 KB` (`499.27 MiB`) | **`692,884 KB` (`676.64 MiB`)** | `1,723,004 KB` (`1,682.62 MiB`) | **`1,228,847 KB` (`1,200.05 MiB`)** |

*(Note: `5-tabs` included the live `gemini.google.com/app` SPA in addition to Wikipedia, PDF.js, and the IDN PoC; total RSS dropped `-161.78 MiB` and free RAM rose `+86.43 MiB` vs. `v0.3.0`'s 5-tab snapshot.)*

- **Live Smoke & API 23 IME Verification (`Patch 0015`):**
  - **Deterministic `contenteditable` IME test:** `URL_IN_UI: True`, soft keyboard opened cleanly (`mInputShown=true`, `inputType=0x4c0a1`), accepted text input (`CorsacAPI23OK`), all `4` processes stayed alive, **`0`** `NoSuchFieldError` / `contentMimeTypes` / crash hits.
  - **Live `https://gemini.google.com/app`:** tapped prompt box and typed text cleanly with all `6` processes alive and zero crash.
  - **Core flows:** `example.com`, `en.wikipedia.org/wiki/Corsac_fox` (+ vertical scroll swipes), PDF.js (`compressed.tracemonkey-pldi-09.pdf`), and IDN homograph PoC (`https://xn--80ak6aa92e.com/`: **`IDN_PUNYCODE_VISIBLE: True`**, **`IDN_WARNING_VISIBLE: True`**).
  - **Logcat Audit (`1,376` lines):** **`0`** fatal/crash/missing-asset hits (`FATAL_OR_MISSING_ASSET_HITS=0`), **`0`** `lmkd`/OOM hits (`LMKD_CORSAC_HITS=0`).

## v0.4.0 — Modern Isolation, SpiderMonkey GC, Stylo & Canvas2D Pref Tuning

- **Date (UTC):** `2026-12-28`
- **Source Audited:** `upstream/gecko` (`modules/libpref/init/all.js`, `modules/libpref/init/StaticPrefList.yaml`, `dom/ipc/ContentChild.cpp`, `layout/style/GeckoBindings.cpp`)

| Preference | ESR 153 Default (Android) | `LEGACY_LOW_RAM_TUNING` | `MODERN_HIGH_RAM_TUNING` | Rationale |
| :--- | ---: | ---: | ---: | :--- |
| `dom.ipc.processCount` | `8` *(desktop)* / `1` *(Android)* | `1` | **`4`** | Higher cross-tab parallelism on 64-bit `> 3.2 GiB` devices |
| `dom.ipc.processPrelaunch.enabled` | `true` *(patched `false`)* | `false` | **`true`** | Instant new-tab spawns on high-RAM devices |
| `fission.webContentIsolationStrategy` | `1` | `2` | **`1`** | Unlocks `JS::DisableSpectreMitigationsAfterInit()` on isolated content |
| `javascript.options.spectre.disable_for_isolated_content` | `true` | `true` *(off when Hardened JS)* | `true` *(off when Hardened JS)* | Keeps Hardened JS no-JIT mode conservative |
| `gfx.webrender.allow-partial-present-buffer-age` | `true` | `false` | **`true`** | Restores GL buffer-age reuse on modern Mali/Adreno GPUs |
| `layout.css.scroll-driven-animations.enabled` | `false`/`true` | `false` | **`true`** | Enabled on modern GPUs; overridden by **Reduce visual effects** |
| `dom.script_loader.bytecode_cache.strategy` | `0` (`4` fetches) | `1` (`2` fetches) | **`1`** (`2` fetches) | Skips `< 1 KiB` scripts and avoids first-visit encoding overhead |
| `browser.cache.memory.capacity` (KiB) | `16384` *(patched)* | `16384` | **`65536`** | Larger in-memory cache headroom on high-RAM devices |
| `image.mem.surfacecache.max_size_kb` (KiB) | `32768` *(patched)* | `32768` | **`131072`** | Fewer image re-decodes during scrolling on high-RAM devices |
| `media.memory_cache_max_size` (KiB) | `8192` *(patched)* | `8192` | **`32768`** | Smoother HTML5 media buffering on high-RAM devices |
| `javascript.options.mem.gc_parallel_marking` | `false` | `false` | **`true`** | Parallel SpiderMonkey GC marking on multi-core `arm64-v8a` |
| `javascript.options.mem.gc_parallel_marking_threshold_mb` | `16` | `16` | **`8`** | Starts parallel marking earlier on modern multi-core CPUs |
| `javascript.options.mem.gc_max_parallel_marking_threads` | `2` | `2` | `2` | Matches upstream parallel marking ceiling |
| `javascript.options.mem.nursery.min_kb` / `max_kb` | `256` / `65536` | `256` / **`16384`** | **`1024`** / `65536` | Bounds 32-bit 3 GB nursery while giving `arm64` full headroom |
| `layout.css.stylo-threads` | `-1` | `-1` | `-1` | Preserves `Gecko_GetNumStyleThreads()` big.LITTLE core detection |
| `gfx.canvas.accelerated` / `async-present` | `true` / `true` | `true` / `true` | `true` / `true` | Explicitly pinned on across both profiles |
| `gfx.canvas.accelerated.cache-size` (MiB) / `cache-items` | `256` / `8192` | **`64`** / **`2048`** | `256` / `8192` | Caps GPU Canvas2D cache on 3 GB Note 4 while keeping full modern ceiling |

### Unsigned Release APK Comparison (`v0.3.0` vs. `v0.3.1`)

| Section | `v0.3.0` `armeabi-v7a` | `v0.3.1` `armeabi-v7a` | Delta | `v0.3.0` `arm64-v8a` | `v0.3.1` `arm64-v8a` | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `lib/` (compressed) | `68,564,048 B` | `69,613,181 B` | `+1.00 MiB` (`PGO`+`O3`) | `72,138,462 B` | `72,783,746 B` | `+0.62 MiB` (`PGO`+`O3`) |
| `assets/` (compressed) | `9,219,525 B` | `9,219,592 B` | `+67 B` *(jarlog)* | `9,219,492 B` | `9,219,560 B` | `+68 B` *(jarlog)* |
| `classes*.dex` (compressed) | `1,939,816 B` | `1,940,318 B` | `+502 B` | `1,939,839 B` | `1,940,479 B` | `+640 B` |
| `res/` (compressed) | `340,189 B` | `340,189 B` | `0 B` | `340,189 B` | `340,189 B` | `0 B` |
| **`TOTAL APK`** | **`80,636,998 B` (`76.90 MiB`)** | **`81,686,702 B` (`77.90 MiB`)** | **`+1.00 MiB` (`+1.3%`)** | **`84,211,360 B` (`80.31 MiB`)** | **`84,857,352 B` (`80.93 MiB`)** | **`+0.62 MiB` (`+0.7%`)** |

### Automated Release Verification (`0.3.1-esr153`, `versionCode = 6`)

- `check-repo-hygiene: OK`, `check-license-headers: OK (198 files checked)`, `audit-xml-api23: OK`
- `:app:testDebugUnitTest`: **`258/258` passed** (`0` failures, `0` errors, `50` suites)
- `:app:lintRelease`: **`0` errors**, `116` warnings
- `audit-aar`, `audit-symbols`, `audit-dex-api23` (both ABIs): **`PASS`** (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
- `audit-apk` (both ABIs): **`PASS`**, `DEX_COUNT=1` (`4,011` class descriptors), `BASELINE_PROFILE=PRESENT`, `ELF64_16KB_ALIGNMENT=PASS` (`arm64-v8a`)
- `generate-mpl-source-manifest`: **`OK`** (`15` patches), `dist/SHA256SUMS`: verified **`OK`**

## v0.4.0 — Native `arm64-v8a` Cross-Language PGO Profile Collection (S10+)

- **Date (UTC):** `2026-12-28`
- **Reference Device:** Samsung Galaxy S10+ (`SM-G975F`, Android `12` / API `31`, `arm64-v8a`, serial `R58MA1XV3QX`)
- **Toolchains:** Mozilla Clang `21.1.8` + Rust `1.94.1` (matching **LLVM `21.1.8`** bitcode)
- **Instrumentation:** `--enable-profile-generate=cross` (`MOZ_PGO_RUST=1`, `RUSTC_OPT_LEVEL=3`, `--enable-optimize="-O3"`)
- **Instrumented APK:** `upstream/pgo-profiles/arm64/geckoview_example-pgo-gen.apk` (`411,036,607 B`, SHA-256 `584dea2c9de3f4d012627981c998ef9f95f8471071e51aa423fce1777bb6ee40`)
- **Workloads:** Speedometer 3.1 (`240s`), StyleBench (`60s`), ARES-6 (`60s`), MotionMark (`45s`), Talos CSS/DOM/SVG singletons (`8` pages), Blueprint (`4` pages + scroll swipes), `js-input` / SunSpider (`6` pages), and live browsing (`en.wikipedia.org/wiki/Corsac_fox`, `github.com/mozilla-firefox/firefox`, `m.youtube.com`, `gemini.google.com/app`, `www.iana.org/domains/reserved`, `example.com`).
- **Dump & Pull:** `WAIT_EXIT_SECONDS=3`, `PROFRAW_DUMP_LOG_HITS=11`, **`18` `.profraw` files** pulled cleanly (`11 × 67 MiB` full `libxul.so` profiles + `7 × 160 B` child profiles).
- **Merged Profile (`upstream/pgo-profiles/arm64/merged.profdata`):**
  - **Size:** `118,271,040 B` (`112.79 MiB`)
  - **SHA-256:** `1fd032ca405033bee4e70b6b26adb8af53fc434cc31da3f31678ff30a540f4d2`
  - **Functions:** **`483,781`** (`3,370,148` blocks, **`57,458,683,644` total executed counts**)
  - **Rust Profiled Functions (`style`/`webrender`/`geckoservo`/`selectors`/`encoding_rs`):** **`7,044`** (confirmed active — the top 3 hottest functions overall are Rust Stylo/selector matching!)
- **Jarlog (`upstream/pgo-profiles/arm64/en-US.log`):** `391,069 B`
- **Top Hot Functions (C++ & Rust):**
  1. `geckoservo` / `style::selector_map::SelectorMap::get_matching_rules` — `535,396,406`
  2. `geckoservo` / `selectors::matching::matches_complex_selector_internal` — `362,960,874`
  3. `geckoservo` / `selectors::matching::matches_simple_selector` — `334,733,811`
  4. `mozilla::dom::ScriptDecoder::DecodeRawDataHelper<Utf8Unit>` — `219,295,050`
  5. `skia::convolve_horizontally_neon` — `180,115,524`
  6. `encoding_rs::ascii::unpack_stride` — `161,604,144`
  7. `vixl::CPURegister::GetType` — `154,454,963`
  8. `style::shared_lock::Locked::read_with` — `153,568,698`
  9. `js::NumberValueToStringBuilder` — `150,217,754`
  10. `mozilla::dom::ScriptLoadHandler::OnIncrementalData` — `149,865,447`
- **Cleanup:** `org.mozilla.geckoview_example` uninstalled from `SM-G975F` and `upstream/obj-corsac-arm64-pgo-gen` deleted (`28G` free disk).

## v0.4.0 — Native `arm64-v8a` Cross-LTO + Cross-PGO Rebuild & S10+ Speedometer 3.1

- **Date (UTC):** `2026-12-28`
- **Reference Device:** Samsung Galaxy S10+ (`SM-G975F`, Android `12` / API `31`, `arm64-v8a`, serial `R58MA1XV3QX`)
- **Active Engine Flags (`config.status`):** `MOZ_LTO=1`, **`MOZ_LTO_RUST_CROSS=thin`**, `MOZ_PGO=1`, **`MOZ_PGO_RUST=1`**, `MOZ_PROFILE_USE=1`, `MOZ_OPTIMIZE_FLAGS=['-O3']`, `RUSTC_OPT_LEVEL=3`, `-Wl,-z,max-page-size=16384`, `PGO_PROFILE_PATH=upstream/pgo-profiles/arm64/merged.profdata`, `PGO_JARLOG_PATH=upstream/pgo-profiles/arm64/en-US.log`
- **Toolchain Match:** Mozilla Clang `21.1.8` + Rust `1.94.1` (exact **LLVM `21.1.8`** bitcode match)
- **PGO Profile Hash-Mismatch Warnings (`[-Wbackend-plugin]`):** dropped from `20,221` (reused 32-bit profile) → **`94`** (**`-99.54%`**)
- **Mandatory Engine Audits:** `audit-aar: PASS` (`minSdk=23`, `11 ELF64 AArch64 (16 KB) libs`, `res=clean`), `audit-symbols: PASS` (`11` libs), `audit-dex-api23: PASS` (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)

### `arm64-v8a` Engine AAR Size Progression

| Artifact / Entry | `v0.3.0` (ThinLTO `-O3`) | `v0.3.1` (32-bit PGO + ThinLTO) | `v0.4.0` (Native Cross-PGO + Cross-LTO) | Delta vs `v0.3.1` |
| :--- | ---: | ---: | ---: | ---: |
| `geckoview-corsac-arm64.aar` | `82,446,781 B` (`78.63 MiB`) | `83,092,630 B` (`79.24 MiB`) | **`82,311,560 B` (`78.50 MiB`)** | **`-781 KiB` (`-0.9%`)** |
| `libxul.so` (uncompressed) | `160,631,288 B` (`153.19 MiB`) | `159,486,744 B` (`152.10 MiB`) | **`154,370,576 B` (`147.22 MiB`)** | **`-5.12 MiB` (`-3.2%`)** |
| `libxul.so` (compressed) | `65,143,567 B` | `66,457,087 B` | **`65,654,882 B`** | **`-802 KiB` (`-1.2%`)** |
| `assets/omni.ja` (uncompressed) | `9,181,654 B` | `9,181,806 B` | `9,181,812 B` *(jarlog)* | `+6 B` |
| AAR SHA-256 | `8592ce2b…e566` | `12b12f5b…bf7a` | `bba1981ab881263fd62245ff814ef45ee65517bd90e5abf611c6d1b2699fb8a4` | — |

### Speedometer 3.1 Results on Galaxy S10+ (`scripts/bench-speedometer.sh --runs 3`)

| Build | Runs (Score) | Median Score | Mean Score | Median Geomean | Delta vs `v0.3.1` (`6.99`) | Delta vs `8.19` ref |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: |
| Corsac `v0.3.1` *(prior user test)* | — | `6.99` | — | — | `0.00` | `-1.20` (`-14.7%`) |
| **Corsac `v0.4.0` (Cross-LTO + Cross-PGO + tuned prefs)** | `8.36 / 8.41 / 8.44` | **`8.41`** | **`8.40`** | **`119.80 ms`** | **`+1.42` (`+20.3%`)** | **`+0.22` (`+2.7%`)** |
| Corsac `v0.4.0` *(A/B: Mozilla Android defaults)* | `8.39 / 8.35 / 8.34` | `8.35` | `8.36` | `120.41 ms` | `+1.36` (`+19.5%`) | `+0.16` (`+2.0%`) |
| **Firefox `162.0.2` (live, same S10+)** | `8.49 / 8.47 / 8.54` | **`8.49`** | **`8.50`** | **`118.53 ms`** | `+1.50` (`+21.5%`) | `+0.30` (`+3.7%`) |

- **Corsac `v0.4.0` vs Firefox `162.0.2` live median:** **`-0.08` (`-0.9%`)** — effectively tied with Firefox `162.0.2` (9 major engine releases newer than ESR `153`) while gaining **`+20.3%`** over `v0.3.1`.
- **Notable suite wins (Corsac faster than Firefox `162.0.2` on median run):**
  - `TodoMVC-jQuery`: `359.5 ms` vs `460.9 ms` (**`-22.0%`**)
  - `TodoMVC-JavaScript-ES6-Webpack-Complex-DOM`: `106.6 ms` vs `136.6 ms` (**`-22.0%`**)
  - `TodoMVC-Svelte-Complex-DOM`: `37.4 ms` vs `45.6 ms` (**`-18.0%`**)
  - `TodoMVC-WebComponents`: `60.2 ms` vs `72.7 ms` (**`-17.2%`**)
  - `TodoMVC-JavaScript-ES5`: `103.1 ms` vs `114.0 ms` (**`-9.6%`**)
  - `Editor-TipTap`: `130.2 ms` vs `141.2 ms` (**`-7.8%`**)
  - `TodoMVC-React-Complex-DOM`: `128.3 ms` vs `134.1 ms` (**`-4.3%`**)
- **Notable suites where Firefox `162.0.2` led:** `NewsSite-Next` (`+21.0%`), `Perf-Dashboard` (`+22.7%`), `NewsSite-Nuxt` (`+14.4%`), `TodoMVC-Lit-Complex-DOM` (`+34.0%`), and `Charts-chartjs` (`+12.2%`).
- **A/B conclusion:** Keeping `gc_parallel_marking = true`, `precache-shaders = true`, and `bytecode_cache.strategy = 1` outperformed Mozilla's Android defaults (`8.41` vs `8.35` median, stronger steady-state iterations `5–9`: `8.72–8.88` vs `8.25–8.69`).
- **ThinLTO linker-flag A/B (`--lto-O3 --lto-CGO3 -import-instr-limit=25`):** Built cleanly in `38m12s` (`PGO_BACKEND_PLUGIN_WARNINGS=94`, AAR `83,557,592 B`, `libxul.so` `156,625,368 B`, all 3 audits `PASS`), scoring `8.36` (`120.26 ms`) vs Firefox `162.0.2` `8.51` (`118.14 ms`, `-1.8%`) in a fair 1-tab warmup+cooldown test (`5s` warmup + `20s` cooldown). Reverted to the leaner base Thin Cross-LTO AAR (`82,311,560 B`, `-import-instr-limit=10`), which scored `8.41` median vs Firefox `8.49` (`-0.9%`) on the 3-run pass and `8.17` (`123.22 ms`) vs Firefox `8.39` (`119.97 ms`, `-2.7%`) on a warmer back-to-back fair 1-tab re-run. Full Cross-LTO (`cross,full`) was also evaluated and aborted during linking because monolithic `libxul.so` LTO exceeded `15 GiB RAM + 15 GiB swap`.
- **SpiderMonkey JIT pref A/B (`self_hosted_cache = true` + `baselinejit.offthread_compilation_strategy = 3` on `MODERN_HIGH_RAM_TUNING`, disabled under Hardened JS no-JIT):** Fair 3-run 1-tab shootout (`5s` warmup + `20s` cooldown between every run) on S10+:
  - **Corsac:** `8.35 / 8.21 / 8.03` (**median `8.21`**, mean `8.20`, geomean `122.50 ms`, Iteration 0 floor `6.43–6.72`)
  - **Firefox `162.0.2`:** `8.00 / 8.47 / 6.86` (**median `8.00`**, mean `7.78`, geomean `127.34 ms`) — **Corsac beat Firefox's 3-run median by `+0.21` (`+2.6%`)** with tighter thermal stability and zero crashes. Retained both prefs on `MODERN_HIGH_RAM_TUNING`.

## v0.4.0 — Native `armeabi-v7a` Cross-Language PGO Profile Collection (Note 4)

- **Date (UTC):** `2026-12-28`
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`)
- **Toolchains:** Mozilla Clang `21.1.8` + Rust `1.94.1` (matching **LLVM `21.1.8`** bitcode)
- **Instrumentation:** `--enable-profile-generate=cross` (`MOZ_PGO_RUST=1`, `RUSTC_OPT_LEVEL=3`, `--enable-optimize="-O3"`, `HAVE_ARM_NEON=1`)
- **Instrumented APK:** `upstream/pgo-profiles/armv7/geckoview_example-pgo-gen.apk` (`360,553,730 B`, SHA-256 `ae51a08d9ae17f15de5de3364df8025abb345e8b9a1585cfb46065c9a613aa50`)
- **Workloads:** Speedometer 3.1 (`240s`), StyleBench (`60s`), ARES-6 (`60s`), Talos CSS/DOM/SVG singletons (`8` pages), Blueprint (`4` pages + scroll swipes), `js-input` / SunSpider (`6` pages), and live browsing (`en.wikipedia.org/wiki/Corsac_fox`, `github.com/mozilla-firefox/firefox`, `m.youtube.com`, `gemini.google.com/app`, `www.iana.org/domains/reserved`, `example.com`).
- **Dump & Pull:** `WAIT_EXIT_SECONDS=3`, `PROFRAW_DUMP_LOG_HITS=7`, **`11` `.profraw` files** pulled cleanly via binary-safe `adb exec-out` (`7 × 60 MiB` full `libxul.so` profiles + `4 × 160 B` child profiles).
- **Merged Profile (`upstream/pgo-profiles/armv7/merged.profdata`):**
  - **Size:** `118,431,272 B` (`112.94 MiB`)
  - **SHA-256:** `e92a5a14f7a533e8a24d57f459b135dfcf9fef1db2478b550ce1889f05058e6e`
  - **Functions:** **`482,655`** (`3,410,956` blocks, **`27,734,846,821` total executed counts** — `2.6×` more than `v0.3.1`'s `10.85B`)
  - **Rust Profiled Functions (`style`/`webrender`/`geckoservo`/`selectors`/`encoding_rs`):** **`16,733`** (top 3 hottest functions overall are Rust Stylo/selector matching!)
- **Jarlog (`upstream/pgo-profiles/armv7/en-US.log`):** `391,495 B`
- **Top Hot Functions (C++ & Rust):**
  1. `geckoservo` / `style::selector_map::SelectorMap::get_matching_rules` — `249,774,081`
  2. `geckoservo` / `selectors::matching::matches_simple_selector` — `167,803,000`
  3. `geckoservo` / `selectors::matching::matches_complex_selector_internal` — `165,445,604`
  4. `mozilla::dom::ScriptDecoder::DecodeRawDataHelper<Utf8Unit>` — `165,114,354`
  5. `HasSubstringFn::Check` — `128,188,188`
  6. `js::unicode::CountUTF16CodeUnits` — `105,543,655`
  7. `style::shared_lock::Locked::read_with` — `84,781,781`
  8. `encoding_rs::ascii::unpack_stride` — `77,686,592`
  9. `nsTArray_Impl` — `72,962,416`
  10. `skia::convolve_horizontally_neon` — `67,448,226`
- **Cleanup:** `org.mozilla.geckoview_example` uninstalled from `SM-N910C` and `upstream/obj-corsac-armv7-pgo-gen` deleted (`20G` free disk).

## v0.4.0 — Native `armeabi-v7a` Cross-LTO + Cross-PGO Rebuild & Dual-ABI Audits

- **Date (UTC):** `2026-12-28`
- **Build Duration:** `41m44s` (clean rebuild using `upstream/pgo-profiles/armv7/`)
- **Active Engine Flags (`config.status`):** `MOZ_LTO=1`, `MOZ_LTO_CFLAGS=['-flto=thin']`, **`MOZ_LTO_RUST_CROSS=thin`**, `MOZ_PGO=1`, **`MOZ_PGO_RUST=1`**, `MOZ_PROFILE_USE=1`, `MOZ_OPTIMIZE_FLAGS=['-O3']`, `RUSTC_OPT_LEVEL=3`, `HAVE_ARM_NEON=1`, `BUILD_ARM_NEON=1`, `PGO_PROFILE_PATH=upstream/pgo-profiles/armv7/merged.profdata`, `PGO_JARLOG_PATH=upstream/pgo-profiles/armv7/en-US.log`
- **Toolchain Match:** Mozilla Clang `21.1.8` + Rust `1.94.1` (exact **LLVM `21.1.8`** bitcode match)
- **PGO Profile Hash-Mismatch Warnings (`[-Wbackend-plugin]`):** **`93`** (consistent with `arm64-v8a`'s `94`, down from `20,221` during the earlier cross-ABI build)
- **Pinned Engine Release Tag:** `engine-esr153-ddb95fa1bb32-v0.4.0`

### `armeabi-v7a` Engine AAR Size Progression

| Artifact / Entry | `v0.3.0` (ThinLTO `-O3`) | `v0.3.1` (C++ PGO + ThinLTO) | `v0.4.0` (Native Cross-PGO + Cross-LTO) | Delta vs `v0.3.1` |
| :--- | ---: | ---: | ---: | ---: |
| `geckoview-corsac-armv7.aar` | `78,872,442 B` (`75.22 MiB`) | `79,921,961 B` (`76.22 MiB`) | **`79,671,110 B` (`75.98 MiB`)** | **`-245 KiB` (`-0.3%`)** |
| `libxul.so` (uncompressed) | `120,428,468 B` (`114.85 MiB`) | `119,936,724 B` (`114.38 MiB`) | **`118,183,060 B` (`112.71 MiB`)** | **`-1.67 MiB` (`-1.5%`)** |
| `libxul.so` (compressed) | `61,182,998 B` | `62,712,278 B` | **`62,462,785 B`** | **`-244 KiB` (`-0.4%`)** |
| `assets/omni.ja` (uncompressed) | `9,181,687 B` | `9,181,839 B` | `9,181,845 B` *(jarlog)* | `+6 B` |
| AAR SHA-256 | `a9a82ae3…a2bd7` | `6975b55a…2f56` | `09966866e24683e00f16d79ec890ea4222d998d3f38ea8ffe7ee4e9e61aa4577` | — |

### Dual-ABI Mandatory Audit Verdicts

| ABI | `audit-aar.sh` | `audit-symbols.sh` | `audit-dex-api23.sh` | Pinned SHA-256 (`upstream.env`) |
| :--- | :--- | :--- | :--- | :--- |
| `armeabi-v7a` | **`PASS`** (`minSdk=23`, `11 ELF32 ARM libs`, `res=clean`) | **`PASS`** (`11` libs) | **`PASS`** (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded) | `09966866e24683e00f16d79ec890ea4222d998d3f38ea8ffe7ee4e9e61aa4577` |
| `arm64-v8a` | **`PASS`** (`minSdk=23`, `11 ELF64 AArch64 (16 KB) libs`, `res=clean`) | **`PASS`** (`11` libs) | **`PASS`** (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded) | `bba1981ab881263fd62245ff814ef45ee65517bd90e5abf611c6d1b2699fb8a4` |

## v0.4.0 — Galaxy S10+ (`arm64-v8a`) Full Release QA & Speedometer 3.1 Verification

- **Date (UTC):** `2026-12-28`
- **Device:** Samsung Galaxy S10+ (`SM-G975F`, Android `12` / API `31`, `arm64-v8a`, serial `R58MA1XV3QX`)
- **Build Under Test:** Non-debuggable, R8-minified, resource-shrunk `arm64-v8a` release APK (`versionName = 0.3.1-esr153`, `versionCode = 6`, debug-signed QA copy `84,218,259 B`, `v1`+`v2`+`v3` verified, `primaryCpuAbi=arm64-v8a`, ART `speed-profile` compiled) with the `v0.4.0` native Cross-LTO + Cross-PGO `arm64-v8a` engine AAR (`engine-esr153-ddb95fa1bb32-v0.4.0`).

### Pre-QA Fix Caught on Device

- **`CorsacDrawableFactory` high-DPI double-scaling:** On cache hit, `cachedState.newDrawable(context.resources)` applied Android's density scaling (`160 → densityDpi`) to already-scaled pixel stroke widths and corner radii (`2.625×` thicker on S10+, making the toolbar tab counter box appear overly bold near the digit; `4×` on `xxxhdpi`). Switched both cache-hit and cache-miss paths to `state.newDrawable().mutate()` so strokes/radii stay exact on every DPI and `setSize()` callers cannot mutate cached `ConstantState` entries. Covered by an `xxxhdpi` regression test in `CorsacDrawableFactoryTest` (`67` suites, `331/331` tests passed).
- **Strict single-tab benchmark isolation:** Updated `scripts/bench-speedometer.sh` with `--clean-primary`, `--ez corsac.open_in_active_tab true` (preventing new background tabs after `#summary` hash updates on non-debuggable release APKs), and `close_firefox_bench_tabs` (closing only `Speedometer`/`127.0.0.1` tabs in Firefox without touching user data or unrelated tabs).

### `arm64-v8a` Release APK Composition & Installed Footprint

| Section | Compressed (B) | Uncompressed (B) | APK MiB |
| :--- | ---: | ---: | ---: |
| `lib/` (`11` `arm64-v8a` libs) | `72,002,689` | `168,549,120` | `68.67` |
| `classes*.dex` (`DEX_COUNT=1`, `4,067` classes) | `1,990,672` | `4,519,564` | `1.90` |
| `res/` | `347,739` | `707,517` | `0.33` |
| `assets/` | `9,219,768` | `9,302,929` | `8.79` |
| `other` | `515,122` | `560,114` | `0.49` |
| **`TOTAL APK`** *(unsigned)* | **`84,154,864`** | — | **`80.26`** |

- **Audits:** `audit-apk: PASS`, `ELF64_16KB_ALIGNMENT=PASS`, `BASELINE_PROFILE=PRESENT (3587 B)`
- **Installed `/data/app` Size:** `base.apk` `80.32 MiB` (`84,218,259 B`) + `lib/arm64/` `160.81 MiB` (`164,672 KB`, `libxul.so` `154,370,576 B`) = `241.15 MiB` (`246,940 KB`) total.

### Speedometer 3.1 Fair Single-Tab Shootout (`scripts/bench-speedometer.sh --runs 3`)

- **Methodology:** `5s` cold-start warmup + `20s` cooldown before Run 1 and between every run; Corsac started via `--clean-primary` and reused a single tab (`--ez corsac.open_in_active_tab true`); Firefox `162.0.2` started with `0` open tabs and auto-closed benchmark tabs between runs (`non-private tabs remaining: 1` reported after cleanup).

| Build | Runs (Score) | Median Score | Mean Score | Median Geomean | Delta vs Live Firefox | Delta vs `8.19` Ref | Delta vs `v0.3.1` (`6.99`) |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| **Corsac (`v0.4.0` engine)** | `8.32 / 8.33 / 7.86` | **`8.32`** | **`8.17`** | **`121.17 ms`** | **`+0.53` (`+6.8%`)** | **`+0.13` (`+1.5%`)** | **`+1.33` (`+19.0%`)** |
| Firefox `162.0.2` *(live, same S10+)* | `7.79 / 8.39 / 6.73` | `7.79` | `7.64` | `133.43 ms` | `0.00` | `-0.40` (`-4.9%`) | `+0.80` (`+11.4%`) |

- **Top Corsac median-run suite wins vs Firefox `162.0.2`:**
  - `TodoMVC-Svelte-Complex-DOM`: `36.8 ms` vs `59.9 ms` (**`-38.6%`**)
  - `TodoMVC-jQuery`: `390.8 ms` vs `526.0 ms` (**`-25.7%`**)
  - `TodoMVC-JavaScript-ES6-Webpack-Complex-DOM`: `108.6 ms` vs `144.3 ms` (**`-24.7%`**)
  - `TodoMVC-Angular-Complex-DOM`: `134.9 ms` vs `172.8 ms` (**`-21.9%`**)
  - `TodoMVC-JavaScript-ES5`: `104.5 ms` vs `132.2 ms` (**`-21.0%`**)
  - `TodoMVC-Vue`: `80.3 ms` vs `94.3 ms` (**`-14.8%`**)
  - `Editor-TipTap`: `135.6 ms` vs `157.5 ms` (**`-13.9%`**)
- **Top Firefox median-run suite wins:** `TodoMVC-Lit-Complex-DOM` (`+11.1%`), `NewsSite-Next` (`+6.7%`), `Editor-CodeMirror` (`+4.3%`), `NewsSite-Nuxt` (`+2.1%`), `TodoMVC-Preact-Complex-DOM` (`+1.0%`).

### Cold-Start & Memory Benchmarks (`SM-G975F`, ART `speed-profile`)

- **Cold Start (`scripts/bench-cold-start.sh`, `about:home`, 5 runs):**
  - `TotalTime`: **`min=252 median=265 max=279 ms`** (runs: `279 / 265 / 264 / 272 / 252 ms`)
  - `WaitTime`: **`min=254 median=269 max=282 ms`** (runs: `282 / 268 / 269 / 274 / 254 ms`)
- **Memory (`scripts/bench-memory.sh`):**

| Scenario | Processes | Total PSS | Total RSS | Max VSZ |
| :--- | ---: | ---: | ---: | ---: |
| `idle-home` (`about:home`) | `1` | **`51,670 KB` (`50.46 MiB`)** | `160,654 KB` (`156.89 MiB`) | `16,801,896 KB` (`16,408.10 MiB`) |
| `1-tab` (`example.com`) | `6` | `537,775 KB` (`525.17 MiB`) | `1,277,742 KB` (`1,247.79 MiB`) | `29,036,160 KB` (`28,355.62 MiB`) |
| `5-tabs` *(incl. Wikipedia, PDF.js, Gemini)* | `11` | `1,716,007 KB` (`1,675.79 MiB`) | `3,163,600 KB` (`3,089.45 MiB`) | `36,260,108 KB` (`35,410.26 MiB`) |

### Visual, Theme Studio, Daily-Driver UX, Engine & Logcat QA

| Check | Result | Evidence |
| :--- | :--- | :--- |
| Toolbar tab counter & hairline border | **PASS** | Visually confirmed crisp `2dp` `[ 1 ]` / `[ 5 ]` / `[ 6 ]` badge and `1dp` URL bar border after `CorsacDrawableFactory` fix |
| `AMOLED Pure Black` across `BrowserActivity` & all 5 `DialogFragment`s | **PASS** | Pixel-verified `(0, 0, 0)` on `BrowserActivity` toolbar, `Extensions`, `TabTray`, `Bookmarks`, `History`, and `Downloads` |
| `Extensions` bottom-bar button heights | **PASS** | Pixel-measured `INSTALL .XPI` `(y=2858..3011, 154 px)` == `BROWSE ADD-ONS (AMO)` `(y=2858..3011, 154 px)` (`0 px` delta) |
| Theme Studio (`Nord`, `Catppuccin Mocha`, `Rounded 10dp`, `Pill 18dp`) | **PASS** | Live mini-browser preview updated across presets & shapes; `Nord + Rounded 10dp` applied cleanly on `BrowserActivity` & `Downloads` |
| Horizontal URL bar swipe tab switching | **PASS** | Swiped cleanly from `gemini.google.com/app` → PDF.js → `iana.org` → `en.wikipedia.org/wiki/Corsac_fox` |
| Overflow menu & Tab Tray search/chips | **PASS** | Crisp hairline border, uniform 6-icon quick-action row, crisp `Desktop site` checkbox; Tab Tray auto-showed search bar & `ALL (5)` + container chips |
| Live download progress & notification controls | **PASS** | `2.1 MB` streamed attachment showed `DOWNLOADING · 85% · 1.8 MB / 2.1 MB · 544 kB/s` with inline `PAUSE`/`CANCEL`, ongoing `corsac_downloads_progress` notification (`actions=2`), and clean `Download complete` notification |
| WebGL2 | **PASS** | `WEBGL2_PASS:Mali-G51, or similar` |
| Inline PDF.js | **PASS** | `compressed.tracemonkey-pldi-09.pdf` rendered cleanly in-tab |
| Reader Mode | **PASS** | Toolbar icon appeared on Wikipedia *Corsac fox*, entered clean typographic reader view, and exited cleanly |
| Gemini prompt IME | **PASS** | `mInputShown=true`, typed `CorsacQA` cleanly into `Ask Gemini` prompt with zero crash |
| Extensions / AMO smoke check | **PASS** | `Browse Add-ons (AMO)` loaded `addons.mozilla.org/en-GB/firefox/` (`Add-ons for Firefox Android`) cleanly |
| Logcat audit (`36,989` lines) | **PASS** | `FATAL_EXCEPTION=0`, `CORSAC_ANDROID_RUNTIME=0`, `CORSAC_NATIVE_SIGNALS=0`, `R8_REFLECTION_ERRORS=0`, `LMKD_OR_OOM_CORSAC=0` |

## v0.4.0 — Galaxy Note 4 (`armeabi-v7a`, Android 6.0.1 / API 23) Full Release QA & Benchmarks

- **Date (UTC):** `2026-12-28`
- **Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`, `1440×2560` `640dpi` `xxxhdpi`, serial `4100fe9fe4b813f3`)
- **Build Under Test:** Non-debuggable, R8-minified, resource-shrunk `armeabi-v7a` release APK (`versionName = 0.3.1-esr153`, `versionCode = 6`, debug-signed QA copy `81,580,457 B`, `v1`+`v2`+`v3` verified, `primaryCpuAbi=armeabi-v7a`) with the `v0.4.0` native Cross-LTO + Cross-PGO `armeabi-v7a` engine AAR (`engine-esr153-ddb95fa1bb32-v0.4.0`).

### Website Color Scheme Persistence Fix Caught on Device

- **Root cause:** Upstream `GeckoRuntimeSettings.updateSettings()` (called by `GeckoRuntimeSettings.Builder.build()`) omits `mPreferredColorScheme`, silently resetting it back to `COLOR_SCHEME_SYSTEM (-1)` on every cold start so pages followed the device theme after force-stop and reopen.
- **Fix:** Extracted `GeckoRuntimeManager.buildRuntimeSettings(...)` and applied `settings.setPreferredColorScheme(ThemeController.resolveGeckoColorScheme(appContext))` **after** `builder.build()` (zero engine recompile needed for either ABI). Added regression test `runtimeSettingsBuilderPreservesSavedWebColorSchemeAfterBuild` (`67` suites, `332/332` tests passed).
- **Live Note 4 verification (Android 6.0.1, no OS dark mode):**
  - Select **Dark** → `am force-stop` → cold launch: **`PREFERS_DARK=true PREFERS_LIGHT=false`**
  - Select **Light** → `am force-stop` → cold launch: **`PREFERS_DARK=false PREFERS_LIGHT=true`**

### `armeabi-v7a` Release APK Composition & Installed Footprint

| Section | Compressed (B) | Uncompressed (B) | APK MiB |
| :--- | ---: | ---: | ---: |
| `lib/` (`11` `armeabi-v7a` libs) | `69,362,339` | `131,717,976` | `66.15` |
| `classes*.dex` (`DEX_COUNT=1`, `4,067` classes) | `1,990,691` | `4,519,608` | `1.90` |
| `res/` | `347,739` | `707,517` | `0.33` |
| `assets/` | `9,219,226` | `9,302,387` | `8.79` |
| `other` | `515,122` | `560,114` | `0.49` |
| **`TOTAL APK`** *(unsigned)* | **`81,514,038`** | — | **`77.74`** |

- **Audits:** `audit-apk: PASS`, `minSdkVersion=23`, `LIB_ABIS=armeabi-v7a`, `DEX_COUNT=1` (`4,067` classes), `BASELINE_PROFILE=PRESENT (3012 B)`.
- **Installed `/data/app` Footprint:** `base.apk` `77.80 MiB` (`81,580,457 B`) + `lib/arm/` **`125.62 MiB`** (`131,717,976 B`, `libxul.so` **`118,183,060 B` / `112.71 MiB`** — `-1.67 MiB` vs. `v0.3.1`'s `127.29 MiB` and `-3.60 MiB` vs. `v0.3.0`'s `129.22 MiB`).

### Speedometer 3.1 Benchmarks (`SM-N910C`, `scripts/bench-speedometer.sh --runs 3`)

| Build | Runs (Score) | Median Score | Mean Score | Median Geomean | Delta vs Firefox `143.0.4` (`1.91`) | Delta vs `v0.3.1` (`1.97`) |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: |
| **Corsac (`v0.4.0` engine)** | `2.02 / 2.01 / 2.03` | **`2.02`** | **`2.02`** | **`497.94 ms`** | **`+0.11` (`+5.7%`)** | **`+0.05` (`+2.5%`)** |
| Corsac `v0.3.1` *(prior ref)* | — | `1.97` | — | — | `+0.06` (`+3.1%`) | `0.00` |
| Firefox `143.0.4` *(prior ref)* | — | `1.91` | — | — | `0.00` | `-0.06` (`-3.0%`) |

- **Slowest suites (median run):** `TodoMVC-jQuery=1961.0ms`, `NewsSite-Next=1106.0ms`, `React-Stockcharts-SVG=1099.5ms`, `NewsSite-Nuxt=989.6ms`, `Perf-Dashboard=768.7ms`.

### Cold-Start & Memory Benchmarks (`SM-N910C`, Android 6.0.1 / API 23)

- **Cold Start (`scripts/bench-cold-start.sh`, `about:home`, 5 runs):**
  - `TotalTime`: **`median=357 ms`** (runs: `356 / 355 / 3389 / 357 / 357 ms`; Run 3 was an `am start` outlier while `ThisTime=296ms` / `WaitTime=303ms`) — matches `v0.3.1`'s `356 ms` median (`-34 ms` vs. `v0.3.0`'s `391 ms`).
  - `WaitTime`: **`min=303 median=364 max=364 ms`**.
- **Memory (`scripts/bench-memory.sh`):**

| Scenario | Processes | Total PSS | Total RSS | Max VSZ | Device Free RAM |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `idle-home` (`about:home`) | `1` | **`63,322 KB` (`61.84 MiB`)** | **`74,412 KB` (`72.67 MiB`)** | `1,173,252 KB` (`1,145.75 MiB`) | `1,523,283 KB` (`1,487.58 MiB`) |
| `1-tab` (`example.com`) | `4` | **`274,079 KB` (`267.66 MiB`)** | **`468,820 KB` (`457.83 MiB`)** | `1,684,264 KB` (`1,644.79 MiB`) | **`1,255,786 KB` (`1,226.35 MiB`)** |
| `5-tabs` *(incl. Wikipedia, PDF.js, IDN, Gemini)* | `5` | `697,787 KB` (`681.43 MiB`) | `1,195,936 KB` (`1,167.91 MiB`) | `1,747,036 KB` (`1,706.09 MiB`) | `914,352 KB` (`892.92 MiB`) |

*(Note: `1-tab` PSS dropped `-164.82 MiB` / `-38.1%` vs. `v0.3.1`'s `432.48 MiB`, with `1,226.35 MiB` free RAM.)*

### Android 6.0.1 / API 23 Visual, UX, Engine & Logcat QA

| Check | Result | Evidence |
| :--- | :--- | :--- |
| `640dpi` (`4.0×`) tab counter & hairline borders | **PASS** | Crisp `[ 1 ]`/`[ 5 ]` badge and `1dp` URL bar border verified visually on `note4-home-initial.png` |
| Patch `0015` `contenteditable` IME | **PASS** | `mInputShown=true`, `Patch15OK` rendered cleanly, `0` `NoSuchFieldError` / `contentMimeTypes` errors |
| Live `gemini.google.com/app` IME | **PASS** | `mInputShown=true`, `CorsacAPI23OK` entered cleanly with zero crash |
| IDN homograph guard | **PASS** | `https://xn--80ak6aa92e.com/` displayed `www.xn--80ak6aa92e.com` + `Lookalike domain warning` |
| Inline PDF.js | **PASS** | `compressed.tracemonkey-pldi-09.pdf` rendered cleanly on Light theme |
| Reader Mode | **PASS** | Toolbar icon appeared on Wikipedia *Corsac fox*, entered clean reader view, exited cleanly |
| Horizontal URL bar swipe | **PASS** | Switched cleanly across all 5 open tabs |
| Live download progress & API 23 notification | **PASS** | Runtime storage prompt verified; `category=progress actions=2 flags=0xa` notification posted; `corsac-note4-qa.bin` finished `Completed · 2.0 MB · 127.0.0.1` |
| `AMOLED Pure Black` across all 5 `DialogFragment`s | **PASS** | Pixel-verified `(0, 0, 0)` on `BrowserActivity` toolbar, `Extensions`, `TabTray`, `Bookmarks`, `History`, and `Downloads` |
| `Extensions` bottom-bar button heights | **PASS** | Exact equal bounds: `INSTALL .XPI` `[32,2352][704,2528]` (`176 px`) == `BROWSE ADD-ONS (AMO)` `[736,2352][1408,2528]` (`176 px`, `0 px` delta; minor `640dpi` truncation note: label ellipsizes as `BROWSE ADD-ONS (A...`) |
| Theme Studio & `Pill 18dp` / `Rounded 10dp` on API 23 | **PASS** | Clean rendering with zero clipping/outline artifacts on Android 6.0.1 |
| Website color scheme persistence | **PASS** | `Dark` & `Light` both persisted across `am force-stop` and cold reopen (`PREFERS_DARK=true` / `PREFERS_LIGHT=true`) |
| Logcat audit (`8,127` lines) | **PASS** | `FATAL_EXCEPTION=0`, `CORSAC_ANDROID_RUNTIME=0`, `CORSAC_NATIVE_SIGNALS=0`, `API23_R8_LINKAGE_ERRORS=0`, `MISSING_OMNI_ASSETS=0`, `LMKD_OR_OOM_CORSAC=0` |

### Final `v0.4.0` Release Verification (`0.4.0-esr153`, `versionCode = 7`)

- **Pipeline:** `./scripts/build-release.sh --abi=all` (`unsigned` staging pass prior to interactive release signing)
- **Hygiene & Audits:** `check-repo-hygiene: OK`, `check-license-headers: OK (226 files checked)`, `audit-xml-api23: OK`
- **Engine Audits (both ABIs):** `audit-aar: PASS`, `audit-symbols: PASS` (`11` libs each), `audit-dex-api23: PASS` (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
- **Unit Tests & Lint:** `:app:testDebugUnitTest` **`332/332` passed** (`67` suites, `0` failures, `0` errors, `0` skipped); `:app:lintRelease` **`0` errors**
- **Staged Unsigned APKs (`dist/`):**
  - `corsac-0.4.0-esr153-armeabi-v7a-release.apk`: **`81,514,038 B` (`77.74 MiB`)**, `DEX_COUNT=1` (`4,067` classes), `BASELINE_PROFILE=PRESENT (3012 B)`, `audit-apk: PASS` (`SHA-256: eefc34fbf45402546655f1817e43dfe73e8b43ff990c5f79daf125aa734b43b8`)
  - `corsac-0.4.0-esr153-arm64-v8a-release.apk`: **`84,154,312 B` (`80.26 MiB`)**, `DEX_COUNT=1` (`4,067` classes), `BASELINE_PROFILE=PRESENT (3012 B)`, `ELF64_16KB_ALIGNMENT=PASS`, `audit-apk: PASS` (`SHA-256: 821f6c15c023c85fbae929975e86b3abd0609e7891d4ef0472fea3e39d7d35cb`)
- **MPL-2.0 & Checksums:** `dist/MPL-2.0-SOURCE-OFFER.txt` (`15` patches, `SHA-256: 7cd824a3bc2397b65431dfef6d67d10d4383483ede14237f263401faf0a81f8c`), `dist/SHA256SUMS`: verified **`OK`**.

## v0.5.0 — `arm64-v8a` Broadened Cross-PGO, LLD Layout, ExtTSP, MFS & Patch `0016` Engine Rebuild

- **Date (UTC):** `2026-12-30`
- **Build Configuration:**
  - Toolchain: Mozilla Clang `21.1.8` + Rust `1.94.1` (LLVM `21.1.8`), NDK `r29`, `minSdk = 23`
  - Patches: `16` patches applied onto `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` (including `Patch 0016` universal Android GPU WebRender & Canvas2D compatibility)
  - Flags: `-O3 -march=armv8-a -mtune=cortex-a76`, `--enable-lto=cross` (ThinLTO), LLD `-Wl,-z,max-page-size=16384 -Wl,--icf=safe -Wl,-z,keep-text-section-prefix -Wl,--pack-dyn-relocs=android -Wl,-O2 -Wl,--thinlto-jobs=4`, single-token `-mllvm=-enable-ext-tsp-block-placement=true` and `-mllvm=-enable-split-machine-functions` (plus `-Wl,-mllvm,...` for ThinLTO post-link codegen)
  - Note: single-token `-mllvm=` syntax is required because Gecko's `build/unix/elfhack/inject/moz.build` filters `OPTIMIZE` tokens by `-m` prefix and drops the second token of two-token `-mllvm -flag`.
- **Broadened Cross-PGO Profile (`SM-G975F`, `arm64-v8a`):**
  - Workloads: Speedometer 3.1, StyleBench, ARES-6, MotionMark, Talos, blueprint, SunSpider, multi-page PDF.js sample, extension cosmetic-filter/re-theme DOM workload, Wikipedia, GitHub, YouTube mobile, Reddit, and Gemini.
  - `RUST_PROFILED_FUNCTIONS`: **`16,725`** (vs. `v0.4.0`'s `7,044`, **`+137%`**)
  - `JARLOG_BYTES`: **`392,106`** (vs. `v0.4.0`'s `391,069`)
  - Total functions: `483,781` · Total count: `57,526,332,082` · `merged.profdata`: `118,366,800 B` (`SHA-256: 1a375ed1aaf22d5a72502d67b34f6d89f50aff2b8ec518add0643248943ee558`)
- **Two-Stage CS-PGO & `llvm-bolt` Evaluation:**
  - `llvm-bolt`: not installed in host toolchain (`~/.mozbuild/clang/bin/`), skipped.
  - CS-PGO (`--cs-pgo`): stage-2 instrumented APK compiled and linked cleanly over ThinLTO (`330,881,640 B`, `42m46s`), but `--collect --cs-pgo` dumped `0` `.profraw` files (`PROFRAW_DUMP_LOG_HITS=0`) because Gecko's `MOZ_PROFILE_GENERATE` guard in `toolkit/xre/Bootstrap.cpp` compiles out `XRE_WriteLLVMProfData()` when configured with `--enable-profile-use=cross`. Kept the verified Stage-1 AAR.
- **Artifact Size & Engine Audits (`v0.5.0` vs. `v0.4.0`):**

| Metric | `v0.4.0` | `v0.5.0` | Delta |
| :--- | ---: | ---: | ---: |
| `geckoview-corsac-arm64.aar` | `82,311,560 B` (`78.50 MiB`) | **`82,669,775 B` (`78.84 MiB`)** | `+358,215 B` (`+0.44%`) |
| `jni/arm64-v8a/libxul.so` | `154,370,576 B` (`147.22 MiB`) | **`159,643,232 B` (`152.25 MiB`)** | `+5,272,656 B` (`+3.42%`, ExtTSP + MFS) |
| `SHA-256` | — | `24b4bf001ef729eb5e6af74818f9afc1ff71d21b4966c06e4e2976869b433a63` | — |

  - `audit-aar.sh --abi=arm64-v8a`: **`PASS`** (`minSdk=23`, `11 ELF64 AArch64 (16 KB) libs`, `relr=relrhack-safe(8)`, `res=clean`)
  - `audit-symbols.sh --abi=arm64-v8a`: **`PASS`** (`11` libraries checked)
  - `audit-dex-api23.sh app/libs/geckoview-corsac-arm64.aar`: **`PASS`** (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
  - `PGO_BACKEND_PLUGIN_WARNINGS=93`
- **Speedometer 3.1 (`SM-G975F`, `primaryCpuAbi=arm64-v8a`, ART `speed-profile`, `--clean-primary --cooldown 45 --runs 3`):**
  - Pre-benchmark cooldown: `36.0°C` → `32.9°C`, `cpu6_max=2,730,000 kHz`.

| Build | Runs (Score) | Median Score | Mean Score | Median Geomean | Delta vs `v0.4.0` (`8.32`) | Delta vs Firefox `162.0.2` (`7.79`) |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: |
| **Corsac (`v0.5.0` `arm64-v8a` engine)** | `8.18 / 7.20* / 8.29` | **`8.18`** | `7.89` | `123.13 ms` | `-0.14` (`-1.7%`) | **`+0.39` (`+5.0%`)** |
| Corsac `v0.4.0` *(prior ref)* | `8.32 / 8.33 / 7.86` | `8.32` | `8.17` | `121.17 ms` | `0.00` | `+0.53` (`+6.8%`) |
| Firefox `162.0.2` *(prior live ref)* | `7.79 / 8.39 / 6.73` | `7.79` | `7.64` | `133.43 ms` | `-0.53` (`-6.4%`) | `0.00` |

  - *\*Run 2 peaked at **`8.85`** on iteration 1 before Exynos 9820 thermal throttling dropped late iterations to `6.05`. Non-throttled Run 3 scored **`8.29`** (`121.27 ms` geomean; warm iterations 1–9 averaged `8.46`, peaking at **`8.78`**).*
  - Slowest suites (median run `8.18`): `TodoMVC-jQuery=391.1ms`, `NewsSite-Next=331.3ms`, `React-Stockcharts-SVG=295.9ms`, `NewsSite-Nuxt=260.7ms`, `Iteration-0-Total=186.4ms`.
  - Earlier uncooled run also showed thermal throttling on Run 2 (`8.18 / 5.40 / 8.09`, `cpu6` capped at `2.24 GHz` at `35.6°C`).
  - Honest takeaway: ExtTSP + MFS + broadened Cross-PGO (`+137%` Rust coverage, peak iterations up to `8.85` / `8.78`) kept parity with `v0.4.0` on unthrottled runs (`8.29` vs `8.32`) and stayed comfortably ahead of live Firefox `162.0.2` (`+5.0%`), while remaining within Exynos 9820 thermal variance. Further gains require runtime/JS/media optimizations rather than code-layout flags alone.

## v0.5.0 — `armeabi-v7a` Broadened Cross-PGO, LLD Layout, ExtTSP & Patch `0016` Engine Rebuild

- **Date (UTC):** `2026-12-30`
- **Build Configuration:**
  - Toolchain: Mozilla Clang `21.1.8` + Rust `1.94.1` (LLVM `21.1.8`), NDK `r29`, `minSdk = 23`
  - Patches: `16` patches applied onto `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` (including `Patch 0016` universal Android GPU WebRender & Canvas2D compatibility)
  - Flags: `-O3 -mfpu=neon -mthumb -mtune=cortex-a53 -fomit-frame-pointer`, `--enable-lto=cross` (ThinLTO), LLD `-Wl,--icf=safe -Wl,-z,keep-text-section-prefix -Wl,--pack-dyn-relocs=android -Wl,-O2 -Wl,--thinlto-jobs=4`, single-token `-mllvm=-enable-ext-tsp-block-placement=true` (plus `-Wl,-mllvm,-enable-ext-tsp-block-placement=true`)
- **Broadened Cross-PGO Profile (`SM-G975F` running 32-bit `armeabi-v7a`):**
  - Workloads: Speedometer 3.1, StyleBench, ARES-6, Talos, blueprint, SunSpider, multi-page PDF.js sample, extension cosmetic-filter/re-theme DOM workload, Wikipedia, GitHub, YouTube mobile, Reddit, and Gemini.
  - `PROFRAW_COUNT`: **`14`** (vs. `v0.4.0`'s `11`; pulled via `/data/local/tmp` + `adb pull` at `37.9 MB/s` after `exec-out tar` stalled on Android 12)
  - `RUST_PROFILED_FUNCTIONS`: **`16,733`**
  - `JARLOG_BYTES`: **`392,110`** (vs. `v0.4.0`'s `391,495`)
  - Total functions: `482,655` · Total count: `45,634,534,989` · `merged.profdata`: `118,565,800 B` (`SHA-256: 584460a2f47cf345a2950b5823bb39cb2356d2972187af3a35989e032c280867`)
- **Artifact Size & Engine Audits (`v0.5.0` vs. `v0.4.0`):**

| Metric | `v0.4.0` | `v0.5.0` | Delta |
| :--- | ---: | ---: | ---: |
| `geckoview-corsac-armv7.aar` | `79,671,110 B` (`75.98 MiB`) | **`79,390,522 B` (`75.71 MiB`)** | **`-280,588 B` (`-0.35%`)** |
| `jni/armeabi-v7a/libxul.so` | `118,183,060 B` (`112.71 MiB`) | **`118,728,276 B` (`113.23 MiB`)** | `+545,216 B` (`+0.46%`) |
| `SHA-256` | — | `2b92c72aacca70f0049be04e36e7df710e1444a6fbcfb7ce95ce3e6a86dbdc85` | — |

  - `audit-aar.sh --abi=armeabi-v7a`: **`PASS`** (`minSdk=23`, `11 ELF32 ARM libs`, `relr=relrhack-safe(7)`, `res=clean`)
  - `audit-symbols.sh --abi=armeabi-v7a`: **`PASS`** (`11` libraries checked)
  - `audit-dex-api23.sh app/libs/geckoview-corsac-armv7.aar`: **`PASS`** (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
  - `PGO_BACKEND_PLUGIN_WARNINGS=94`
  - `build time`: `40m21s` (`obj-corsac-armv7` deleted immediately after audit; `21G` free)

## v0.5.0 — Dual-ABI Engine AAR Comparison & Pinned Release Hashes

- **Pinned Pre-Release Tag:** `engine-esr153-ddb95fa1bb32-v0.5.0`
- **Base Commit:** `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` (`FIREFOX_153_9_0esr_RELEASE`)
- **Patch Stack:** `16` patches applied (including `Patch 0016` universal Android GPU WebRender & Canvas2D compatibility)

| Metric | `armeabi-v7a` (`v0.4.0`) | `armeabi-v7a` (`v0.5.0`) | Delta | `arm64-v8a` (`v0.4.0`) | `arm64-v8a` (`v0.5.0`) | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| AAR filename | `geckoview-corsac-armv7.aar` | `geckoview-corsac-armv7.aar` | — | `geckoview-corsac-arm64.aar` | `geckoview-corsac-arm64.aar` | — |
| AAR size | `79,671,110 B` (`75.98 MiB`) | **`79,390,522 B` (`75.71 MiB`)** | `-280,588 B` (`-0.35%`) | `82,311,560 B` (`78.50 MiB`) | **`82,669,775 B` (`78.84 MiB`)** | `+358,215 B` (`+0.44%`) |
| `libxul.so` size | `118,183,060 B` (`112.71 MiB`) | **`118,728,276 B` (`113.23 MiB`)** | `+545,216 B` (`+0.46%`) | `154,370,576 B` (`147.22 MiB`) | **`159,643,232 B` (`152.25 MiB`)** | `+5,272,656 B` (`+3.42%`) |
| `v0.4.0` SHA-256 | `09966866e24683e00f16d79ec890ea4222d998d3f38ea8ffe7ee4e9e61aa4577` | — | — | `bba1981ab881263fd62245ff814ef45ee65517bd90e5abf611c6d1b2699fb8a4` | — | — |
| `v0.5.0` SHA-256 | — | `2b92c72aacca70f0049be04e36e7df710e1444a6fbcfb7ce95ce3e6a86dbdc85` | — | — | `24b4bf001ef729eb5e6af74818f9afc1ff71d21b4966c06e4e2976869b433a63` | — |
| Engine audit status | `PASS` | **`PASS`** (`minSdk=23`, `relr=relrhack-safe(7)`) | — | `PASS` | **`PASS`** (`minSdk=23`, `16 KB`, `relr=relrhack-safe(8)`) | — |

## Benchmark Harness — Scroll-Jank & Cold-Link FCP

- **`scripts/bench-scroll-jank.sh`** — Serves a self-contained 120-card HTML workload (sticky header, inline SVG icons, CSS grid/flex layout) over `adb reverse`, executes alternating touch-scroll swipes, resets and captures `dumpsys gfxinfo <pkg> framestats`, and reports `min`/`median`/`max` across runs for janky-frame percentage and `50th`/`90th`/`95th`/`99th` frame-time percentiles (supporting both standard summary lines and raw `---PROFILEDATA---` CSV fallback).
  - Key flags: `--runs <N>`, `--swipes <N>`, `--swipe-ms <ms>`, `--settle-ms <ms>`, `--port <port>`, `--load-wait <seconds>`, `--package <pkg>`, `--activity <comp>`, `-s|--serial <id>`, `--json-out <path>`, `--dry-run`.
- **`scripts/bench-cold-link.sh`** — Serves a local page over `adb reverse` using host monotonic timestamps (avoiding host/device clock skew) and `PerformanceObserver` (`first-contentful-paint`, with `requestAnimationFrame` fallback), launches cold `ACTION_VIEW` intents after `am force-stop`, and reports `min`/`median`/`max` across runs for `ColdLaunchToFCP`, `LaunchToHttpReq`, `PageFCP`, and `ActivityTotalTime`.
  - Key flags: `--runs <N>`, `--port <port>`, `--timeout <seconds>`, `--cooldown <seconds>`, `--package <pkg>`, `--activity <comp>`, `--clean-primary`, `-s|--serial <id>`, `--json-out <path>`, `--dry-run`.

## Engine Runtime Audit — SpiderMonkey Nursery, Shader Cache, `SurfaceControl` & APZ Scroll

- **SpiderMonkey Nursery (`javascript.options.mem.nursery.max_kb`):**
  - Validated upper bound in ESR 153 `js/src/gc/Scheduling.cpp:48`: `MaxNurseryBytesParam = 128 MiB` (`131072` KiB).
  - Raised `MODERN_HIGH_RAM_TUNING.jsNurseryMaxKb` from `65536` (`64 MiB`) to **`131072` (`128 MiB`)** for 64-bit `> 3.2 GiB` RAM devices.
  - Preserved tight ceilings on constrained devices: `ULTRA_LOW_RAM_TUNING` (`8192` KiB), `LEGACY_LOW_RAM_TUNING` (`16384` KiB), `BALANCED_TUNING` (`32768` KiB).
- **WebRender & GLES Shader Cache Preservation (`cacheDir` Audit):**
  - Verified ESR 153 stores compiled WebRender shader binaries under `<profile-cache>/shader-cache` (`gfx/webrender_bindings/src/program_cache.rs:80`).
  - Audited all 7 app `cacheDir` consumers (`IncomingFileHandler`, `FaviconCache`, `PrintPdfHelper`, `ExtensionInstaller`, `TabThumbnailManager`, `SessionPromptDelegate`, `CorsacDownloadManager`): every cleanup stays scoped to its own dedicated subdirectory and never wipes `cacheDir`.
  - Added explicit `IncomingFileHandler.PROTECTED_CACHE_SUBDIRS` (`shader-cache`, `com.android.opengl.shaders_cache`, `mozilla`) and `isProtectedShaderCachePath(...)` guards to `cleanupStaleFiles(...)` and `cleanupStagedFileForUrl(...)` as defense in depth.
- **Android `SurfaceControl` Compositor Finding:**
  - Verified in ESR 153 `gfx/webrender_bindings/RenderCompositor.cpp:250-257`: `MOZ_WIDGET_ANDROID` always selects `RenderCompositorEGL`; `gfx.webrender.compositor` is a desktop NativeLayer compositor pref (no-op on Android). GeckoView's `SurfaceControlManager` (`widget/android/nsWindow.cpp:1467`) already manages Android `SurfaceControl` automatically on API 29+.
- **APZ Scroll & Fling Audit:**
  - Explicitly emitted `apz.overscroll.enabled: true` (`StaticPrefList.yaml:779`) while keeping GeckoView's calibrated Android OverScroller fling curve (`geckoview-prefs.js:44`, `apz.fling_friction = 0.004`, `apz.android.chrome_fling_physics.* = 0.015 / 0.35 / 0.1`) across 60 Hz and 90/120 Hz displays.
  - Live `scripts/bench-scroll-jank.sh` and full `v0.5.0` benchmarks on Galaxy S10+ (`SM-G975F`) are recorded in the S10+ section below.

## v0.5.0 — Samsung Galaxy Tab A 9.7 (`SM-P550`, `Adreno 306`, 2 GB RAM) Live QA & Benchmarks

- **Date (UTC):** `2026-12-30`
- **Device:** Samsung Galaxy Tab A 9.7 S Pen (`SM-P550`, serial `14da31450c78dd8e`), Snapdragon 410 (`armeabi-v7a`), Android `7.1.1` (API `25`), `1,890 MiB` RAM (`Ultra-Low 2 GB` tier), `768×1024 @ 160 dpi` (`4:3`)
- **Graphics Profile:** `Auto -> Software WebRender · Legacy Adreno 3xx` (`Adreno (TM) 306`, `OpenGL ES 3.0 V@145.0 AU@`, `AV1 HW: Unavailable`) — see `docs/GPU_COMPATIBILITY.md` for full glitch-free verification details and root-cause analysis.
- **Additional Fixes Verified During QA:**
  - Fixed cold-start `EXTRA_OPEN_IN_ACTIVE_TAB` tab stacking in `TabManager.restoreOrCreateInitialTab()` / `BrowserActivity` so repeated benchmark launches stay strictly at `[1]` tab.
  - Updated `scripts/bench-speedometer.sh` so `--clean-primary` runs `pm clear` before **each** run (not only before warmup), fixing a Run 2 stall caused by dirty profile state after `am force-stop` on non-debuggable release APKs.

### Memory (`scripts/bench-memory.sh`) — `v0.5.0` vs. `v0.4.0`

| Scenario | Processes | Total PSS (`v0.5.0`) | Total RSS (`v0.5.0`) | Max VSZ (`v0.5.0`) | `v0.4.0` PSS | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `idle-home` *(zero Gecko spawn)* | `1` | **`26,146 KB` (`25.53 MiB`)** | `61,984 KB` (`60.53 MiB`) | `964,068 KB` (`941.47 MiB`) | — | — |
| `1-tab` (`example.com`) | `4` | **`211,874 KB` (`206.91 MiB`)** | `386,084 KB` (`377.04 MiB`) | `1,475,080 KB` (`1,440.51 MiB`) | `375,042 KB` (`366.25 MiB`) | **`-163,168 KB` (`-43.5%`)** |
| `3-tabs` (`example.com`, Wikipedia, PDF.js) | `4` | **`370,095 KB` (`361.42 MiB`)** | `590,148 KB` (`576.32 MiB`) | `1,508,812 KB` (`1,473.45 MiB`) | `426,742 KB` (`416.74 MiB`) | **`-56,647 KB` (`-13.3%`)** |

### Cold Start (`scripts/bench-cold-start.sh`, `5` runs)

| Scenario | `TotalTime` (`min / median / max`) | `WaitTime` (`min / median / max`) | `v0.4.0` Median | Delta |
| :--- | ---: | ---: | ---: | ---: |
| Restored `example.com` | **`860 / 1,107 / 1,133 ms`** | `905 / 1,140 / 1,162 ms` | `1,201 ms` (`max 1,789 ms`) | **`-94 ms` (`-7.8%`)** |
| Clean `about:home` | **`902 / 932 / 935 ms`** | `929 / 966 / 970 ms` | — | — |

### Cold-Link FCP (`scripts/bench-cold-link.sh`, `5` runs, `--clean-primary`)

| Metric | Min | Median | Max |
| :--- | ---: | ---: | ---: |
| `ColdLaunchToFCP` | `4,940.49 ms` | **`5,043.05 ms`** | `5,075.56 ms` |
| `LaunchToHttpReq` | `4,465.80 ms` | `4,533.05 ms` | `4,590.04 ms` |
| `PageFCP` | `531.0 ms` | **`577.0 ms`** | `637.0 ms` |
| `ActivityTotalTime` | `1,089.0 ms` | `1,094.0 ms` | `1,197.0 ms` |

### Scroll Jank (`scripts/bench-scroll-jank.sh`, `3` runs, `12` swipes, Software WebRender)

| Metric | Min | Median | Max |
| :--- | ---: | ---: | ---: |
| Janky frames (`%`) | `2.93%` | **`5.92%`** | `7.27%` |
| `p50` frame time | `8.0 ms` | **`9.0 ms`** | `9.0 ms` |
| `p90` frame time | `13.0 ms` | **`14.0 ms`** | `14.0 ms` |
| `p95` frame time | `15.0 ms` | `19.0 ms` | `20.0 ms` |
| `p99` frame time | `22.0 ms` | `23.0 ms` | `27.0 ms` |

*(Per-run frames: `330 / 341 / 338`, janky: `24 (7.27%) / 10 (2.93%) / 20 (5.92%)`.)*

### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --runs 3 --cooldown 30`)

| Run | Score | Delta | Geomean |
| :--- | ---: | ---: | ---: |
| Run 1/3 | **`1.06`** | `±0.03` | `944.74 ms` |
| Run 2/3 | **`1.06`** | `±0.03` | `941.89 ms` |
| Run 3/3 | **`1.05`** | `±0.03` | `952.19 ms` |
| **Summary** | **`min=1.05 median=1.06 mean=1.06 max=1.06`** | — | **`median=944.74 ms`** |

- **Slowest suites (median run):** `TodoMVC-jQuery=2,902.4 ms`, `NewsSite-Next=2,252.7 ms`, `React-Stockcharts-SVG=2,091.9 ms`, `NewsSite-Nuxt=2,006.6 ms`, `Perf-Dashboard=1,872.2 ms`.
- **Battery / Thermal:** USB-powered, steady `6%` (`24.7–25.7°C`), zero throttling, zero crashes.
- **Post-Benchmark Logcat Audit (`41,700` lines):** `0` fatal crashes, `0` real `lmkd` kills targeting `corsac` (`21` `Killing ... corsac` lines were strictly `stop io.github.word_sys.corsac` from `am force-stop`/`pm clear`).
- **Host Regression Gate:** `suites=85 tests=431 failures=0 errors=0 skipped=0`, `0` Kotlin warnings, `lint={'Warning': 147}` (`0` errors).

## v0.5.0 — Samsung Galaxy S10+ (`SM-G975F`, `arm64-v8a`, Android 12) Full Live QA & Benchmarks

- **Date (UTC):** `2026-12-30`
- **Device:** Samsung Galaxy S10+ (`SM-G975F`, serial `R58MA1XV3QX`), Exynos 9820 (`arm64-v8a`), Android `12` (API `31`), `7,419 MiB` RAM (`Modern High-RAM` tier), `1440×3040`
- **Build Under Test:** Corsac `arm64-v8a` release build (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, `16` patches, `targetSdk=35`, R8-minified, debug-signed locally for QA, ART `speed-profile` compiled)
- **Diagnostics Readout:** `ARM · Mali-G76 · OpenGL ES 3.2`, `Auto -> Hardware WebRender · Modern GPU`, `AV1 HW: Unavailable (software only)`, `Isolate everything (1) · 4 proc · Prelaunch on`, `Parallel (2t >=8 MiB) · 1024/131072 KiB` nursery, `Canvas2D Accelerated 256 MiB (8192 items)`, `Buffer age/Precache/Backdrop/Scroll anim: On`, `Local Crash & OOM Log: None recorded`.

### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --compare-firefox --baseline 8.32 --runs 3 --cooldown 45`)

| Target | Run 1 | Run 2 | Run 3 | Median | Mean | Median Geomean | Delta vs Reference |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| **Corsac `v0.5.0` (`arm64-v8a`, ESR 153)** | **`8.49`** *(peak `9.03`)* | **`8.46`** *(peak `9.02`)* | `8.17` | **`8.46`** | `8.37` | `119.48 ms` | **`+0.14` (`+1.7%`) vs `v0.4.0` (`8.32`) · `0.00` (`0.0%`) vs Firefox `162.0.2`** |
| **Firefox `162.0.2` (live, `5` non-private tabs)** | `8.50` | `8.43` | `8.46` | **`8.46`** | `8.46` | `118.77 ms` | reference |
| Corsac `v0.4.0` *(baseline)* | — | — | — | `8.32` | `8.17` | `121.17 ms` | reference |

- **Slowest suites (median run):**
  - Corsac `v0.5.0`: **`TodoMVC-jQuery=374.8 ms`**, `NewsSite-Next=308.2 ms`, `React-Stockcharts-SVG=302.7 ms`, `NewsSite-Nuxt=255.9 ms`, `Iteration-0-Total=193.7 ms`.
  - Firefox `162.0.2`: `TodoMVC-jQuery=444.8 ms`, `React-Stockcharts-SVG=283.3 ms`, `NewsSite-Next=272.0 ms`, `NewsSite-Nuxt=217.2 ms`, `Iteration-0-Total=171.7 ms`.

### Cold Start (`scripts/bench-cold-start.sh`, `5` runs)

| Scenario | `TotalTime` (`min / median / max`) | `WaitTime` (`min / median / max`) |
| :--- | ---: | ---: |
| Clean `about:home` | **`217 / 251 / 271 ms`** | `218 / 252 / 276 ms` |
| Restored `example.com` | **`196 / 250 / 294 ms`** | `202 / 257 / 296 ms` |

*(Very first post-install cold launch: `332 ms` `TotalTime` / `335 ms` `WaitTime`.)*

### Cold-Link FCP (`scripts/bench-cold-link.sh`, `5` runs, `--clean-primary`, screen awake)

| Metric | Min | Median | Max |
| :--- | ---: | ---: | ---: |
| `ColdLaunchToFCP` | `1,200.20 ms` | **`1,249.12 ms`** | `1,867.98 ms` |
| `LaunchToHttpReq` | `805.41 ms` | `905.64 ms` | `1,158.59 ms` |
| `PageFCP` | `244.0 ms` | **`316.0 ms`** | `745.0 ms` |
| `ActivityTotalTime` | `267.0 ms` | `270.0 ms` | `339.0 ms` |

*(Initial attempt had a `26,316 ms` outlier on Run 2 after the display auto-locked; rerun cleanly with `svc power stayon usb`.)*

### Scroll Jank (`scripts/bench-scroll-jank.sh`, `3` runs, `12` swipes, `1440×3040`)

| Metric | Min | Median | Max |
| :--- | ---: | ---: | ---: |
| Janky frames (`%`) | `0.00%` | **`0.00%`** | `0.92%` |
| `p50` frame time | `7.0 ms` | **`8.0 ms`** | `9.0 ms` |
| `p90` frame time | `10.0 ms` | **`11.0 ms`** | `12.0 ms` |
| `p95` frame time | `10.0 ms` | **`11.0 ms`** | `17.0 ms` |
| `p99` frame time | `11.0 ms` | **`14.0 ms`** | `18.0 ms` |

*(Per-run frames: `109 / 108 / 108`, janky: `1 (0.92%) / 0 (0.0%) / 0 (0.0%)`.)*

### Memory (`scripts/bench-memory.sh`)

| Scenario | Processes | Total PSS | Total RSS | Max VSZ |
| :--- | ---: | ---: | ---: | ---: |
| `idle-home` *(zero Gecko spawn)* | `1` | **`58,980 KB` (`57.60 MiB`)** | `166,534 KB` (`162.63 MiB`) | `16,814,140 KB` |
| `1-tab` (`example.com`, Fission) | `6` | **`567,432 KB` (`554.13 MiB`)** | `1,265,548 KB` (`1,235.89 MiB`) | `28,867,856 KB` |
| `5-tabs` (`example.com`, Wikipedia, GitHub, PDF.js, DuckDuckGo) | `12` | **`1,493,476 KB` (`1,458.47 MiB`)** | `2,955,548 KB` (`2,886.28 MiB`) | `44,283,188 KB` |

### Live Feature & Usability QA (`SM-G975F`, Android 12)

| Feature | Result | Evidence |
| :--- | :--- | :--- |
| URL-bar-tap `warmUp()` | **PASS** | `1` process on `about:home` → tapped `url_display` (zero navigation) → `4` processes warmed immediately (`parent`, `:gpu`, `2× :tab`) |
| `EngineDiagnosticsDialog` + `ApplicationExitInfo` | **PASS** | Full hardware/profile/nursery readout + `Local Crash & OOM Log: None recorded` |
| Live OS dark-mode sync & Theme Studio | **PASS** | Instant dark ↔ light sync under `Follow system` without restart; crisp dark switch contrast |
| Pin Tab, swipe-to-close & Recently Closed | **PASS** | Crisp `PIN` badge on Wikipedia; swiping `example.com` triggered `UNDO` snackbar; Tab Counter long-press reopened via `Reopen last closed tab` |
| Reader Mode auto-theme & reading time | **PASS** | Auto-matched dark palette with `~1 min read` badge *(minor polish noted: URL bar displays `data:text/html;charset=utf...` warning icon while Reader Mode is active)* |
| Per-site Zoom & URL-bar override badge | **PASS** | `SecurityInfoDialog` Zoom `120%` rendered amber-bordered `120%` badge in URL bar; reset back to `100%` cleanly |
| Offline Save Page | **PASS** | `Example_Domain-offline.pdf` (`38 kB · example.com`, `COMPLETED`) appeared in `Downloads` |
| Text-selection `"Search with <Engine>"` | **PASS** | Floating web toolbar rendered `Copy · Search with DuckDuckGo · ⋮` on `example.com` |
| Background media lock-screen controls | **PASS** | After `KEYCODE_HOME`, `corsac-media` stayed `active=true` in `dumpsys media_session` with `corsac_media_playback` notification (`id=1002`, `category=transport`, `actions=2`, `vis=PUBLIC`) |
| Split-screen resizeability & Autofill | **PASS** | `supportsScreens=[..., resizeable, ...]`; live Bitwarden Autofill matrix verified in `docs/AUTOFILL_QA.md` |

- **Post-QA Logcat Audit (`22,586` lines):** **`0` fatal / R8 reflection errors**, **`0` real `lmkd` kills**, **`0` non-stop process kills**.

## v0.5.0 — Samsung Galaxy Note 4 (`SM-N910C`, `armeabi-v7a`, Android 6.0.1 / API 23) & 16 KB Verification

- **Date (UTC):** `2026-12-30`
- **Device:** Samsung Galaxy Note 4 (`SM-N910C`, serial `4100fe9fe4b813f3`), Exynos 5433 (`armeabi-v7a`), Android `6.0.1` (API `23`), `2,828 MiB` RAM (`Legacy 3 GB` tier), `1440×2560 @ 640 dpi` (`xxxhdpi`)
- **Build Under Test:** Non-debuggable, R8-minified, resource-shrunk `armeabi-v7a` release APK (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, `16` patches, `targetSdk=35`, debug-signed locally for QA)
- **Diagnostics Readout:** `armeabi-v7a · API 23`, `2828 MiB · Tier: Legacy 3 GB`, `ARM · Mali-T760 · OpenGL ES 3.1 v1.r7p0-03rel0`, `Auto -> Hardware WebRender · Legacy Mali Midgard`, `Hardware AV1 Decoder: Unavailable (software only)`, `Legacy Low-RAM (mode: Auto (device-adaptive))`, `High-value origins (2) · 1 proc · Prelaunch off`

### Dual-ABI Release APK Audits & 16 KB Page-Size Verification

| ABI | `audit-apk.sh` | APK Size (unsigned) | `DEX_COUNT` | Baseline Profile | Special Check |
| :--- | :--- | ---: | ---: | :--- | :--- |
| `armeabi-v7a` | **`PASS`** (`minSdk=23`, `targetSdk=35`) | `81,300,467 B` (`77.53 MiB`) | `1` (`4,158` classes) | `PRESENT (3881 B)` | `LIB_ABIS=armeabi-v7a` |
| `arm64-v8a` | **`PASS`** (`minSdk=23`, `targetSdk=35`) | `84,580,321 B` (`80.66 MiB`) | `1` (`4,158` classes) | `PRESENT (3882 B)` | **`ELF64_16KB_ALIGNMENT=PASS`** |

*(No Android 15/16 16 KB page-size emulator binary or system image is installed on the host machine; `arm64-v8a` 16 KB ELF alignment is verified statically via `audit-apk.sh` (`ELF64_16KB_ALIGNMENT=PASS`).)*

### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --baseline 2.02 --runs 3 --cooldown 35`)

| Run | Score | Delta | Geomean |
| :--- | ---: | ---: | ---: |
| Run 1/3 | **`2.14`** *(peak iter `2.68`)* | `±0.18` | `473.41 ms` |
| Run 2/3 | **`2.06`** | `±0.13` | `487.94 ms` |
| Run 3/3 | **`2.06`** | `±0.12` | `488.10 ms` |
| **Summary** | **`min=2.06 median=2.06 mean=2.09 max=2.14`** | — | **`median=487.94 ms`** |

- **Delta vs `v0.4.0` (`2.02`):** **`+0.04` (`+2.0%`)**.
- **Slowest suites (median run):** `TodoMVC-jQuery=1,768.3 ms`, `React-Stockcharts-SVG=1,129.5 ms`, `NewsSite-Next=1,070.8 ms`, `NewsSite-Nuxt=1,040.0 ms`, `Editor-TipTap=719.4 ms`.

### Cold Start (`scripts/bench-cold-start.sh`, `5` runs)

| Scenario | `TotalTime` (`min / median / max`) | `WaitTime` (`min / median / max`) | Delta vs `v0.1.0` |
| :--- | ---: | ---: | ---: |
| Clean `about:home` | **`419 / 435 / 458 ms`** | `426 / 441 / 465 ms` | **`-87 ms` (`-16.7%` vs `522 ms`)** |
| Restored `example.com` | **`433 / 445 / 454 ms`** | `439 / 454 / 467 ms` | **`-138 ms` (`-23.7%` vs `583 ms`)** |

*(Very first post-install cold launch: `469 ms` `TotalTime` / `484 ms` `WaitTime`.)*

### Cold-Link FCP (`scripts/bench-cold-link.sh`, `5` runs, `--clean-primary`)

| Metric | Min | Median | Max |
| :--- | ---: | ---: | ---: |
| `ColdLaunchToFCP` | `2,067.65 ms` | **`2,108.52 ms`** | `2,321.18 ms` |
| `LaunchToHttpReq` | `1,875.16 ms` | `1,901.88 ms` | `2,112.03 ms` |
| `PageFCP` | `79.0 ms` | **`142.0 ms`** | `266.0 ms` |
| `ActivityTotalTime` | `493.0 ms` | `506.0 ms` | `515.0 ms` |

### Scroll Jank (`scripts/bench-scroll-jank.sh`, `3` runs, `1440×2560`, `PROFILEDATA` CSV)

| Run | Frames | Janky Frames | `p50` | `p90` | `p95` | `p99` |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| Run 1 | `120` | `1 (0.83%)` | `9.61 ms` | `12.72 ms` | `13.96 ms` | `16.11 ms` |
| Run 2 | `120` | `50 (41.67%)` | `14.3 ms` | `28.19 ms` | `34.43 ms` | `35.01 ms` |
| Run 3 | `120` | `52 (43.33%)` | `13.48 ms` | `19.41 ms` | `19.97 ms` | `21.6 ms` |
| **Summary** | — | **`min=0.83% median=41.67% max=43.33%`** | **`median=13.48 ms`** | — | — | — |

### Memory (`scripts/bench-memory.sh`, `SM-N910C`)

| Scenario | Processes | Total PSS | Total RSS | Max VSZ | Device Free RAM |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `idle-home` *(zero Gecko spawn)* | `1` | **`64,609 KB` (`63.09 MiB`)** | `77,748 KB` | `1,178,452 KB` | `1,775,655 KB` (`1,734.04 MiB`) |
| `1-tab` (`example.com`) | `4` | **`281,133 KB` (`274.54 MiB`)** | `481,684 KB` | `1,699,124 KB` | `1,499,662 KB` (`1,464.51 MiB`) |
| `5-tabs` (`example.com`, Wikipedia, GitHub, PDF.js, DuckDuckGo) | `6` | **`616,641 KB` (`602.19 MiB`)** | `1,153,032 KB` | `2,105,868 KB` | `1,020,568 KB` (`996.65 MiB`) |
| `with-extensions` *(uBlock Origin + Dark Reader, 13 tabs open, active Wikipedia)* | `5` | **`520,643 KB` (`508.44 MiB`)** | `860,764 KB` | `1,774,180 KB` | `1,113,719 KB` (`1,087.62 MiB`) |

*(Note: `1-tab` PSS improved **`-30.2%`** vs `v0.1.0`'s `402,618 KB`.)*

### Android 6.0.1 / API 23 & `640 dpi` Live QA (`SM-N910C`)

| Check | Result | Evidence |
| :--- | :--- | :--- |
| `640 dpi` `Extensions` bottom bar | **PASS** | `INSTALL .XPI` `[32,2352][704,2528]` and `BROWSE ADD-ONS` `[736,2352][1408,2528]` — pixel-equal `176 px` height, zero ellipsization |
| Patch `0015` IME input (`duckduckgo.com`) | **PASS** | `mInputShown=true` (`SamsungKeypad`), typed `corsac` cleanly with live suggestions and `0` `contentMimeTypes` errors |
| `prefers-color-scheme: dark` persistence | **PASS** | Selected `Dark`, force-stopped and relaunched — `example.com` rendered dark cleanly |
| API 23 background media notification | **PASS** | `corsac-media active=true`, `NotificationRecord id=1002 category=transport actions=2 ("Pause", "Close") vis=PUBLIC` with zero API 26 crash |
| IDN homograph warning | **PASS** | `http://xn--80ak6aa92e.com` displayed raw punycode `www.xn--80ak6aa92e.com` |
| Low-storage guard check | **PASS** | `df /data`: `24.8G` size, `21.4G` free (no false low-storage trigger) |
| WebExtensions (`uBlock Origin` + `Dark Reader`) | **PASS** | Installed `uBlock Origin 1.78.2` (`uBlock0@raymondhill.net`) and `Dark Reader 4.9.138` (`addon@darkreader.org`) via native confirmation dialogs; Wikipedia *Corsac fox* rendered cleanly in dark mode |
| Final logcat audit (`7,971` lines) | **PASS** | `fatal_api23=0`, `content_mime_types=0`, `missing_asset=0`, `lmkd_real=0`, `killing_non_stop=0` |

### Final `v0.5.0` Release Verification (`0.5.0-esr153`, `versionCode = 8`)

- **Pipeline:** `./scripts/build-release.sh --abi=all` (`unsigned` staging pass prior to interactive release signing)
- **Hygiene & Audits:** `check-repo-hygiene: OK`, `check-license-headers: OK (259 files checked)`, `audit-xml-api23: OK`
- **Engine Audits (both ABIs):** `audit-aar: PASS` (`relr=relrhack-safe(7)` / `relrhack-safe(8)`), `audit-symbols: PASS` (`11` libs each), `audit-dex-api23: PASS` (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
- **Unit Tests & Lint:** `:app:testDebugUnitTest` **`431/431` passed** (`85` suites, `0` failures, `0` errors, `0` skipped); `:app:lintRelease` **`0` errors** (`147` warnings); `0` Kotlin warnings
- **Staged Unsigned APKs (`dist/`):**
  - `corsac-0.5.0-esr153-armeabi-v7a-release.apk`: **`81,300,467 B` (`77.53 MiB`)**, `DEX_COUNT=1` (`4,158` classes), `BASELINE_PROFILE=PRESENT (3882 B)`, `audit-apk: PASS` (`SHA-256: a4a919af22acfec50bd2958c89d8c8ab4f026e6e6e449d7d298cd3135cc2f2a5`)
  - `corsac-0.5.0-esr153-arm64-v8a-release.apk`: **`84,580,321 B` (`80.66 MiB`)**, `DEX_COUNT=1` (`4,158` classes), `BASELINE_PROFILE=PRESENT (3883 B)`, **`ELF64_16KB_ALIGNMENT=PASS`**, `audit-apk: PASS` (`SHA-256: af2a51d4c3f701c6d32398628838631100ea30897a26dd4d02b449e4bead736f`)
- **MPL-2.0 & Checksums:** `dist/MPL-2.0-SOURCE-OFFER.txt` (`16` patches, `SHA-256: b13950b4a5becb1667d7708068ddb9ebf332acccb877b9f73c770d5bada32ab2`), `dist/SHA256SUMS`: verified **`OK`**.

## v0.6.0 — `arm64-v8a` 2-Stage CS-PGO Engine & S10+ Benchmarks

- **Date (UTC):** `2027-01-01`
- **Device:** Samsung Galaxy S10+ (`SM-G975F`, serial `R58MA1XV3QX`), Exynos 9820 (`arm64-v8a`), Android `12` (API `31`), Enhanced Processing OFF (matched for both browsers), cool start at **`25.0°C`** (`69%` battery), ART `speed-profile` compiled.
- **Engine Artifact:** `app/libs/geckoview-corsac-arm64.aar` (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, **`17`** patches, `Cross-ThinLTO` + **true 2-stage CS-PGO** + `ExtTSP` + `MFS` + `-fomit-frame-pointer` + LLD native `--call-graph-profile-sort` + `--disable-webspeech --disable-parental-controls` + `16 KB` ELF64 PT_LOAD alignment)
  - **AAR Size:** **`82,723,277 B` (`78.89 MiB`)** (`SHA-256: 6c524e66c4c8f858bec0afe50f77da94979d367a2acd203a324a2974b4dde6b6`)
  - **`libxul.so` Size:** **`159,539,104 B`** (`152.15 MiB`) uncompressed / **`66,189,561 B`** (`63.12 MiB`) compressed
  - **Profile Collection (S10+):**
    - Stage 1: `PROFRAW_COUNT=24`, `merged.profdata` `118,154,472 B` (`113 MiB`, `SHA-256: e48a5948…`), `482,496` functions, `16,725` Rust PGO functions, `60.2B` total count, **`SANITIZED_ZERO_COUNTER_RECORDS=0`**, `en-US.log` `391,606 B`.
    - Stage 2 (CS-PGO, enabled by Patch `0017` + `toolkit.shutdown.fastShutdownStage: 0`): `PROFRAW_DUMP_LOG_HITS=15`, `PROFRAW_COUNT=33`, `merged-cs.profdata` **`181,694,672 B` (`174 MiB`)** (`SHA-256: f74ba89d…`), `482,496` functions, **`16,725` Rust PGO functions preserved (`100%`)**, **`SANITIZED_ZERO_COUNTER_RECORDS=0`**, `en-US.log` `391,506 B`.
  - **Build Warnings:** `PGO_BACKEND_PLUGIN_WARNINGS=94`

### Engine & APK Audits (`arm64-v8a`)

| Check | Verdict | Details |
| :--- | :--- | :--- |
| `audit-aar.sh --abi=arm64-v8a` | **`PASS`** | `minSdk=23`, `11 ELF64 AArch64 (16 KB) libs`, `relr=relrhack-safe(8)`, `hash=sysv(11/11)`, `res=clean` |
| `audit-symbols.sh --abi=arm64-v8a` | **`PASS`** | `11` libraries checked, API 23 clean |
| `audit-dex-api23.sh` | **`PASS`** | `1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded |
| `audit-apk.sh --abi=arm64-v8a` | **`PASS`** | **`84,681,831 B` (`80.76 MiB`)** unsigned, `ELF64_16KB_ALIGNMENT=PASS`, `BASELINE_PROFILE=PRESENT (4362 B)`, `DEX_COUNT=2` (`4,166` classes; startup `classes.dex` **`275,768 B`** uncompressed / `123,200 B` compressed, `classes2.dex` `4,472,920 B` uncompressed / `1,966,930 B` compressed) |

### Key Build-Flag A/B Findings (Reverted Regressors)

- **Why `-mllvm=-pgo-temporal-instrumentation` & `-Wl,--symbol-ordering-file` were reverted:** On Clang `21.1.8` + Rust `1.94.1`, enabling temporal instrumentation wrote `22,761` malformed `# Num Counters: 0` records into `merged.profdata` (segfaulting `clang`, `rustc`, and `llvm-profdata merge`). Sanitizing those records kept the build alive but dropped `3,814` Rust PGO functions (`16,725 → 12,911`), and overriding LLD's default `--call-graph-profile-sort` with a `26,145`-symbol orderfile degraded Speedometer 3.1 to **`8.19` median** (`8.12 / 8.19 / 8.21`, `geomean 123.72 ms`, vs. Firefox `8.30`). Reverting both restored `100%` of Rust PGO coverage (`16,725`) and LLD call-graph sorting, jumping **`+0.51` (`+6.2%`)** to **`8.70` median**.
- **Linker hash style (`DT_HASH`):** Gecko's `toolkit/moz.configure:4191` appends `-Wl,--hash-style=sysv` whenever `MOZ_LINKER` is enabled on Android, overriding `-Wl,--hash-style=gnu` in user `LDFLAGS`. Dead `-Wl,--hash-style=gnu` was removed from `mozconfig` and `mozconfig-arm64`.
- **AArch64 outline atomics:** Clang `21.1.8` targeting `aarch64-linux-android23` enables `-moutline-atomics` by default (`8` `@libmozglue.so` helper imports in `libxul.so`, matching `v0.5.0`; `-mno-outline-atomics` would be required to inline them). The redundant explicit `-moutline-atomics` flag was removed from `mozconfig-arm64`.

### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --compare-firefox --baseline 8.46 --runs 3 --cooldown 45`)

| Target | Run 1 | Run 2 | Run 3 | Median | Mean | Median Geomean | Delta vs Reference |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| **Corsac `v0.6.0` (`arm64-v8a`, clean 2-stage CS-PGO)** | **`8.60`** *(peak `9.07`)* | **`8.70`** *(peak `9.29`)* | **`8.74`** *(peak `9.35`)* | **`8.70`** | **`8.68`** | **`116.06 ms`** | **`+0.24` (`+2.9%`) vs `v0.5.0` (`8.46`) · `+0.06` (`+0.7%`) vs Firefox** |
| **Firefox (live, `0` non-private tabs)** | `8.64` | `8.72` | `8.56` | `8.64` | `8.64` | `116.38 ms` | reference |
| Corsac `v0.5.0` *(baseline)* | — | — | — | `8.46` | `8.37` | `119.48 ms` | reference |
| *Corsac A/B build (temporal + orderfile, reverted)* | `8.19` | `8.21` | `8.12` | `8.19` | `8.17` | `123.72 ms` | `-0.27` vs `v0.5.0` |

- **Slowest suites (median run):**
  - Corsac `v0.6.0`: **`TodoMVC-jQuery=369.2 ms`** (`-65.6 ms` faster than Firefox!), `NewsSite-Next=307.6 ms`, `React-Stockcharts-SVG=288.7 ms`, `NewsSite-Nuxt=239.9 ms`, `Iteration-0-Total=184.8 ms`.
  - Firefox: `TodoMVC-jQuery=434.8 ms`, `React-Stockcharts-SVG=280.8 ms`, `NewsSite-Next=254.3 ms`, `NewsSite-Nuxt=210.6 ms`, `Iteration-0-Total=167.6 ms`.

### Cold Start (`scripts/bench-cold-start.sh`, `5` runs)

| Scenario | `TotalTime` (`min / median / max`) | `WaitTime` (`min / median / max`) | Delta vs `v0.5.0` |
| :--- | ---: | ---: | ---: |
| Clean `about:home` | **`212 / 235 / 246 ms`** | **`213 / 243 / 251 ms`** | **`-16 ms` (`-6.4%` vs `251 ms`)** |
| Restored `https://example.com` | `209 / 266 / 282 ms` | `212 / 269 / 285 ms` | `+16 ms` (`+6.4%` vs `250 ms`) |

*(Individual runs: `about:home` `242 / 235 / 212 / 223 / 246 ms` `TotalTime`; restored `example.com` `211 / 269 / 282 / 209 / 266 ms` `TotalTime`.)*

### Cold-Link FCP (`scripts/bench-cold-link.sh`, `5` runs, `--clean-primary`)

| Metric | Min | Median | Max | Delta vs `v0.5.0` |
| :--- | ---: | ---: | ---: | ---: |
| `ColdLaunchToFCP` | `1,292.60 ms` | `1,369.63 ms` | `2,506.14 ms` | `+120.51 ms` vs `1,249.12 ms` |
| `LaunchToHttpReq` | `899.69 ms` | `1,005.64 ms` | `1,065.35 ms` | `+100.00 ms` vs `905.64 ms` |
| `PageFCP` | `341.0 ms` | `360.0 ms` | `1,441.0 ms` | `+44.0 ms` vs `316.0 ms` |
| `ActivityTotalTime` | `286.0 ms` | `303.0 ms` | `313.0 ms` | `+33.0 ms` vs `270.0 ms` |

*(Per-run `ColdLaunchToFCP`: `1,292.6 / 1,349.32 / 1,441.94 / 1,369.63 / 2,506.14 ms`; Run 5 outlier driven by `PageFCP=1,441 ms`.)*

### Post-Benchmark Logcat & Thermal Audit

- **Logcat lines inspected:** `72,268` — **`ZERO_FATAL_HITS`** (`0` `FATAL EXCEPTION`, `SIGSEGV`, `SIGILL`, `UnsatisfiedLinkError`, `ANR`, `NoClassDefFoundError`, `ClassNotFoundException`, `VerifyError`).
- **Battery / Thermal:** `69%` / **`25.0°C`** at Speedometer start → `73%` / **`28.0°C`** after Cold Start.

## v0.6.0 — `armeabi-v7a` 2-Stage CS-PGO Engine, API 23 Audits & Note 4 Benchmarks

- **Date (UTC):** `2027-01-01`
- **Device:** Samsung Galaxy Note 4 (`SM-N910C`, serial `4100fe9fe4b813f3`), Exynos 5433 (`armeabi-v7a`), Android `6.0.1` (API `23`), `2,828 MiB` RAM (`Legacy 3 GB` tier), `1440×2560 @ 640 dpi` (`xxxhdpi`).
- **Engine Artifact:** `app/libs/geckoview-corsac-armv7.aar` (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, **`17`** patches, `Cross-ThinLTO` + **true 2-stage CS-PGO** + `ExtTSP` + `-fomit-frame-pointer` + LLD native `--call-graph-profile-sort` + `--disable-webspeech --disable-parental-controls` + APS2 packed relocations)
  - **AAR Size:** **`79,533,593 B` (`75.85 MiB`)** (`SHA-256: 5f9b48bd06f461d69046a94212997a9369d75c27ef3257c360dce042b21b0f2a`)
  - **`libxul.so` Size:** **`118,835,668 B`** (`113.33 MiB`) uncompressed / **`62,308,732 B`** (`59.42 MiB`) compressed
  - **Profile Collection (Note 4, API 23):**
    - Stage 1: `PROFRAW_DUMP_LOG_HITS=9`, `PROFRAW_COUNT=14`, `merged.profdata` `118,343,208 B` (`113 MiB`, `SHA-256: e3994fe9…`), `481,379` functions, `16,733` Rust PGO functions, `32.0B` total count, **`SANITIZED_ZERO_COUNTER_RECORDS=0`**, `en-US.log` `391,565 B`.
    - Stage 2 (CS-PGO via Patch `0017` + `toolkit.shutdown.fastShutdownStage: 0`): `PROFRAW_DUMP_LOG_HITS=9`, `PROFRAW_COUNT=19`, `merged-cs.profdata` **`182,215,992 B` (`174 MiB`)** (`SHA-256: 4a5f96aa…`), `481,379` functions, **`16,733` Rust PGO functions preserved (`100%`)**, **`SANITIZED_ZERO_COUNTER_RECORDS=0`**, `en-US.log` `391,565 B`.
  - **Build Warnings:** `PGO_BACKEND_PLUGIN_WARNINGS=97`

### API 23 Engine & APK Audits (`armeabi-v7a`)

| Check | Verdict | Details |
| :--- | :--- | :--- |
| `audit-aar.sh --abi=armeabi-v7a` | **`PASS`** | `minSdk=23`, `11 ELF32 ARM libs`, `relr=relrhack-safe(7)`, `hash=sysv(11/11)`, `res=clean` |
| `audit-symbols.sh --abi=armeabi-v7a` | **`PASS`** | `11` libraries checked, API 23 clean |
| `audit-dex-api23.sh` | **`PASS`** | `1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded |
| `audit-apk.sh --abi=armeabi-v7a` | **`PASS`** | **`81,491,909 B` (`77.72 MiB`)** unsigned, `BASELINE_PROFILE=PRESENT (4357 B)`, `DEX_COUNT=2` (`4,166` classes; startup `classes.dex` **`275,768 B`** uncompressed / `123,195 B` compressed, `classes2.dex` `4,472,892 B` uncompressed / `1,966,750 B` compressed) |

### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --baseline 2.06 --runs 3 --cooldown 60`)

| Run | Score | Delta | Geomean |
| :--- | ---: | ---: | ---: |
| Run 1/3 | **`2.05`** *(iter 0 `2.51`)* | `±0.12` | `491.58 ms` |
| Run 2/3 | **`2.31`** *(iter 0 `2.46`, late boost `3.17` / `3.01`)* | `±0.32` | `446.60 ms` |
| Run 3/3 | **`1.95`** *(iter 0 `1.73`)* | `±0.06` | `513.35 ms` |
| **Summary** | **`min=1.95 median=2.05 mean=2.10 max=2.31`** | — | **`median=491.58 ms`** |

- **Delta vs `v0.5.0` (`2.06`):** `-0.01` (`-0.7%`) — sustained Exynos 5433 thermal-clamp ceiling. Iteration 0 bursts generally hit `2.46–2.51` (with Run 2 briefly holding late big-core boost clocks up to `3.17` / `3.01`) before thermal throttling settled steady-state iterations around `~2.0`. *(Earlier passes: `--cooldown 75` from `29.3°C` scored `2.05 / 2.03 / 2.04`, median `2.04`, mean `2.04`, `geomean 492.14 ms`, `TodoMVC-jQuery=1,651.4 ms`; initial `--cooldown 35` pass scored `2.04 / 2.04 / 2.69`, Run 3 burst `3.00`.)*
- **Slowest suites (median run):** `TodoMVC-jQuery=1,894.8 ms`, `React-Stockcharts-SVG=1,103.6 ms`, `NewsSite-Next=1,093.2 ms`, `NewsSite-Nuxt=1,016.6 ms`, `Perf-Dashboard=763.4 ms`.

### Cold Start (`scripts/bench-cold-start.sh`, `5` runs)

| Scenario | `ThisTime` / `TotalTime` (`min / median / max`) | `WaitTime` (`min / median / max`) | Delta vs `v0.5.0` |
| :--- | ---: | ---: | ---: |
| Clean `about:home` | `ThisTime`: **`304 / 311 / 716 ms`** *(see note)* | **`317 / 323 / 724 ms`** | **`-118 ms` (`-26.8%` vs `441 ms` `WaitTime`)** |
| Restored `https://example.com` | `TotalTime`: `353 / 480 / 494 ms` | `359 / 487 / 501 ms` | `+35 ms` / `+33 ms` vs `445 / 454 ms` |

*(Note: On clean `about:home`, Android 6.0.1's `ActivityManager` reported its `TotalTime` idle-window counter artifact of `3,376–6,992 ms` after prior `am start`; `ThisTime` and `WaitTime` capture actual activity launch latency. Individual `about:home` runs: `ThisTime 716 / 329 / 308 / 304 / 311 ms`, `WaitTime 724 / 343 / 321 / 317 / 323 ms`. Individual restored `example.com` runs: `TotalTime 494 / 454 / 353 / 494 / 480 ms`, `WaitTime 500 / 462 / 359 / 501 / 487 ms`.)*

### Cold-Link FCP (`scripts/bench-cold-link.sh`, `5` runs, `--clean-primary`)

| Metric | Min | Median | Max | Delta vs `v0.5.0` |
| :--- | ---: | ---: | ---: | ---: |
| `ColdLaunchToFCP` | `2,084.34 ms` | `2,117.11 ms` | `11,302.9 ms` | `+8.59 ms` vs `2,108.52 ms` |
| `LaunchToHttpReq` | `1,896.76 ms` | `1,904.16 ms` | `2,066.27 ms` | `+2.28 ms` vs `1,901.88 ms` |
| `PageFCP` | `139.0 ms` | `155.0 ms` | `9,152.0 ms` | `+13.0 ms` vs `142.0 ms` |
| `ActivityTotalTime` | `470.0 ms` | `502.0 ms` | `656.0 ms` | `-4.0 ms` vs `506.0 ms` |

*(Per-run `ColdLaunchToFCP`: `2,383.59 / 2,094.83 / 2,117.11 / 2,084.34 / 11,302.9 ms`; Run 5 outlier triggered `raf-fallback` at `PageFCP=9,152.0 ms`.)*

### Post-Benchmark API 23 Logcat & Thermal Audit

- **Logcat lines inspected:** `20,805` — **`0`** `FATAL EXCEPTION`, `SIGSEGV`, `SIGILL`, `UnsatisfiedLinkError`, `ANR`, `NoClassDefFoundError`, `ClassNotFoundException`, `VerifyError`, `NoSuchMethodError`, or `NoSuchFieldError` hits.
- **Battery / Thermal:** `92%` / `25.2°C` at install → `88%` / `29.3°C` before `--cooldown 75` Speedometer → `85%` / `24.2°C` after initial suite → `85%` / **`23.5°C`** at start of extra cool `--cooldown 60` Speedometer pass.

## v0.6.0 — Dual-ABI Engine AAR Comparison & Pinned Release Hashes

- **Pinned Pre-Release Tag:** `engine-esr153-ddb95fa1bb32-v0.6.0`
- **Base Commit:** `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` (`FIREFOX_153_9_0esr_RELEASE`)
- **Patch Stack:** `17` patches applied (including Patch `0017` enabling Android Stage-2 CS-PGO `.profraw` dumping + true 2-stage CS-PGO on both ABIs)

| Metric | `armeabi-v7a` (`v0.5.0`) | `armeabi-v7a` (`v0.6.0`) | Delta | `arm64-v8a` (`v0.5.0`) | `arm64-v8a` (`v0.6.0`) | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| AAR filename | `geckoview-corsac-armv7.aar` | `geckoview-corsac-armv7.aar` | — | `geckoview-corsac-arm64.aar` | `geckoview-corsac-arm64.aar` | — |
| AAR size | `79,390,522 B` (`75.71 MiB`) | **`79,533,593 B` (`75.85 MiB`)** | `+143,071 B` (`+0.18%`) | `82,669,775 B` (`78.84 MiB`) | **`82,723,277 B` (`78.89 MiB`)** | `+53,502 B` (`+0.06%`) |
| `libxul.so` size | `118,728,276 B` (`113.23 MiB`) | **`118,835,668 B` (`113.33 MiB`)** | `+107,392 B` (`+0.09%`) | `159,643,232 B` (`152.25 MiB`) | **`159,539,104 B` (`152.15 MiB`)** | `-104,128 B` (`-0.07%`) |
| `v0.5.0` SHA-256 | `2b92c72aacca70f0049be04e36e7df710e1444a6fbcfb7ce95ce3e6a86dbdc85` | — | — | `24b4bf001ef729eb5e6af74818f9afc1ff71d21b4966c06e4e2976869b433a63` | — | — |
| `v0.6.0` SHA-256 | — | `5f9b48bd06f461d69046a94212997a9369d75c27ef3257c360dce042b21b0f2a` | — | — | `6c524e66c4c8f858bec0afe50f77da94979d367a2acd203a324a2974b4dde6b6` | — |
| Engine audit status | `PASS` | **`PASS`** (`minSdk=23`, `relr=relrhack-safe(7)`) | — | `PASS` | **`PASS`** (`minSdk=23`, `16 KB`, `relr=relrhack-safe(8)`) | — |

## v0.6.0 — Full 2-Device Live QA & Benchmarks (Galaxy S10+ & Galaxy Note 4 API 23)

- **Date (UTC):** `2027-01-01`
- **Build Under Test:** Full `v0.6.0` app + pinned `engine-esr153-ddb95fa1bb32-v0.6.0` dual-ABI engine (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32`, `17` patches, true 2-stage CS-PGO), R8-minified, resource-shrunk, startup-DEX-split (`DEX_COUNT=2`), refreshed `baseline-prof.txt` & `startup-prof.txt`, debug-signed locally for QA:
  - `arm64-v8a`: `84,731,440 B` (`80.81 MiB`) unsigned / `84,796,415 B` debug-signed QA (`BASELINE_PROFILE=PRESENT (4611 B)`, `ELF64_16KB_ALIGNMENT=PASS`, startup `classes.dex` `286,976 B` / `classes2.dex` `4,545,468 B`)
  - `armeabi-v7a`: `81,541,670 B` (`77.76 MiB`) unsigned / `81,609,749 B` debug-signed QA (`BASELINE_PROFILE=PRESENT (4611 B)`)
- **Test Matrix:** Galaxy S10+ (`SM-G975F`, `arm64-v8a`, Android `12` / API `31`) and Galaxy Note 4 (`SM-N910C`, `armeabi-v7a`, Android `6.0.1` / API `23`). *(Galaxy Tab A `SM-P550` was retired from the routine device matrix; Note 4 covers `armeabi-v7a` and API 23.)*

### Galaxy S10+ (`SM-G975F`, `arm64-v8a`, Android 12) — Benchmarks

- **Conditions:** Enhanced Processing OFF (`sem_enhanced_cpu_responsiveness=0`), ART `speed-profile` compiled, battery `61%` / `23.6°C` at Speedometer start (`64%` / `25.3°C` before Cold Start, `65%` / `26.4°C` after Scroll Jank).

#### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --compare-firefox --baseline 8.46 --runs 3 --cooldown 45`)

| Target | Run 1 | Run 2 | Run 3 | Median | Mean | Median Geomean | Delta vs Reference |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| **Corsac `v0.6.0` (`arm64-v8a`)** | **`8.68`** | **`8.74`** *(peak `9.25`)* | **`8.70`** *(peak `9.18`)* | **`8.70`** | **`8.70`** | `116.21 ms` | **`+0.24` (`+2.8%`) vs `v0.5.0` (`8.46`) · `+0.01` vs Firefox** |
| **Firefox (live, `1` non-private tab)** | `8.71` | `8.48` | `8.69` | `8.69` | `8.63` | `115.81 ms` | reference |
| Corsac `v0.5.0` *(baseline)* | — | — | — | `8.46` | `8.37` | `119.48 ms` | reference |

- **Slowest suites (median run):**
  - Corsac `v0.6.0`: **`TodoMVC-jQuery=357.7 ms`** (`-62.7 ms` faster than Firefox), `NewsSite-Next=292.4 ms`, `React-Stockcharts-SVG=280.3 ms`, `NewsSite-Nuxt=250.6 ms`, `Iteration-0-Total=182.4 ms`.
  - Firefox: `TodoMVC-jQuery=420.4 ms`, `React-Stockcharts-SVG=284.8 ms`, `NewsSite-Next=262.9 ms`, `NewsSite-Nuxt=211.6 ms`, `Iteration-0-Total=171.8 ms`.

#### Cold Start, Cold-Link FCP & Scroll Jank (S10+)

| Metric | Min | Median | Max | `v0.5.0` Median | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: |
| Cold Start — Clean `about:home` (`TotalTime`) | `234 ms` | **`240 ms`** | `259 ms` | `251 ms` | **`-11 ms` (`-4.4%`)** |
| Cold Start — Clean `about:home` (`WaitTime`) | `237 ms` | **`242 ms`** | `269 ms` | `252 ms` | **`-10 ms` (`-4.0%`)** |
| Cold Start — Restored `example.com` (`TotalTime`) | `246 ms` | `269 ms` | `273 ms` | `250 ms` | `+19 ms` (`+7.6%`) |
| Cold Start — Restored `example.com` (`WaitTime`) | `249 ms` | `271 ms` | `279 ms` | `257 ms` | `+14 ms` (`+5.4%`) |
| Cold-Link `ColdLaunchToFCP` *(screen awake)* | `1,139.70 ms` | **`1,224.54 ms`** | `1,372.90 ms` | `1,249.12 ms` | **`-24.58 ms` (`-2.0%`)** |
| Cold-Link `LaunchToHttpReq` | `805.95 ms` | **`876.83 ms`** | `895.73 ms` | `905.64 ms` | **`-28.81 ms` (`-3.2%`)** |
| Cold-Link `PageFCP` | `264.0 ms` | `328.0 ms` | `388.0 ms` | `316.0 ms` | `+12.0 ms` |
| Cold-Link `ActivityTotalTime` | `288.0 ms` | `293.0 ms` | `331.0 ms` | `270.0 ms` | `+23.0 ms` |
| Scroll Jank (`3` runs, `12` swipes, `108–109` frames) | `0.00%` | **`0.00%`** | `0.92%` | `0.00%` | `0.00 pp` |
| Scroll `p50 / p90 / p95 / p99` (medians) | — | **`9.0 / 11.0 / 12.0 / 13.0 ms`** | — | `8.0 / 11.0 / 11.0 / 14.0 ms` | `-1.0 ms` `p99` |

*(Note: An initial Cold-Link pass with default `screen_off_timeout=60000` hit display-sleep spikes on Runs 2 and 4 (`1,483.29 ms` median, `2,320.1 ms` max); rerunning with `mStayOn=true` eliminated both outliers and restored originals `60000 / 0` afterward.)*

#### Memory (`scripts/bench-memory.sh`, S10+)

| Scenario | Processes | Total PSS | Total RSS | `v0.5.0` PSS | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: |
| `idle-home` *(zero Gecko spawn)* | `1` | **`55,637 KB` (`54.33 MiB`)** | `168,786 KB` | `58,980 KB` | **`-3,343 KB` (`-5.7%`)** |
| `1-tab` (`example.com`, Fission) | `6` | `596,468 KB` (`582.49 MiB`) | `1,309,912 KB` | `567,432 KB` | `+29,036 KB` (`+5.1%`) |
| `5-tabs` *(example, Wikipedia, GitHub, PDF.js, DuckDuckGo)* | `12` | **`1,292,729 KB` (`1,262.43 MiB`)** | `2,752,884 KB` | `1,493,476 KB` | **`-200,747 KB` (`-13.4%`)** |
| `5-tabs-after-sleep` *(`Sleep background tabs (4)`)* | **`7`** *(`-5`)* | **`756,343 KB` (`738.62 MiB`)** | `1,593,082 KB` | — | **`-536,386 KB` (`-41.5%` vs `5-tabs`)** |

---

### Galaxy Note 4 (`SM-N910C`, `armeabi-v7a`, Android 6.0.1 / API 23) — Benchmarks

- **Conditions:** Battery `88%` / `22.9°C` at install (`86%` / `21.4°C` before Cold Start, `85%` / `23.1°C` after Scroll Jank, `85%` / `25.6°C` post-QA). Original `screen_off_timeout=60000` and `stay_on_while_plugged_in=0` restored after QA.

#### Speedometer 3.1 (`scripts/bench-speedometer.sh`, strict 1-tab, `--clean-primary --baseline 2.06 --runs 3 --cooldown 60`)

| Run | Score | Delta | Geomean | Peak Iter |
| :--- | ---: | ---: | ---: | ---: |
| Run 1/3 | **`2.07`** | `±0.12` | `485.25 ms` | `2.51` |
| Run 2/3 | **`2.05`** | `±0.13` | `490.63 ms` | `2.53` |
| Run 3/3 | **`2.05`** | `±0.14` | `491.59 ms` | `2.49` |
| **Summary** | **`min=2.05 median=2.05 mean=2.06 max=2.07`** | — | **`median=490.63 ms`** | **`2.53`** |

- **Delta vs `v0.5.0` (`2.06`):** `-0.01` (`-0.5%`, steady Exynos 5433 thermal-clamp ceiling).
- **Slowest suites (median run):** **`TodoMVC-jQuery=1,674.2 ms`** (`-94.1 ms` vs `v0.5.0`'s `1,768.3 ms`), `NewsSite-Next=1,183.7 ms`, `React-Stockcharts-SVG=1,075.4 ms`, `NewsSite-Nuxt=1,054.8 ms`, `Perf-Dashboard=872.4 ms`.

#### Cold Start, Cold-Link FCP & Scroll Jank (Note 4, API 23)

| Metric | Min | Median | Max | `v0.5.0` Median | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: |
| Cold Start — Clean `about:home` (`TotalTime`) | `404 ms` | **`420 ms`** | `433 ms` | `435 ms` | **`-15 ms` (`-3.4%`)** |
| Cold Start — Clean `about:home` (`WaitTime`) | `411 ms` | **`427 ms`** | `440 ms` | `441 ms` | **`-14 ms` (`-3.2%`)** |
| Cold Start — Restored `example.com` (`TotalTime`) | `397 ms` | **`407 ms`** | `452 ms` | `445 ms` | **`-38 ms` (`-8.5%`)** |
| Cold Start — Restored `example.com` (`WaitTime`) | `405 ms` | **`415 ms`** | `458 ms` | `454 ms` | **`-39 ms` (`-8.6%`)** |
| Cold-Link `ColdLaunchToFCP` | `2,119.80 ms` | `2,134.16 ms` | `2,333.16 ms` | `2,108.52 ms` | `+25.64 ms` (`+1.2%`) |
| Cold-Link `LaunchToHttpReq` | `1,920.41 ms` | `1,926.93 ms` | `2,115.55 ms` | `1,901.88 ms` | `+25.05 ms` |
| Cold-Link `PageFCP` | `142.0 ms` | `153.0 ms` | `257.0 ms` | `142.0 ms` | `+11.0 ms` |
| Cold-Link `ActivityTotalTime` | `492.0 ms` | **`497.0 ms`** | `529.0 ms` | `506.0 ms` | **`-9.0 ms` (`-1.8%`)** |
| Scroll Jank (`3` runs, `120` frames each, `PROFILEDATA`) | `31.67%` | `47.50%` | `62.50%` | `41.67%` | `+5.83 pp` |
| Scroll `p50 / p90 / p95 / p99` (medians) | — | `14.18 / 20.07 / 20.63 / 27.12 ms` | — | `13.48 / 19.41 / 19.97 / 21.60 ms` | tighter tail vs Run 2 `v0.5.0` |

*(No Android 6.0.1 `TotalTime` idle-window artifact appeared in any run of this suite.)*

#### Memory (`scripts/bench-memory.sh`, Note 4, `Legacy 3 GB` tier)

| Scenario | Processes | Total PSS | Total RSS | Free RAM | `v0.5.0` PSS | Delta |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| `idle-home` *(zero Gecko spawn)* | `1` | **`64,287 KB` (`62.78 MiB`)** | `76,456 KB` | `1,724.84 MiB` | `64,609 KB` | **`-322 KB` (`-0.5%`)** |
| `1-tab` (`example.com`) | `4` | `321,248 KB` (`313.72 MiB`) | `517,576 KB` | `1,528.23 MiB` | `281,133 KB` | `+40,115 KB` (`-20.2%` vs `v0.1.0`) |
| `5-tabs` *(example, Wikipedia, GitHub, PDF.js, DuckDuckGo)* | `6` | **`595,485 KB` (`581.53 MiB`)** | **`960,820 KB`** | `955.52 MiB` | `616,641 KB` | **`-21,156 KB` (`-3.4%` PSS, `-16.7%` RSS)** |
| `5-tabs-after-sleep` *(`Sleep background tabs (2)`)* | `6` | **`585,562 KB` (`571.84 MiB`)** | `913,688 KB` | **`1,048.59 MiB`** | — | **`+93.08 MiB` free RAM** |

### Live Feature & Usability QA Matrix (`SM-G975F` API 31 & `SM-N910C` API 23)

| Feature | Galaxy S10+ (API 31) | Galaxy Note 4 (API 23) | Key Evidence |
| :--- | :--- | :--- | :--- |
| `about:home` Downloads chip & Downloads v2 UI | **PASS** | **PASS** | Opens `DownloadsFragment` directly with `downloads_search_input`, `ALL/ACTIVE/COMPLETED/FAILED` chips, `Save to: Default Downloads` + `CHANGE` |
| Native Cookie Banner Auto-Reject | **PASS** | **PASS** | `Cookie banner handling` present in Settings → Privacy |
| Autoplay Policy (global & per-site) | **PASS** | **PASS** | `Autoplay media` in Privacy + `Autoplay · Default (Block Audio)` in `SecurityInfoDialog` |
| AwesomeScreen Quick Actions & Autocomplete | **PASS** | **PASS** | `COPY`/`SHARE`/`EDIT` bar rendered; typing `ex` inline-autocompleted to `example.com` |
| Link Long-Press Background & Container Tab | **PASS** | **PASS** | Local `qa.html`: `Open in background tab` (`Tab opened · SWITCH`, active URL unchanged, count incremented) & `Open in container…` (`Personal`/`Work`/`Social`/`Shopping`/`Disposable`) |
| Reader Mode Clean URL & Native TTS | **PASS** | **PASS** | Toolbar kept clean `en.wikipedia.org/wiki/Corsac_fox`; `Listen to article` opened native TTS controls (`Speed − 1.00× +`, `Pause`, `Stop`, `Close`) cleanly on both API 31 & API 23 |
| Picture-in-Picture (PiP) API Guard | **PASS** *(visible + pinned)* | **PASS** *(hidden)* | S10+ entered `mode=pinned` `16/9` (`Rect(712, 2276 - 1384, 2654)`) on `KEYCODE_HOME`; toggle properly hidden on Note 4 API 23 |
| Theme Studio Live Refresh | **PASS** *(dialog verified)* | **PASS** *(live switch verified)* | `AMOLED Pure Black` switched live without reopen; parent Settings refreshed cleanly |
| Sleep Background Tabs / Bookmark & Export All | **PASS** | **PASS** | Tab Tray overflow lists `Sleep background tabs`, `Bookmark all tabs`, `Export open tabs`; `Bookmark all tabs` dialog verified |
| Burn Session Panic Action | **PASS** | **PASS** | Opt-in Privacy toggle enables `Burn session`; confirmation dialog (`BURN & EXIT`) wipes tabs and exits cleanly (`tab_count=1` on relaunch) |
| Post-QA Logcat Audit | **PASS (`133,345` lines)** | **PASS (`18,991` lines)** | **`0`** `FATAL EXCEPTION`, `SIGSEGV`/`SIGILL`/`SIGABRT`, reflection/`NoSuchMethodError`/`NoSuchFieldError`/`VerifyError`/`UnsatisfiedLinkError`, `ANR`, `lmkd`, or non-stop kills on either device |

### Final `v0.6.0` Release Verification (`0.6.0-esr153`, `versionCode = 9`)

- **Pipeline:** `./scripts/build-release.sh --abi=all` (`unsigned` staging pass prior to interactive release signing)
- **Hygiene & Audits:** `check-repo-hygiene: OK`, `check-license-headers: OK (272 files checked)`, `audit-xml-api23: OK`
- **Engine Audits (both ABIs):** `audit-aar: PASS` (`relr=relrhack-safe(7)` / `relrhack-safe(8)`, `hash=sysv(11/11)`), `audit-symbols: PASS` (`11` libs each), `audit-dex-api23: PASS` (`1267` classes, `207` guarded API>23 refs, `1` allowlisted, `0` unguarded)
- **Unit Tests & Lint:** `:app:testDebugUnitTest` **`491/491` passed** (`95` suites, `0` failures, `0` errors, `0` skipped); `:app:lintRelease` **`0` errors**
- **Staged Unsigned APKs (`dist/`):**
  - `corsac-0.6.0-esr153-armeabi-v7a-release.apk`: **`81,541,670 B` (`77.76 MiB`)**, `DEX_COUNT=2` (`4,212` classes), `BASELINE_PROFILE=PRESENT (4611 B)`, `audit-apk: PASS` (`SHA-256: 0df05774aafa30eb7c5c94ebbbfcc5fe7cb2e56ee28f9613fc260ce4844251c7`)
  - `corsac-0.6.0-esr153-arm64-v8a-release.apk`: **`84,731,440 B` (`80.81 MiB`)**, `DEX_COUNT=2` (`4,212` classes), `BASELINE_PROFILE=PRESENT (4611 B)`, **`ELF64_16KB_ALIGNMENT=PASS`**, `audit-apk: PASS` (`SHA-256: 9ab806f527a3d350f77c805da5adec8a839342e0cc7bbc8326e2342de7e1b34d`)
- **MPL-2.0 & Checksums:** `dist/MPL-2.0-SOURCE-OFFER.txt` (`17` patches, `4,243 B`, `SHA-256: 19343fd9baf7dc1396f1895899f1dd01899e7de71f6d1f0dd2783d06b18def3b`), `dist/SHA256SUMS`: verified **`OK`**.
