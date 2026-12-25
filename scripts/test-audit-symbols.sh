#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-$ANDROID_NDK_VERSION}"
BIN_DIR="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC23="$BIN_DIR/armv7a-linux-androideabi23-clang"
CC26="$BIN_DIR/armv7a-linux-androideabi26-clang"

if [[ ! -x "$CC23" || ! -x "$CC26" ]]; then
  echo "Missing NDK clang wrappers under $BIN_DIR" >&2
  exit 1
fi

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/corsac-audit-test.XXXXXX")"
trap 'rm -rf "$TMP_DIR"' EXIT

cat > "$TMP_DIR/clean_api23.c" <<'EOF'
#include <stdlib.h>
void *corsac_alloc(size_t n) { return malloc(n); }
void corsac_free(void *p) { free(p); }
EOF

cat > "$TMP_DIR/dirty_api26.c" <<'EOF'
#include <android/sharedmem.h>
int corsac_shm(void) { return ASharedMemory_create("test", 4096); }
EOF

cat > "$TMP_DIR/dirty_aaudio.c" <<'EOF'
#include <aaudio/AAudio.h>
aaudio_result_t corsac_aaudio(AAudioStreamBuilder **builder) {
  return AAudio_createStreamBuilder(builder);
}
EOF

"$CC23" -shared -fPIC -o "$TMP_DIR/clean_api23.so" "$TMP_DIR/clean_api23.c"
"$CC26" -shared -fPIC -o "$TMP_DIR/dirty_api26.so" "$TMP_DIR/dirty_api26.c" -landroid
"$CC26" -shared -fPIC -o "$TMP_DIR/dirty_aaudio.so" "$TMP_DIR/dirty_aaudio.c" -laaudio

"$REPO_ROOT/scripts/audit-symbols.sh" "$TMP_DIR/clean_api23.so"

set +e
out_shm="$("$REPO_ROOT/scripts/audit-symbols.sh" "$TMP_DIR/dirty_api26.so" 2>&1)"
rc_shm=$?
set -e
if [[ "$rc_shm" -eq 0 ]] || ! printf '%s\n' "$out_shm" | grep -q 'ASharedMemory_create'; then
  echo "Expected dirty_api26.so to fail naming ASharedMemory_create (rc=$rc_shm):" >&2
  printf '%s\n' "$out_shm" >&2
  exit 1
fi

set +e
out_aaudio="$("$REPO_ROOT/scripts/audit-symbols.sh" "$TMP_DIR/dirty_aaudio.so" 2>&1)"
rc_aaudio=$?
set -e
if [[ "$rc_aaudio" -eq 0 ]] || ! printf '%s\n' "$out_aaudio" | grep -q 'libaaudio.so'; then
  echo "Expected dirty_aaudio.so to fail naming libaaudio.so (rc=$rc_aaudio):" >&2
  printf '%s\n' "$out_aaudio" >&2
  exit 1
fi

echo "test-audit-symbols: PASS (3/3 cases)"
