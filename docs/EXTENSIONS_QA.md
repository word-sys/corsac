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
