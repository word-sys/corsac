<!-- SPDX-License-Identifier: MPL-2.0 -->
# Galaxy Note 4 (Android 6.0.1) Hardware Bring-Up

## Device Under Test

| Field | Value |
| --- | --- |
| Model | `SM-N910C` |
| Device | `trelte` (Exynos 5433, Mali-T760) |
| Android Version | `6.0.1` |
| SDK / API Level | `23` |
| Primary ABI | `armeabi-v7a` |
| Build Fingerprint | `samsung/treltexx/trelte:6.0.1/MMB29K/N910CXXS2DRI2:user/release-keys` |
| Engine Base | `esr153` (`FIREFOX_153_9_0esr_RELEASE`, `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`) |
| `geckoview-corsac-armv7.aar` SHA-256 | `11571f5cd2db3bb308afe09076555df2c5612982098e69b9c40c9f886f222872` |
| `geckoview_example-debug.apk` SHA-256 | `4ca00e39e5393d49f5228a166461f825c2aa9c879681db188f5ca322d0feb2b5` |

## Step 047 — Cold Start & Dynamic Linker Verification

- **Verdict:** `PASS` (Cold Start)
- **Command:**
  `./scripts/device-smoke-test.sh --activity org.mozilla.geckoview_example.GeckoViewActivity --log-out /tmp/corsac-step047-logcat.txt upstream/obj-corsac-armv7/gradle/build/mobile/android/geckoview_example/outputs/apk/debug/geckoview_example-debug.apk org.mozilla.geckoview_example`
- **Install:** `153545414` bytes pushed in `22.092s` (`6.6 MB/s`), `Success`.
- **Launch Timing:** `ThisTime: 623 ms`, `TotalTime: 623 ms`, `WaitTime: 654 ms` (`Displayed org.mozilla.geckoview_example/.GeckoViewActivity: +623ms`).
- **Gecko Lifecycle:** `LAUNCHED` → `MOZGLUE_READY` → `LIBS_READY` → `JNI_READY` → `PROFILE_READY` → `RUNNING`.
- **Logcat Verdict:** `PASS` — `0` `UnsatisfiedLinkError`, `0` `NoSuchMethodError`, `0` `VerifyError`, `0` `NoClassDefFoundError`, `0` `SIGSEGV`, `0` `SIGILL`, `0` `FATAL EXCEPTION`. Only benign API 23 linker warnings (`unused DT entry: type 0x24/0x23/0x25` for relative relocation tags) were observed.

### Live Processes (`adb shell ps`)

| PID | Process | RSS (kB) |
| ---: | --- | ---: |
| `7839` | `org.mozilla.geckoview_example` | `155344` |
| `7943` | `org.mozilla.geckoview_example:gpu_disable_art_image_` | `66336` |
| `8000` | `org.mozilla.geckoview_example:tab_disable_art_image_0` | `67944` |
