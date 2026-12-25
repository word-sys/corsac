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

*(Step 189 acceptance matrix and Step 190 signatures/checksums/`MPL-2.0` compliance sign-off will be appended next.)*
