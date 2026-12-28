#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

explicit_abi=""
APK_PATH=""
for arg in "$@"; do
  case "$arg" in
    -h|--help)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] <apk-path>"
      exit 0
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a)
      explicit_abi="${arg#--abi=}"
      ;;
    -*)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] <apk-path>" >&2
      exit 2
      ;;
    *)
      if [[ -n "$APK_PATH" ]]; then
        echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] <apk-path>" >&2
        exit 2
      fi
      APK_PATH="$arg"
      ;;
  esac
done

if [[ -z "$APK_PATH" ]]; then
  echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] <apk-path>" >&2
  exit 2
fi

if [[ -n "$explicit_abi" ]]; then
  TARGET_ABI="$explicit_abi"
elif [[ "$APK_PATH" == *arm64-v8a* ]]; then
  TARGET_ABI="arm64-v8a"
else
  TARGET_ABI="${TARGET_ABI:-armeabi-v7a}"
fi

ANDROID_MIN_SDK="${ANDROID_MIN_SDK:-23}"
MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"

if [[ ! -f "$APK_PATH" ]]; then
  echo "FAIL: APK not found: $APK_PATH" >&2
  exit 1
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL: python3 is required." >&2
  exit 1
fi

AAPT2_BIN=""
if command -v aapt2 >/dev/null 2>&1; then
  AAPT2_BIN="$(command -v aapt2)"
else
  AAPT2_BIN="$(find "$ANDROID_SDK_ROOT/build-tools" -mindepth 2 -maxdepth 2 -type f -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -z "$AAPT2_BIN" || ! -x "$AAPT2_BIN" ]]; then
  echo "FAIL: aapt2 not found in PATH or $ANDROID_SDK_ROOT/build-tools/*/" >&2
  exit 1
fi

DEXDUMP_BIN=""
APKANALYZER_BIN=""
if command -v dexdump >/dev/null 2>&1; then
  DEXDUMP_BIN="$(command -v dexdump)"
else
  DEXDUMP_BIN="$(find "$ANDROID_SDK_ROOT/build-tools" -mindepth 2 -maxdepth 2 -type f -name dexdump 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -z "$DEXDUMP_BIN" || ! -x "$DEXDUMP_BIN" ]]; then
  DEXDUMP_BIN=""
  if command -v apkanalyzer >/dev/null 2>&1; then
    APKANALYZER_BIN="$(command -v apkanalyzer)"
  else
    APKANALYZER_BIN="$(find "$ANDROID_SDK_ROOT/cmdline-tools" -mindepth 3 -maxdepth 3 -path '*/bin/apkanalyzer' -type f 2>/dev/null | sort -V | tail -n 1 || true)"
  fi
fi
if [[ -z "$DEXDUMP_BIN" && ( -z "$APKANALYZER_BIN" || ! -x "$APKANALYZER_BIN" ) ]]; then
  echo "FAIL: neither dexdump nor apkanalyzer found under PATH or $ANDROID_SDK_ROOT" >&2
  exit 1
fi

tmp_dir=""
cleanup() {
  if [[ -n "$tmp_dir" && -d "$tmp_dir" ]]; then
    rm -rf "$tmp_dir"
  fi
}
trap cleanup EXIT
tmp_dir="$(mktemp -d)"

failed=0

echo "=== APK Audit: $APK_PATH (expected ABI: $TARGET_ABI) ==="

# 1. Manifest metadata & minSdkVersion check (aapt2 dump badging)
badging="$("$AAPT2_BIN" dump badging "$APK_PATH")"
pkg_line="$(printf '%s\n' "$badging" | grep -m 1 '^package:' || true)"
min_sdk="$(printf '%s\n' "$badging" | sed -nE "s/^(minSdkVersion|sdkVersion):'([0-9]*)'.*/\2/p" | head -n 1)"
target_sdk="$(printf '%s\n' "$badging" | sed -n "s/^targetSdkVersion:'\([0-9]*\)'.*/\1/p" | head -n 1)"

if [[ -n "$pkg_line" ]]; then
  echo "$pkg_line"
fi
echo "minSdkVersion=${min_sdk:-MISSING} (expected $ANDROID_MIN_SDK)"
echo "targetSdkVersion=${target_sdk:-MISSING}"

if [[ "$min_sdk" != "$ANDROID_MIN_SDK" ]]; then
  echo "FAIL: minSdkVersion is '${min_sdk:-MISSING}', expected '$ANDROID_MIN_SDK'." >&2
  failed=1
fi

# 2. ABI check, ELF64 16 KB alignment check (arm64-v8a), & byte breakdown
abi_output=""
if ! abi_output="$(python3 - "$APK_PATH" "$TARGET_ABI" "$tmp_dir" <<'PY'
import os
import re
import struct
import sys
import zipfile

apk_path, target_abi, tmp_dir = sys.argv[1], sys.argv[2], sys.argv[3]
dex_re = re.compile(r"^classes\d*\.dex$")
PT_LOAD = 1
MIN_ARM64_PAGE_ALIGN = 16384

buckets = {
    "lib/": [0, 0],
    "classes*.dex": [0, 0],
    "res/": [0, 0],
    "assets/": [0, 0],
    "other": [0, 0],
}
abis = set()
dex_count = 0
baseline_prof_bytes = 0
errors = []

with zipfile.ZipFile(apk_path, "r") as zf:
    for info in zf.infolist():
        if info.is_dir():
            continue
        name = info.filename
        if name == "assets/dexopt/baseline.prof":
            baseline_prof_bytes = info.file_size
        if name.startswith("lib/"):
            parts = name.split("/")
            if len(parts) >= 3 and parts[1]:
                abis.add(parts[1])
            bucket = "lib/"
            if target_abi == "arm64-v8a" and name.endswith(".so"):
                data = zf.read(info)
                if len(data) < 64 or data[:4] != b"\x7fELF" or data[4] != 2:
                    errors.append(f"Expected ELF64 for {name}")
                else:
                    e_phoff = struct.unpack_from("<Q", data, 32)[0]
                    e_phentsize, e_phnum = struct.unpack_from("<HH", data, 54)
                    for idx in range(e_phnum):
                        off = e_phoff + idx * e_phentsize
                        p_type = struct.unpack_from("<I", data, off)[0]
                        if p_type == PT_LOAD:
                            p_align = struct.unpack_from("<Q", data, off + 48)[0]
                            if p_align < MIN_ARM64_PAGE_ALIGN:
                                errors.append(
                                    f"{name}: PT_LOAD[{idx}] p_align={p_align} < {MIN_ARM64_PAGE_ALIGN} (16 KB required)"
                                )
                                break
        elif dex_re.match(name):
            bucket = "classes*.dex"
            dex_count += 1
            out_path = os.path.join(tmp_dir, name)
            with zf.open(info, "r") as src, open(out_path, "wb") as dst:
                dst.write(src.read())
        elif name.startswith("res/"):
            bucket = "res/"
        elif name.startswith("assets/"):
            bucket = "assets/"
        else:
            bucket = "other"

        buckets[bucket][0] += info.compress_size
        buckets[bucket][1] += info.file_size

total_apk_bytes = os.path.getsize(apk_path)
mib = 1024 * 1024

print("LIB_ABIS=" + (",".join(sorted(abis)) if abis else "NONE"))
print(f"DEX_COUNT={dex_count}")
print("=== Size Breakdown ===")
print(f"{'Section':<14} {'Compressed (B)':>16} {'Uncompressed (B)':>18} {'APK MiB':>10}")
for label in ("lib/", "classes*.dex", "res/", "assets/", "other"):
    comp, uncomp = buckets[label]
    print(f"{label:<14} {comp:>16,} {uncomp:>18,} {comp / mib:>10.2f}")
print(f"{'TOTAL APK':<14} {total_apk_bytes:>16,} {'-':>18} {total_apk_bytes / mib:>10.2f}")

if not abis:
    errors.append("no native libraries found under lib/")
else:
    unexpected = sorted(a for a in abis if a != target_abi)
    if unexpected:
        errors.append(f"unexpected ABI(s) under lib/: {', '.join(unexpected)} (only {target_abi} allowed)")
    if target_abi not in abis:
        errors.append(f"required ABI '{target_abi}' missing from lib/")
if dex_count == 0:
    errors.append("no classes*.dex entries found in APK")

if target_abi == "arm64-v8a" and not any("PT_LOAD" in e or "ELF64" in e for e in errors):
    print("ELF64_16KB_ALIGNMENT=PASS")

if baseline_prof_bytes > 0:
    print(f"BASELINE_PROFILE=PRESENT ({baseline_prof_bytes} B)")
else:
    print("BASELINE_PROFILE=ABSENT")
    if "debug" not in os.path.basename(apk_path).lower():
        errors.append("missing or empty assets/dexopt/baseline.prof in release APK")

if errors:
    for err in errors:
        print(f"FAIL: {err}", file=sys.stderr)
    sys.exit(1)
PY
)"; then
  failed=1
fi
if [[ -n "$abi_output" ]]; then
  printf '%s\n' "$abi_output"
fi

# 3. DEX hygiene check
echo "=== DEX Hygiene ==="
if [[ -n "$DEXDUMP_BIN" ]]; then
  echo "DEX scanner: $DEXDUMP_BIN"
  forbidden_hits=""
  total_classes=0
  dex_files=0
  shopt -s nullglob
  for dex_file in "$tmp_dir"/classes*.dex; do
    dex_files=$((dex_files + 1))
    descriptors="$("$DEXDUMP_BIN" -f "$dex_file" | grep 'Class descriptor' || true)"
    if [[ -n "$descriptors" ]]; then
      class_count="$(printf '%s\n' "$descriptors" | wc -l | tr -d ' ')"
      total_classes=$((total_classes + class_count))
      hits="$(printf '%s\n' "$descriptors" | grep -iE 'androidx/compose|mozilla/components|org/mozilla/fenix|glean|nimbus|com/google/android/gms|com/google/firebase' || true)"
      if [[ -n "$hits" ]]; then
        forbidden_hits="${forbidden_hits}${hits}"$'\n'
      fi
    fi
  done
  shopt -u nullglob
  echo "Scanned $dex_files DEX file(s), $total_classes class descriptor(s)."
  if [[ -n "$forbidden_hits" ]]; then
    echo "FAIL: forbidden class descriptor(s) found in DEX:" >&2
    printf '%s' "$forbidden_hits" | head -n 40 >&2
    failed=1
  fi
else
  echo "DEX scanner: $APKANALYZER_BIN"
  pkg_list="$("$APKANALYZER_BIN" dex packages "$APK_PATH")"
  hits="$(printf '%s\n' "$pkg_list" | grep -iE 'androidx\.compose|mozilla\.components|org\.mozilla\.fenix|glean|nimbus|com\.google\.android\.gms|com\.google\.firebase' || true)"
  if [[ -n "$hits" ]]; then
    echo "FAIL: forbidden package/class entry found in DEX:" >&2
    printf '%s' "$hits" | head -n 40 >&2
    failed=1
  fi
fi

if [[ "$failed" -ne 0 ]]; then
  echo "audit-apk: FAIL ($APK_PATH)" >&2
  exit 1
fi

echo "audit-apk: PASS ($APK_PATH)"
