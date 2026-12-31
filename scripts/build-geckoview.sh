#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"

if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" ]]; then
  export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-$RUST_VERSION}"
fi

no_build=0
no_pgo=0
pgo_profile="${CORSAC_PGO_PROFILE:-}"
build_abi="${TARGET_ABI:-armeabi-v7a}"
for arg in "$@"; do
  case "$arg" in
    --no-build)
      no_build=1
      ;;
    --no-pgo)
      no_pgo=1
      ;;
    --pgo-profile=*)
      pgo_profile="${arg#--pgo-profile=}"
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a)
      build_abi="${arg#--abi=}"
      ;;
    -h|--help)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [--no-build] [--no-pgo] [--pgo-profile=<path>]"
      exit 0
      ;;
    *)
      echo "Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [--no-build] [--no-pgo] [--pgo-profile=<path>]" >&2
      exit 2
      ;;
  esac
done

case "$build_abi" in
  armeabi-v7a)
    abi_slug="armv7"
    mozconfig_src="$REPO_ROOT/mozconfig"
    obj_dir="$REPO_ROOT/upstream/obj-corsac-armv7"
    aar_name="${GECKOVIEW_AAR_NAME:-geckoview-corsac-armv7.aar}"
    forbidden_re='^jni/(arm64-v8a|x86|x86_64)/'
    ;;
  arm64-v8a)
    abi_slug="arm64"
    mozconfig_src="$REPO_ROOT/mozconfig-arm64"
    obj_dir="$REPO_ROOT/upstream/obj-corsac-arm64"
    aar_name="${GECKOVIEW_AAR_NAME_ARM64:-geckoview-corsac-arm64.aar}"
    forbidden_re='^jni/(armeabi-v7a|x86|x86_64)/'
    ;;
  *)
    echo "Unsupported ABI: $build_abi" >&2
    exit 2
    ;;
esac

pgo_abi_dir="$REPO_ROOT/upstream/pgo-profiles/$abi_slug"
if [[ "$no_pgo" -eq 1 ]]; then
  unset CORSAC_PGO_PROFILE CORSAC_PGO_ORDERFILE CORSAC_PGO_JARLOG || true
else
  if [[ -z "$pgo_profile" && -f "$pgo_abi_dir/merged.profdata" ]]; then
    pgo_profile="$pgo_abi_dir/merged.profdata"
  fi
  if [[ -n "$pgo_profile" ]]; then
    profile_meta="$(dirname "$pgo_profile")/profile-meta.env"
    if [[ -f "$profile_meta" ]]; then
      profile_abi="$(
        set -a
        # shellcheck disable=SC1090
        source "$profile_meta"
        set +a
        printf '%s' "${PROFILE_ABI:-}"
      )"
      if [[ -n "$profile_abi" && "$profile_abi" != "$build_abi" ]]; then
        echo "Cross-ABI PGO mismatch: $pgo_profile was collected for $profile_abi, not $build_abi." >&2
        exit 1
      fi
    fi
    export CORSAC_PGO_PROFILE="$pgo_profile"
    if [[ -z "${CORSAC_PGO_ORDERFILE:-}" ]]; then
      if [[ "$(basename "$pgo_profile")" == "merged-cs.profdata" && -s "$pgo_abi_dir/orderfile-cs.txt" ]]; then
        export CORSAC_PGO_ORDERFILE="$pgo_abi_dir/orderfile-cs.txt"
      elif [[ -s "$pgo_abi_dir/orderfile.txt" ]]; then
        export CORSAC_PGO_ORDERFILE="$pgo_abi_dir/orderfile.txt"
      fi
    fi
    if [[ -z "${CORSAC_PGO_JARLOG:-}" && -s "$pgo_abi_dir/en-US.log" ]]; then
      export CORSAC_PGO_JARLOG="$pgo_abi_dir/en-US.log"
    fi
  fi
fi

if [[ ! -x "$GECKO_DIR/mach" ]]; then
  echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if [[ ! -f "$mozconfig_src" ]]; then
  echo "Missing $mozconfig_src." >&2
  exit 1
fi

if [[ -n "${RUSTUP_TOOLCHAIN:-}" ]]; then
  if ! rust_actual="$(rustc --version 2>/dev/null | awk '{print $2}')"; then
    echo "Rust toolchain '$RUSTUP_TOOLCHAIN' is unavailable. Install it with:" >&2
    echo "  rustup toolchain install $RUST_VERSION --profile minimal --target armv7-linux-androideabi --target thumbv7neon-linux-androideabi --target aarch64-linux-android" >&2
    exit 1
  fi
  if [[ "$RUSTUP_TOOLCHAIN" == "$RUST_VERSION" && "$rust_actual" != "$RUST_VERSION" ]]; then
    echo "Expected rustc $RUST_VERSION under RUSTUP_TOOLCHAIN=$RUSTUP_TOOLCHAIN, got $rust_actual." >&2
    exit 1
  fi
fi

export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-$ANDROID_NDK_VERSION}"

if [[ -z "${JAVA_HOME:-}" ]]; then
  jdk_dir="$(find "$MOZBUILD_STATE_PATH/jdk" -maxdepth 1 -type d -name 'jdk-17*' 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$jdk_dir" ]]; then
    export JAVA_HOME="$jdk_dir"
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
fi

mkdir -p "$REPO_ROOT/upstream"
cp "$mozconfig_src" "$GECKO_DIR/mozconfig"

(
  cd "$GECKO_DIR"
  export MOZCONFIG="$GECKO_DIR/mozconfig"
  if [[ "$no_build" -eq 0 ]]; then
    ./mach build
  fi
  ./mach gradle :geckoview:assembleRelease
)

AAR_OUT_DIR="$obj_dir/gradle/build/mobile/android/geckoview/outputs/aar"
aar_src="$(find "$AAR_OUT_DIR" -maxdepth 1 -type f -name 'geckoview-*release*.aar' 2>/dev/null | sort | tail -n 1 || true)"
if [[ -z "$aar_src" ]]; then
  aar_src="$(find "$AAR_OUT_DIR" -maxdepth 1 -type f -name 'geckoview-*.aar' 2>/dev/null | sort | tail -n 1 || true)"
fi
if [[ -z "$aar_src" || ! -f "$aar_src" ]]; then
  echo "No geckoview .aar found under $AAR_OUT_DIR" >&2
  exit 1
fi

mkdir -p "$REPO_ROOT/app/libs"
aar_dst="$REPO_ROOT/app/libs/$aar_name"
cp "$aar_src" "$aar_dst"

zip_entries="$(unzip -Z1 "$aar_dst")"
if ! printf '%s\n' "$zip_entries" | grep -qx "jni/${build_abi}/libxul.so"; then
  echo "Missing jni/${build_abi}/libxul.so in $aar_dst" >&2
  exit 1
fi
if printf '%s\n' "$zip_entries" | grep -qE "$forbidden_re"; then
  echo "Forbidden non-${build_abi} ABI detected in $aar_dst" >&2
  exit 1
fi

aar_size="$(stat -c '%s' "$aar_dst")"
aar_sha="$(sha256sum "$aar_dst" | awk '{print $1}')"
echo "EXPORTED_ABI=$build_abi"
echo "EXPORTED_AAR=$aar_dst"
echo "AAR_SIZE_BYTES=$aar_size"
echo "AAR_SHA256=$aar_sha"
