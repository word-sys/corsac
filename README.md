<!-- SPDX-License-Identifier: MPL-2.0 -->
# Corsac

A lightweight, zero-GMS, plain-XML **Android 6.0+ (API 23) ESR browser** for both legacy and modern devices — built as an independent, non-Tor, non-Fenix browser on a clean Firefox **ESR 153** `GeckoView` base (supported upstream through September 2027) with a classic compact `0dp` ultra-sharp XML shell and native `.xpi` WebExtensions support.

## Identity & Target Hardware

| Key | Value |
| :--- | :--- |
| App Name | `Corsac` |
| Application ID | `io.github.word_sys.corsac` |
| License | `MPL-2.0` |
| Minimum OS | Android 6.0 Marshmallow (`minSdk 23`, targeting legacy and modern Android 6+ devices) |
| Target ABI (`v0.1.0`) | `armeabi-v7a` only (`arm-linux-androideabi`); `v0.2.x` adds separate `arm64-v8a` builds |
| Reference Hardware | Samsung Galaxy Note 4 (`SM-N910C`, 32-bit ARM, 3 GB RAM, Android 6.0.1); modern compatibility target includes Galaxy S10+ (`SM-G975F`, Android 12) |
| Engine | Clean Firefox ESR 153 `GeckoView` base (upstream support through Sep 2027; API 23 patch stack in `patches/`) |
| UI Stack | Classic compact Android XML Views, `RecyclerView`, `ViewBinding`, `0dp` ultra-sharp design |

## Architecture Summary

- **Engine:** Upstream Mozilla `esr153` is kept out of Git (`upstream/gecko/`, gitignored) and patched via numbered Git patches under `patches/` ordered by `patches/series`. Single-ABI builds export `app/libs/geckoview-corsac-armv7.aar`.
- **Shell:** Standalone Android XML Views shell wired directly to `GeckoRuntime.getWebExtensionController()`. Zero Jetpack Compose, zero `android-components`, zero Fenix code, and zero Glean/Nimbus/Pocket/FxA telemetry.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) for details.

## Repository Layout

```text
corsac/
├── LICENSE                 # MPL-2.0
├── README.md               # Project overview and layout
├── upstream.env            # Pinned esr153 commit/tag and toolchain versions
├── mozconfig               # Single-ABI armeabi-v7a GeckoView-only build config
├── patches/                # Ordered API 23 patch series (0001-*.patch + series)
├── scripts/                # Hygiene, fetch, patch, build, and symbol-audit scripts
├── docs/                   # Architecture, legal notices, audit, and QA reports
└── app/                    # Standalone Android XML shell (minSdk 23)
```

## Build & Verification Flow

```bash
./scripts/verify-host-env.sh
./scripts/fetch-esr153.sh
./scripts/apply-patches.sh
./scripts/build-geckoview.sh
./scripts/audit-symbols.sh app/libs/geckoview-corsac-armv7.aar
./gradlew :app:assembleDebug
```

## Roadmap

- **`v0.1.0` (Current — Single-ABI `armeabi-v7a`):** Stabilize and ship single-ABI `armeabi-v7a` for Android 6.0+ (primary reference device: Galaxy Note 4 `SM-N910C`, Android 6.0.1), plus an optional non-blocking smoke test on Galaxy S10+ (`SM-G975F`, Android 12).
- **`v0.2.x` (Dual-ABI & Modern Android):** Build `geckoview-corsac-arm64.aar` from the same `esr153` patch series and publish separate per-ABI APKs (`armeabi-v7a` and `arm64-v8a`) instead of a large universal APK; add display cutout handling (`layoutInDisplayCutoutMode`), API 31+ `android:exported`/`PendingIntent` mutability audit, API 33+ `POST_NOTIFICATIONS` permission gating, and 16 KB native page-size alignment for Android 15+ `arm64-v8a` builds.
- **Post-`v0.1.0` Themes Backlog:** Selectable lightweight plain-XML token themes (zero Compose or extra libraries), including Ultra-Sharp Light/Dark, **AMOLED Pure Black**, and **Classic Gray**.

## License & Trademark Notice

Corsac is licensed under the Mozilla Public License Version 2.0 ([LICENSE](LICENSE)). Source files carry `SPDX-License-Identifier: MPL-2.0` headers.

Corsac is an independent project and is not affiliated with, sponsored by, or endorsed by the Mozilla Foundation or Mozilla Corporation. Official Firefox branding and trademarks are excluded.
