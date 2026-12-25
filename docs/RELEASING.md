# Releasing Corsac

Corsac supports two reproducible GitHub Release paths:

- **Path A:** Local one-command release using the GitHub CLI (`scripts/publish-release.sh`).
- **Path B:** Automated tag-triggered GitHub Actions release (`.github/workflows/release.yml`) using a pinned prebuilt GeckoView `.aar`.

Every release attaches three verified artifacts:

1. `corsac-<versionName>-armeabi-v7a-release.apk` (signed with both v1 JAR and v2 schemes for Android 6.0.1 / API 23)
2. `SHA256SUMS`
3. `MPL-2.0-SOURCE-OFFER.txt`

> **GitHub immutable releases caveat:** Draft releases remain editable (assets can be replaced and release notes updated) until published. Once a release is published with immutable releases enabled, its tag and assets cannot be changed. Both `scripts/publish-release.sh` and `.github/workflows/release.yml` therefore create **drafts by default**.

## Pre-Release Checklist (Both Paths)

1. Confirm a clean working tree and passing hygiene/license checks:
   ```bash
   git status --short
   ./scripts/tasks.sh check
   ```
2. Bump `versionCode` and `versionName` in `app/build.gradle.kts` (skip for initial `0.1.0`):
   ```bash
   ./scripts/bump-version.sh --dry-run <semver> <esr-point>
   ./scripts/bump-version.sh <semver> <esr-point>
   ```
3. Add or finalize the `## [<semver>] - YYYY-MM-DD` section in `CHANGELOG.md` and verify extraction:
   ```bash
   ./scripts/extract-changelog.sh v<semver>
   ```
4. Commit all release preparation changes and create an annotated tag:
   ```bash
   git tag -a v<semver> -m "Corsac v<semver>"
   ```

---

## Path A — Local One-Command Release (`gh` CLI)

### Prerequisites

- Authenticated GitHub CLI (`gh auth login`; verify with `gh auth status`).
- Audited local engine artifact at `app/libs/geckoview-corsac-armv7.aar`.
- Release signing credentials exported in your shell (never commit keystores or passwords):

```bash
export CORSAC_KEYSTORE_PATH="/path/to/release.keystore"
export CORSAC_KEYSTORE_PASSWORD="..."
export CORSAC_KEY_ALIAS="..."
export CORSAC_KEY_PASSWORD="..."
```

### Steps

1. Preview the exact `gh` command, asset list, and extracted notes without building or mutating anything remotely:
   ```bash
   ./scripts/publish-release.sh --tag v0.1.0 --dry-run
   # or via task runner:
   ./scripts/tasks.sh publish-release --tag v0.1.0 --dry-run
   ```
2. Push `main` and the annotated tag:
   ```bash
   git push origin main v0.1.0
   ```
3. Build, verify (`audit-*`, `testDebugUnitTest`, `lintRelease`, `assembleRelease`, `apksigner verify` v1/v2, `MPL-2.0-SOURCE-OFFER.txt`, `SHA256SUMS`), and create the GitHub Release draft:
   ```bash
   ./scripts/publish-release.sh --tag v0.1.0 --draft
   ```
   Pass `--skip-build` to reuse an already verified `dist/` build.
4. Review the draft release and checksums before publishing live:
   ```bash
   (cd dist && sha256sum -c SHA256SUMS)
   gh release view v0.1.0 --json isDraft,assets,url
   ```
5. Publish when satisfied:
   ```bash
   gh release edit v0.1.0 --draft=false
   # or: ./scripts/publish-release.sh --tag v0.1.0 --skip-build --publish
   ```

### Optional `publish-release.sh` Flags

- `--prerelease` — mark the release as a pre-release.
- `--allow-unsigned` — explicitly permit uploading an unsigned APK (for local test drafts only).
- `--use-generated-notes` — fall back to `gh --generate-notes` when no matching `CHANGELOG.md` section exists.

---

## Path B — Automated GitHub Actions Release (Prebuilt `.aar` Only)

GitHub-hosted runners only guarantee ~14 GB of free disk, so **GeckoView is never compiled in CI and never committed to Git**. Instead, upload each audited local `.aar` once as a dedicated `engine-*` pre-release asset and pin its tag + SHA-256 in `upstream.env`.

### 1. One-Time Signing Secrets Setup

```bash
base64 -w 0 /path/to/release.keystore | gh secret set CORSAC_KEYSTORE_BASE64
gh secret set CORSAC_KEYSTORE_PASSWORD
gh secret set CORSAC_KEY_ALIAS
gh secret set CORSAC_KEY_PASSWORD
```

### 2. After Each Local Engine Rebuild

1. Preview the engine upload and pin values:
   ```bash
   ./scripts/upload-engine-aar.sh --dry-run
   ```
2. Audit and upload `app/libs/geckoview-corsac-armv7.aar` as a dedicated pre-release (`engine-esr153-<short-sha>`):
   ```bash
   ./scripts/upload-engine-aar.sh
   ```
3. Copy the printed pins into `upstream.env` and commit:
   ```bash
   ENGINE_RELEASE_TAG=engine-esr153-<short-sha>
   GECKOVIEW_AAR_SHA256=<64-hex-sha256>
   ```

### 3. Trigger the Release Workflow

Push an annotated `v*` tag (`engine-*` tags are ignored by the workflow):

```bash
git push origin main v0.1.0
```

Or trigger manually as a draft:

```bash
gh workflow run release.yml -f tag=v0.1.0 -f draft=true
```

`.github/workflows/release.yml` runs on `ubuntu-24.04` with Temurin JDK `17`, downloads and SHA-256-verifies the pinned `.aar`, decodes the keystore into `$RUNNER_TEMP` (removed in an `if: always()` step), executes `./scripts/build-release.sh`, extracts `CHANGELOG.md` notes, and creates a draft release attaching the APK, `SHA256SUMS`, and `MPL-2.0-SOURCE-OFFER.txt`.

Review the draft and publish:

```bash
gh release view v0.1.0 --json isDraft,assets,url
gh release edit v0.1.0 --draft=false
```

See [BUILDING.md](BUILDING.md) for from-scratch build steps and [REBASING_ESR153.md](REBASING_ESR153.md) for biweekly `esr153` security updates.
