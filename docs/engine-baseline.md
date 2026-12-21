<!-- SPDX-License-Identifier: MPL-2.0 -->
# Corsac Engine Baseline

## Upstream & Build Metadata

| Field | Value |
| --- | --- |
| Branch | `esr153` |
| Tag | `FIREFOX_153_9_0esr_RELEASE` |
| Commit | `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` |
| Target ABI | `armeabi-v7a` (`arm-linux-androideabi`) |
| Android Min SDK | `23` |
| Android NDK | `r29` |
| Artifact | `app/libs/geckoview-corsac-armv7.aar` |
| AAR Size (compressed) | `78,396,347` bytes |
| AAR SHA-256 | `11571f5cd2db3bb308afe09076555df2c5612982098e69b9c40c9f886f222872` |

## Bionic Symbol Audit

Command: `./scripts/audit-symbols.sh app/libs/geckoview-corsac-armv7.aar`

Result: `PASS` (`11 libraries checked`, zero forbidden `DT_NEEDED` libraries, zero API > 23 strong undefined symbols).

### Stripped Native Libraries (`jni/armeabi-v7a/`)

| Library | Stripped Size (bytes) | Symbol Audit |
| --- | ---: | --- |
| `libclearkey.so` | `94,752` | OK |
| `libfreebl3.so` | `637,824` | OK |
| `libgkcodecs.so` | `6,669,956` | OK |
| `liblgpllibs.so` | `254,200` | OK |
| `libmozavcodec.so` | `1,809,996` | OK |
| `libmozavutil.so` | `325,060` | OK |
| `libmozglue.so` | `949,196` | OK |
| `libnss3.so` | `1,900,152` | OK |
| `libplugin-container.so` | `3,244` | OK |
| `libsoftokn3.so` | `207,408` | OK |
| `libxul.so` | `116,620,500` | OK |
| **Total (uncompressed)** | **`129,472,288`** | **PASS** |

## Bytecode API 23 Audit

Command: `./scripts/audit-dex-api23.sh app/libs/geckoview-corsac-armv7.aar`

Result: `PASS` (`1267 classes`, `207 guarded API>23 refs`, `1 allowlisted`, `0 unguarded`).

- Allowlisted hidden API <= 23 symbol: `android.os.Process.isIsolated()Z` (API 16+ hidden framework method unhidden in API 28, annotated `@SuppressLint("NewApi")` in `GeckoAppShell.isIsolatedProcess()`).
- Fixes folded into patches:
  - **Patch `0005`:** Annotated `GeckoView.AndroidAutofillDelegate` with `@RequiresApi(Build.VERSION_CODES.O)`.
  - **Patch `0007`:** Guarded `ClipDescription.setExtras`/`getTimestamp`, `Location.hasVerticalAccuracy`/`getVerticalAccuracyMeters`, `InputMethodSubtype.getLanguageTag`, `Os.setsockoptInt`, `AccessibilityNodeInfo.setHintText`, `DocumentsContract.isTreeUri`; annotated `GeckoInputConnection.closeConnection()` (`N`) and `commitContent()` (`N_MR1`); replaced `List.of`, `String.join`, `Arrays.stream`/`ArrayList.stream`, and `java.util.function.Consumer` in `GeckoRuntimeSettings`, `GeckoPreferenceController`, `GeckoSession`, `WebExtension`, `IPProtectionController`, and `WebAuthnUtils`.
  - **Patch `0008`:** Replaced `List.stream`, `Optional`, and `Map.computeIfAbsent` in `GeckoHlsPlayer`, `GeckoHlsVideoRenderer`, and `HttpChannelDataSource`.

## Phase 3 Baseline Freeze

| Metric / Gate | Result | Timestamp (UTC) |
| --- | --- | --- |
| `ESR_COMMIT` | `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1` (`FIREFOX_153_9_0esr_RELEASE`) | `2026-12-21T18:43:26Z` |
| Clean Patch Replay (`./scripts/apply-patches.sh`) | PASS (`12/12` patches applied, `0` rejects) | `2026-12-21T18:43:26Z` |
| AAR SHA-256 (`app/libs/geckoview-corsac-armv7.aar`) | `11571f5cd2db3bb308afe09076555df2c5612982098e69b9c40c9f886f222872` | `2026-12-21T18:43:23Z` |
| AAR Size (bytes) | `78,396,347` | `2026-12-21T18:43:23Z` |
| `jni/armeabi-v7a/libxul.so` Stripped Size (bytes) | `116,620,500` | `2026-12-21T18:43:23Z` |
| `audit-symbols.sh` | PASS (`11 libraries checked`, `0` forbidden libs, `0` API > 23 strong UND) | `2026-12-21T18:43:27Z` |
| `audit-dex-api23.sh` | PASS (`1267 classes`, `207 guarded API>23 refs`, `1 allowlisted`, `0 unguarded`) | `2026-12-21T18:43:27Z` |
| `audit-aar.sh` | PASS (`minSdk=23`, `abi=armeabi-v7a`, `11 ELF32 ARM libs`, `res=clean`) | `2026-12-21T18:43:23Z` |
