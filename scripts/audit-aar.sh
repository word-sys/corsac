#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

explicit_abi=""
target_arg=""
for arg in "$@"; do
  case "$arg" in
    --abi=armeabi-v7a|--abi=arm64-v8a)
      explicit_abi="${arg#--abi=}"
      ;;
    -h|--help)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [path-to-aar]"
      exit 0
      ;;
    -*)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [path-to-aar]" >&2
      exit 2
      ;;
    *)
      if [[ -n "$target_arg" ]]; then
        echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [path-to-aar]" >&2
        exit 2
      fi
      target_arg="$arg"
      ;;
  esac
done

expected_abi="$explicit_abi"
if [[ -z "$expected_abi" ]]; then
  if [[ "$target_arg" == *arm64* ]]; then
    expected_abi="arm64-v8a"
  else
    expected_abi="${TARGET_ABI:-armeabi-v7a}"
  fi
fi

if [[ -n "$target_arg" ]]; then
  TARGET="$target_arg"
elif [[ "$expected_abi" == "arm64-v8a" ]]; then
  TARGET="$REPO_ROOT/app/libs/${GECKOVIEW_AAR_NAME_ARM64:-geckoview-corsac-arm64.aar}"
else
  TARGET="$REPO_ROOT/app/libs/$GECKOVIEW_AAR_NAME"
fi

if [[ ! -f "$TARGET" ]]; then
  echo "Target AAR not found: $TARGET" >&2
  exit 1
fi

python3 - "$TARGET" "$ANDROID_MIN_SDK" "$expected_abi" <<'PY'
import pathlib
import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile

aar_path = pathlib.Path(sys.argv[1])
expected_min_sdk = sys.argv[2]
expected_abi = sys.argv[3]

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
BAD_RES_NAME_RE = re.compile(r"(firefox|fenix|mozilla_logo)", re.I)
BAD_BRAND_TEXT_RE = re.compile(r"\b(firefox|fenix|mozilla firefox)\b", re.I)

PT_LOAD = 1
MIN_ARM64_PAGE_ALIGN = 16384


def check_elf64_16k_alignment(data: bytes, so_name: str, errors: list[str]) -> bool:
    if len(data) < 64:
        errors.append(f"Truncated ELF64 header: {so_name}")
        return False
    e_phoff = struct.unpack_from("<Q", data, 32)[0]
    e_phentsize, e_phnum = struct.unpack_from("<HH", data, 54)
    if e_phoff == 0 or e_phnum == 0 or e_phentsize < 56:
        errors.append(f"Invalid ELF64 program header table: {so_name}")
        return False
    end = e_phoff + e_phentsize * e_phnum
    if end > len(data):
        errors.append(f"Truncated ELF64 program headers: {so_name}")
        return False
    loads_checked = 0
    for idx in range(e_phnum):
        off = e_phoff + idx * e_phentsize
        p_type = struct.unpack_from("<I", data, off)[0]
        if p_type != PT_LOAD:
            continue
        p_align = struct.unpack_from("<Q", data, off + 48)[0]
        loads_checked += 1
        if p_align < MIN_ARM64_PAGE_ALIGN:
            errors.append(
                f"{so_name}: PT_LOAD[{idx}] p_align={p_align} < {MIN_ARM64_PAGE_ALIGN} (16 KB required for arm64-v8a)"
            )
            return False
    if loads_checked == 0:
        errors.append(f"{so_name}: no PT_LOAD segments found")
        return False
    return True


errors = []
elf_label = "ELF32 ARM" if expected_abi == "armeabi-v7a" else "ELF64 AArch64 (16 KB)"

with zipfile.ZipFile(aar_path) as zf:
    names = zf.namelist()
    name_set = set(names)

    if "AndroidManifest.xml" not in name_set:
        errors.append("Missing AndroidManifest.xml")
    else:
        manifest_bytes = zf.read("AndroidManifest.xml")
        manifest_root = ET.fromstring(manifest_bytes)
        uses_sdk = manifest_root.find("uses-sdk")
        actual_min_sdk = uses_sdk.get(f"{ANDROID_NS}minSdkVersion") if uses_sdk is not None else None
        if actual_min_sdk != expected_min_sdk:
            errors.append(
                f"AndroidManifest.xml minSdkVersion={actual_min_sdk!r}, expected {expected_min_sdk!r}"
            )
        for elem in manifest_root.iter():
            label = elem.get(f"{ANDROID_NS}label")
            if label and BAD_BRAND_TEXT_RE.search(label):
                errors.append(f"Forbidden branding in AndroidManifest.xml label: {label!r}")

    if "classes.jar" not in name_set or zf.getinfo("classes.jar").file_size == 0:
        errors.append("Missing or empty classes.jar")

    jni_abis = set()
    so_entries = []
    for name in names:
        if not name.startswith("jni/"):
            continue
        parts = name.split("/")
        if len(parts) >= 2 and parts[1]:
            jni_abis.add(parts[1])
        if name.endswith(".so"):
            so_entries.append(name)

    if jni_abis != {expected_abi}:
        errors.append(f"Invalid jni/ ABIs {sorted(jni_abis)}, expected [{expected_abi!r}]")

    for req_so in (f"jni/{expected_abi}/libxul.so", f"jni/{expected_abi}/libmozglue.so"):
        if req_so not in name_set:
            errors.append(f"Missing required library: {req_so}")

    elf_count = 0
    for so_name in sorted(so_entries):
        if not so_name.startswith(f"jni/{expected_abi}/"):
            errors.append(f"Library outside {expected_abi}: {so_name}")
            continue
        data = zf.read(so_name)
        if len(data) < 20 or data[:4] != b"\x7fELF":
            errors.append(f"Not a valid ELF binary: {so_name}")
            continue
        ei_class = data[4]
        e_machine = struct.unpack_from("<H", data, 18)[0]
        if expected_abi == "armeabi-v7a":
            if ei_class != 1 or e_machine != 40:
                errors.append(
                    f"Expected ELF32 ARM (class=1, machine=40) for {so_name}, got class={ei_class}, machine={e_machine}"
                )
                continue
        else:
            if ei_class != 2 or e_machine != 183:
                errors.append(
                    f"Expected ELF64 AArch64 (class=2, machine=183) for {so_name}, got class={ei_class}, machine={e_machine}"
                )
                continue
            if not check_elf64_16k_alignment(data, so_name, errors):
                continue
        elf_count += 1

    res_entries = [n for n in names if n.startswith("res/")]
    for res_name in sorted(res_entries):
        if BAD_RES_NAME_RE.search(pathlib.PurePosixPath(res_name).name):
            errors.append(f"Forbidden branding resource name: {res_name}")
        if res_name.endswith(".xml"):
            xml_text = zf.read(res_name).decode("utf-8", errors="replace")
            match = BAD_BRAND_TEXT_RE.search(xml_text)
            if match:
                errors.append(f"Forbidden branding string {match.group(0)!r} in {res_name}")

if errors:
    for err in errors:
        print(f"FAIL: {err}", file=sys.stderr)
    print(f"audit-aar: FAIL ({len(errors)} error(s))", file=sys.stderr)
    sys.exit(1)

print(
    f"audit-aar: PASS (minSdk={expected_min_sdk}, abi={expected_abi}, "
    f"{elf_count} {elf_label} libs, res=clean)"
)
PY
