#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

if [[ "$#" -gt 1 ]]; then
  echo "Usage: $0 [path-to-aar-or-dir-or-so]" >&2
  exit 2
fi

TARGET="${1:-$REPO_ROOT/app/libs/$GECKOVIEW_AAR_NAME}"
if [[ ! -e "$TARGET" ]]; then
  echo "Target not found: $TARGET" >&2
  exit 1
fi

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-$ANDROID_NDK_VERSION}"
NDK_PREBUILT="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64"
API23_LIB_DIR="$NDK_PREBUILT/sysroot/usr/lib/arm-linux-androideabi/23"

if [[ ! -d "$API23_LIB_DIR" ]]; then
  echo "NDK API 23 sysroot lib dir not found: $API23_LIB_DIR" >&2
  exit 1
fi

if [[ -x "$NDK_PREBUILT/bin/llvm-readelf" ]]; then
  READELF_BIN="$NDK_PREBUILT/bin/llvm-readelf"
elif command -v llvm-readelf >/dev/null 2>&1; then
  READELF_BIN="$(command -v llvm-readelf)"
elif command -v readelf >/dev/null 2>&1; then
  READELF_BIN="$(command -v readelf)"
else
  echo "Neither llvm-readelf nor readelf found." >&2
  exit 1
fi

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/corsac-sym-audit.XXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT

if [[ -f "$TARGET" ]]; then
  case "$TARGET" in
    *.aar|*.zip)
      unzip -q -j "$TARGET" 'jni/armeabi-v7a/*.so' -d "$WORK_DIR"
      ;;
    *.so)
      cp "$TARGET" "$WORK_DIR/$(basename "$TARGET")"
      ;;
    *)
      echo "Unsupported file type: $TARGET" >&2
      exit 2
      ;;
  esac
elif [[ -d "$TARGET" ]]; then
  find "$TARGET" -type f -name '*.so' -exec cp {} "$WORK_DIR/" \;
fi

if ! find "$WORK_DIR" -maxdepth 1 -type f -name '*.so' | grep -q .; then
  echo "No .so files found in target: $TARGET" >&2
  exit 1
fi

python3 - "$READELF_BIN" "$API23_LIB_DIR" "$WORK_DIR" <<'PY'
import pathlib
import re
import subprocess
import sys

readelf_bin = sys.argv[1]
api23_dir = pathlib.Path(sys.argv[2])
work_dir = pathlib.Path(sys.argv[3])

FORBIDDEN_LIBS = {
    "libaaudio.so",
    "libamidi.so",
    "libnativewindow.so",
    "libneuralnetworks.so",
}
FORBIDDEN_VERSIONS = (
    "@LIBC_N",
    "@LIBC_O",
    "@LIBC_P",
    "@LIBC_Q",
    "@LIBC_R",
    "@LIBC_S",
    "@LIBC_T",
    "@LIBC_U",
    "@LIBC_V",
)
NEEDED_RE = re.compile(r"\(NEEDED\).*Shared library:\s+\[([^\]]+)\]")
SYMTAB_HDR_RE = re.compile(r"^\s*Num:\s+Value\s+Size\s+Type\s+Bind\s+Vis\s+Ndx\s+Name")


def is_elf(path: pathlib.Path) -> bool:
    try:
        with path.open("rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def inspect_elf(path: pathlib.Path):
    out = subprocess.check_output(
        [readelf_bin, "--wide", "-d", "--dyn-syms", str(path)],
        text=True,
        stderr=subprocess.STDOUT,
    )
    needed = []
    defined = set()
    undefined = []
    in_dynsym = False
    for line in out.splitlines():
        if line.startswith("Symbol table '.dynsym'"):
            in_dynsym = True
            continue
        if in_dynsym:
            if not line.strip():
                in_dynsym = False
                continue
            if SYMTAB_HDR_RE.match(line):
                continue
            parts = line.split()
            if len(parts) < 8:
                continue
            bind = parts[4]
            ndx = parts[6]
            raw_name = parts[7]
            base_name = raw_name.split("@", 1)[0]
            if not base_name:
                continue
            if ndx == "UND":
                if bind not in ("WEAK", "LOCAL"):
                    undefined.append(raw_name)
            else:
                if bind != "LOCAL":
                    defined.add(base_name)
        else:
            m = NEEDED_RE.search(line)
            if m:
                needed.append(m.group(1))
    return needed, defined, undefined


api23_sos = sorted(api23_dir.glob("*.so"))
target_sos = sorted(work_dir.glob("*.so"))

allowed_libs = {p.name for p in api23_sos} | {p.name for p in target_sos}
allowed_syms = set()
for p in api23_sos:
    if not is_elf(p):
        continue
    _, defs, _ = inspect_elf(p)
    allowed_syms.update(defs)

target_meta = {}
for p in target_sos:
    needed, defs, undefs = inspect_elf(p)
    target_meta[p.name] = (needed, undefs)
    allowed_syms.update(defs)

failed = False
for name in sorted(target_meta):
    needed, undefs = target_meta[name]
    bad_libs = []
    for lib in needed:
        if lib in FORBIDDEN_LIBS:
            bad_libs.append(f"{lib} (API>23 forbidden)")
        elif lib not in allowed_libs:
            bad_libs.append(f"{lib} (not in API 23 sysroot or bundle)")

    bad_syms = []
    for sym in sorted(set(undefs)):
        base = sym.split("@", 1)[0]
        if any(ver in sym for ver in FORBIDDEN_VERSIONS):
            bad_syms.append(f"{sym} (API>23 version)")
        elif base not in allowed_syms:
            bad_syms.append(sym)

    if bad_libs or bad_syms:
        failed = True
        print(f"FAIL  {name}")
        for lib in bad_libs:
            print(f"  DT_NEEDED: {lib}")
        for sym in bad_syms:
            print(f"  UND_SYM:   {sym}")
    else:
        print(f"OK    {name}")

if failed:
    sys.exit(1)

print(f"audit-symbols: PASS ({len(target_sos)} libraries checked)")
PY
