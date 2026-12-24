#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"

RUNS=5
PACKAGE="io.github.word_sys.corsac"
COMPONENT="io.github.word_sys.corsac/.ui.BrowserActivity"
SERIAL=""

usage() {
  cat >&2 <<'EOF'
Usage: scripts/bench-cold-start.sh [options]
Options:
  --runs <N>            Number of cold-start iterations (default: 5)
  --package <pkg>       Application package name (default: io.github.word_sys.corsac)
  --activity <comp>     Launch component (default: io.github.word_sys.corsac/.ui.BrowserActivity)
  -s, --serial <id>     ADB device serial (required if multiple devices are connected)
  -h, --help            Show this help message
EOF
  exit 2
}

while [[ "$#" -gt 0 ]]; do
  case "$1" in
    --runs)
      [[ "$#" -ge 2 ]] || usage
      RUNS="$2"
      shift 2
      ;;
    --package)
      [[ "$#" -ge 2 ]] || usage
      PACKAGE="$2"
      shift 2
      ;;
    --activity)
      [[ "$#" -ge 2 ]] || usage
      COMPONENT="$2"
      shift 2
      ;;
    -s|--serial)
      [[ "$#" -ge 2 ]] || usage
      SERIAL="$2"
      shift 2
      ;;
    -h|--help)
      usage
      ;;
    *)
      usage
      ;;
  esac
done

if ! [[ "$RUNS" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --runs must be a positive integer, got '$RUNS'." >&2
  exit 2
fi

if [[ -z "$PACKAGE" || -z "$COMPONENT" ]]; then
  echo "FAIL: --package and --activity must not be empty." >&2
  exit 2
fi

ADB_BIN=""
if command -v adb >/dev/null 2>&1; then
  ADB_BIN="$(command -v adb)"
elif [[ -x "$ANDROID_SDK_ROOT/platform-tools/adb" ]]; then
  ADB_BIN="$ANDROID_SDK_ROOT/platform-tools/adb"
else
  echo "FAIL: adb not found in PATH or $ANDROID_SDK_ROOT/platform-tools/adb" >&2
  exit 1
fi

adb_cmd() {
  if [[ -n "$SERIAL" ]]; then
    "$ADB_BIN" -s "$SERIAL" "$@"
  else
    "$ADB_BIN" "$@"
  fi
}

if [[ -z "$SERIAL" ]]; then
  device_count="$("$ADB_BIN" devices | awk 'NR>1 && $2=="device" {count++} END {print count+0}')"
  if [[ "$device_count" -ne 1 ]]; then
    echo "FAIL: expected exactly 1 connected adb device (or pass -s <serial>), found $device_count." >&2
    "$ADB_BIN" devices >&2
    exit 1
  fi
fi

get_prop() {
  adb_cmd shell getprop "$1" | tr -d '\r'
}

compute_stats() {
  local label="$1"
  shift
  local sorted=()
  local line=""
  while IFS= read -r line; do
    sorted+=("$line")
  done < <(printf '%s\n' "$@" | sort -n)

  local count="${#sorted[@]}"
  local min_val="${sorted[0]}"
  local max_val="${sorted[$((count - 1))]}"
  local median_val=""
  local mid=0
  if (( count % 2 == 1 )); then
    mid=$((count / 2))
    median_val="${sorted[$mid]}"
  else
    mid=$((count / 2))
    median_val=$(( (sorted[$((mid - 1))] + sorted[$mid]) / 2 ))
  fi

  printf '%s: min=%s median=%s max=%s\n' "$label" "$min_val" "$median_val" "$max_val"
}

model="$(get_prop ro.product.model)"
release="$(get_prop ro.build.version.release)"
sdk="$(get_prop ro.build.version.sdk)"

echo "DEVICE_MODEL=${model:-unknown}"
echo "ANDROID_RELEASE=${release:-unknown}"
echo "ANDROID_SDK=${sdk:-unknown}"
echo "PACKAGE=$PACKAGE"
echo "COMPONENT=$COMPONENT"
echo "RUNS=$RUNS"

adb_cmd shell input keyevent KEYCODE_WAKEUP >/dev/null
adb_cmd shell wm dismiss-keyguard >/dev/null

total_times=()
wait_times=()

for ((i = 1; i <= RUNS; i++)); do
  adb_cmd shell am force-stop "$PACKAGE"
  sleep 2
  output="$(adb_cmd shell am start -W -n "$COMPONENT" | tr -d '\r')"

  total_ms="$(printf '%s\n' "$output" | awk '/^TotalTime:/ {print $2; exit}')"
  wait_ms="$(printf '%s\n' "$output" | awk '/^WaitTime:/ {print $2; exit}')"
  this_ms="$(printf '%s\n' "$output" | awk '/^ThisTime:/ {print $2; exit}')"

  if ! [[ "$total_ms" =~ ^[0-9]+$ ]] || ! [[ "$wait_ms" =~ ^[0-9]+$ ]]; then
    echo "FAIL: could not parse numeric TotalTime/WaitTime on run $i:" >&2
    printf '%s\n' "$output" >&2
    exit 1
  fi

  total_times+=("$total_ms")
  wait_times+=("$wait_ms")

  if [[ "$this_ms" =~ ^[0-9]+$ ]]; then
    echo "Run $i/$RUNS: TotalTime=${total_ms}ms WaitTime=${wait_ms}ms ThisTime=${this_ms}ms"
  else
    echo "Run $i/$RUNS: TotalTime=${total_ms}ms WaitTime=${wait_ms}ms"
  fi
done

echo "=== Summary (ms) ==="
compute_stats "TotalTime (ms)" "${total_times[@]}"
compute_stats "WaitTime  (ms)" "${wait_times[@]}"
echo "bench-cold-start: PASS ($RUNS runs)"
