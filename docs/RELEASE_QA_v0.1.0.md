# Corsac `v0.1.0` Release QA Report

- **Release:** `v0.1.0` (`versionCode = 1`, `versionName = 0.1.0-esr153`)
- **Commit (SHA-256 object format):** `9a70c164b582b518107281a63b851eb633f13d309d88a6f695bc9e734e9b8c28`
- **Upstream Base:** `esr153` / `FIREFOX_153_9_0esr_RELEASE` (`ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`)
- **Reference Device:** Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`)
- **Date (UTC):** `2026-12-25`

## Step 188 — Signed Release Build & Clean Note 4 Install

### Staged Release Artifacts (`dist/`)

| File | Size (B) | SHA-256 | Check |
| :--- | ---: | :--- | :--- |
| `corsac-0.1.0-esr153-armeabi-v7a-release.apk` | `144,452,020` | `2728627c602b2e1455dd756d3efe25964e8a672763577f9040d2a8a5075bd223` | `OK` |
| `MPL-2.0-SOURCE-OFFER.txt` | `3,578` | `5073eda75c8832824fc2c180285a173080bff0f2aecf73bc701e44fc739f3538` | `OK` |
| `SHA256SUMS` | `201` | — | `sha256sum -c`: `OK` |

### APK Signature Verification (`apksigner verify --verbose --print-certs`)

- **Overall:** `Verifies` (`Number of signers: 1`)
- **v1 scheme (JAR signing, mandatory for API 23):** `true`
- **v2 scheme (APK Signature Scheme v2):** `true`
- **Key:** `RSA 4096-bit`
- **Certificate DN:** `CN=Barin Guzeldemirci, OU=word-sys, O=word-sys, L=Republic of Turkey, ST=Unknown, C=TR`
- **Certificate SHA-256 digest:** `60d91a9136c5a91c7e612972d99c1325aad345d1d5c74e950e77c06e3885af80`

### Clean Install & First Launch on Galaxy Note 4 (`SM-N910C`, API 23)

- **Uninstall previous debug builds:** `io.github.word_sys.corsac` and `io.github.word_sys.corsac.test` confirmed absent.
- **Install:** `adb install dist/corsac-0.1.0-esr153-armeabi-v7a-release.apk` → `Success` (`20.844s`, `6.6 MB/s`).
- **Package verification (`dumpsys package io.github.word_sys.corsac`):**
  - `versionCode=1 targetSdk=34`
  - `versionName=0.1.0-esr153`
  - `flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]` (`DEBUGGABLE` **not** set)
- **First launch (`am start -W -n io.github.word_sys.corsac/.ui.BrowserActivity`):**
  - `Status: ok`, `ThisTime: 500 ms`, `WaitTime: 512 ms` *(Android 6.0.1 idle-window counter reported `TotalTime: 2339667` on post-install cold launch)*
  - Process running: `io.github.word_sys.corsac` (`PID 15402`, `VSZ 1,176,896 KB`, `RSS 77,572 KB`)
- **Logcat crash check:** `0` fatal/crash/linkage errors (`FATAL EXCEPTION`, `UnsatisfiedLinkError`, `NoClassDefFoundError`, `SIGSEGV`, `SIGILL`).

### Status

`Step 188 Clean Release Install: PASS`

## Step 189 — Release Candidate Acceptance Matrix (Galaxy Note 4, Signed `v0.1.0`)

Verified on Samsung Galaxy Note 4 (`SM-N910C`, Android `6.0.1` / API `23`, `armeabi-v7a`) against the signed, non-debuggable `corsac-0.1.0-esr153-armeabi-v7a-release.apk` (`versionCode=1`, `versionName=0.1.0-esr153`).

| # | Scenario | Evidence Observed on Note 4 (`API 23`) | Result |
| ---: | :--- | :--- | :--- |
| 1 | Cold start | 3x `am force-stop` + `am start -W`: `386 / 397 / 432 ms` (median **`397 ms`** `TotalTime`, `406 ms` `WaitTime`) | PASS |
| 2 | TLS 1.3 & NSS roots | `en.wikipedia.org` padlock (`Secure HTTPS`, `*.wikipedia.org`, `YE1`, `TLS (Identified, SHA384withECDSA)`); `https://www.howsmyssl.com/a/check` returned `"tls_version":"TLS 1.3"`, `"rating":"Probably Okay"`, `TLS_CHACHA20_POLY1305_SHA256`, `TLS_AES_128_GCM_SHA256`, `TLS_AES_256_GCM_SHA384` | PASS |
| 3 | Top/Bottom toolbar + scroll-hiding | Switched `Toolbar position` Top (`[0,96][1440,312]`) <-> Bottom (`[0,2344][1440,2560]`); visually confirmed both Top and Bottom toolbars hide cleanly offscreen on `KEYCODE_PAGE_DOWN` and reveal on `KEYCODE_PAGE_UP` | PASS |
| 4 | AwesomeScreen + Top Sites + search suggestions | Opened `awesome_screen` with `Top Sites` (`Wikipedia`, `DuckDuckGo`, `GitHub`, `Example`), `Bookmarks`, and `History` tabs; typing `corsac` produced live suggestions (`Corsac fox - Wikipedia`, `corsac fox`, `corsac`, `corsage`, `corsac fox lifespan`) | PASS |
| 5 | 12-tab tray + `onTrimMemory` suspension/restore | Opened 12 normal tabs (`tab_counter_text="12"`), sent `am send-trim-memory RUNNING_CRITICAL`, confirmed `TabTrayFragment` showed `6` visible suspended cards (`SUSPENDED_ICONS: 6`), tapped suspended `Corsac fox - Wikipedia` card and confirmed clean restore | PASS |
| 6 | Private Browsing isolation + close notification | Opened private tab, verified persistent notification (`id=1001`, `vis=SECRET`, action `"Close private tabs"`), loaded `https://example.com/?private_rc=1`, closed private tab, verified notification cleared (`CORAC_NOTIF_STILL_ACTIVE: False`) and `HistoryFragment` excluded `private_rc=1` | PASS |
| 7 | Bookmarks/History + HTML export/import | Verified `HistoryFragment` listed non-private pages; exported `Corsac fox - Wikipedia` via SAF (`DocumentsUI`) to valid `<!DOCTYPE NETSCAPE-Bookmark-file-1>` HTML; deleted bookmark; re-imported via SAF and confirmed restored | PASS |
| 8 | Downloads + `FileProvider` open | Downloaded `https://github.com/word-sys/corsac/archive/refs/heads/main.zip` (`corsac-main.zip`, `730 KB · codeload.github.com`, `Completed`); tapped entry in `DownloadsFragment` and confirmed clean handoff to `com.sec.android.app.myfiles/.MainActivity` via `FileProvider` (zero `FileUriExposedException`) | PASS |
| 9 | `<input type="file">` | Granted API 23 runtime storage permission, opened `corsac-file-input.html` (toolbar displayed friendly filename), tapped `Browse…` -> `DocumentsUI` picker -> selected `corsac-sample.txt`, confirmed `Browse… corsac-sample.txt` and `#out = 'corsac-sample.txt'` | PASS |
| 10 | Fullscreen YouTube video + audio | Loaded `m.youtube.com/watch?v=jNQXAC9IVRw`, decoded live HTML5 video + captions (`1:10 -> 2:32 / 46:54`), entered true landscape immersive fullscreen, confirmed active `48000 Hz` `pcm16` AudioFlinger track (`PID 15840`, `writeErrors=0`, `underruns=0`, `ActiveDevice: 0x2`), exited cleanly on Back | PASS |
| 11 | Reader Mode themes | Entered Reader Mode on `Corsac fox`, opened `Reader appearance` sheet, switched `Sepia`, `Dark`, and `A+` (`18 px -> 20 px`), visually confirmed dark typography rendering, restored `Light` / `18 px`, exited cleanly | PASS |
| 12 | Find in Page | Cleared stale query, searched `fox` on `Corsac fox - Wikipedia` -> `1/53`, Next -> `2/53`, Prev -> `1/53`, closed Find bar cleanly | PASS |
| 13 | Request Desktop Site | Toggled `Desktop site` ON in overflow menu -> reloaded -> confirmed `menu_desktop_site_checkbox` `checked="true"`, toggled back OFF | PASS |
| 14 | Add to Home Screen | Opened `Add to Home screen` dialog cleanly on `Corsac fox - Wikipedia` (`Shortcut name`, URL, `Cancel`, `Add`) | PASS |
| 15 | Save as PDF / Print | Opened `Save as PDF or Print` dialog; tapping `Print` launched `com.android.printspooler/.ui.PrintActivity` cleanly | PASS |
| 16 | Settings live updates | Switched `Toolbar position` Bottom <-> Top and `App theme` Light -> Dark (visually verified crisp dark Settings chrome with square switches) -> Light cleanly | PASS |
| 17 | uBlock Origin | Installed `uBlock Origin 1.78.2` live from AMO via native `Add extension?` confirmation dialog; badge `4` displayed in `menu_extensions_slot`; opened popup in `ExtensionPopupDialogFragment` (`0dp` sheet, `Blocked on this page: 4 (8%)`, `Domains connected: 3 out of 5`, `Blocked since install: 4 (8%)`) | PASS |
| 18 | Dark Reader | Installed `Dark Reader 4.9.138` live from AMO via native `Add extension?` confirmation dialog; confirmed live dark CSS re-theming on `example.com`; opened popup in `ExtensionPopupDialogFragment` (`0dp` sheet); adjusted Brightness (`100% -> 138%`) and toggled `Off` (`Extension is disabled`, `example.com` reverted live behind sheet) without premature dismiss | PASS |

### Logcat Crash & R8 Audit

- **Lines scanned:** `19,522` (`adb logcat -d`)
- **Fatal / R8 / linkage / `FileUriExposedException` / ANR hits:** `0`

## Step 190 — Release Signature, Checksums & MPL-2.0 Compliance Verification

### 1. Staged Artifact Checksums (`cd dist && sha256sum -c SHA256SUMS`)

- `corsac-0.1.0-esr153-armeabi-v7a-release.apk: OK`
- `MPL-2.0-SOURCE-OFFER.txt: OK`

### 2. APK Signature Re-Verification (`apksigner verify --verbose --print-certs`)

- **Overall:** `Verifies` (`Number of signers: 1`)
- **v1 scheme (JAR signing, API 23):** `true`
- **v2 scheme (APK Signature Scheme v2):** `true`
- **v3 / v3.1 / v3.2 / v4 / SourceStamp:** `false`
- **Key:** `RSA 4096-bit`
- **Certificate DN:** `CN=Barin Guzeldemirci, OU=word-sys, O=word-sys, L=Republic of Turkey, ST=Unknown, C=TR`
- **Certificate SHA-256 digest:** `60d91a9136c5a91c7e612972d99c1325aad345d1d5c74e950e77c06e3885af80`
- **Public key SHA-256 digest:** `3b5cb888e2c55aa629f4da2610424e835ce3c0637f470780f4715a1263586e8f`

*(Standard unsigned `META-INF/*.version`, `app-metadata.properties`, `version-control-info.textproto`, and `META-INF/services/u2.*` entries produced `apksigner` JAR warnings only; overall verification passed.)*

### 3. `MPL-2.0-SOURCE-OFFER.txt` Hash Verification (`16/16` `OK`)

Verified via `grep -E '^[0-9a-f]{64}  ' dist/MPL-2.0-SOURCE-OFFER.txt | sha256sum -c -` and exact patch count match (`13/13`):

- `mozconfig: OK`
- `app/libs/geckoview-corsac-armv7.aar: OK`
- `patches/series: OK`
- `patches/0001-lower-android-min-sdk-to-23-in-moz-configure.patch: OK`
- `patches/0002-lower-geckoview-gradle-and-manifest-minsdk-23.patch: OK`
- `patches/0003-set-ndk-android-api-23-target-triple.patch: OK`
- `patches/0004-guard-notification-channel-api26.patch: OK`
- `patches/0005-guard-autofill-framework-api26.patch: OK`
- `patches/0006-guard-foreground-service-and-audio-focus-api26.patch: OK`
- `patches/0007-guard-java-nio-fonts-and-adaptive-icon-api26.patch: OK`
- `patches/0008-guard-android-mediacodec-and-surface-api24-26.patch: OK`
- `patches/0009-disable-or-shim-aaudio-and-asharedmemory-native.patch: OK`
- `patches/0010-audit-and-shim-bionic-api24-26-cpp-symbols.patch: OK`
- `patches/0011-audit-and-shim-rust-crates-api23.patch: OK`
- `patches/0012-corsac-unofficial-branding-and-geckoview-prefs.patch: OK`
- `patches/0013-note4-gpu-webrender-compatibility.patch: OK`

### 4. In-App License & Notices Verification on Galaxy Note 4 (`SM-N910C`, API 23)

- **Settings -> About & license (`AboutSettingsFragment`):**
  - `App version`: `0.1.0-esr153 (1)`
  - `Engine revision`: `Gecko esr153 (ddb95fa1bb)`
  - `Target ABI`: `armeabi-v7a`
  - `License`: `MPL-2.0 (Open-source copyleft license)`
  - `Source code repository`: `https://github.com/word-sys/corsac`
- **`Third-party notices` dialog:** Opened and rendered cleanly with component attributions (`Mozilla GeckoView (esr153)` `MPL-2.0`, `AndroidX Libraries` `Apache-2.0`, `Material Components for Android` `Apache-2.0`, `Kotlin Standard Library` `Apache-2.0`, `Readability.js` & `Readability-readerable.js` `v0.6.0` `Apache-2.0`), `MPL-2.0` Section 3.2 source-offer policy, and trademark disclaimer; dismissed cleanly.
- **`Gecko license (about:license)`:** Opened cleanly in a new `BrowserActivity` tab (`tab_counter_text`: `19 -> 20`, `url_display`: `about:license`), rendering `416` UI nodes including `Licenses`, `All of the source code to this product is available under licenses which are both free and open source`, and `Mozilla Public License 2.0 (MPL)`.
- **Logcat crash check (`5,325` lines):** `0` hits for `FATAL EXCEPTION`, `UnsatisfiedLinkError`, `NoClassDefFoundError`, `SIGSEGV`, `SIGILL`, or `E/AndroidRuntime`.

### Status

`MPL-2.0 Compliance: PASS`
