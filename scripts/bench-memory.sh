#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"

PACKAGE="io.github.word_sys.corsac"
SERIAL=""
SHOW_HEADER=0
SHOW_DETAILS=0
SCENARIO="snapshot"

usage() {
  cat >&2 <<'EOF'
Usage: scripts/bench-memory.sh [options] [scenario]
Standard scenarios:
  idle-home, 1-tab, 5-tabs, 10-tabs, with-extensions
Options:
  --package <pkg>       Application package name (default: io.github.word_sys.corsac)
  -s, --serial <id>     ADB device serial (required if multiple devices are connected)
  --header              Print Markdown table header before the row
  --details             Print per-process PSS/RSS/VSZ breakdown to stderr
  -h, --help            Show this help message
EOF
  exit 2
}

positional=()
while [[ "$#" -gt 0 ]]; do
  case "$1" in
    --package)
      [[ "$#" -ge 2 ]] || usage
      PACKAGE="$2"
      shift 2
      ;;
    -s|--serial)
      [[ "$#" -ge 2 ]] || usage
      SERIAL="$2"
      shift 2
      ;;
    --header)
      SHOW_HEADER=1
      shift
      ;;
    --details)
      SHOW_DETAILS=1
      shift
      ;;
    -h|--help)
      usage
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

if [[ "${#positional[@]}" -gt 1 ]]; then
  usage
elif [[ "${#positional[@]}" -eq 1 ]]; then
  SCENARIO="${positional[0]}"
fi

if [[ -z "$PACKAGE" ]]; then
  echo "FAIL: --package must not be empty." >&2
  exit 2
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL: python3 is required." >&2
  exit 1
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

# API 26+ supports `ps -A`; API 23 (Android 6.0.1) uses `ps`.
ps_out="$(adb_cmd shell ps -A 2>/dev/null | tr -d '\r' || true)"
ps_lines="$(printf '%s\n' "$ps_out" | wc -l | tr -d ' ')"
if [[ "$ps_lines" -le 2 ]]; then
  ps_out="$(adb_cmd shell ps | tr -d '\r')"
fi

proc_rows="$(printf '%s\n' "$ps_out" | awk -v pkg="$PACKAGE" '
  NR > 1 {
    name = $NF
    if (name == pkg || index(name, pkg ":") == 1) {
      # Both toybox/toolbox ps outputs have: USER PID PPID VSIZE RSS ... NAME
      print $2, $4, $5, name
    }
  }
')"

if [[ -z "$proc_rows" ]]; then
  echo "FAIL: no running processes found for package '$PACKAGE'." >&2
  exit 1
fi

sum_pss_kb=0
sum_rss_kb=0
max_vsz_kb=0
proc_count=0

if [[ "$SHOW_DETAILS" -eq 1 ]]; then
  echo "=== Per-Process Memory ($SCENARIO) ===" >&2
  printf '%-8s %10s %10s %10s  %s\n' "PID" "PSS(KB)" "RSS(KB)" "VSZ(KB)" "PROCESS" >&2
fi

while read -r pid vsz_kb ps_rss_kb proc_name; do
  [[ -n "$pid" ]] || continue
  mem_out="$(adb_cmd shell dumpsys meminfo "$pid" </dev/null | tr -d '\r')"

  pss_kb="$(printf '%s\n' "$mem_out" | awk '/^[[:space:]]*TOTAL[[:space:]]+[0-9]+/ {print $2; exit}')"
  if ! [[ "$pss_kb" =~ ^[0-9]+$ ]]; then
    pss_kb="$(printf '%s\n' "$mem_out" | awk '/TOTAL PSS:/ {print $3; exit}')"
  fi
  if ! [[ "$pss_kb" =~ ^[0-9]+$ ]]; then
    pss_kb=0
  fi

  # Prefer TOTAL RSS when reported by dumpsys meminfo (API 28+), else fall back to ps RSS (API 23).
  rss_kb="$(printf '%s\n' "$mem_out" | awk 'match($0, /TOTAL RSS:[[:space:]]*[0-9]+/) { s = substr($0, RSTART, RLENGTH); sub(/.*:[[:space:]]*/, "", s); print s; exit }')"
  if ! [[ "$rss_kb" =~ ^[0-9]+$ ]]; then
    if [[ "$ps_rss_kb" =~ ^[0-9]+$ ]]; then
      rss_kb="$ps_rss_kb"
    else
      rss_kb=0
    fi
  fi

  if ! [[ "$vsz_kb" =~ ^[0-9]+$ ]]; then
    vsz_kb=0
  fi

  sum_pss_kb=$((sum_pss_kb + pss_kb))
  sum_rss_kb=$((sum_rss_kb + rss_kb))
  if (( vsz_kb > max_vsz_kb )); then
    max_vsz_kb="$vsz_kb"
  fi
  proc_count=$((proc_count + 1))

  if [[ "$SHOW_DETAILS" -eq 1 ]]; then
    printf '%-8s %10s %10s %10s  %s\n' "$pid" "$pss_kb" "$rss_kb" "$vsz_kb" "$proc_name" >&2
  fi
done <<< "$proc_rows"

free_ram_line="$(adb_cmd shell dumpsys meminfo | tr -d '\r' | grep -m 1 'Free RAM:' || true)"
free_ram_kb="$(printf '%s\n' "$free_ram_line" | sed -nE 's/.*Free RAM:[[:space:]]*([0-9,]+)[[:space:]]*[kK][bB].*/\1/p' | tr -d ',' | head -n 1 || true)"

if [[ "$SHOW_HEADER" -eq 1 ]]; then
  echo "| Scenario | Processes | Total PSS | Total RSS | Max VSZ | Device Free RAM |"
  echo "| :--- | ---: | ---: | ---: | ---: | ---: |"
fi

python3 - "$SCENARIO" "$proc_count" "$sum_pss_kb" "$sum_rss_kb" "$max_vsz_kb" "${free_ram_kb:-}" <<'PY'
import sys

scenario = sys.argv[1]
procs = int(sys.argv[2])
pss_kb = int(sys.argv[3])
rss_kb = int(sys.argv[4])
vsz_kb = int(sys.argv[5])
free_raw = sys.argv[6]

def fmt(kb: int) -> str:
    return f"{kb:,} KB ({kb / 1024.0:.2f} MiB)"

free_str = fmt(int(free_raw)) if free_raw.isdigit() else "N/A"
print(f"| {scenario} | {procs} | {fmt(pss_kb)} | {fmt(rss_kb)} | {fmt(vsz_kb)} | {free_str} |")
PY
