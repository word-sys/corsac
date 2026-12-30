# Android Autofill QA Report (API 26+ — Bitwarden)

## Test Environment

- **Date:** `2026-12-30`
- **Device:** Samsung Galaxy S10+ (`SM-G975F`, `R58MA1XV3QX`, `arm64-v8a`)
- **Android Version:** Android `12` (API `31`)
- **Autofill Service:** `com.x8bit.bitwarden/com.x8bit.bitwarden.Autofill.AutofillService` (`Setup complete: true`, `Inline Suggestions Enabled: true`, native mode `mCompatMode: false`)
- **Corsac Build:** `io.github.word_sys.corsac` debug APK (`arm64-v8a`, `targetSdk 35`, `minSdk 23`)
- **Engine Patch Audited:** `patches/0005-guard-autofill-framework-api26.patch`
- **Scope:** Bitwarden only (no user vault credentials unlocked or entered; verified via `dumpsys autofill` session logs and `logcat` `AssistStructure` events).

## Patch 0005 API 26+ Audit

`patches/0005-guard-autofill-framework-api26.patch` guards `Autofill.fillViewStructure(...)`, `GeckoView.onProvideAutofillVirtualStructure(...)`, `GeckoView.autofill(...)`, and `AndroidAutofillDelegate` initialization/calls behind `Build.VERSION.SDK_INT >= Build.VERSION_CODES.O` (API `26`).

- On API `23`–`25`, `mAutofillDelegate` remains `null` and Autofill entry points return safely without `NoClassDefFoundError` / `NoSuchMethodError`.
- On API `26+` (verified on API `31`), `mAutofillDelegate` is instantiated, `setAutofillEnabled(true)` (default) attaches it to every active `GeckoSession`, and native `ViewStructure` Autofill runs with `mCompatMode: false`.

## Pass / Fail Matrix (Bitwarden on Galaxy S10+)

| Scenario | Surface / URL | Result | Evidence (`dumpsys autofill` / `logcat`) |
| :--- | :--- | :--- | :--- |
| Standard login — username focus | `BrowserActivity` (`http://127.0.0.1:18443/standard-login.html`) | **PASS** | `req=3`, `TYPE=SUCCESS(10)`, `SERVICE=com.x8bit.bitwarden`, `NUM_DATASETS=1`, `state:FILLABLE\|INLINE_SHOWN\|STARTED_SESSION`, `hints=[username]`, `virtualBounds:Rect(128, 907 - 1312, 1107)` (matches UI bounds `[128,907][1312,1106]`). |
| Standard login — password focus | `BrowserActivity` (`http://127.0.0.1:18443/standard-login.html`) | **PASS** | `mCurrentViewId` switched to password node `1073741824:4`, `state:FILLABLE\|INLINE_SHOWN`, `hints=[password]`, `virtualBounds:Rect(128, 1278 - 1312, 1478)` (matches UI bounds `[128,1278][1312,1477]`). |
| Two-step dynamic sign-in | `BrowserActivity` (`http://127.0.0.1:18443/two-step-login.html`) | **PASS** | Step 1 email (`1073741824:4`): `req=4`, `TYPE=SUCCESS(10)`, `NUM_DATASETS=1`, `FILLABLE\|INLINE_SHOWN\|STARTED_SESSION`. Clicking **Next** revealed/enabled & auto-focused hidden password node `1073741824:6`: `mCurrentViewId` updated automatically, `state:FILLABLE\|INLINE_SHOWN`, `virtualBounds:Rect(128, 1055 - 1312, 1255)`. |
| Custom Tab login | `CustomTabActivity` (`http://127.0.0.1:18443/standard-login.html`) | **PASS** | `req=5`, `TYPE=SUCCESS(10)`, `SERVICE=com.x8bit.bitwarden`, `NUM_DATASETS=1`, `FILLABLE\|INLINE_SHOWN\|STARTED_SESSION`, `hints=[username]` & `[password]`, `virtualBounds:Rect(128, 904 - 1312, 1104)` (matches UI bounds `[128,904][1312,1103]`). |
| Real-world HTTPS login | `BrowserActivity` (`https://github.com/login`) | **PASS** | `req=6`, `TYPE=SUCCESS(10)`, `SERVICE=com.x8bit.bitwarden`, `NUM_DATASETS=1`, `FILLABLE\|INLINE_SHOWN\|STARTED_SESSION`, password node `1073741824:5` marked `FILLABLE`. |
| Browser-chrome isolation (`awesome_url_input`) | `BrowserActivity` URL bar tap | **PASS** | `mCurrentViewId: null`; zero new Autofill requests recorded in `Requests history`. |
| HTTP Basic Auth dialog hints | `dialog_prompt_auth.xml` (static audit) | **PASS** | Declares `android:autofillHints="username"` and `android:autofillHints="password"`. |

## Fixes Applied

Added `android:importantForAutofill="no"` to the three remaining non-login browser-chrome `EditText` inputs (matching `view_find_in_page.xml` and `dialog_tab_tray.xml`) so Bitwarden never triggers spurious Autofill prompts on browser UI bars:

- `app/src/main/res/layout/view_awesome_screen.xml` (`awesome_url_input`)
- `app/src/main/res/layout/fragment_bookmarks.xml` (`bookmarks_search_input`)
- `app/src/main/res/layout/fragment_history.xml` (`history_search_input`)

## Observations

- **Inline keyboard suggestions:** `InlineSuggestionRoot` rendered cleanly on Android 12 with `mCompatMode: false` (no Autofill compatibility-mode fallback required).
- **Zero errors:** No `SecurityException`, `NullPointerException`, or fatal `AndroidRuntime` errors appeared during any scenario.
- **Note on `github.com/login` `virtualBounds`:** `dumpsys autofill` reported `virtualBounds:Rect(32, 1067 - 708, 1159)` vs `uiautomator` `[64,1079][1376,1239]` due to GeckoView viewport scaling during initial page render. Android 11+ inline keyboard suggestions are unaffected; on `127.0.0.1` pages with `width=device-width`, `virtualBounds` matched UI bounds to the pixel.
- **Scope note:** KeePassDX was not installed on the test device and was intentionally out of scope for this run.
