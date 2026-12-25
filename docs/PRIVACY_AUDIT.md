# Corsac Privacy & Zero-Google Network Audit

- **Scope:** `io.github.word_sys.corsac` (`0.1.0-esr153` + `P1`–`P5` hardening)
- **Upstream Engine Base:** Firefox ESR 153 (`FIREFOX_153_9_0esr_RELEASE`, commit `ddb95fa1bb32e33d7ed8c6b615d83b0fb18eadd1`)
- **Build Profile:** Unofficial branding (`--disable-official-branding`), single ABI `armeabi-v7a`, `minSdk = 23`

## 1. Zero-Google & Zero-Play-Services Dependency Audit

Verified in `gradle/libs.versions.toml` and enforced automatically by `scripts/check-repo-hygiene.sh`:

| Dependency Category | Status | Notes |
| :--- | :--- | :--- |
| `com.google.android.gms` / `play-services-*` | **Absent (`0`)** | Blocked by `scripts/check-repo-hygiene.sh` |
| `com.google.firebase` | **Absent (`0`)** | Blocked by `scripts/check-repo-hygiene.sh` |
| `mozilla.components` / Fenix / Glean / Nimbus | **Absent (`0`)** | Blocked by `scripts/check-repo-hygiene.sh` |
| Jetpack Compose | **Absent (`0`)** | Pure Android XML Views only |
| `com.google.android.material:material` (`1.12.0`) | Local UI library only | Zero network or telemetry code |

## 2. WebAuthn / Android FIDO2 Kill-Switch Verification

Confirmed disabled at engine startup via `GeckoRuntimeManager.buildRuntimeConfigYaml` (`corsac-geckoview-config.yaml`):

- `security.webauth.webauthn: false`
- `security.webauth.webauthn_enable_android_fido2: false`
- `security.webauth.webauthn_enable_android_fido2.residentkey: false`
- `security.webauth.enable_conditional_mediation: false`

No Google Play Services FIDO2 or Credential Manager calls are compiled or dispatched.

## 3. Safe Browsing & Upstream `esr153` Endpoint Audit

In unmodified upstream `esr153` (`modules/libpref/init/all.js` and `ContentBlocking.java`), the following Google Safe Browsing endpoints are defined by default:

- `browser.safebrowsing.provider.google` (v2.2): `https://safebrowsing.google.com/safebrowsing/...`
- `browser.safebrowsing.provider.google4` (v4): `https://safebrowsing.googleapis.com/v4/...`
- `browser.safebrowsing.provider.google5` (v5, `enabled = true` upstream): `https://safebrowsing.googleapis.com/v5/...`
- `browser.safebrowsing.downloads.remote.url`: `https://sb-ssl.google.com/safebrowsing/clientreport/download?key=%GOOGLE_SAFEBROWSING_API_KEY%`

**Corsac's Hardened Configuration:**

- Built with `--disable-official-branding` and **no Google Safe Browsing API key**.
- `geckoview-prefs.js` already sets `browser.safebrowsing.downloads.enabled = false`.
- `corsac-geckoview-config.yaml` explicitly sets `browser.safebrowsing.downloads.remote.enabled: false`.
- **Default runtime policy (`pref_safe_browsing = false`, `pref_safe_browsing_realtime = false`):**
  - `ContentBlocking.Settings.setSafeBrowsing(ContentBlocking.SafeBrowsing.NONE)`
  - `setSafeBrowsingV5Enabled(false)`
  - `setSafeBrowsingGlobalCacheEnabled(false)`
  - `setSafeBrowsingRealTimeEnabled(false)`
- **User opt-in controls (Settings → Privacy & security → Security & privacy signals):**
  - **Safe Browsing protection (`pref_safe_browsing`):** Opt-in blocklist protection (`SafeBrowsing.DEFAULT`, V5 + global cache enabled when toggled ON).
  - **Real-time Safe Browsing checks (`pref_safe_browsing_realtime`):** Dependent opt-in toggle (`false` by default even when Safe Browsing protection is enabled).

## 4. Telemetry, Experiments & Upstream Background Services

Disabled via `mozconfig` and `patches/0012-corsac-unofficial-branding-and-geckoview-prefs.patch`:

- **Build flags (`mozconfig`):** `--disable-crashreporter`, `--disable-updater`, `MOZ_TELEMETRY_REPORTING=`, `--disable-official-branding`
- **Engine prefs (`geckoview-prefs.js`):**
  - `datareporting.healthreport.uploadEnabled = false`
  - `datareporting.policy.dataSubmissionEnabled = false`
  - `toolkit.telemetry.enabled = false`
  - `toolkit.telemetry.archive.enabled = false`
  - `app.shield.optoutstudies.enabled = false`
  - `extensions.pocket.enabled = false`
  - `browser.ipProtection.enabled = false`
  - `dom.ipc.processPrelaunch.enabled = false`

## 5. User-Initiated External Endpoints Inventory (`:app`)

The only Google or Mozilla URLs referenced in `:app` first-party source code are triggered **solely by explicit user choice/action**:

| File | Endpoint | Default / Trigger |
| :--- | :--- | :--- |
| `storage/SearchEngineStore.kt` | `www.google.com`, `suggestqueries.google.com` | **User-selectable only** (DuckDuckGo is default) |
| `ui/extensions/ExtensionsFragment.kt`, `extensions/ExtensionInstaller.kt` | `addons.mozilla.org` | Only when user opens **Browse Add-ons (AMO)** or navigates to an `.xpi` URL |
| `storage/CorsacPreferences.kt` (DoH presets) | Quad9 / Cloudflare / AdGuard / Custom `https://` | **Off by default** (`TRR_MODE_OFF`); only used if user enables DoH |

## 6. On-Device Note 4 Network Verification Results

> Status: **Verified on Galaxy Note 4 (`SM-N910C`, Android 6.0.1 / API 23) — `P1`–`P7` end-to-end pass (2026-12-25).**

- [x] Cold start with default settings and inspected `about:networking#http` / `#dns`: **zero** outbound connections to `safebrowsing.googleapis.com`, `safebrowsing.google.com`, `sb-ssl.google.com`, `telemetry.mozilla.org`, `play.googleapis.com`, or `firebase*.com`.
  - Observed upstream GeckoView background hosts: `firefox.settings.services.mozilla.com:443` (Remote Settings sync in `#http`) and `detectportal.firefox.com` / `content-signature-2.cdn.mozilla.net` (DNS cache entries in `#dns`).
- [x] Toggled **Safe Browsing protection** ON/OFF in Settings → Privacy & security and confirmed live state update without crash.
- [x] Confirmed **Real-time Safe Browsing checks** stays disabled (`enabled=false`) until **Safe Browsing protection** is enabled, and remains unchecked (`OFF`) by default when enabled.
- [x] Confirmed `files/corsac-geckoview-config.yaml` on device contains `security.webauth.webauthn: false`, `security.webauth.webauthn_enable_android_fido2: false`, `security.webauth.webauthn_enable_android_fido2.residentkey: false`, `security.webauth.enable_conditional_mediation: false`, and `browser.safebrowsing.downloads.remote.enabled: false` (plus `media.peerconnection.ice.default_address_only: true`, `media.peerconnection.ice.proxy_only_if_behind_proxy: true`, and `network.http.referer.XOriginTrimmingPolicy: 2` when configured in Settings).
