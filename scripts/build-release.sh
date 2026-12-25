#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

usage() {
  cat <<EOF
Usage: $0 [--skip-clean]

Run the end-to-end Corsac release build pipeline:
  1. ./scripts/check-repo-hygiene.sh
  2. ./scripts/check-license-headers.sh
  3. ./scripts/audit-aar.sh
  4. ./scripts/audit-symbols.sh
  5. ./scripts/audit-xml-api23.sh
  6. ./gradlew [clean] :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
  7. ./scripts/audit-apk.sh <built-release-apk>
  8. Stage APK to dist/corsac-<versionName>-<TARGET_ABI>-release.apk and verify v1/v2 signature when signed
  9. Generate dist/MPL-2.0-SOURCE-OFFER.txt
  10. Generate and verify dist/SHA256SUMS

Options:
  --skip-clean  Omit the Gradle clean task before assembling release
  -h, --help    Show this help message
EOF
}

skip_clean=0
for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --skip-clean)
      skip_clean=1
      ;;
    *)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
  esac
done

set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export MOZBUILD_STATE_PATH

ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"
export ANDROID_SDK_ROOT
export ANDROID_HOME="$ANDROID_SDK_ROOT"

if [[ -z "${JAVA_HOME:-}" ]]; then
  jdk_dir="$(find "$MOZBUILD_STATE_PATH/jdk" -mindepth 1 -maxdepth 1 -type d -name "jdk-${JDK_MAJOR:-17}*" 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$jdk_dir" ]]; then
    export JAVA_HOME="$jdk_dir"
  fi
fi

GRADLE_FILE="$REPO_ROOT/app/build.gradle.kts"
mapfile -t version_name_lines < <(grep -E '^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"[^"]+"[[:space:]]*$' "$GRADLE_FILE" || true)
if [[ "${#version_name_lines[@]}" -ne 1 ]]; then
  echo "Expected exactly one versionName assignment in $GRADLE_FILE, found ${#version_name_lines[@]}." >&2
  exit 1
fi
version_name="$(printf '%s\n' "${version_name_lines[0]}" | sed -E 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)"[[:space:]]*$/\1/')"
if [[ -z "$version_name" ]]; then
  echo "Failed to parse versionName from $GRADLE_FILE." >&2
  exit 1
fi

is_signed_build=0
if [[ -n "${CORSAC_KEYSTORE_PATH:-}" && \
      -n "${CORSAC_KEYSTORE_PASSWORD:-}" && \
      -n "${CORSAC_KEY_ALIAS:-}" && \
      -n "${CORSAC_KEY_PASSWORD:-}" ]]; then
  is_signed_build=1
fi

echo "==> [1/10] Repository hygiene check"
./scripts/check-repo-hygiene.sh

echo "==> [2/10] SPDX license header check"
./scripts/check-license-headers.sh

echo "==> [3/10] GeckoView AAR audit"
./scripts/audit-aar.sh

echo "==> [4/10] Native API 23 symbol audit"
./scripts/audit-symbols.sh

echo "==> [5/10] XML API 23 & sharpness audit"
./scripts/audit-xml-api23.sh

gradle_tasks=()
if [[ "$skip_clean" -eq 0 ]]; then
  gradle_tasks+=(clean)
fi
gradle_tasks+=(:app:testDebugUnitTest :app:lintRelease :app:assembleRelease)

echo "==> [6/10] Gradle build & quality gates (${gradle_tasks[*]})"
./gradlew "${gradle_tasks[@]}"

release_dir="$REPO_ROOT/app/build/outputs/apk/release"
if [[ "$is_signed_build" -eq 1 ]]; then
  built_apk="$release_dir/app-release.apk"
  sign_status="signed"
  if [[ ! -f "$built_apk" ]]; then
    echo "FAIL: expected signed release APK not found: $built_apk" >&2
    exit 1
  fi
else
  built_apk="$release_dir/app-release-unsigned.apk"
  sign_status="unsigned"
  if [[ ! -f "$built_apk" ]]; then
    echo "FAIL: expected unsigned release APK not found: $built_apk" >&2
    exit 1
  fi
fi

echo "==> [7/10] Release APK audit"
./scripts/audit-apk.sh "$built_apk"

find_apksigner() {
  if command -v apksigner >/dev/null 2>&1; then
    command -v apksigner
    return 0
  fi
  find "$ANDROID_SDK_ROOT/build-tools" -mindepth 2 -maxdepth 2 -type f -name apksigner 2>/dev/null | sort -V | tail -n 1 || true
}

is_apk_signed() {
  local apk_path="$1"
  if [[ "$is_signed_build" -eq 1 ]]; then
    return 0
  fi
  if command -v unzip >/dev/null 2>&1; then
    if unzip -Z1 "$apk_path" | grep -qE '^META-INF/.*\.(RSA|DSA|EC|SF)$'; then
      return 0
    fi
  fi
  return 1
}

dist_dir="$REPO_ROOT/dist"
staged_apk="$dist_dir/corsac-${version_name}-${TARGET_ABI}-release.apk"
mkdir -p "$dist_dir"
cp -f "$built_apk" "$staged_apk"

echo "==> [8/10] Signature verification"
if is_apk_signed "$staged_apk"; then
  apksigner_bin="$(find_apksigner)"
  if [[ -z "$apksigner_bin" || ! -x "$apksigner_bin" ]]; then
    echo "FAIL: apksigner not found in PATH or $ANDROID_SDK_ROOT/build-tools/*/" >&2
    exit 1
  fi
  # Run apksigner verify with --verbose --print-certs; v1 JAR signing is mandatory for API 23.
  verify_out="$("$apksigner_bin" verify --verbose --print-certs "$staged_apk")"
  printf '%s\n' "$verify_out"
  if ! grep -q 'Verified using v1 scheme (JAR signing): true' <<< "$verify_out"; then
    echo "FAIL: APK v1 signature scheme (JAR signing, mandatory for API 23) did not verify." >&2
    exit 1
  fi
  if ! grep -q 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$verify_out"; then
    echo "FAIL: APK v2 signature scheme did not verify." >&2
    exit 1
  fi
else
  echo "Signature check skipped: staged APK is unsigned (set CORSAC_KEYSTORE_* env vars for a signed release)."
fi

echo "==> [9/10] Generating dist/MPL-2.0-SOURCE-OFFER.txt"
./scripts/generate-mpl-source-manifest.sh --output="$dist_dir/MPL-2.0-SOURCE-OFFER.txt"

echo "==> [10/10] Generating dist/SHA256SUMS"
sum_targets=("$(basename "$staged_apk")" "MPL-2.0-SOURCE-OFFER.txt")
(
  cd "$dist_dir"
  sha256sum "${sum_targets[@]}" > SHA256SUMS
  sha256sum -c SHA256SUMS
)

apk_bytes="$(wc -c < "$staged_apk" | tr -d ' ')"
echo "build-release: OK ($sign_status)"
echo "  staged: $staged_apk ($apk_bytes bytes)"
echo "  manifest: $dist_dir/MPL-2.0-SOURCE-OFFER.txt"
echo "  checksums: $dist_dir/SHA256SUMS"
