#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

usage() {
  cat <<EOF
Usage: $0 [--abi=armeabi-v7a|arm64-v8a|all] [--skip-clean]

Run the end-to-end Corsac per-ABI release build pipeline (no universal APK):
  1. ./scripts/check-repo-hygiene.sh
  2. ./scripts/check-license-headers.sh
  3. For each selected ABI: audit-aar.sh & audit-symbols.sh
  4. ./scripts/audit-xml-api23.sh
  5. ./gradlew [clean] :app:testDebugUnitTest :app:lintRelease
  6. For each selected ABI: assembleRelease (-PcorsacTargetAbi=<abi>), audit-apk.sh,
     stage dist/corsac-<versionName>-<abi>-release.apk, and verify v1/v2 signatures when signed
  7. Generate dist/MPL-2.0-SOURCE-OFFER.txt
  8. Generate and verify dist/SHA256SUMS across all staged APKs + source manifest

Options:
  --abi=ABI     Target ABI: armeabi-v7a, arm64-v8a, or all (default: all locally present AARs)
  --skip-clean  Omit the Gradle clean task before running quality gates
  -h, --help    Show this help message
EOF
}

skip_clean=0
requested_abi="auto"
for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --skip-clean)
      skip_clean=1
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a|--abi=all)
      requested_abi="${arg#--abi=}"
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

aar_for_abi() {
  case "$1" in
    armeabi-v7a) echo "$REPO_ROOT/app/libs/${GECKOVIEW_AAR_NAME}" ;;
    arm64-v8a) echo "$REPO_ROOT/app/libs/${GECKOVIEW_AAR_NAME_ARM64:-geckoview-corsac-arm64.aar}" ;;
  esac
}

abis=()
case "$requested_abi" in
  armeabi-v7a|arm64-v8a)
    abis=("$requested_abi")
    ;;
  all)
    abis=("armeabi-v7a" "arm64-v8a")
    ;;
  auto)
    if [[ -f "$(aar_for_abi armeabi-v7a)" ]]; then
      abis+=("armeabi-v7a")
    fi
    if [[ -f "$(aar_for_abi arm64-v8a)" ]]; then
      abis+=("arm64-v8a")
    fi
    if [[ "${#abis[@]}" -eq 0 ]]; then
      echo "FAIL: No prebuilt GeckoView AAR found under app/libs/." >&2
      exit 1
    fi
    ;;
esac

for abi in "${abis[@]}"; do
  aar_file="$(aar_for_abi "$abi")"
  if [[ ! -f "$aar_file" ]]; then
    echo "FAIL: Requested ABI '$abi' missing prebuilt AAR: $aar_file" >&2
    exit 1
  fi
done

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

echo "==> [1/8] Repository hygiene check"
./scripts/check-repo-hygiene.sh

echo "==> [2/8] SPDX license header check"
./scripts/check-license-headers.sh

echo "==> [3/8] Engine AAR & native API 23 symbol audits (${abis[*]})"
for abi in "${abis[@]}"; do
  ./scripts/audit-aar.sh --abi="$abi" "$(aar_for_abi "$abi")"
  ./scripts/audit-symbols.sh --abi="$abi" "$(aar_for_abi "$abi")"
done

echo "==> [4/8] XML API 23 & sharpness audit"
./scripts/audit-xml-api23.sh

gate_tasks=()
if [[ "$skip_clean" -eq 0 ]]; then
  gate_tasks+=(clean)
fi
gate_tasks+=(:app:testDebugUnitTest :app:lintRelease)

echo "==> [5/8] Gradle quality gates (${gate_tasks[*]})"
./gradlew "-PcorsacTargetAbi=${abis[0]}" "${gate_tasks[@]}"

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
mkdir -p "$dist_dir"
staged_apks=()
sign_status="unsigned"
if [[ "$is_signed_build" -eq 1 ]]; then
  sign_status="signed"
fi

echo "==> [6/8] Per-ABI release APK assemble, audit & signature verification"
for abi in "${abis[@]}"; do
  echo "--- Building ABI: $abi ---"
  ./gradlew "-PcorsacTargetAbi=${abi}" :app:assembleRelease

  release_dir="$REPO_ROOT/app/build/outputs/apk/release"
  if [[ "$is_signed_build" -eq 1 ]]; then
    built_apk="$release_dir/app-release.apk"
  else
    built_apk="$release_dir/app-release-unsigned.apk"
  fi
  if [[ ! -f "$built_apk" ]]; then
    echo "FAIL: expected release APK not found for $abi: $built_apk" >&2
    exit 1
  fi

  ./scripts/audit-apk.sh --abi="$abi" "$built_apk"

  staged_apk="$dist_dir/corsac-${version_name}-${abi}-release.apk"
  cp -f "$built_apk" "$staged_apk"
  staged_apks+=("$staged_apk")

  if is_apk_signed "$staged_apk"; then
    apksigner_bin="$(find_apksigner)"
    if [[ -z "$apksigner_bin" || ! -x "$apksigner_bin" ]]; then
      echo "FAIL: apksigner not found in PATH or $ANDROID_SDK_ROOT/build-tools/*/" >&2
      exit 1
    fi
    verify_out="$("$apksigner_bin" verify --verbose --print-certs "$staged_apk")"
    printf '%s\n' "$verify_out"
    if ! grep -q 'Verified using v1 scheme (JAR signing): true' <<< "$verify_out"; then
      echo "FAIL: APK v1 signature scheme (mandatory for API 23) did not verify for $abi." >&2
      exit 1
    fi
    if ! grep -q 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$verify_out"; then
      echo "FAIL: APK v2 signature scheme did not verify for $abi." >&2
      exit 1
    fi
  else
    echo "Signature check skipped for $abi: staged APK is unsigned."
  fi
done

echo "==> [7/8] Generating dist/MPL-2.0-SOURCE-OFFER.txt"
./scripts/generate-mpl-source-manifest.sh --output="$dist_dir/MPL-2.0-SOURCE-OFFER.txt"

echo "==> [8/8] Generating dist/SHA256SUMS"
sum_targets=()
for apk in "${staged_apks[@]}"; do
  sum_targets+=("$(basename "$apk")")
done
sum_targets+=("MPL-2.0-SOURCE-OFFER.txt")
(
  cd "$dist_dir"
  sha256sum "${sum_targets[@]}" > SHA256SUMS
  sha256sum -c SHA256SUMS
)

echo "build-release: OK ($sign_status, ABIs: ${abis[*]})"
for apk in "${staged_apks[@]}"; do
  echo "  staged: $apk ($(wc -c < "$apk" | tr -d ' ') bytes)"
done
echo "  manifest: $dist_dir/MPL-2.0-SOURCE-OFFER.txt"
echo "  checksums: $dist_dir/SHA256SUMS"
