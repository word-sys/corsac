#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
PGO_DIR="$REPO_ROOT/upstream/pgo-profiles"
RAW_DIR="$PGO_DIR/raw"
GEN_OBJDIR="$REPO_ROOT/upstream/obj-corsac-armv7-pgo-gen"
GEN_APK="$PGO_DIR/geckoview_example-pgo-gen.apk"
MERGED_PROFDATA="$PGO_DIR/merged.profdata"
JARLOG_FILE="$PGO_DIR/en-US.log"
EXAMPLE_PKG="org.mozilla.geckoview_example"
EXAMPLE_ACTIVITY="$EXAMPLE_PKG/.GeckoViewActivity"
DEVICE_CONFIG="/data/local/tmp/${EXAMPLE_PKG}-geckoview-config.yaml"
HTTP_PORT=8888

export MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
if [[ -n "${RUST_VERSION:-}" && "$RUST_VERSION" != "UNPINNED" ]]; then
  export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-$RUST_VERSION}"
fi
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$MOZBUILD_STATE_PATH/android-sdk-linux}"
export ANDROID_NDK_ROOT="${ANDROID_NDK_ROOT:-$MOZBUILD_STATE_PATH/android-ndk-$ANDROID_NDK_VERSION}"
ADB="${ADB:-$ANDROID_SDK_ROOT/platform-tools/adb}"
LLVM_PROFDATA="${LLVM_PROFDATA:-$MOZBUILD_STATE_PATH/clang/bin/llvm-profdata}"

if [[ -z "${JAVA_HOME:-}" ]]; then
  jdk_dir="$(find "$MOZBUILD_STATE_PATH/jdk" -maxdepth 1 -type d -name 'jdk-17*' 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$jdk_dir" ]]; then
    export JAVA_HOME="$jdk_dir"
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
fi

mode=""
keep_objdir=0
no_build=0
use_abi="${TARGET_ABI:-armeabi-v7a}"
speedometer_wait_s=180

usage() {
  cat <<EOF
Usage:
  $0 --generate [--no-build] [--keep-objdir]
  $0 --collect [--speedometer-wait=<seconds>]
  $0 --use [--abi=armeabi-v7a|arm64-v8a]

Three-stage Clang 21 C++ PGO pipeline (without =cross to avoid LLVM 21/22 Rust mismatch):
  --generate   Build instrumented armeabi-v7a geckoview_example debug APK
  --collect    Run Speedometer 3 + browsing workload on connected Note 4 and merge .profraw
  --use        Build GeckoView AAR with --enable-profile-use + ThinLTO + -O3
EOF
}

for arg in "$@"; do
  case "$arg" in
    --generate)
      mode="generate"
      ;;
    --collect)
      mode="collect"
      ;;
    --use)
      mode="use"
      ;;
    --keep-objdir)
      keep_objdir=1
      ;;
    --no-build)
      no_build=1
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a)
      use_abi="${arg#--abi=}"
      ;;
    --speedometer-wait=*)
      speedometer_wait_s="${arg#--speedometer-wait=}"
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
  esac
done

if [[ -z "$mode" ]]; then
  usage >&2
  exit 2
fi

run_generate() {
  if [[ ! -x "$GECKO_DIR/mach" ]]; then
    echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
    exit 1
  fi

  mkdir -p "$PGO_DIR"
  local gva_rel="mobile/android/geckoview_example/src/main/java/org/mozilla/geckoview_example/GeckoViewActivity.java"
  local gva_abs="$GECKO_DIR/$gva_rel"
  local restored=0

  cleanup_generate() {
    if [[ "$restored" -eq 0 && -f "$gva_abs" ]]; then
      git -C "$GECKO_DIR" checkout -- "$gva_rel" >/dev/null 2>&1 || true
      restored=1
    fi
  }
  trap cleanup_generate EXIT INT TERM

  # Wait for Gecko:Exited -> Delegate.onShutdown() so XRE_WriteLLVMProfData() completes cleanly.
  python3 - "$gva_abs" <<'PYEOF'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
src = p.read_text(encoding="utf-8")
old = """    if (ACTION_SHUTDOWN.equals(intent.getAction())) {
      mKillProcessOnDestroy = true;
      if (sGeckoRuntime != null) {
        sGeckoRuntime.shutdown();
      }
      finish();
      return;
    }"""
new = """    if (ACTION_SHUTDOWN.equals(intent.getAction())) {
      if (sGeckoRuntime != null) {
        sGeckoRuntime.shutdown();
      }
      return;
    }"""
if old not in src:
    raise SystemExit(f"Expected ACTION_SHUTDOWN block not found in {p}")
p.write_text(src.replace(old, new, 1), encoding="utf-8")
PYEOF

  # Strip ThinLTO, LDFLAGS, and any PGO-use block; enable C++-only profile instrumentation.
  python3 - "$REPO_ROOT/mozconfig" "$GECKO_DIR/mozconfig" <<'PYEOF'
import pathlib, re, sys
src = pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_PROFILE:-\}\".*?\nfi\n?", "", src, flags=re.S)
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_JARLOG:-\}\".*?\nfi\n?", "", src, flags=re.S)
out_lines = []
for line in src.splitlines():
    if "MOZ_OBJDIR=" in line:
        out_lines.append("mk_add_options MOZ_OBJDIR=@TOPSRCDIR@/../obj-corsac-armv7-pgo-gen")
    elif "--enable-lto=" in line:
        continue
    elif line.startswith("export LDFLAGS="):
        continue
    else:
        out_lines.append(line)
out_lines.append("")
out_lines.append("# Clang 21 C++ PGO instrumentation (no =cross to avoid LLVM 21/22 Rust mismatch).")
out_lines.append("ac_add_options --enable-profile-generate")
pathlib.Path(sys.argv[2]).write_text("\n".join(out_lines) + "\n", encoding="utf-8")
PYEOF

  (
    cd "$GECKO_DIR"
    export MOZCONFIG="$GECKO_DIR/mozconfig"
    unset CORSAC_PGO_PROFILE CORSAC_PGO_JARLOG || true
    if [[ "$no_build" -eq 0 ]]; then
      ./mach build
    fi
    ./mach gradle :geckoview_example:assembleDebug
  )

  local apk_out_dir="$GEN_OBJDIR/gradle/build/mobile/android/geckoview_example/outputs/apk/debug"
  local apk_src
  apk_src="$(find "$apk_out_dir" -type f -name '*debug*.apk' 2>/dev/null | sort | tail -n 1 || true)"
  if [[ -z "$apk_src" || ! -f "$apk_src" ]]; then
    echo "No geckoview_example debug APK found under $apk_out_dir" >&2
    exit 1
  fi
  cp "$apk_src" "$GEN_APK"

  cleanup_generate
  trap - EXIT INT TERM

  if [[ "$keep_objdir" -eq 0 && -d "$GEN_OBJDIR" ]]; then
    rm -rf "$GEN_OBJDIR"
  fi

  local apk_size apk_sha
  apk_size="$(stat -c '%s' "$GEN_APK")"
  apk_sha="$(sha256sum "$GEN_APK" | awk '{print $1}')"
  echo "PGO_GEN_APK=$GEN_APK"
  echo "PGO_GEN_APK_SIZE_BYTES=$apk_size"
  echo "PGO_GEN_APK_SHA256=$apk_sha"
}

run_collect() {
  if [[ ! -f "$GEN_APK" ]]; then
    echo "Missing $GEN_APK; run $0 --generate first." >&2
    exit 1
  fi
  if [[ ! -x "$ADB" ]]; then
    echo "Missing adb at $ADB" >&2
    exit 1
  fi
  if [[ ! -x "$LLVM_PROFDATA" ]]; then
    echo "Missing llvm-profdata at $LLVM_PROFDATA" >&2
    exit 1
  fi

  local dev_count
  dev_count="$("$ADB" devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')"
  if [[ "$dev_count" -ne 1 ]]; then
    echo "Expected exactly 1 connected adb device, found $dev_count" >&2
    exit 1
  fi

  mkdir -p "$RAW_DIR"
  rm -f "$RAW_DIR"/*.profraw "$RAW_DIR/en-US.log" "$MERGED_PROFDATA" "$JARLOG_FILE"

  local server_pid=""
  local tmp_cfg=""
  local installed=0

  cleanup_collect() {
    if [[ -n "${server_pid:-}" ]]; then
      kill "$server_pid" >/dev/null 2>&1 || true
      wait "$server_pid" >/dev/null 2>&1 || true
    fi
    "$ADB" reverse --remove "tcp:$HTTP_PORT" >/dev/null 2>&1 || true
    "$ADB" shell rm -f "$DEVICE_CONFIG" >/dev/null 2>&1 || true
    "$ADB" shell svc power stayon false >/dev/null 2>&1 || true
    if [[ "${installed:-0}" -eq 1 ]]; then
      "$ADB" uninstall "$EXAMPLE_PKG" >/dev/null 2>&1 || true
    fi
    if [[ -n "${tmp_cfg:-}" && -f "$tmp_cfg" ]]; then
      rm -f "$tmp_cfg"
    fi
  }
  trap cleanup_collect EXIT INT TERM

  echo "Installing instrumented $EXAMPLE_PKG..."
  "$ADB" install -r "$GEN_APK"
  installed=1

  "$ADB" shell run-as "$EXAMPLE_PKG" rm -rf files/pgo
  "$ADB" shell run-as "$EXAMPLE_PKG" mkdir -p files/pgo

  tmp_cfg="$(mktemp)"
  cat >"$tmp_cfg" <<EOF
env:
  LLVM_PROFILE_FILE: "/data/user/0/${EXAMPLE_PKG}/files/pgo/default_%p_random_%m.profraw"
  MOZ_JAR_LOG_FILE: "/data/user/0/${EXAMPLE_PKG}/files/pgo/en-US.log"
prefs:
  dom.ipc.processCount: 1
  fission.webContentIsolationStrategy: 2
  browser.cache.memory.capacity: 16384
  image.mem.surfacecache.max_size_kb: 32768
  media.memory_cache_max_size: 8192
  layout.css.backdrop-filter.enabled: false
  layout.css.scroll-driven-animations.enabled: false
EOF
  "$ADB" push "$tmp_cfg" "$DEVICE_CONFIG" >/dev/null

  python3 - "$GECKO_DIR/build/pgo" "$GECKO_DIR/third_party/webkit/PerformanceTests" "$HTTP_PORT" <<'PYEOF' &
import functools, http.server, os, socketserver, sys

docroot = os.path.abspath(sys.argv[1])
perfroot = os.path.abspath(sys.argv[2])
port = int(sys.argv[3])

class PgoHandler(http.server.SimpleHTTPRequestHandler):
    def translate_path(self, path):
        clean = path.split("?", 1)[0].split("#", 1)[0]
        prefix = "/js-input/webkit/PerformanceTests"
        if clean.startswith(prefix):
            rel = clean[len(prefix):].lstrip("/")
            return os.path.join(perfroot, rel)
        return super().translate_path(path)

    def log_message(self, format, *args):
        pass

class ReuseServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True

handler = functools.partial(PgoHandler, directory=docroot)
with ReuseServer(("127.0.0.1", port), handler) as httpd:
    httpd.serve_forever()
PYEOF
  server_pid="$!"
  sleep 1

  "$ADB" reverse "tcp:$HTTP_PORT" "tcp:$HTTP_PORT"
  "$ADB" shell svc power stayon usb
  "$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  "$ADB" logcat -c

  open_url() {
    local url="$1"
    local wait_s="$2"
    echo "PGO workload: $url (${wait_s}s)"
    "$ADB" shell am start -a android.intent.action.VIEW -d "$url" -n "$EXAMPLE_ACTIVITY" >/dev/null
    sleep "$wait_s"
  }

  local base="http://127.0.0.1:${HTTP_PORT}"
  open_url "${base}/js-input/webkit/PerformanceTests/Speedometer3/index.html?startAutomatically=true" "$speedometer_wait_s"

  local page
  for page in blueprint/sample.html blueprint/forms.html blueprint/grid.html blueprint/elements.html; do
    open_url "${base}/${page}" 4
    "$ADB" shell input swipe 720 1800 720 600 300 >/dev/null 2>&1 || true
    sleep 1
  done

  for page in \
    js-input/3d-thingy.html \
    js-input/crypto-otp.html \
    js-input/sunspider/3d-cube.html \
    js-input/sunspider/3d-raytrace.html \
    js-input/sunspider/crypto-aes.html \
    js-input/sunspider/string-tagcloud.html; do
    open_url "${base}/${page}" 5
  done

  open_url "https://en.wikipedia.org/wiki/Corsac_fox" 10
  for _ in 1 2 3; do
    "$ADB" shell input swipe 720 1900 720 500 300 >/dev/null 2>&1 || true
    sleep 2
  done
  open_url "https://www.iana.org/domains/reserved" 6
  open_url "https://example.com/" 5

  echo "Triggering clean Gecko shutdown to dump .profraw files..."
  "$ADB" shell am start -a "${EXAMPLE_PKG}.SHUTDOWN" -n "$EXAMPLE_ACTIVITY" >/dev/null

  local waited=0
  while [[ "$waited" -lt 25 ]]; do
    if ! "$ADB" shell ps | grep -q "$EXAMPLE_PKG"; then
      break
    fi
    sleep 1
    waited=$((waited + 1))
  done
  echo "WAIT_EXIT_SECONDS=$waited"

  local dump_hits
  dump_hits="$("$ADB" logcat -d | grep -c "Calling __llvm_profile_dump()" || true)"
  echo "PROFRAW_DUMP_LOG_HITS=$dump_hits"

  # Android 6 adb shell converts LF to CRLF on stdout; exec-out preserves binary tar streams.
  "$ADB" exec-out run-as "$EXAMPLE_PKG" tar -cf - -C files/pgo . | tar -xf - -C "$RAW_DIR/"

  local -a profraw_files=()
  local f
  for f in "$RAW_DIR"/*.profraw; do
    if [[ -f "$f" ]]; then
      profraw_files+=("$f")
    fi
  done

  echo "PROFRAW_COUNT=${#profraw_files[@]}"
  if [[ "${#profraw_files[@]}" -eq 0 ]]; then
    echo "ERROR: No .profraw files pulled from device." >&2
    exit 1
  fi
  ls -lh "${profraw_files[@]}"

  "$LLVM_PROFDATA" merge -o "$MERGED_PROFDATA" "${profraw_files[@]}"
  if [[ -s "$RAW_DIR/en-US.log" ]]; then
    cp "$RAW_DIR/en-US.log" "$JARLOG_FILE"
    echo "JARLOG_BYTES=$(stat -c '%s' "$JARLOG_FILE")"
  else
    echo "JARLOG_BYTES=0"
  fi

  echo "MERGED_PROFDATA=$MERGED_PROFDATA"
  echo "MERGED_PROFDATA_BYTES=$(stat -c '%s' "$MERGED_PROFDATA")"
  "$LLVM_PROFDATA" show --topn=10 "$MERGED_PROFDATA"

  if [[ "${#profraw_files[@]}" -lt 2 ]]; then
    echo "WARNING: Only 1 .profraw file found (child processes may not have flushed cleanly)." >&2
    exit 1
  fi

  cleanup_collect
  trap - EXIT INT TERM
}

run_use() {
  if [[ ! -f "$MERGED_PROFDATA" ]]; then
    echo "Missing $MERGED_PROFDATA; run $0 --collect first." >&2
    exit 1
  fi
  export CORSAC_PGO_PROFILE="$MERGED_PROFDATA"
  if [[ -s "$JARLOG_FILE" ]]; then
    export CORSAC_PGO_JARLOG="$JARLOG_FILE"
  fi
  exec "$REPO_ROOT/scripts/build-geckoview.sh" --abi="$use_abi"
}

case "$mode" in
  generate)
    run_generate
    ;;
  collect)
    run_collect
    ;;
  use)
    run_use
    ;;
esac
