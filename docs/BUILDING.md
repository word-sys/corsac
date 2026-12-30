# Building Corsac from Scratch (Linux)

This guide reproduces both the custom API-23-patched Firefox ESR 153 GeckoView engine (`armeabi-v7a` and `arm64-v8a`) and the Corsac Android app from a clean checkout on Linux.

## Pinned Build Configuration (`upstream.env`)

| Key | Value |
| :--- | :--- |
| Upstream branch / tag | `esr153` / `FIREFOX_153_9_0esr_RELEASE` |
| Target ABIs / triples | `armeabi-v7a` (`arm-linux-androideabi`), `arm64-v8a` (`aarch64-linux-android`) |
| Android SDK levels | `minSdk = 23`, `targetSdk = 34`, `compileSdk = 35` |
| Android NDK | `r29` |
| Rust | `1.94.1` (LLVM 21 matching Mozilla Clang `21.1.8`; targets `armv7-linux-androideabi`, `thumbv7neon-linux-androideabi`, `aarch64-linux-android`) |
| JDK | `17` |
| Engine artifacts | `app/libs/geckoview-corsac-armv7.aar`, `app/libs/geckoview-corsac-arm64.aar` (local, gitignored) |

> **App-only contributors:** If you already placed a matching audited `geckoview-corsac-armv7.aar` inside `app/libs/`, you can verify your host with `./scripts/verify-host-env.sh --app-only` and jump straight to [Build & Test the Corsac Android App](#7-build--test-the-corsac-android-app).

## Prerequisites

- Linux x86_64 host with **at least `60 GiB` free disk space** for the full GeckoView build (`upstream/` + `upstream/obj-corsac-armv7`).
- Required CLI tools: `git`, `python3` (`>= 3.9`), JDK `17`, `adb`, `nm`, `unzip`, `sha256sum`, `llvm-readelf` (or `readelf`), plus `rustc`/`cargo`/`rustup` for engine builds.
- Standard environment variables (defaults shown):

```bash
export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"
export ANDROID_HOME="$ANDROID_SDK_ROOT"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-r29}"
export JAVA_HOME="/path/to/jdk-17"
export PATH="$JAVA_HOME/bin:$PATH"
```

## 1. Verify Host Environment

Full engine + app host check:

```bash
./scripts/verify-host-env.sh
```

App-only check (when using a prebuilt `app/libs/geckoview-corsac-armv7.aar`):

```bash
./scripts/verify-host-env.sh --app-only
```

## 2. Fetch Pinned Upstream `esr153`

Clone/fetch the exact commit pinned in `upstream.env` into `upstream/gecko` (gitignored):

```bash
./scripts/fetch-esr153.sh
```

## 3. Bootstrap Gecko Android Toolchains

Install the pinned Rust `1.94.1` toolchain (LLVM 21, matching Mozilla Clang `21.1.8` so C++ and Rust share LLVM 21 bitcode for cross-language LTO and PGO) without changing your global default:

```bash
rustup toolchain install 1.94.1 --profile minimal \
  --target armv7-linux-androideabi \
  --target thumbv7neon-linux-androideabi \
  --target aarch64-linux-android
```

Engine build scripts automatically export `RUSTUP_TOOLCHAIN=1.94.1` from `upstream.env`.

Then bootstrap `mobile_android` dependencies, ensure `platforms;android-23` and `platforms;android-35` are present, and record detected NDK/Rust versions in `upstream.env`:

```bash
./scripts/bootstrap-mach.sh
```

Optional flags:
- `--with-system-packages` — allow `mach bootstrap` to install OS packages.
- `--skip-mach` — skip `mach bootstrap` and only ensure Rust targets + update `upstream.env`.

## 4. Apply the API 23 & Corsac Patch Series

Check that all patches in `patches/series` apply cleanly without mutating `upstream/gecko`:

```bash
./scripts/apply-patches.sh --check
```

Then apply the ordered patch series onto the pinned `ESR_COMMIT`:

```bash
./scripts/apply-patches.sh
```

See [PATCH_SERIES.md](PATCH_SERIES.md) for the purpose of each patch.

## 5. Build the Single-ABI GeckoView AAR

Copy `mozconfig` into `upstream/gecko/mozconfig`, run `./mach build` + `./mach gradle :geckoview:assembleRelease`, and export the single-ABI `armeabi-v7a` artifact to `app/libs/geckoview-corsac-armv7.aar`:

```bash
./scripts/build-geckoview.sh
```

Build the 16 KB-aligned `arm64-v8a` AAR with:

```bash
./scripts/build-geckoview.sh --abi=arm64-v8a
```

Both `mozconfig` and `mozconfig-arm64` enable LLVM `21.1.8` cross-language LTO (`--enable-lto=cross`) with API-23-safe LLD layout flags (`-Wl,--icf=safe`, `-Wl,-z,keep-text-section-prefix`, `-Wl,--pack-dyn-relocs=android`, `-Wl,-O2`). `armeabi-v7a` tunes with `-mfpu=neon -mthumb -mtune=cortex-a53 -fomit-frame-pointer`; `arm64-v8a` tunes with `-march=armv8-a -mtune=cortex-a76` and `-Wl,-z,max-page-size=16384` for 16 KB page alignment. When a cross-PGO profile is active, both ABIs enable LLVM 21 ExtTSP block placement (`-mllvm -enable-ext-tsp-block-placement=true`), and `arm64-v8a` additionally enables Machine Function Splitting (`-mllvm -enable-split-machine-functions`, disable with `CORSAC_ENABLE_MFS=0`). Never use `--pack-dyn-relocs=relr`, which requires Android 9 (API 28+). On high-RAM hosts you can opt into full cross-LTO with `CORSAC_LTO_MODE=cross,full`.

For per-ABI cross-language C++ and Rust PGO (profiles isolated under `upstream/pgo-profiles/armv7/` and `upstream/pgo-profiles/arm64/`):

```bash
./scripts/build-geckoview-pgo.sh --generate --abi=arm64-v8a
./scripts/build-geckoview-pgo.sh --collect --abi=arm64-v8a
./scripts/build-geckoview-pgo.sh --use --abi=arm64-v8a
```

`--collect` runs Speedometer 3.1, StyleBench, ARES-6, Talos, a local multi-page PDF.js sample, a DOM/CSS workload modeling cosmetic filtering and dynamic re-theming, and (unless `--skip-online` is passed) Wikipedia, GitHub, YouTube mobile, Reddit, and Gemini. Both `--collect` and `--use` assert that `Patch 0014` (`omni.ja` trimming) is applied so PGO jarlog ordering packs live startup entries without dead files.

For optional two-stage Clang 21 context-sensitive PGO (CS-PGO, keeping ThinLTO safe on 16 GiB RAM + 16 GiB swap hosts) after stage-1 collection:

```bash
./scripts/build-geckoview-pgo.sh --generate --cs-pgo --abi=arm64-v8a
./scripts/build-geckoview-pgo.sh --collect --cs-pgo --abi=arm64-v8a
./scripts/build-geckoview-pgo.sh --use --cs-pgo --abi=arm64-v8a
```

To benchmark Speedometer 3.1 locally over `adb reverse` (optionally comparing side-by-side against Firefox):

```bash
./scripts/bench-speedometer.sh --runs 3 --compare-firefox
```

To re-run only the Gradle AAR packaging step after an existing native build, pass `--no-build`.

## 6. Run Mandatory API 23 Engine Audits

Every newly built `app/libs/geckoview-corsac-armv7.aar` must pass all three engine audits before building or releasing Corsac:

```bash
./scripts/audit-aar.sh
./scripts/audit-symbols.sh
./scripts/audit-dex-api23.sh
```

- `audit-aar.sh` — verifies `minSdk=23`, ABI-only ELF libraries (`ELF32 ARM` or 16 KB-aligned `ELF64 AArch64`), prohibits `DT_ANDROID_RELR` (`0x6fffe000`) and unguarded API-28+ `DT_RELR` (`0x24`) lacking a `DT_INIT` `relrhack` self-relocator, required `libxul.so`/`libmozglue.so`, and clean resource branding.
- `audit-symbols.sh` — checks `DT_NEEDED` and undefined dynamic symbols against the NDK `r29` API 23 sysroot (blocking API 24+ libs and `@LIBC_N`..`@LIBC_V` symbol versions).
- `audit-dex-api23.sh` — scans `classes.jar` bytecode against `platforms/android-23/android.jar` to confirm zero unguarded API 24+ framework references.

### Optional: Build & Smoke-Test `geckoview_example`

```bash
./scripts/build-geckoview-example.sh
adb install -r upstream/obj-corsac-armv7/gradle/build/mobile/android/geckoview_example/outputs/apk/debug/*.apk
```

## 7. Build & Test the Corsac Android App

Run the XML API 23 & ultra-sharp design audit, unit tests, and debug build:

```bash
./scripts/audit-xml-api23.sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Install on a connected Android 6.0.1+ (`API 23+`) device and run smoke/instrumentation checks:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
./scripts/device-smoke-test.sh
./gradlew :app:connectedDebugAndroidTest
```

Build a local R8-minified, debuggable verification APK (no release keystore required):

```bash
./gradlew :app:assembleReleaseDebuggable
```

Stop idle Gradle daemons when finished to free RAM:

```bash
./gradlew --stop
```

## 8. Build an Unsigned or Signed Release (`scripts/build-release.sh`)

`scripts/build-release.sh` chains hygiene, SPDX, AAR, native symbol, XML API 23, Gradle `clean` + `testDebugUnitTest` + `lintRelease` + `assembleRelease`, `audit-apk.sh`, v1/v2 `apksigner verify` (when signed), `generate-mpl-source-manifest.sh`, and `SHA256SUMS` verification.

Unsigned contributor build:

```bash
./scripts/build-release.sh
```

Signed release build (credentials are read exclusively from environment variables — never commit keystores or passwords):

```bash
export CORSAC_KEYSTORE_PATH="/path/to/release.keystore"
export CORSAC_KEYSTORE_PASSWORD="..."
export CORSAC_KEY_ALIAS="..."
export CORSAC_KEY_PASSWORD="..."
./scripts/build-release.sh
```

Pass `--skip-clean` to omit the Gradle `clean` task during iterative checks.

Artifacts are staged under `dist/` (gitignored):
- `dist/corsac-<versionName>-armeabi-v7a-release.apk`
- `dist/MPL-2.0-SOURCE-OFFER.txt`
- `dist/SHA256SUMS`

Verify checksums anytime with:

```bash
(cd dist && sha256sum -c SHA256SUMS)
```

## 9. Repository Hygiene & Task Runner

Run the repository hygiene and `SPDX-License-Identifier: MPL-2.0` checks before committing changes:

```bash
./scripts/tasks.sh check
```

Never commit `app/libs/*.aar`, `upstream/`, `dist/`, `*.apk`, `*.keystore`, `*.jks`, or IDE metadata (`.idea/`, `.vscode/`, `*.code-workspace`, `local.properties`).
