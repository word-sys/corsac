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
| AAR Size (compressed) | `78,396,772` bytes |
| AAR SHA-256 | `8355024026081866ddb995f513dd75e54d847b1ce18c990adcf09da796cca0d5` |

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
