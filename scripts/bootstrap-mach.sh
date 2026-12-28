#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GECKO_DIR="$REPO_ROOT/upstream/gecko"
ENV_FILE="$REPO_ROOT/upstream.env"

if [[ -f "$ENV_FILE" ]]; then
  set -a
  # shellcheck source=../upstream.env
  source "$ENV_FILE"
  set +a
fi

with_system_packages=0
skip_mach=0

for arg in "$@"; do
  case "$arg" in
    --with-system-packages)
      with_system_packages=1
      ;;
    --skip-mach)
      skip_mach=1
      ;;
    *)
      echo "Usage: $0 [--with-system-packages] [--skip-mach]" >&2
      exit 2
      ;;
  esac
done

if [[ ! -x "$GECKO_DIR/mach" ]]; then
  echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"

if command -v rustup >/dev/null 2>&1; then
  rust_targets=(armv7-linux-androideabi thumbv7neon-linux-androideabi aarch64-linux-android)
  if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" ]]; then
    if ! rustup toolchain list | awk '{print $1}' | grep -qE "^${RUST_VERSION}(-|$)"; then
      rustup toolchain install "$RUST_VERSION" --profile minimal \
        --target armv7-linux-androideabi \
        --target thumbv7neon-linux-androideabi \
        --target aarch64-linux-android
    fi
    export RUSTUP_TOOLCHAIN="$RUST_VERSION"
    for rust_target in "${rust_targets[@]}"; do
      if ! rustup target list --toolchain "$RUST_VERSION" --installed | grep -qx "$rust_target"; then
        rustup target add --toolchain "$RUST_VERSION" "$rust_target"
      fi
    done
  else
    for rust_target in "${rust_targets[@]}"; do
      if ! rustup target list --installed | grep -qx "$rust_target"; then
        rustup target add "$rust_target"
      fi
    done
  fi
fi

if [[ "$skip_mach" -eq 0 ]]; then
  mach_extra=()
  if [[ "$with_system_packages" -eq 0 ]]; then
    mach_extra+=(--no-system-changes)
  fi
  (
    cd "$GECKO_DIR"
    MOZCONFIG=/dev/null ./mach --no-interactive bootstrap \
      --application-choice=mobile_android \
      "${mach_extra[@]}"
  )
  if [[ "$with_system_packages" -eq 0 ]]; then
    (
      cd "$GECKO_DIR"
      MOZCONFIG=/dev/null ./mach python -c '
import platform
from mozboot import android
os_name = android.get_os_name_for_android()
os_tag = android.get_os_tag_for_android(os_name)
android.ensure_android_ndk(os_name)
android.ensure_android_sdk(os_name, os_tag)
packages = android.get_android_packages(android.AndroidPackageList.ALL) - {"emulator"}
packages.update({"platforms;android-35", "platforms;android-23"})
android.ensure_android_packages(
    os_name,
    platform.machine(),
    packages=packages,
    avd_manifest=None,
    no_interactive=True,
)
'
    )
  fi
fi

ndk_ver=""
ndk_dir="$(find "$MOZBUILD_STATE_PATH" -maxdepth 1 -type d -name 'android-ndk-*' 2>/dev/null | sort -V | tail -n 1 || true)"
if [[ -n "$ndk_dir" ]]; then
  ndk_ver="$(basename "$ndk_dir")"
  ndk_ver="${ndk_ver#android-ndk-}"
else
  for candidate in "${ANDROID_NDK_ROOT:-}" "${ANDROID_NDK_HOME:-}"; do
    if [[ -n "$candidate" && -d "$candidate" ]]; then
      base="$(basename "$candidate")"
      if [[ "$base" == android-ndk-* ]]; then
        ndk_ver="${base#android-ndk-}"
      elif [[ -f "$candidate/source.properties" ]]; then
        ndk_ver="$(sed -n 's/^Pkg\.Revision = //p' "$candidate/source.properties" | head -n 1)"
      fi
      [[ -n "$ndk_ver" ]] && break
    fi
  done
fi

if [[ -z "$ndk_ver" ]]; then
  echo "Android NDK not found under $MOZBUILD_STATE_PATH or ANDROID_NDK_ROOT/ANDROID_NDK_HOME." >&2
  exit 1
fi

rust_ver=""
if command -v rustc >/dev/null 2>&1; then
  rust_ver="$(rustc --version | awk '{print $2}')"
fi

if [[ -z "$rust_ver" ]]; then
  echo "rustc not found or version could not be determined." >&2
  exit 1
fi

python3 - "$ENV_FILE" "$ndk_ver" "$rust_ver" <<'PY'
import pathlib, re, sys

env_path = pathlib.Path(sys.argv[1])
ndk_ver = sys.argv[2]
rust_ver = sys.argv[3]
text = env_path.read_text(encoding="utf-8")
text, n1 = re.subn(r"^ANDROID_NDK_VERSION=.*$", f"ANDROID_NDK_VERSION={ndk_ver}", text, flags=re.M)
text, n2 = re.subn(r"^RUST_VERSION=.*$", f"RUST_VERSION={rust_ver}", text, flags=re.M)
if n1 != 1 or n2 != 1:
    sys.exit(f"Failed to update upstream.env (ndk matches={n1}, rust matches={n2})")
env_path.write_text(text, encoding="utf-8")
PY

echo "ANDROID_NDK_VERSION=$ndk_ver"
echo "RUST_VERSION=$rust_ver"
echo "MOZBUILD_STATE_PATH=$MOZBUILD_STATE_PATH"
