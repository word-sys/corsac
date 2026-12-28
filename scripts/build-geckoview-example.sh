#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" ]]; then
  export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-$RUST_VERSION}"
fi

if [[ ! -x "$GECKO_DIR/mach" ]]; then
  echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if [[ ! -f "$REPO_ROOT/mozconfig" ]]; then
  echo "Missing $REPO_ROOT/mozconfig." >&2
  exit 1
fi

export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-$ANDROID_NDK_VERSION}"

if [[ -z "${JAVA_HOME:-}" ]]; then
  jdk_dir="$(find "$MOZBUILD_STATE_PATH/jdk" -maxdepth 1 -type d -name 'jdk-17*' 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$jdk_dir" ]]; then
    export JAVA_HOME="$jdk_dir"
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
fi

mkdir -p "$REPO_ROOT/upstream"
cp "$REPO_ROOT/mozconfig" "$GECKO_DIR/mozconfig"

(
  cd "$GECKO_DIR"
  export MOZCONFIG="$GECKO_DIR/mozconfig"
  ./mach gradle :geckoview_example:assembleDebug
)

APK_OUT_DIR="$REPO_ROOT/upstream/obj-corsac-armv7/gradle/build/mobile/android/geckoview_example/outputs/apk/debug"
apk_path="$(find "$APK_OUT_DIR" -maxdepth 1 -type f -name '*.apk' 2>/dev/null | sort | tail -n 1 || true)"
if [[ -z "$apk_path" || ! -f "$apk_path" ]]; then
  echo "No geckoview_example debug APK found under $APK_OUT_DIR" >&2
  exit 1
fi

zip_entries="$(unzip -Z1 "$apk_path")"
if ! printf '%s\n' "$zip_entries" | grep -qx "lib/${TARGET_ABI}/libxul.so"; then
  echo "Missing lib/${TARGET_ABI}/libxul.so in $apk_path" >&2
  exit 1
fi
if ! printf '%s\n' "$zip_entries" | grep -qx "lib/${TARGET_ABI}/libmozglue.so"; then
  echo "Missing lib/${TARGET_ABI}/libmozglue.so in $apk_path" >&2
  exit 1
fi
if printf '%s\n' "$zip_entries" | grep -qE '^lib/(arm64-v8a|x86|x86_64)/'; then
  echo "Forbidden non-${TARGET_ABI} ABI detected in $apk_path" >&2
  exit 1
fi

non_target_abis="$(printf '%s\n' "$zip_entries" | awk -F/ '/^lib\/[^/]+\// {print $2}' | sort -u | grep -vx "$TARGET_ABI" || true)"
if [[ -n "$non_target_abis" ]]; then
  echo "Unexpected ABI directories under lib/ in $apk_path: $non_target_abis" >&2
  exit 1
fi

AAPT2_BIN="$(find "$ANDROID_SDK_ROOT/build-tools" -maxdepth 2 -type f -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -z "$AAPT2_BIN" || ! -x "$AAPT2_BIN" ]]; then
  echo "aapt2 not found under $ANDROID_SDK_ROOT/build-tools" >&2
  exit 1
fi

badging="$("$AAPT2_BIN" dump badging "$apk_path")"
if ! printf '%s\n' "$badging" | grep -qE "^(minSdkVersion|sdkVersion):'${ANDROID_MIN_SDK}'$"; then
  echo "Unexpected minSdkVersion in $apk_path:" >&2
  printf '%s\n' "$badging" | grep -E "minSdkVersion|sdkVersion|targetSdkVersion" >&2 || true
  exit 1
fi

apk_size="$(stat -c '%s' "$apk_path")"
apk_sha="$(sha256sum "$apk_path" | awk '{print $1}')"
echo "EXAMPLE_APK=$apk_path"
echo "APK_SIZE_BYTES=$apk_size"
echo "APK_SHA256=$apk_sha"
