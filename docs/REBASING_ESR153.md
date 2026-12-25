# Rebasing Corsac onto `esr153` Security Point Releases

Standard operating procedure for updating Corsac on each biweekly Firefox `esr153` point release (`153.x.0`).

## Preconditions

- Clean Corsac working tree (`git status --short`).
- Existing `upstream/gecko` clone (if missing, run `./scripts/fetch-esr153.sh` first).
- Verified host toolchain (`./scripts/verify-host-env.sh`).

See [BUILDING.md](BUILDING.md) for initial host setup and [PATCH_SERIES.md](PATCH_SERIES.md) for the scope of each patch.

## 1. Check the Latest Upstream `esr153` Release Tag

Query upstream tags without modifying local state:

```bash
git ls-remote --tags https://github.com/mozilla-firefox/firefox.git 'FIREFOX_153_*esr_RELEASE' \
  | awk '{print $2, $1}' | sort -V | tail -n 10
```

Compare the newest `FIREFOX_153_X_0esr_RELEASE` tag against `ESR_TAG` and `ESR_COMMIT` in `upstream.env`.

## 2. Rehearse with `scripts/rebase-esr.sh --dry-run`

Test the entire ordered patch stack (`patches/series`) against the new tag in an isolated temporary worktree under `/tmp/corsac-rebase-dryrun`:

```bash
./scripts/rebase-esr.sh --dry-run FIREFOX_153_X_0esr_RELEASE
```

`--dry-run` checks out the target revision in the temp worktree, runs `git am --3way` on every patch, cleans up the worktree in an `EXIT` trap, and leaves `upstream/gecko`, `upstream.env`, and `patches/` untouched.

## 3. Execute the Rebase

When ready to update the local engine tree:

```bash
./scripts/rebase-esr.sh FIREFOX_153_X_0esr_RELEASE
```

If every patch applies cleanly, `scripts/rebase-esr.sh` automatically:
1. Updates `ESR_COMMIT` and `ESR_TAG` in `upstream.env`.
2. Re-exports normalized patch files via `./scripts/export-patches.sh`.

## 4. Resolving Rejected Patch Hunks

If a patch conflicts, `scripts/rebase-esr.sh` leaves `git am` paused and prints the failing patch plus remaining unapplied patches.

1. Inspect the conflict:
   ```bash
   git -C upstream/gecko status
   git -C upstream/gecko diff
   ```
2. Edit the conflicted file(s) cleanly, keeping each patch scoped strictly to its single concern in `patches/series`.
3. Stage and continue:
   ```bash
   git -C upstream/gecko add <resolved-files>
   git -C upstream/gecko am --continue
   ```
4. Apply any remaining patches in series order:
   ```bash
   git -C upstream/gecko am --3way --whitespace=nowarn patches/<remaining>.patch
   ```
5. Update `ESR_COMMIT` and `ESR_TAG` in `upstream.env`, then normalize the exported stack:
   ```bash
   ./scripts/export-patches.sh
   ./scripts/apply-patches.sh --check
   ```
6. **To abort and roll back instead:**
   ```bash
   git -C upstream/gecko am --abort
   ./scripts/apply-patches.sh
   ```

Optionally scan newly landed upstream commits for API 24+ additions using `./scripts/audit-api26-commits.sh`.

## 5. Rebuild `geckoview-corsac-armv7.aar`

Compile the updated single-ABI `armeabi-v7a` GeckoView engine and export it to `app/libs/geckoview-corsac-armv7.aar`:

```bash
./scripts/build-geckoview.sh
```

Record the printed `AAR_SIZE_BYTES` and `AAR_SHA256` values.

## 6. Run Mandatory API 23 Engine Audits

All three audits must exit `0` before releasing:

```bash
./scripts/audit-aar.sh
./scripts/audit-symbols.sh
./scripts/audit-dex-api23.sh
```

If an audit reports a newly introduced API 24+ native library, `@LIBC_N`..`@LIBC_V` symbol, or unguarded Java framework call:
1. Add a minimal `Build.VERSION.SDK_INT` guard or native shim to the matching concern patch (`patches/0004`–`0011`).
2. Commit the fix in `upstream/gecko`, run `./scripts/export-patches.sh`, rebuild with `./scripts/build-geckoview.sh`, and re-run all three audits.

## 7. Galaxy Note 4 (`SM-N910C`, API 23) Smoke & Extension Regression Checks

Build and install the local R8 verification APK:

```bash
./gradlew :app:testDebugUnitTest :app:assembleReleaseDebuggable
adb install -r app/build/outputs/apk/releaseDebuggable/app-releaseDebuggable.apk
```

Run automated device checks and free the Gradle daemon:

```bash
./scripts/device-smoke-test.sh
./gradlew :app:connectedDebugAndroidTest
./gradlew --stop
```

Manually confirm key regressions on the Galaxy Note 4:
- TLS 1.3 page load and NSS root validation (`https://example.com`).
- Top and Bottom toolbar modes with dynamic scroll-hiding (`position: fixed; bottom: 0` flush).
- Multi-tab switching, closing, Undo Close, and session restore.
- **uBlock Origin** popup opens and blocks trackers cleanly.
- **Dark Reader** live CSS re-theming, per-site toggle, and brightness/contrast sliders work without crash or dismiss.

## 8. Bump Version, Update Changelog & Cut Release

1. Preview and apply the version bump (example for `153.10.0`):
   ```bash
   ./scripts/bump-version.sh --dry-run 0.1.1 153.10.0
   ./scripts/bump-version.sh 0.1.1 153.10.0
   ```
2. Add a `## [<semver>] - YYYY-MM-DD` section to `CHANGELOG.md` citing the new `ESR_TAG` and `ESR_COMMIT`.
3. Export release signing env vars (never commit keystores or passwords) and run the full release pipeline:
   ```bash
   export CORSAC_KEYSTORE_PATH="/path/to/release.keystore"
   export CORSAC_KEYSTORE_PASSWORD="..."
   export CORSAC_KEY_ALIAS="..."
   export CORSAC_KEY_PASSWORD="..."
   ./scripts/build-release.sh
   ```
4. Verify checksums, clean-install the signed APK on the Galaxy Note 4, commit updated files (`upstream.env`, `patches/`, `app/build.gradle.kts`, `CHANGELOG.md`), and tag the release (`v<semver>`):
   ```bash
   (cd dist && sha256sum -c SHA256SUMS)
   adb install -r dist/corsac-*-armeabi-v7a-release.apk
   ```
