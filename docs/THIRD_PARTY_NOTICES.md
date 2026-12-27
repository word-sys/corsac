<!-- SPDX-License-Identifier: MPL-2.0 -->
# Third-Party Notices

## Component Registry

| Component | License | Upstream | Notes |
| :--- | :--- | :--- | :--- |
| Mozilla GeckoView (`esr153`) | `MPL-2.0` | https://github.com/mozilla-firefox/firefox | Built from the pinned revision in `upstream.env` with API 23 patches in `patches/`. Official Mozilla/Firefox branding and trademarks are excluded. |
| AndroidX Libraries (`appcompat`, `core-ktx`, `recyclerview`, `constraintlayout`, `coordinatorlayout`, `swiperefreshlayout`, `preference-ktx`, `profileinstaller`, `room-runtime`, `room-ktx`, `lifecycle-runtime-ktx`) | `Apache-2.0` | https://developer.android.com/jetpack/androidx | Pure XML Views, sideloaded ART Baseline Profile installer, and persistence support libraries. |
| Material Components for Android | `Apache-2.0` | https://github.com/material-components/material-components-android | XML View components only (no Compose). |
| Kotlin Standard Library (`kotlin-stdlib`) | `Apache-2.0` | https://github.com/JetBrains/kotlin | Language runtime library. |
| Mozilla `Readability.js` & `Readability-readerable.js` (`v0.6.0`, `2025-03-03`) | `Apache-2.0` | https://github.com/mozilla/readability | Release tag `0.6.0` (synced with Gecko `esr153` `toolkit/components/reader/moz.yaml`), bundled verbatim inside `app/src/main/assets/extensions/corsac-reader/`. |

## MPL-2.0 Source-Offer Policy

Corsac is licensed under the Mozilla Public License Version 2.0 (`MPL-2.0`). Upstream Gecko source is not vendored in this repository. In accordance with `MPL-2.0` Section 3.2, every release distributes the exact upstream commit pin (`upstream.env`), build configuration (`mozconfig`), ordered patch stack (`patches/` and `patches/series`), and a generated `MPL-2.0-SOURCE-OFFER.txt` manifest listing checksums and source locations so any recipient can reproduce the exact engine and shell builds.

## Trademark Disclaimer

Corsac is an independent project and is not affiliated with, sponsored by, or endorsed by the Mozilla Foundation or Mozilla Corporation.
