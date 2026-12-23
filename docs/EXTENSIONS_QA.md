# Corsac Extensions QA (Galaxy Note 4 / Android 6.0.1)

Reference device: Samsung Galaxy Note 4 (`SM-N910C`, `trelte`, Exynos 5433, 3 GB RAM, Android `6.0.1` / API `23`, `armeabi-v7a`, serial `4100fe9fe4b813f3`).

Debug APK size: `150,554,727` bytes (`app/build/outputs/apk/debug/app-debug.apk`).

---

## Gate 1 — uBlock Origin

uBlock Origin: PASS

- **Installed Version:** `1.78.0` (Raymond Hill), signed XPI installed directly from `https://addons.mozilla.org/en-US/android/addon/ublock-origin/`.
- **Date Verified:** `2026-12-22`
- **Test Page:** `https://adblock-tester.com/` (`d3ward.github.io/toolz/adblock` is archived and serves no ads).

| Check | Result | Evidence / Notes |
| --- | --- | --- |
| AMO `.xpi` intercept & native install prompt | PASS | `GeckoView:WebExtension:InstallPrompt` rendered sharp `0dp` `Add extension?` dialog for `uBlock Origin` `Version 1.78.0 · Raymond Hill` with readable `PermissionLabels` bullets (`Access your data for all websites`, `Read and modify privacy settings`, `Access browser tabs`, `Access browser activity during navigation`) and `Allow in private browsing` checkbox. Minor visual polish nit: checkbox text sits flush against the checkbox outline. |
| `ExtensionsFragment` & toolbar pin | PASS | Listed as enabled (`Version 1.78.0`) in `ExtensionsFragment`; `Pin to Toolbar` radio pinned the shield icon cleanly next to the tab counter. |
| Live blocked-request badge (toolbar & menu) | PASS | On `https://adblock-tester.com/`, both toolbar pinned badge (`content-desc="uBlock Origin (45)"`, sharp `0dp` badge rectangle) and Overflow Menu action row (`uBlock Origin (45)`) displayed live blocked request counts. |
| `ExtensionPopupDialogFragment` popup | PASS | Rendered cleanly inside sharp `0dp` bottom-docked popup header (`uBlock Origin`, expand, close): displayed `adblock-tester.com`, power button, `Blocked on this page: 45 (86%)`, `Domains connected: 1 out of 9`, `Blocked since install: 45 (73%)`, zapper, picker, report, and dashboard actions. |
| Power toggle off/on + reload | PASS | Toggling power OFF turned the toolbar shield grey (`uBlock Origin (off)`) and hid the badge; stayed `(off)` after reload. Re-enabling and reloading restored live filtering and badge (`uBlock Origin (44)`). |
| Element picker overlay | PASS | Tapping `Enter element picker mode` dismissed the popup and displayed uBlock Origin's dimmed element picker overlay and bottom toolbar over the page. |
| Dashboard tab via `WebExtension.TabDelegate` | PASS (after fix) | Initial run exposed a race where `CorsacExtensionTabDelegate.onNewTab` selected the new tab before `WebExtensionController.lambda$newTab$16` opened the returned `GeckoSession`, causing `SessionPool.acquire()` to discard the pending session and show `about:blank`. Fixed by tracking `pendingOpenTabIds` in `SessionPool` and polling `session.isOpen` in `CorsacExtensionTabDelegate.selectTabWhenOpened()` (with regression unit test in `SessionPoolTest`). Re-verified on Note 4: tapping `Open the dashboard` opened `moz-extension://63184aef-55c2-4dff-a995-9b011b309c27/dashboard.html#settings.html` in a new tab rendering `Settings | Filter lists | My filters`. |
| Ad blocking on test page | PASS | Blocked `44–45` requests (`86%` blocked on initial load of `adblock-tester.com`, `1 out of 9` domains connected). |
| Persistence across force-stop & APK reinstall | PASS | After `install -r` + `am force-stop io.github.word_sys.corsac` + cold launch to `https://adblock-tester.com/`, uBlock Origin remained installed, enabled, and pinned, re-attached delegates automatically, and displayed live badge `uBlock Origin (44)` on first load. |
| Memory (main process PSS) | PASS | `192,236 KB` (~`187.7 MB`) TOTAL PSS (`6,480 KB` swap) with uBlock Origin active and dashboard tab open. |
| Crash / fatal logcat check | PASS | `ZERO_FATAL_SIGNATURES` (`FATAL EXCEPTION` / `AndroidRuntime`). |

---

## Gate 2 — Dark Reader

Dark Reader: PASS

- **Installed Version:** `4.9.138` (`Dark Reader Ltd`), signed XPI installed directly from `https://addons.mozilla.org/en-US/android/addon/darkreader/`.
- **Date Verified:** `2026-12-23`
- **Test Page:** `https://example.com/` (baseline light page before Dark Reader install).

| Check | Result | Evidence / Notes |
| --- | --- | --- |
| AMO `.xpi` intercept & native install prompt | PASS | `GeckoView:WebExtension:InstallPrompt` rendered sharp `0dp` `Add extension?` dialog for `Dark Reader` `Version 4.9.138 · Dark Reader Ltd` with readable `PermissionLabels` bullets (`Access your data for all websites`, `Access browser tabs`) and `Allow in private browsing` checkbox. |
| `ExtensionsFragment` & Overflow Menu | PASS | Both `Dark Reader` (`4.9.138`) and `uBlock Origin` (`1.78.0`) listed enabled in `ExtensionsFragment` and Overflow Menu strip. |
| `ExtensionPopupDialogFragment` popup & expand toggle | PASS | Rendered cleanly inside sharp `0dp` bottom-docked popup header (`Dark Reader`, expand, close) with no clipping on 16:9 Note 4 screen; expand toggle switched cleanly between 72% height and full height. |
| Brightness & contrast sliders (no sheet dismiss) | PASS | Touch interaction changed **Brightness** `100% -> 72%` and **Contrast** `100% -> 127%` via tap on track; neither swipe nor tap dismissed `ExtensionPopupDialogFragment`. |
| Dynamic CSS re-theming live | PASS | Navigating to `https://example.com/` automatically turned the light `#FFFFFF` page dark live while keeping uBlock Origin `1.78.0` active and pinned. |
| Per-site toggle off/on | PASS | Tapping `✓ example.com` toggled to `× example.com` (`Disabled for current website`) and reverted the page behind the popup to light live; tapping again restored `✓ example.com` dark mode live. |
| Options UI / tab behavior | PASS (manifest note) | Dark Reader `4.9.138` omits `options_page` from its manifest (no `Options` button shown in `ExtensionsFragment`); all theme options (`Brightness`, `Contrast`, `Sepia`, `Grayscale`, `Colors`, `Font & more`, `Reset to defaults`) are accessible inside the expandable popup via `See all options`. In-popup `Help`/`Settings` buttons did not open a separate tab during test; `WebExtension.TabDelegate` new-tab handoff is verified PASS in Gate 1 with uBlock Origin dashboard. |
| Persistence across force-stop & reinstall | PASS (after fix) | Initial cold restart hit a real crash in `SessionHistoryDelegate.onHistoryStateChange` (`NullPointerException: getTitle(...) must not be null`, because GeckoView annotates `HistoryItem.getUri()`/`getTitle()` `@NonNull` in bytecode yet returns `null` at runtime). Guarded with `runCatching` null-safe reads in `SessionHistoryDelegate.kt`. Re-verified after `install -r` + `am force-stop` + cold launch to `https://example.com/`: zero crash, dark CSS applied automatically on cold start, and reopening Dark Reader popup confirmed **Brightness `72%`** and **Contrast `127%`** persisted. |
| Memory (RAM delta alongside uBlock Origin) | PASS | Baseline (`uBlock Origin 1.78.0` alone on `https://example.com/`): main process `145,369 KB` TOTAL PSS (`6,484 KB` swap). Dual-extension (`uBlock Origin 1.78.0` + `Dark Reader 4.9.138` on `https://example.com/`): main process `167,503 KB` TOTAL PSS (`0 KB` swap), delta **`+22,134 KB` (`+21.6 MB`)**. Multi-process snapshot (`dumpsys meminfo`): main `166,662 KB` + `:gpu_disable_art_image_` `144,314 KB` + `:tab_disable_art_image_3` `74,645 KB` + `:tab_disable_art_image_18` `35,299 KB` + `:tab_disable_art_image_12` `17,807 KB` = **`438,727 KB` (~`428.4 MB`)** total on 3 GB RAM. |
| Crash / fatal logcat check | PASS | `ZERO_FATAL_SIGNATURES` (`FATAL EXCEPTION`, `UnsatisfiedLinkError`, `NoClassDefFoundError`, `AndroidRuntime.*io.github.word_sys.corsac`). |

---

## Gate 3 — Local `.xpi` Sideload & Private Browsing Isolation

Local XPI Sideload: PASS
Private Isolation: PASS

- **Sideloaded Extension:** `Decentraleyes` `3.0.3` (`Thomas Rientjes`, Mozilla-signed `.xpi`, `7,546,518` bytes, pushed to `/storage/emulated/0/Download/corsac-sideload.xpi` and selected via Android 6.0.1 SAF `OpenDocument` picker).
- **Private Isolation Test Extension:** `Dark Reader` `4.9.138` on `https://example.com/` inside a Private tab.
- **Date Verified:** `2026-12-23`

| Check | Result | Evidence / Notes |
| --- | --- | --- |
| Local `.xpi` sideload via `INSTALL .XPI` (SAF picker) | PASS | Opened Android 6.0.1 `DocumentsUI` (`Show SD card` -> `Internal storage` -> `Download` -> `corsac-sideload.xpi`, `enabled="true"`). `ExtensionInstaller.installFromUri` triggered sharp `0dp` native `Add extension?` dialog for `Decentraleyes` `Version 3.0.3 · Thomas Rientjes` with readable `PermissionLabels` bullets (`Access your data for all websites`, `Read and modify privacy settings`, `Access browser activity during navigation`, `Access browser tabs`). After tapping `Add`, `Decentraleyes` appeared enabled (`ON`) in `ExtensionsFragment` and `menu_extensions_slot`. API 23 UX note: `DocumentsUI` `Downloads` root did not list `adb push` files and required `Show SD card` -> `Internal storage` -> `Download`. |
| Temp cache cleanup (`cache/xpi_install`) | PASS | `run-as io.github.word_sys.corsac ls -la cache/xpi_install` returned empty (`0` leftover `.xpi` files). |
| Disable / re-enable without restart | PASS | Toggling `Decentraleyes` switch `OFF` (`checked="false"`) immediately removed it from Overflow Menu `menu_extensions_slot` (`Dark Reader`, `uBlock Origin` only); toggling back `ON` (`checked="true"`) immediately restored it (`Dark Reader`, `Decentraleyes`, `uBlock Origin`) with no restart. |
| Private Browsing isolation (`Allow in private browsing` unchecked) | PASS | With `Dark Reader` unchecked in `ExtensionsFragment`, opening a `New private tab` (purple private toolbar) and loading `https://example.com/` rendered pure light (`#FFFFFF`), confirming execution was blocked in Private Browsing. |
| Private Browsing opt-in (`Allow in private browsing` checked) | PASS | Checking `Allow in private browsing` on `Dark Reader` (`checked="true"`) and reloading the same private tab immediately rendered full dark mode live. Restored checkbox back to unchecked afterward. |
| Clean uninstall (UI + profile data) | PASS | Tapping `Uninstall` opened sharp `0dp` confirmation dialog (`Uninstall extension?` / `Remove Decentraleyes from Corsac?`). Confirming removed `Decentraleyes` immediately from `ExtensionsFragment` (leaving `Dark Reader 4.9.138` and `uBlock Origin 1.78.0`). After `am force-stop`, `find files/mozilla -name "*.xpi"` confirmed only `uBlock0@raymondhill.net.xpi` and `addon@darkreader.org.xpi` remained in `files/mozilla/174ssvef.default/extensions/`. |
| Crash / fatal logcat check & cleanup | PASS | `ZERO_FATAL_SIGNATURES` (`FATAL EXCEPTION`, `UnsatisfiedLinkError`, `NoClassDefFoundError`, `AndroidRuntime.*io.github.word_sys.corsac`). Removed staged `/storage/emulated/0/Download/corsac-sideload.xpi` and all temp files on device and host. |
