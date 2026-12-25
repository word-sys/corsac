#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"

usage() {
  echo "Usage: $0 [--allow-newer-api] [--activity <Activity>] [--url <url>] [--wait <seconds>] [--log-out <path>] <apk-path> <package-name>" >&2
  exit 2
}

allow_newer_api=0
activity=""
launch_url=""
wait_seconds=8
log_out=""
positional=()

while [[ "$#" -gt 0 ]]; do
  case "$1" in
    --allow-newer-api)
      allow_newer_api=1
      shift
      ;;
    --activity)
      [[ "$#" -ge 2 ]] || usage
      activity="$2"
      shift 2
      ;;
    --url)
      [[ "$#" -ge 2 ]] || usage
      launch_url="$2"
      shift 2
      ;;
    --wait)
      [[ "$#" -ge 2 ]] || usage
      wait_seconds="$2"
      shift 2
      ;;
    --log-out)
      [[ "$#" -ge 2 ]] || usage
      log_out="$2"
      shift 2
      ;;
    -h|--help)
      usage
      ;;
    --)
      shift
      positional+=("$@")
      break
      ;;
    -*)
      usage
      ;;
    *)
      positional+=("$1")
      shift
      ;;
  esac
done

if [[ "${#positional[@]}" -ne 2 ]]; then
  usage
fi

APK_PATH="${positional[0]}"
PACKAGE_NAME="${positional[1]}"

if [[ ! -f "$APK_PATH" ]]; then
  echo "APK not found: $APK_PATH" >&2
  exit 1
fi
if [[ -z "$PACKAGE_NAME" ]]; then
  echo "Package name must not be empty." >&2
  exit 1
fi
if ! [[ "$wait_seconds" =~ ^[0-9]+$ ]]; then
  echo "Invalid --wait value: $wait_seconds" >&2
  exit 2
fi

if command -v adb >/dev/null 2>&1; then
  ADB_BIN="$(command -v adb)"
elif [[ -x "$ANDROID_SDK_ROOT/platform-tools/adb" ]]; then
  ADB_BIN="$ANDROID_SDK_ROOT/platform-tools/adb"
else
  echo "adb not found in PATH or $ANDROID_SDK_ROOT/platform-tools/adb" >&2
  exit 1
fi

device_count="$("$ADB_BIN" devices | awk 'NR>1 && $2=="device" {count++} END {print count+0}')"
if [[ "$device_count" -ne 1 ]]; then
  echo "Expected exactly 1 connected adb device, found $device_count." >&2
  "$ADB_BIN" devices >&2
  exit 1
fi

get_prop() {
  "$ADB_BIN" shell getprop "$1" | tr -d '\r'
}

model="$(get_prop ro.product.model)"
release="$(get_prop ro.build.version.release)"
sdk="$(get_prop ro.build.version.sdk)"
abi="$(get_prop ro.product.cpu.abi)"

echo "DEVICE_MODEL=$model"
echo "ANDROID_RELEASE=$release"
echo "ANDROID_SDK=$sdk"
echo "DEVICE_ABI=$abi"

if ! [[ "$sdk" =~ ^[0-9]+$ ]]; then
  echo "Failed to read numeric ro.build.version.sdk: $sdk" >&2
  exit 1
fi
if [[ "$sdk" -gt "$ANDROID_MIN_SDK" && "$allow_newer_api" -ne 1 ]]; then
  echo "Connected device SDK ($sdk) is above API $ANDROID_MIN_SDK; pass --allow-newer-api to override." >&2
  exit 1
fi

"$ADB_BIN" install -r "$APK_PATH"
"$ADB_BIN" logcat -c

if [[ -n "$activity" ]]; then
  if [[ -n "$launch_url" ]]; then
    "$ADB_BIN" shell am start -W -a android.intent.action.VIEW -d "$launch_url" -n "${PACKAGE_NAME}/${activity}"
  else
    "$ADB_BIN" shell am start -W -n "${PACKAGE_NAME}/${activity}"
  fi
elif [[ -n "$launch_url" ]]; then
  "$ADB_BIN" shell am start -W -a android.intent.action.VIEW -d "$launch_url" "$PACKAGE_NAME"
else
  "$ADB_BIN" shell monkey -p "$PACKAGE_NAME" -c android.intent.category.LAUNCHER 1
fi

sleep "$wait_seconds"

log_file="${log_out:-$(mktemp "${TMPDIR:-/tmp}/corsac-smoke-logcat.XXXXXX")}"
cleanup() {
  if [[ -z "$log_out" ]]; then
    rm -f "$log_file"
  fi
}
trap cleanup EXIT

"$ADB_BIN" logcat -d -v threadtime > "$log_file"

FATAL_PATTERN='UnsatisfiedLinkError|NoSuchMethodError|VerifyError|NoClassDefFoundError|SIGSEGV|SIGILL|FATAL EXCEPTION'
if grep -E "$FATAL_PATTERN" "$log_file" >/dev/null 2>&1; then
  echo "device-smoke-test: FAIL (fatal error detected in logcat)" >&2
  grep -E -n -C 2 "$FATAL_PATTERN" "$log_file" >&2
  exit 1
fi

if ! "$ADB_BIN" shell ps | tr -d '\r' | grep -F "$PACKAGE_NAME" >/dev/null 2>&1; then
  echo "device-smoke-test: FAIL (process $PACKAGE_NAME not running after ${wait_seconds}s)" >&2
  exit 1
fi

echo "device-smoke-test: PASS ($PACKAGE_NAME running on API $sdk, 0 fatal signatures)"
