#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"

no_build=0
for arg in "$@"; do
  case "$arg" in
    --no-build)
      no_build=1
      ;;
    *)
      echo "Usage: $0 [--no-build]" >&2
      exit 2
      ;;
  esac
done

if [[ ! -x "$GECKO_DIR/mach" ]]; then
  echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if [[ ! -f "$REPO_ROOT/mozconfig" ]]; then
  echo "Missing $REPO_ROOT/mozconfig." >&2
  exit 1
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
cp "$REPO_ROOT/mozconfig" "$GECKO_DIR/mozconfig"

(
  cd "$GECKO_DIR"
  export MOZCONFIG="$GECKO_DIR/mozconfig"
  if [[ "$no_build" -eq 0 ]]; then
    ./mach build
  fi
  ./mach gradle :geckoview:assembleRelease
)
