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
MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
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

parse_java_major() {
  local java_bin="$1"
  local java_line java_raw
  java_line="$("$java_bin" -version 2>&1 | head -n 1)"
  java_raw="$(printf '%s\n' "$java_line" | sed -n 's/.*version "\([^"]*\)".*/\1/p')"
  if [[ "$java_raw" == 1.* ]]; then
    printf '%s\n' "$java_raw" | cut -d. -f2
  elif [[ -n "$java_raw" ]]; then
    printf '%s\n' "$java_raw" | cut -d. -f1 | cut -d- -f1
  else
    printf '0\n'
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

java_bin=""
java_major=0
if command -v java >/dev/null 2>&1; then
  java_bin="$(command -v java)"
  java_major="$(parse_java_major "$java_bin")"
fi
if [[ ! "$java_major" =~ ^[0-9]+$ || "$java_major" -lt "$JDK_MAJOR" ]]; then
  alt_jdk="$(find "$MOZBUILD_STATE_PATH/jdk" -maxdepth 1 -type d -name "jdk-${JDK_MAJOR}*" 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$alt_jdk" && -x "$alt_jdk/bin/java" ]]; then
    java_bin="$alt_jdk/bin/java"
    java_major="$(parse_java_major "$java_bin")"
  fi
fi
if [[ -n "$java_bin" && "$java_major" =~ ^[0-9]+$ && "$java_major" -ge "$JDK_MAJOR" ]]; then
  java_raw="$("$java_bin" -version 2>&1 | head -n 1 | sed -n 's/.*version "\([^"]*\)".*/\1/p')"
  ok java "${java_raw:-$java_major} ($java_bin)"
else
  fail java "requires JDK >= $JDK_MAJOR"
fi

sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk_dir" && -d "$MOZBUILD_STATE_PATH/android-sdk-linux" ]]; then
  sdk_dir="$MOZBUILD_STATE_PATH/android-sdk-linux"
fi
if [[ -n "$sdk_dir" && -d "$sdk_dir" ]]; then
  ok ANDROID_SDK "$sdk_dir"
else
  fail ANDROID_SDK "ANDROID_HOME/ANDROID_SDK_ROOT unset or missing"
fi

if [[ "$app_only" -eq 0 ]]; then
  if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" ]]; then
    export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-$RUST_VERSION}"
  fi

  check_cmd rustc
  check_cmd cargo

  rust_verbose=""
  rust_release=""
  rust_llvm=""
  if command -v rustc >/dev/null 2>&1; then
    if rust_verbose="$(rustc --version --verbose 2>&1)"; then
      rust_release="$(printf '%s\n' "$rust_verbose" | awk '/^release:/ {print $2}')"
      rust_llvm="$(printf '%s\n' "$rust_verbose" | awk '/^LLVM version:/ {print $3}')"
      if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" && "$rust_release" != "$RUST_VERSION" ]]; then
        fail rustc_version "$rust_release (expected $RUST_VERSION under RUSTUP_TOOLCHAIN=${RUSTUP_TOOLCHAIN:-default})"
      else
        ok rustc_version "$rust_release (LLVM ${rust_llvm:-unknown})"
      fi
    else
      fail rustc_version "failed under RUSTUP_TOOLCHAIN=${RUSTUP_TOOLCHAIN:-default}: $rust_verbose"
    fi
  fi

  if command -v rustup >/dev/null 2>&1; then
    if [[ -n "${RUSTUP_TOOLCHAIN:-}" ]]; then
      installed_targets="$(rustup target list --toolchain "$RUSTUP_TOOLCHAIN" --installed 2>/dev/null || true)"
    else
      installed_targets="$(rustup target list --installed 2>/dev/null || true)"
    fi
    missing_targets=()
    for req_target in armv7-linux-androideabi thumbv7neon-linux-androideabi aarch64-linux-android; do
      if ! printf '%s\n' "$installed_targets" | grep -qx "$req_target"; then
        missing_targets+=("$req_target")
      fi
    done
    if [[ "${#missing_targets[@]}" -eq 0 ]]; then
      ok rust_targets "armv7-linux-androideabi thumbv7neon-linux-androideabi aarch64-linux-android"
    else
      fail rust_targets "missing: ${missing_targets[*]}"
    fi
  fi

  clang_bin="$MOZBUILD_STATE_PATH/clang/bin/clang"
  if [[ -x "$clang_bin" && -n "$rust_llvm" ]]; then
    clang_ver="$("$clang_bin" --version | head -n 1 | sed -n 's/.*clang version \([0-9][0-9.]*\).*/\1/p')"
    clang_major="${clang_ver%%.*}"
    rust_llvm_major="${rust_llvm%%.*}"
    if [[ -n "$clang_major" && "$rust_llvm_major" == "$clang_major" ]]; then
      ok llvm_match "rustc LLVM $rust_llvm matches clang $clang_ver"
    else
      fail llvm_match "rustc LLVM $rust_llvm != clang ${clang_ver:-unknown} (cross-LTO/PGO requires matching LLVM major)"
    fi
  fi

  ndk_dir="${ANDROID_NDK_ROOT:-}"
  if [[ -z "$ndk_dir" && -d "$MOZBUILD_STATE_PATH/android-ndk-${ANDROID_NDK_VERSION:-r29}" ]]; then
    ndk_dir="$MOZBUILD_STATE_PATH/android-ndk-${ANDROID_NDK_VERSION:-r29}"
  fi
  if [[ -n "$ndk_dir" && -d "$ndk_dir" ]]; then
    ok ANDROID_NDK_ROOT "$ndk_dir"
  else
    fail ANDROID_NDK_ROOT "unset or missing"
  fi

  avail_gib="$(df -Pk "$REPO_ROOT" | awk 'NR==2 {print int($4/1048576)}')"
  if [[ -d "$REPO_ROOT/upstream/gecko" ]]; then
    min_gib=20
    if [[ "$avail_gib" -ge "$min_gib" ]]; then
      ok disk_space "${avail_gib}G free (gecko checkout present, requires >= ${min_gib}G)"
    else
      fail disk_space "${avail_gib}G free (gecko checkout present, requires >= ${min_gib}G)"
    fi
  else
    min_gib=60
    if [[ "$avail_gib" -ge "$min_gib" ]]; then
      ok disk_space "${avail_gib}G free"
    else
      fail disk_space "${avail_gib}G free (requires >= ${min_gib}G)"
    fi
  fi
fi

if [[ "$failures" -ne 0 ]]; then
  echo "verify-host-env: FAIL ($failures failed)" >&2
  exit 1
fi

echo "verify-host-env: PASS"
