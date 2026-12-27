#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

if [[ "$#" -gt 1 ]]; then
  echo "Usage: $0 [path-to-aar-or-zip-or-jar]" >&2
  exit 2
fi

TARGET="${1:-$REPO_ROOT/app/libs/$GECKOVIEW_AAR_NAME}"
if [[ ! -f "$TARGET" ]]; then
  echo "Target not found: $TARGET" >&2
  exit 1
fi

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"
API23_JAR="$ANDROID_SDK_ROOT/platforms/android-23/android.jar"

if [[ ! -f "$API23_JAR" ]]; then
  echo "Android API 23 platform jar not found: $API23_JAR" >&2
  exit 1
fi

python3 - "$API23_JAR" "$TARGET" <<'PY'
import io
import pathlib
import struct
import sys
import zipfile

api23_jar = pathlib.Path(sys.argv[1])
target_path = pathlib.Path(sys.argv[2])

# Verified API 16+ hidden framework method unhidden in API 28 (annotated @SuppressLint("NewApi")).
ALLOWLIST = {
    ("android/os/Process", "isIsolated", "()Z"),
}


def parse_class(data: bytes):
    off = 0
    _, _, _, cp_count = struct.unpack_from(">IHHH", data, off)
    off += 10
    cp = [None] * cp_count
    i = 1
    while i < cp_count:
        tag = data[off]
        off += 1
        if tag == 1:
            ln = struct.unpack_from(">H", data, off)[0]
            off += 2
            cp[i] = (tag, data[off : off + ln].decode("utf-8", "replace"))
            off += ln
        elif tag in (3, 4):
            cp[i] = (tag, struct.unpack_from(">I", data, off)[0])
            off += 4
        elif tag in (5, 6):
            cp[i] = (tag, struct.unpack_from(">Q", data, off)[0])
            off += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, struct.unpack_from(">H", data, off)[0])
            off += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            cp[i] = (tag, struct.unpack_from(">HH", data, off))
            off += 4
        elif tag == 15:
            cp[i] = (tag, struct.unpack_from(">BH", data, off))
            off += 3
        else:
            raise ValueError(f"Unknown constant pool tag {tag}")
        i += 1

    def utf8(idx: int) -> str:
        entry = cp[idx] if idx and idx < len(cp) else None
        return entry[1] if entry and entry[0] == 1 else ""

    def cls_name(idx: int) -> str:
        entry = cp[idx] if idx and idx < len(cp) else None
        return utf8(entry[1]) if entry and entry[0] == 7 else ""

    _, this_c, super_c, if_count = struct.unpack_from(">HHHH", data, off)
    off += 8
    this_name = cls_name(this_c)
    super_name = cls_name(super_c) if super_c else None
    ifaces = [
        cls_name(struct.unpack_from(">H", data, off + 2 * k)[0])
        for k in range(if_count)
    ]
    off += 2 * if_count

    def read_attrs(cur_off: int):
        ac = struct.unpack_from(">H", data, cur_off)[0]
        cur_off += 2
        attrs = []
        for _ in range(ac):
            an, al = struct.unpack_from(">HI", data, cur_off)
            cur_off += 6
            attrs.append((utf8(an), data[cur_off : cur_off + al]))
            cur_off += al
        return cur_off, attrs

    fc = struct.unpack_from(">H", data, off)[0]
    off += 2
    fields = set()
    for _ in range(fc):
        _, fn, fd = struct.unpack_from(">HHH", data, off)
        off += 6
        fields.add((utf8(fn), utf8(fd)))
        off, _ = read_attrs(off)

    mc = struct.unpack_from(">H", data, off)[0]
    off += 2
    methods = []
    for _ in range(mc):
        _, mn, md = struct.unpack_from(">HHH", data, off)
        off += 6
        off, mattrs = read_attrs(off)
        methods.append((utf8(mn), utf8(md), mattrs))

    _, cattrs = read_attrs(off)
    return this_name, super_name, ifaces, fields, methods, cattrs, cp


def has_api_guard_annotation(attrs, cp) -> bool:
    guard_indices = {
        struct.pack(">H", idx)
        for idx, entry in enumerate(cp)
        if entry and entry[0] == 1 and ("RequiresApi" in entry[1] or "TargetApi" in entry[1])
    }
    if not guard_indices:
        return False
    for aname, adata in attrs:
        if aname in ("RuntimeVisibleAnnotations", "RuntimeInvisibleAnnotations"):
            for raw_idx in guard_indices:
                if raw_idx in adata:
                    return True
    return False


def extract_code_cp_refs(code_bytes: bytes):
    code_len = struct.unpack_from(">I", code_bytes, 4)[0]
    bc = code_bytes[8 : 8 + code_len]
    refs = set()
    pc = 0
    while pc < code_len:
        inst_pc = pc
        op = bc[pc]
        pc += 1
        if op == 0x12:
            refs.add((inst_pc, op, bc[pc]))
            pc += 1
        elif op in (0x13, 0x14, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8, 0xBB, 0xBD, 0xC0, 0xC1):
            refs.add((inst_pc, op, struct.unpack_from(">H", bc, pc)[0]))
            pc += 2
        elif op in (0xB9, 0xBA):
            refs.add((inst_pc, op, struct.unpack_from(">H", bc, pc)[0]))
            pc += 4
        elif op == 0xC5:
            refs.add((inst_pc, op, struct.unpack_from(">H", bc, pc)[0]))
            pc += 3
        elif op in (0x10, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC):
            pc += 1
        elif op in (
            0x11,
            0x84,
            0x99,
            0x9A,
            0x9B,
            0x9C,
            0x9D,
            0x9E,
            0x9F,
            0xA0,
            0xA1,
            0xA2,
            0xA3,
            0xA4,
            0xA5,
            0xA6,
            0xA7,
            0xA8,
            0xC6,
            0xC7,
        ):
            pc += 2
        elif op in (0xC8, 0xC9):
            pc += 4
        elif op == 0xC4:
            wop = bc[pc]
            pc += 1
            pc += 4 if wop == 0x84 else 2
        elif op == 0xAA:
            pc += (4 - (pc % 4)) % 4
            _, low, high = struct.unpack_from(">iii", bc, pc)
            pc += 12 + 4 * (high - low + 1)
        elif op == 0xAB:
            pc += (4 - (pc % 4)) % 4
            _, npairs = struct.unpack_from(">ii", bc, pc)
            pc += 8 + 8 * npairs
    return refs


def is_platform_class(cls: str) -> bool:
    return cls.startswith(("android/", "java/", "javax/", "dalvik/")) and not cls.startswith(
        "android/support/"
    )


api_super = {}
api_ifaces = {}
api_fields = {}
api_methods = {}
with zipfile.ZipFile(api23_jar) as zf:
    for name in zf.namelist():
        if not name.endswith(".class"):
            continue
        c, sup, ifs, flds, meths, _, _ = parse_class(zf.read(name))
        api_super[c] = sup
        api_ifaces[c] = ifs
        api_fields[c] = flds
        api_methods[c] = {(m[0], m[1]) for m in meths}
api_classes = set(api_super.keys())


def has_member(cls: str, member, table) -> bool:
    visited = set()
    stack = [cls]
    while stack:
        cur = stack.pop()
        if not cur or cur in visited:
            continue
        visited.add(cur)
        if member in table.get(cur, ()):
            return True
        sup = api_super.get(cur)
        if sup:
            stack.append(sup)
        stack.extend(api_ifaces.get(cur, ()))
    return False


if target_path.suffix.lower() in (".aar", ".zip"):
    with zipfile.ZipFile(target_path) as aar_zf:
        jar_bytes = aar_zf.read("classes.jar")
    jar_ctx = zipfile.ZipFile(io.BytesIO(jar_bytes))
elif target_path.suffix.lower() == ".jar":
    jar_ctx = zipfile.ZipFile(target_path)
else:
    print(f"Unsupported file type: {target_path}", file=sys.stderr)
    sys.exit(2)

parsed_classes = []
sdk_int_helpers = set()
with jar_ctx as jar_zf:
    for name in sorted(jar_zf.namelist()):
        if not name.endswith(".class"):
            continue
        parsed = parse_class(jar_zf.read(name))
        c, _, _, _, meths, _, cp = parsed
        method_refs = []
        for mname, mdesc, mattrs in meths:
            code_data = next((d for an, d in mattrs if an == "Code"), None)
            refs = extract_code_cp_refs(code_data) if code_data else set()
            reads_sdk_int = False
            sdk_int_pcs = []
            for inst_pc, op, idx in refs:
                entry = cp[idx] if idx < len(cp) else None
                if op == 0xB2 and entry and entry[0] == 9:
                    rc_entry = cp[entry[1][0]]
                    nt_entry = cp[entry[1][1]]
                    rc = cp[rc_entry[1]][1]
                    rn = cp[nt_entry[1][0]][1]
                    if rc == "android/os/Build$VERSION" and rn == "SDK_INT":
                        reads_sdk_int = True
                        sdk_int_pcs.append(inst_pc)
            if reads_sdk_int and mdesc.endswith((")Z", ")I")):
                sdk_int_helpers.add((c, mname, mdesc))
            method_refs.append((mname, mdesc, mattrs, refs, reads_sdk_int, sdk_int_pcs))
        parsed_classes.append((parsed, method_refs))

# Propagate guardedness for methods calling SDK_INT helper methods and track inner class instantiations.
instantiation_sites = {}
class_guarded = {}
method_guarded = {}
method_earliest_guard_pc = {}

for (c, _, _, _, _, cattrs, cp), method_refs in parsed_classes:
    cls_g = has_api_guard_annotation(cattrs, cp)
    class_guarded[c] = cls_g
    for mname, mdesc, mattrs, refs, reads_sdk_int, sdk_int_pcs in method_refs:
        guard_pcs = list(sdk_int_pcs)
        calls_helper = False
        for inst_pc, op, idx in refs:
            if op in (0xB6, 0xB7, 0xB8, 0xB9):
                entry = cp[idx] if idx < len(cp) else None
                if entry and entry[0] in (10, 11):
                    rc = cp[cp[entry[1][0]][1]][1]
                    rn = cp[cp[entry[1][1]][1][0]][1]
                    rd = cp[cp[entry[1][1]][1][1]][1]
                    if (rc, rn, rd) in sdk_int_helpers:
                        calls_helper = True
                        guard_pcs.append(inst_pc)
        ann_guarded = cls_g or has_api_guard_annotation(mattrs, cp)
        mg = ann_guarded or reads_sdk_int or calls_helper
        method_guarded[(c, mname, mdesc)] = mg
        method_earliest_guard_pc[(c, mname, mdesc)] = (
            -1 if ann_guarded else (min(guard_pcs) if guard_pcs else None)
        )

for (c, _, _, _, _, _, cp), method_refs in parsed_classes:
    for mname, mdesc, _, refs, _, _ in method_refs:
        earliest_pc = method_earliest_guard_pc[(c, mname, mdesc)]
        for inst_pc, op, idx in refs:
            if op == 0xBB:
                entry = cp[idx] if idx < len(cp) else None
                if entry and entry[0] == 7:
                    target_cls = cp[entry[1]][1]
                    if "$" in target_cls:
                        site_guarded = earliest_pc is not None and (earliest_pc < 0 or inst_pc > earliest_pc)
                        instantiation_sites.setdefault(target_cls, []).append(site_guarded)

effective_class_guarded = {}
for c, cls_g in class_guarded.items():
    if cls_g:
        effective_class_guarded[c] = True
    elif "$" in c and c in instantiation_sites and all(instantiation_sites[c]):
        effective_class_guarded[c] = True
    else:
        effective_class_guarded[c] = False

guarded_hits = set()
unguarded_hits = set()
allowlisted_hits = set()

for (c, sup, ifs, _, _, _, cp), method_refs in parsed_classes:
    cls_g = effective_class_guarded[c]
    for base in ([sup] if sup else []) + ifs:
        if base and is_platform_class(base) and base not in api_classes:
            hit = (c, "<class>", f"extends/implements {base}")
            (guarded_hits if cls_g else unguarded_hits).add(hit)

    for mname, mdesc, _, refs, _, _ in method_refs:
        earliest_pc = -1 if cls_g else method_earliest_guard_pc[(c, mname, mdesc)]
        for inst_pc, op, idx in refs:
            entry = cp[idx] if idx < len(cp) else None
            if not entry:
                continue
            ref_guarded = earliest_pc is not None and (earliest_pc < 0 or inst_pc > earliest_pc)
            tag = entry[0]
            if tag == 7:
                rc = cp[entry[1]][1]
                if rc.startswith("[") or not is_platform_class(rc):
                    continue
                if rc not in api_classes:
                    hit = (c, f"{mname}{mdesc}", f"class {rc}")
                    (guarded_hits if ref_guarded else unguarded_hits).add(hit)
            elif tag in (9, 10, 11):
                rc = cp[cp[entry[1][0]][1]][1]
                if rc.startswith("[") or not is_platform_class(rc):
                    continue
                rn = cp[cp[entry[1][1]][1][0]][1]
                rd = cp[cp[entry[1][1]][1][1]][1]
                if (rc, rn, rd) in ALLOWLIST:
                    allowlisted_hits.add((c, f"{mname}{mdesc}", f"{rc}.{rn}{rd}"))
                    continue
                if rc not in api_classes:
                    hit = (c, f"{mname}{mdesc}", f"{rc}.{rn}:{rd}")
                    (guarded_hits if ref_guarded else unguarded_hits).add(hit)
                elif tag == 9:
                    if not has_member(rc, (rn, rd), api_fields):
                        hit = (c, f"{mname}{mdesc}", f"field {rc}.{rn}:{rd}")
                        (guarded_hits if ref_guarded else unguarded_hits).add(hit)
                else:
                    if not has_member(rc, (rn, rd), api_methods):
                        hit = (c, f"{mname}{mdesc}", f"method {rc}.{rn}{rd}")
                        (guarded_hits if ref_guarded else unguarded_hits).add(hit)

for item in sorted(unguarded_hits):
    print(f"UNGUARDED: {item[0]} {item[1]} -> {item[2]}")

if unguarded_hits:
    print(
        f"audit-dex-api23: FAIL ({len(unguarded_hits)} unguarded, "
        f"{len(guarded_hits)} guarded, {len(allowlisted_hits)} allowlisted, "
        f"{len(parsed_classes)} classes)",
        file=sys.stderr,
    )
    sys.exit(1)

print(
    f"audit-dex-api23: PASS ({len(parsed_classes)} classes, "
    f"{len(guarded_hits)} guarded API>23 refs, {len(allowlisted_hits)} allowlisted, 0 unguarded)"
)
PY
