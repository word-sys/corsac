#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
app_only=0

for arg in "$@"; do
  case "$arg" in
    --app-only)
      app_only=1
      ;;
    *)
      echo "Usage: $0 [--app-only]" >&2
      exit 2
      ;;
  esac
done

JDK_MAJOR=17
if [[ -f "$REPO_ROOT/upstream.env" ]]; then
  set -a
  # shellcheck source=../upstream.env
  source "$REPO_ROOT/upstream.env"
  set +a
fi

failures=0

ok() {
  printf 'OK    %-18s %s\n' "$1" "$2"
}

fail() {
  printf 'FAIL  %-18s %s\n' "$1" "$2"
  failures=$((failures + 1))
}

check_cmd() {
  local name="$1"
  local path
  if path="$(command -v "$name" 2>/dev/null)"; then
    ok "$name" "$path"
  else
    fail "$name" "missing from PATH"
  fi
}

check_cmd git
check_cmd adb
check_cmd nm
check_cmd unzip
check_cmd sha256sum

if readelf_path="$(command -v llvm-readelf 2>/dev/null)"; then
  ok readelf "$readelf_path"
elif readelf_path="$(command -v readelf 2>/dev/null)"; then
  ok readelf "$readelf_path"
else
  fail readelf "neither llvm-readelf nor readelf found"
fi

if command -v python3 >/dev/null 2>&1; then
  py_ver="$(python3 --version 2>&1)"
  if python3 -c 'import sys; sys.exit(0 if sys.version_info >= (3, 9) else 1)'; then
    ok python3 "$py_ver"
  else
    fail python3 "$py_ver (requires >= 3.9)"
  fi
else
  fail python3 "missing from PATH"
fi

if command -v java >/dev/null 2>&1; then
  java_line="$(java -version 2>&1 | head -n 1)"
  java_raw="$(printf '%s\n' "$java_line" | sed -n 's/.*version "\([^"]*\)".*/\1/p')"
  java_major=0
  if [[ "$java_raw" == 1.* ]]; then
    java_major="$(printf '%s\n' "$java_raw" | cut -d. -f2)"
  elif [[ -n "$java_raw" ]]; then
    java_major="$(printf '%s\n' "$java_raw" | cut -d. -f1 | cut -d- -f1)"
  fi
  if [[ "$java_major" =~ ^[0-9]+$ ]] && [[ "$java_major" -ge "$JDK_MAJOR" ]]; then
    ok java "$java_raw"
  else
    fail java "${java_raw:-unknown} (requires JDK >= $JDK_MAJOR)"
  fi
else
  fail java "missing from PATH"
fi

sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -n "$sdk_dir" && -d "$sdk_dir" ]]; then
  ok ANDROID_SDK "$sdk_dir"
else
  fail ANDROID_SDK "ANDROID_HOME/ANDROID_SDK_ROOT unset or missing"
fi

if [[ "$app_only" -eq 0 ]]; then
  check_cmd rustc
  check_cmd cargo

  if [[ -n "${ANDROID_NDK_ROOT:-}" && -d "$ANDROID_NDK_ROOT" ]]; then
    ok ANDROID_NDK_ROOT "$ANDROID_NDK_ROOT"
  else
    fail ANDROID_NDK_ROOT "unset or missing"
  fi

  avail_gib="$(df -Pk "$REPO_ROOT" | awk 'NR==2 {print int($4/1048576)}')"
  if [[ "$avail_gib" -ge 60 ]]; then
    ok disk_space "${avail_gib}G free"
  else
    fail disk_space "${avail_gib}G free (requires >= 60G)"
  fi
fi

if [[ "$failures" -ne 0 ]]; then
  echo "verify-host-env: FAIL ($failures failed)" >&2
  exit 1
fi

echo "verify-host-env: PASS"
