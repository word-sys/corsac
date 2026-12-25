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

no_build=0
for arg in "$@"; do
  case "$arg" in
    --no-build)
      no_build=1
      ;;
    *)
      echo "Usage: $0 [--no-build]" >&2
      exit 2
      ;;
  esac
done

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
  if [[ "$no_build" -eq 0 ]]; then
    ./mach build
  fi
  ./mach gradle :geckoview:assembleRelease
)

AAR_OUT_DIR="$REPO_ROOT/upstream/obj-corsac-armv7/gradle/build/mobile/android/geckoview/outputs/aar"
aar_src="$(find "$AAR_OUT_DIR" -maxdepth 1 -type f -name 'geckoview-*release*.aar' 2>/dev/null | sort | tail -n 1 || true)"
if [[ -z "$aar_src" ]]; then
  aar_src="$(find "$AAR_OUT_DIR" -maxdepth 1 -type f -name 'geckoview-*.aar' 2>/dev/null | sort | tail -n 1 || true)"
fi
if [[ -z "$aar_src" || ! -f "$aar_src" ]]; then
  echo "No geckoview .aar found under $AAR_OUT_DIR" >&2
  exit 1
fi

mkdir -p "$REPO_ROOT/app/libs"
aar_dst="$REPO_ROOT/app/libs/$GECKOVIEW_AAR_NAME"
cp "$aar_src" "$aar_dst"

zip_entries="$(unzip -Z1 "$aar_dst")"
if ! printf '%s\n' "$zip_entries" | grep -qx 'jni/armeabi-v7a/libxul.so'; then
  echo "Missing jni/armeabi-v7a/libxul.so in $aar_dst" >&2
  exit 1
fi
if printf '%s\n' "$zip_entries" | grep -qE '^jni/(arm64-v8a|x86|x86_64)/'; then
  echo "Forbidden non-armeabi-v7a ABI detected in $aar_dst" >&2
  exit 1
fi

aar_size="$(stat -c '%s' "$aar_dst")"
aar_sha="$(sha256sum "$aar_dst" | awk '{print $1}')"
echo "EXPORTED_AAR=$aar_dst"
echo "AAR_SIZE_BYTES=$aar_size"
echo "AAR_SHA256=$aar_sha"
