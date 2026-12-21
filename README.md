<!-- SPDX-License-Identifier: MPL-2.0 -->
# Corsac

A lightweight, Fennec-era Android XML Views browser powered by an API-23-patched Mozilla `esr153` `GeckoView` engine with native `.xpi` WebExtensions support.

## Identity & Target Hardware

| Key | Value |
| :--- | :--- |
| App Name | `Corsac` |
| Application ID | `io.github.word_sys.corsac` |
| License | `MPL-2.0` |
| Minimum OS | Android 6.0 Marshmallow (`minSdk 23`) |
| Target ABI | `armeabi-v7a` only (`arm-linux-androideabi`) |
| Reference Hardware | Samsung Galaxy Note 4 (32-bit ARM, 3 GB RAM, Android 6.0.1) |
| Engine | Mozilla `esr153` (`GeckoView` only, patch stack in `patches/`) |
| UI Stack | Classic Android XML Views, `RecyclerView`, `ViewBinding` |

## Architecture Summary

- **Engine:** Upstream Mozilla `esr153` is kept out of Git (`upstream/gecko/`, gitignored) and patched via numbered Git patches under `patches/` ordered by `patches/series`. Single-ABI builds export `app/libs/geckoview-corsac-armv7.aar`.
- **Shell:** Standalone Android XML Views shell wired directly to `GeckoRuntime.getWebExtensionController()`. Zero Jetpack Compose, zero `android-components`, zero Fenix code, and zero Glean/Nimbus/Pocket/FxA telemetry.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) for details.

## Repository Layout

```text
corsac/
├── LICENSE                 # MPL-2.0
├── README.md               # Project overview and layout
├── IDEA.md                 # Vision and architectural constraints
├── PLAN.md                 # Commit-by-commit execution plan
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

## License & Trademark Notice

Corsac is licensed under the Mozilla Public License Version 2.0 ([LICENSE](LICENSE)). Source files carry `SPDX-License-Identifier: MPL-2.0` headers.

Corsac is an independent project and is not affiliated with, sponsored by, or endorsed by the Mozilla Foundation or Mozilla Corporation. Official Firefox branding and trademarks are excluded.
