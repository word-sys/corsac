#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

if [[ "$#" -gt 1 ]]; then
  echo "Usage: $0 [path-to-aar]" >&2
  exit 2
fi

TARGET="${1:-$REPO_ROOT/app/libs/$GECKOVIEW_AAR_NAME}"
if [[ ! -f "$TARGET" ]]; then
  echo "Target AAR not found: $TARGET" >&2
  exit 1
fi

python3 - "$TARGET" "$ANDROID_MIN_SDK" "$TARGET_ABI" <<'PY'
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

errors = []

with zipfile.ZipFile(aar_path) as zf:
    names = zf.namelist()
    name_set = set(names)

    if "AndroidManifest.xml" not in name_set:
        errors.append("Missing AndroidManifest.xml")
        manifest_root = None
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
        hdr = zf.read(so_name)[:20]
        if len(hdr) < 20 or hdr[:4] != b"\x7fELF":
            errors.append(f"Not a valid ELF binary: {so_name}")
            continue
        ei_class = hdr[4]
        e_machine = struct.unpack_from("<H", hdr, 18)[0]
        if ei_class != 1 or e_machine != 40:
            errors.append(
                f"Expected ELF32 ARM (class=1, machine=40) for {so_name}, got class={ei_class}, machine={e_machine}"
            )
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
    f"{elf_count} ELF32 ARM libs, res=clean)"
)
PY
