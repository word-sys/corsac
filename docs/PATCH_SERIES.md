<!-- SPDX-License-Identifier: MPL-2.0 -->
# Corsac API 23 Patch Series

## Overview

Corsac never vendors Mozilla Gecko source code. All Android API 23 (`armeabi-v7a`) compatibility changes, unofficial branding overrides, and 3 GB RAM default preferences live as a numbered Git patch series under `patches/`, ordered by `patches/series`.

| Field | Value |
| --- | --- |
| Upstream Branch | `esr153` |
| Baseline Tag | `FIREFOX_153_9_0esr_RELEASE` |
| Baseline Commit | `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` |
| Apply Script | `./scripts/apply-patches.sh` (`--check` validates in a temporary worktree) |
| Export Script | `./scripts/export-patches.sh` |
| Post-Rebase Audits | `./scripts/audit-symbols.sh`, `./scripts/audit-dex-api23.sh`, `./scripts/audit-aar.sh` |

## Patches

### `0001-lower-android-min-sdk-to-23-in-moz-configure.patch`
- **Bugzilla:** `1982312` / `1978592`
- **Purpose:** Lower the Gecko build-system Android minimum SDK and target version floor from 26 to 23, and skip emulator/bundletool/AVD requirements when tests are disabled.
- **Files Touched:**
  - `build/moz.configure/android-ndk.configure`
  - `build/moz.configure/android-sdk.configure`
- **API 23 Fallback:** Sets `min_sdk_version` and `min_android_version()` to `23` and gates `android_emulator`, `android_bundletool`, and `android_avd` under `when="--enable-tests"`.
- **Rebase Notes:** If upstream renames SDK option functions or moves test-only tool checks, re-anchor on the `min_sdk_version` and `min_android_version` definitions and verify `./mach configure` targets `arm-linux-androideabi23`.

### `0002-lower-geckoview-gradle-and-manifest-minsdk-23.patch`
- **Bugzilla:** `1982312` / `1978592`
- **Purpose:** Align Gradle project configuration and fallback `minSdkVersion` values with API 23.
- **Files Touched:**
  - `build.gradle`
  - `mobile/android/android-components/.config.yml`
- **API 23 Fallback:** Lowers `minSdkVersion` in `.config.yml` and the `build.gradle` fallback expression (`?: 23`).
- **Rebase Notes:** Keep changes strictly to the `minSdkVersion` defaults; confirm `AndroidManifest.xml` inside the built `.aar` reports `android:minSdkVersion="23"` via `./scripts/audit-aar.sh`.

### `0003-set-ndk-android-api-23-target-triple.patch`
- **Bugzilla:** `1982312`
- **Purpose:** Ensure C/C++, assembly, linker, and Rust build steps consistently target NDK API level 23.
- **Files Touched:**
  - `build/moz.configure/android-ndk.configure`
  - `config/makefiles/rust.mk`
- **API 23 Fallback:** Exports `ANDROID_VERSION` (as `str`) and `ANDROID_SYSROOT`, adds `-D__ANDROID_API__=23` to `asflags`, adds `-L.../23` to `ldflags`, and exports `ANDROID_API_LEVEL` / `MOZ_ANDROID_API_LEVEL` in `rust.mk`.
- **Rebase Notes:** Watch for `set_config("ANDROID_VERSION", ...)` type errors (must be stringified) and conflicts with Patch `0011` in `config/makefiles/rust.mk`.

### `0004-guard-notification-channel-api26.patch`
- **Bugzilla:** `1978592`
- **Purpose:** Prevent `NoClassDefFoundError` / `NoSuchMethodError` on API 23–25 for notification channels in `geckoview_example`.
- **Files Touched:**
  - `mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/ExampleCrashHandler.java`
  - `mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java`
- **API 23 Fallback:** Wraps `NotificationChannel` creation and channel-ID `Notification.Builder` usage behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O`, using the legacy constructor on API 23–25.
- **Rebase Notes:** Straightforward `SDK_INT` guards; re-check any newly added notifications in `geckoview_example`.

### `0005-guard-autofill-framework-api26.patch`
- **Bugzilla:** `1978592`
- **Purpose:** Guard the Android 8.0 Autofill framework so GeckoView runs safely on API 23–25.
- **Files Touched:**
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/Autofill.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoView.java`
- **API 23 Fallback:** Guards `AutofillManager`, `AutofillValue`, `AndroidAutofillDelegate` instantiation, `GeckoView.autofill()`, and `Autofill.fillViewStructure()` behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O`, and annotates `GeckoView.AndroidAutofillDelegate` with `@RequiresApi(Build.VERSION_CODES.O)`.
- **Rebase Notes:** After rebasing, run `./scripts/audit-dex-api23.sh` to verify no new unguarded `android/view/autofill/*` calls slipped in.

### `0006-guard-foreground-service-and-audio-focus-api26.patch`
- **Bugzilla:** `1978592`
- **Purpose:** Guard API 26 foreground-service startup APIs in `CrashHandler`.
- **Files Touched:**
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/CrashHandler.java`
- **API 23 Fallback:** Guards `context.startForegroundService()` and `/system/bin/am start-foreground-service` behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O`, falling back to `context.startService()` and `am startservice`. Audio focus in `esr153` is already legacy-compatible.
- **Rebase Notes:** Re-audit `CrashHandler` and any new service launchers if upstream adds foreground-service call sites.

### `0007-guard-java-nio-fonts-and-adaptive-icon-api26.patch`
- **Bugzilla:** `1978592`
- **Purpose:** Guard API 24–26 Android framework calls and replace API 24–30 Java standard library calls across GeckoView.
- **Files Touched:**
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/Clipboard.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoAppShell.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoDragAndDrop.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/crashhelper/CrashHelper.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/util/WebAuthnUtils.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoInputConnection.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoPreferenceController.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoRuntimeSettings.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoSession.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/IPProtectionController.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/SessionAccessibility.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/WebExtension.java`
  - `mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java`
- **API 23 Fallback:**
  - Framework guards (`SDK_INT` checks): `Display.isHdr()` / `getHdrCapabilities()`, `LocaleList.getDefault()`, `PointerIcon`, `GeckoDragAndDrop`, `PictureInPictureParams`, `ClipDescription.setExtras()` / `getTimestamp()`, `Location.hasVerticalAccuracy()` / `getVerticalAccuracyMeters()`, `InputMethodSubtype.getLanguageTag()` (falls back to `getLocale()`), `Os.setsockoptInt()`, `AccessibilityNodeInfo.setHintText()`, and `DocumentsContract.isTreeUri()`.
  - Annotations: `@RequiresApi(N)` on `GeckoInputConnection.closeConnection()` and `@RequiresApi(N_MR1)` on `GeckoInputConnection.commitContent()`.
  - Java stdlib replacements: `List.of` → `Collections.singletonList` / `Collections.unmodifiableList(Arrays.asList(...))` / `Collections.emptyList()`, `String.join` → `TextUtils.join`, `Arrays.stream` / `ArrayList.stream` → `for` loops, and `java.util.function.Consumer` → private `DelegateAction` interface.
- **Rebase Notes:** Largest Java patch; resolve hunk-by-hunk and always re-run `./scripts/audit-dex-api23.sh` on the rebuilt `.aar` to catch newly introduced `List.of`, `String.join`, streams, or API 24+ framework calls.

### `0008-guard-android-mediacodec-and-surface-api24-26.patch`
- **Bugzilla:** `1982312` / `1978592`
- **Purpose:** Guard native/Java media, `AHardwareBuffer`, `MediaCodec`, and HLS API 24–26 dependencies.
- **Files Touched:**
  - `dom/media/eme/mediadrm/MediaDrmRemoteCDMParent.cpp`
  - `gfx/layers/AndroidHardwareBuffer.cpp`
  - `media/ffvpx/libavcodec/mediacodec_wrapper.c`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/CodecProxy.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/GeckoHlsPlayer.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/GeckoHlsVideoRenderer.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/HttpChannelDataSource.java`
  - `mobile/android/geckoview/src/main/java/org/mozilla/gecko/media/Sample.java`
  - `widget/android/nsWindow.cpp`
- **API 23 Fallback:** Uses `__builtin_available(android 26, *)` around `AHardwareBuffer_*` and `AMediaCodec_setParameters` (returning `AVERROR(ENOSYS)` on API < 26); shims `AMediaCodecCryptoInfo_setPattern` via `dlsym(RTLD_DEFAULT, ...)`; guards `MediaCodec.CryptoInfo.Pattern` behind `SDK_INT >= N`; replaces `List.stream`, `Optional`, and `Map.computeIfAbsent` in HLS Java classes with loops/null-checks.
- **Rebase Notes:** Clang's `-Werror=unguarded-availability` flags new API 24+ NDK calls; note that `AMediaCodecCryptoInfo_setPattern` presented as a linker error rather than a compiler warning, so always re-run `./scripts/audit-symbols.sh` after rebasing.

### `0009-disable-or-shim-aaudio-and-asharedmemory-native.patch`
- **Bugzilla:** `1982312`
- **Purpose:** Remove hard runtime dependency on `ASharedMemory_*` (API 26+) in shared memory IPC.
- **Files Touched:**
  - `ipc/glue/SharedMemoryPlatform_android.cpp`
- **API 23 Fallback:** Resolves `ASharedMemory_create` and `ASharedMemory_setProt` dynamically via `dlsym`, falling back to `/dev/ashmem` ioctls on API 23–25. `media/libcubeb/src/cubeb_aaudio.cpp` already uses `dlopen("libaaudio.so")` + `dlsym` and gates `api_level <= 30`.
- **Rebase Notes:** Verify `audit-symbols.sh` reports zero `DT_NEEDED: libaaudio.so` and zero strong undefined `ASharedMemory_*` symbols.

### `0010-audit-and-shim-bionic-api24-26-cpp-symbols.patch`
- **Bugzilla:** `1982312`
- **Purpose:** Guard C/C++ Bionic symbols introduced in API 24–26.
- **Files Touched:**
  - `js/src/threading/posix/PosixThread.cpp`
  - `netwerk/sctp/src/netinet/sctp_bsd_addr.c`
  - `netwerk/sctp/src/user_recv_thread.c`
- **API 23 Fallback:** Guards `pthread_getname_np` and `getifaddrs` / `freeifaddrs` with `#if __ANDROID_API__` checks and API 23 safe fallbacks.
- **Rebase Notes:** After any `esr153` update or NSS/usrsctp import, run `./scripts/audit-symbols.sh` on all bundled `.so` libraries and fold any new API > 23 strong undefined symbols here.

### `0011-audit-and-shim-rust-crates-api23.patch`
- **Bugzilla:** `1982312`
- **Purpose:** Pass explicit Android API level macros to Rust C/C++ build scripts and harden vendored `ashmem`.
- **Files Touched:**
  - `config/makefiles/rust.mk`
  - `third_party/rust/ashmem/src/lib.rs`
  - `third_party/rust/ashmem/.cargo-checksum.json`
- **API 23 Fallback:** Appends `-D__ANDROID_API__=$(ANDROID_VERSION)` to `CFLAGS_` / `CXXFLAGS_` in `rust.mk` and opens `/dev/ashmem` with `O_CLOEXEC`.
- **Rebase Notes:** When modifying any file under `third_party/rust/ashmem/`, recompute its SHA-256 entry in `.cargo-checksum.json` or Cargo will refuse to build. Resolve `config/makefiles/rust.mk` after Patch `0003`.

### `0012-corsac-unofficial-branding-and-geckoview-prefs.patch`
- **Bugzilla:** N/A (Corsac branding and 3 GB RAM tuning)
- **Purpose:** Apply unofficial `Corsac` display branding and low-RAM ARMv7 default Gecko preferences with telemetry disabled.
- **Files Touched:**
  - `mobile/android/app/geckoview-prefs.js`
  - `mobile/android/branding/unofficial/configure.sh`
  - `mobile/android/branding/unofficial/locales/en-US/brand.ftl`
  - `mobile/android/branding/unofficial/locales/en-US/brand.properties`
- **API 23 Fallback:** Strips official product names in unofficial branding; caps `dom.ipc.processCount` to `2`, disables `dom.ipc.processPrelaunch.enabled`, disables telemetry/Nimbus/Pocket prefs, and keeps WebExtensions enabled.
- **Rebase Notes:** Re-check any newly added upstream telemetry or prelaunch prefs in `geckoview-prefs.js` and re-run `./scripts/audit-aar.sh` to confirm zero branding leaks.

### `0013-note4-gpu-webrender-compatibility.patch`
- **Bugzilla:** N/A (API 23 Mali-T760 / Adreno 420 WebRender compatibility)
- **Purpose:** Guard WebRender shader and partial-present defaults on Android 6.0.1 GPUs without bypassing Gecko's `GfxInfo` blocklists.
- **Files Touched:**
  - `mobile/android/app/geckoview-prefs.js`
- **API 23 Fallback:** Keeps `use-optimized-shaders: false`, `max-partial-present-rects: 0`, and `allow-partial-present-buffer-age: false` (verified on `SM-N910C`), while leaving `gfx.webrender.all` and `gfx.webrender.program-binary-disk` unset so `GfxInfo.cpp` hardware WebRender and Adreno 3xx shader-cache blocklists stay active.
- **Rebase Notes:** Keep synced with `GeckoRuntimeManager.LEGACY_LOW_RAM_TUNING`.

### `0014-trim-unused-omni-ja-assets.patch`
- **Bugzilla:** N/A (Corsac `omni.ja` size and bloat reduction)
- **Purpose:** Exclude desktop/unused ML, translations, certificate viewer, DevTools compatibility dataset, non-English hyphenation dictionaries, telemetry/Glean pages, vendored `d3.js`/React/Redux libraries, desktop PiP/NewTab/ML actors, and desktop print UI assets from Android GeckoView `omni.ja`.
- **Files Touched:**
  - `mobile/android/app/geckoview-prefs.js`
  - `intl/locales/moz.build`
  - `toolkit/components/translations/moz.build`
  - `toolkit/components/translations/jar.mn`
  - `toolkit/components/ml/jar.mn`
  - `toolkit/components/ml/actors/moz.build`
  - `toolkit/components/certviewer/jar.mn`
  - `toolkit/components/printing/jar.mn`
  - `toolkit/content/jar.mn`
  - `toolkit/actors/moz.build`
  - `toolkit/modules/moz.build`
  - `devtools/shared/compatibility/dataset/moz.build`
  - `devtools/server/actors/compatibility/compatibility.js`
- **Details:** Sets `browser.translations.enable: false` and `browser.ml.enable: false`; guards non-`en-US` `hyphenation/*.dic`, `cld-worker.js{.mem}`, heavy translations/ML/certviewer bundles, `MLEngineParent`/`MLEngineChild`, `aboutTelemetry.*`/`aboutGlean.*`, `d3.js`, vendored React/Redux (`Redux.sys.mjs`, `react.js`, `react-dom.js`, `prop-types.js`, `react-transition-group.js`, `redux.js`, `react-redux.js`), `PictureInPictureChild.sys.mjs`, `NewTabUtils.sys.mjs`, desktop print UI assets (`print.js`, `print.html`, `print.css`, `printPagination.css`, `printPreview.css`, `printPreviewPagination.js`, `printUtils.js`, `toggle-group.css`), and `css-properties.json` (`try/catch` fallback in `compatibility.js`) behind `CONFIG["MOZ_BUILD_APP"] != "mobile/android"` / `#ifndef ANDROID`. Preserves `hyph_en_US.dic`, `PrintingChild.sys.mjs`, `simplifyMode.css`, `lit.all.mjs`, `chrome/devtools/modules/*`, `onecrl.json`, PDF.js fallback scripts (`*_nowasm_fallback.js`), Reader Mode, `about:config`, remote debugging protocol, WebGL2, and WebExtensions.
- **Rebase Notes:** Guard `toolkit/components/certviewer/jar.mn` entries (never remove `JAR_MANIFESTS` from `certviewer/moz.build`, or Gecko's emitter aborts). Keep `content/global/simplifyMode.css` outside `#ifndef ANDROID` in `toolkit/components/printing/jar.mn` because `PrintingChild.sys.mjs` loads it.

### `0015-guard-editorinfo-contentmimetypes-api25.patch`
- **Bugzilla:** N/A (API 23–24 `contenteditable` IME crash fix)
- **Purpose:** Prevent `java.lang.NoSuchFieldError: EditorInfo.contentMimeTypes` when focusing rich-text `contenteditable` prompt inputs (e.g., Gemini, ChatGPT, Notion, Gmail) on Android 6.0.1 / 7.0 (API 23–24).
- **Files Touched:**
  - `mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoEditable.java`
- **API 23 Fallback:** Guards `outAttrs.contentMimeTypes` behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1`.
- **Rebase Notes:** Verified by `scripts/audit-dex-api23.sh` (instruction-offset guard check).

### `0016-universal-android-gpu-webrender-compat.patch`
- **Bugzilla:** `1843749` / `1847319` / `1714227` / `1248183` (Universal Android GPU WebRender & Canvas2D safety)
- **Purpose:** Fix black/corrupted WebRender tiles on `Adreno (TM) 3xx` GPUs (verified on `SM-P550` / `Adreno 306` `V@145.0`) and harden `GfxInfo` blocklists across legacy Android GPUs.
- **Files Touched:**
  - `gfx/wr/webrender/src/device/gl.rs`
  - `widget/android/GfxInfo.cpp`
- **Details:** Disables `GL_QCOM_tiled_rendering` for all `is_adreno_3xx` (expanded from `Adreno (TM) 308` only), extends `requires_alpha_target_full_clear` to `is_adreno_3xx || is_adreno_4xx`, blocks `FEATURE_WEBRENDER_OPTIMIZED_SHADERS` on `Adreno (TM) 3xx`, and extends `FEATURE_CANVAS2D_ACCELERATION` blocklisting to `Mali-4xx`, `PowerVR Rogue G6110`, and `Vivante GC7000UL`.
- **Rebase Notes:** Check whether upstream broadens `supports_qcom_tiled_rendering` or `requires_alpha_target_full_clear` in `device/gl.rs` on future ESR updates.

### `0017-enable-android-cs-pgo-profraw-dump.patch`
- **Bugzilla:** N/A (Android two-stage Context-Sensitive PGO profile flushing)
- **Purpose:** Enable `XRE_WriteLLVMProfData()` (`__llvm_profile_dump()`) and clean Android parent/content/utility shutdown during Stage-2 CS-PGO instrumented builds (`--enable-profile-use=cross` + `-fcs-profile-generate`), where Gecko's `MOZ_PROFILE_GENERATE` macro is otherwise undefined.
- **Files Touched:**
  - `toolkit/xre/Bootstrap.h`
  - `toolkit/xre/Bootstrap.cpp`
  - `mozglue/android/APKOpen.cpp`
  - `dom/ipc/ContentParent.cpp`
  - `xpcom/base/nscore.h`
  - `modules/libpref/init/StaticPrefList.yaml`
- **Details:** Extends the `#ifdef MOZ_PROFILE_GENERATE` guards with `|| defined(CORSAC_CS_PROFILE_GENERATE)` (`!defined(CORSAC_CS_PROFILE_GENERATE)` in `ContentParent::MarkAsDead()` and `StaticPrefList.yaml`'s `toolkit.shutdown.fastShutdownStage`, plus `NS_FREE_PERMANENT_DATA` in `xpcom/base/nscore.h` so child processes return instead of calling `ProcessChild::QuickExit()` / `_exit(0)`). Has zero effect on standard or release builds unless `-DCORSAC_CS_PROFILE_GENERATE` is explicitly supplied.
- **Rebase Notes:** Re-verify no new Android-only `MOZ_PROFILE_GENERATE` guards were introduced under `toolkit/xre/`, `mozglue/android/`, `dom/ipc/`, `xpcom/base/`, or `StaticPrefList.yaml`.

## Point-Release Rebase Procedure

1. Update `ESR_TAG` and `ESR_COMMIT` in `upstream.env`.
2. Fetch the new commit via `./scripts/fetch-esr153.sh`.
3. Run `./scripts/apply-patches.sh` and resolve any rejects patch-by-patch in order `0001` → `0017`.
4. Update `.cargo-checksum.json` if Patch `0011` touches a bumped vendored crate.
5. Export clean patches with `./scripts/export-patches.sh` and verify replay with `./scripts/apply-patches.sh --check`.
6. Rebuild with `./scripts/build-geckoview.sh` and re-run all three audits:
   - `./scripts/audit-symbols.sh app/libs/geckoview-corsac-armv7.aar`
   - `./scripts/audit-dex-api23.sh app/libs/geckoview-corsac-armv7.aar`
   - `./scripts/audit-aar.sh app/libs/geckoview-corsac-armv7.aar`
