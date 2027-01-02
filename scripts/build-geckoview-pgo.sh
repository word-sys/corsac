#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
PGO_ROOT="$REPO_ROOT/upstream/pgo-profiles"
EXAMPLE_PKG="org.mozilla.geckoview_example"
EXAMPLE_ACTIVITY="$EXAMPLE_PKG/.GeckoViewActivity"
DEVICE_CONFIG="/data/local/tmp/${EXAMPLE_PKG}-geckoview-config.yaml"
HTTP_PORT=8888
SP3_PORT=8000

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
dry_run=0
cs_pgo=0
skip_online=0
build_abi="${TARGET_ABI:-armeabi-v7a}"
device_serial=""
speedometer_wait_s=240
stylebench_wait_s=60
ares6_wait_s=60
motionmark_wait_s=""

usage() {
  cat <<EOF
Usage:
  $0 --generate [--abi=armeabi-v7a|arm64-v8a] [--cs-pgo] [--no-build] [--keep-objdir] [--dry-run]
  $0 --collect  [--abi=armeabi-v7a|arm64-v8a] [--cs-pgo] [--skip-online] [--serial=<adb-serial>] \\
                [--speedometer-wait=<sec>] [--stylebench-wait=<sec>] [--ares6-wait=<sec>] \\
                [--motionmark-wait=<sec>] [--dry-run]
  $0 --use      [--abi=armeabi-v7a|arm64-v8a] [--cs-pgo] [--dry-run]

Three-stage per-ABI cross-language C++ and Rust PGO pipeline:
  --generate     Build cross-PGO instrumented geckoview_example debug APK (--enable-profile-generate=cross)
  --collect      Run Speedometer 3.1 + StyleBench + ARES-6 + MotionMark + Wasm/WebGL/Video/WebAudio/PDF.js/Scroll/Dromaeo + extension DOM + browsing workloads
  --use          Build GeckoView AAR with --enable-profile-use=cross and MOZ_PGO_RUST=1
  --cs-pgo       Optional two-stage Clang 21 context-sensitive PGO (-fcs-profile-generate over ThinLTO)
  --skip-online  Skip live internet sites during --collect (keep local benchmarks, PDF.js, and extension page)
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
    --cs-pgo)
      cs_pgo=1
      ;;
    --skip-online)
      skip_online=1
      ;;
    --keep-objdir)
      keep_objdir=1
      ;;
    --no-build)
      no_build=1
      ;;
    --dry-run)
      dry_run=1
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a)
      build_abi="${arg#--abi=}"
      ;;
    --serial=*)
      device_serial="${arg#--serial=}"
      ;;
    --speedometer-wait=*)
      speedometer_wait_s="${arg#--speedometer-wait=}"
      ;;
    --stylebench-wait=*)
      stylebench_wait_s="${arg#--stylebench-wait=}"
      ;;
    --ares6-wait=*)
      ares6_wait_s="${arg#--ares6-wait=}"
      ;;
    --motionmark-wait=*)
      motionmark_wait_s="${arg#--motionmark-wait=}"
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

case "$build_abi" in
  armeabi-v7a)
    abi_slug="armv7"
    mozconfig_src="$REPO_ROOT/mozconfig"
    gen_objdir="$REPO_ROOT/upstream/obj-corsac-armv7-pgo-gen"
    cs_gen_objdir="$REPO_ROOT/upstream/obj-corsac-armv7-cspgo-gen"
    if [[ -z "$motionmark_wait_s" ]]; then
      motionmark_wait_s=25
    fi
    wasm_wait_s=20
    ;;
  arm64-v8a)
    abi_slug="arm64"
    mozconfig_src="$REPO_ROOT/mozconfig-arm64"
    gen_objdir="$REPO_ROOT/upstream/obj-corsac-arm64-pgo-gen"
    cs_gen_objdir="$REPO_ROOT/upstream/obj-corsac-arm64-cspgo-gen"
    if [[ -z "$motionmark_wait_s" ]]; then
      motionmark_wait_s=45
    fi
    wasm_wait_s=15
    ;;
  *)
    echo "Unsupported ABI: $build_abi" >&2
    exit 2
    ;;
esac

PGO_ABI_DIR="$PGO_ROOT/$abi_slug"
RAW_DIR="$PGO_ABI_DIR/raw"
GEN_APK="$PGO_ABI_DIR/geckoview_example-pgo-gen.apk"
MERGED_PROFDATA="$PGO_ABI_DIR/merged.profdata"
JARLOG_FILE="$PGO_ABI_DIR/en-US.log"
PROFILE_META="$PGO_ABI_DIR/profile-meta.env"
USE_BUILD_LOG="$PGO_ABI_DIR/pgo-use-build.log"

CS_RAW_DIR="$PGO_ABI_DIR/raw-cs"
CS_GEN_APK="$PGO_ABI_DIR/geckoview_example-cspgo-gen.apk"
MERGED_CS_PROFDATA="$PGO_ABI_DIR/merged-cs.profdata"
CS_PROFILE_META="$PGO_ABI_DIR/profile-cs-meta.env"
CS_USE_BUILD_LOG="$PGO_ABI_DIR/cspgo-use-build.log"

if [[ "$cs_pgo" -eq 1 ]]; then
  ACTIVE_GEN_OBJDIR="$cs_gen_objdir"
  ACTIVE_GEN_APK="$CS_GEN_APK"
  ACTIVE_RAW_DIR="$CS_RAW_DIR"
  ACTIVE_PROFDATA="$MERGED_CS_PROFDATA"
  ACTIVE_PROFILE_META="$CS_PROFILE_META"
  ACTIVE_USE_BUILD_LOG="$CS_USE_BUILD_LOG"
else
  ACTIVE_GEN_OBJDIR="$gen_objdir"
  ACTIVE_GEN_APK="$GEN_APK"
  ACTIVE_RAW_DIR="$RAW_DIR"
  ACTIVE_PROFDATA="$MERGED_PROFDATA"
  ACTIVE_PROFILE_META="$PROFILE_META"
  ACTIVE_USE_BUILD_LOG="$USE_BUILD_LOG"
fi

CLANG_VERSION="unknown"
RUST_LLVM_VERSION="unknown"
RUST_ACTUAL_VERSION="unknown"

verify_llvm_match() {
  if ! command -v rustc >/dev/null 2>&1; then
    echo "rustc not found in PATH." >&2
    exit 1
  fi
  local rust_verbose
  rust_verbose="$(rustc --version --verbose)"
  RUST_ACTUAL_VERSION="$(printf '%s\n' "$rust_verbose" | awk '/^release:/ {print $2}')"
  RUST_LLVM_VERSION="$(printf '%s\n' "$rust_verbose" | awk '/^LLVM version:/ {print $3}')"

  local clang_bin="$MOZBUILD_STATE_PATH/clang/bin/clang"
  if [[ -x "$clang_bin" ]]; then
    CLANG_VERSION="$("$clang_bin" --version | head -n 1 | sed -n 's/.*clang version \([0-9][0-9.]*\).*/\1/p')"
    local clang_major="${CLANG_VERSION%%.*}"
    local rust_llvm_major="${RUST_LLVM_VERSION%%.*}"
    if [[ -z "$clang_major" || -z "$rust_llvm_major" || "$rust_llvm_major" != "$clang_major" ]]; then
      echo "LLVM version mismatch: rustc $RUST_ACTUAL_VERSION uses LLVM $RUST_LLVM_VERSION, clang is $CLANG_VERSION." >&2
      echo "Cross-language PGO requires matching LLVM major versions." >&2
      exit 1
    fi
  fi
}

is_patch_0014_applied() {
  local prefs="$GECKO_DIR/mobile/android/app/geckoview-prefs.js"
  local intl="$GECKO_DIR/intl/locales/moz.build"
  local trans_jar="$GECKO_DIR/toolkit/components/translations/jar.mn"
  [[ -f "$prefs" && -f "$intl" && -f "$trans_jar" ]] &&
    grep -qF 'pref("browser.translations.enable", false);' "$prefs" &&
    grep -qF 'pref("browser.ml.enable", false);' "$prefs" &&
    grep -qF 'if CONFIG["MOZ_BUILD_APP"] != "mobile/android":' "$intl" &&
    grep -qF '#ifndef ANDROID' "$trans_jar"
}

verify_patch_0014_applied() {
  if ! is_patch_0014_applied; then
    echo "Patch 0014 (omni.ja trimming) must be applied before PGO jarlog collection/ordering; run ./scripts/apply-patches.sh first." >&2
    exit 1
  fi
}

is_patch_0017_applied() {
  local boot_h="$GECKO_DIR/toolkit/xre/Bootstrap.h"
  local boot_cpp="$GECKO_DIR/toolkit/xre/Bootstrap.cpp"
  local apk_open="$GECKO_DIR/mozglue/android/APKOpen.cpp"
  local content_parent="$GECKO_DIR/dom/ipc/ContentParent.cpp"
  local nscore_h="$GECKO_DIR/xpcom/base/nscore.h"
  local static_prefs="$GECKO_DIR/modules/libpref/init/StaticPrefList.yaml"
  [[ -f "$boot_h" && -f "$boot_cpp" && -f "$apk_open" && -f "$content_parent" && -f "$nscore_h" && -f "$static_prefs" ]] &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$boot_h" &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$boot_cpp" &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$apk_open" &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$content_parent" &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$nscore_h" &&
    grep -qF 'CORSAC_CS_PROFILE_GENERATE' "$static_prefs"
}

verify_patch_0017_applied() {
  if ! is_patch_0017_applied; then
    echo "Patch 0017 (Android CS-PGO profraw dump) must be applied before CS-PGO generation; run ./scripts/apply-patches.sh first." >&2
    exit 1
  fi
}

# LLVM 21.1.8 temporal PGO + cross-language Rust merge can emit malformed
# "Num Counters: 0" records that crash clang/rustc/llvm-profdata.
sanitize_profdata_zero_counters() {
  local profdata="$1"
  local tmp_check tmp_text tmp_clean dropped
  tmp_check="$(mktemp)"
  if "$LLVM_PROFDATA" merge -o "$tmp_check" "$profdata" >/dev/null 2>&1; then
    rm -f "$tmp_check"
    echo "SANITIZED_ZERO_COUNTER_RECORDS=0"
    return 0
  fi
  rm -f "$tmp_check"

  tmp_text="$(mktemp)"
  tmp_clean="$(mktemp)"
  dropped="$(python3 - "$LLVM_PROFDATA" "$profdata" "$tmp_text" <<'PYEOF'
import subprocess, sys
llvm_profdata, profdata_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
p = subprocess.Popen(
    [llvm_profdata, "show", "--all-functions", "--text", profdata_path],
    stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, errors="replace"
)
kept = 0
dropped = 0
block = []
in_header = True
with open(out_path, "w", encoding="utf-8") as out:
    for line in p.stdout:
        if in_header:
            if line.startswith(":") or line.strip() == "":
                out.write(line)
                continue
            in_header = False
        if line.strip() == "":
            if block:
                if any(block[i].strip() == "# Num Counters:" and i + 1 < len(block) and block[i + 1].strip() == "0" for i in range(len(block))):
                    dropped += 1
                else:
                    out.writelines(block)
                    out.write("\n")
                    kept += 1
                block = []
        else:
            block.append(line)
    if block:
        if any(block[i].strip() == "# Num Counters:" and i + 1 < len(block) and block[i + 1].strip() == "0" for i in range(len(block))):
            dropped += 1
        else:
            out.writelines(block)
            out.write("\n")
            kept += 1
p.wait()
if p.returncode != 0 or kept == 0:
    sys.stderr.write(f"sanitize_profdata_zero_counters failed (exit={p.returncode}, kept={kept})\n")
    sys.exit(1)
print(dropped)
PYEOF
)"
  "$LLVM_PROFDATA" merge --binary -o "$tmp_clean" "$tmp_text"
  rm -f "$tmp_text"
  if [[ ! -s "$tmp_clean" ]]; then
    rm -f "$tmp_clean"
    echo "ERROR: Sanitized profdata is empty: $profdata" >&2
    exit 1
  fi
  mv "$tmp_clean" "$profdata"
  echo "SANITIZED_ZERO_COUNTER_RECORDS=$dropped"
}

render_cs_generate_mozconfig() {
  python3 - "$mozconfig_src" "$abi_slug" "$MERGED_PROFDATA" <<'PYEOF'
import pathlib, re, sys
src = pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")
abi_slug = sys.argv[2]
stage1_profdata = sys.argv[3]
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_PROFILE:-\}\".*?\nfi\n?", "", src, flags=re.S)
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_JARLOG:-\}\".*?\nfi\n?", "", src, flags=re.S)
out_lines = []
for line in src.splitlines():
    if "MOZ_OBJDIR=" in line:
        out_lines.append(f"mk_add_options MOZ_OBJDIR=@TOPSRCDIR@/../obj-corsac-{abi_slug}-cspgo-gen")
    elif "--enable-lto=" in line:
        out_lines.append("ac_add_options --enable-lto=cross")
    elif line.startswith("ac_add_options --enable-optimize="):
        continue
    else:
        out_lines.append(line)
out_lines.append("")
out_lines.append("# Clang 21 two-stage Context-Sensitive PGO (CS-PGO) after stage-1 PGO inlining.")
out_lines.append("ac_add_options --enable-profile-use=cross")
out_lines.append(f'ac_add_options --with-pgo-profile-path="{stage1_profdata}"')
out_lines.append('CORSAC_OPT_FLAGS="$CORSAC_OPT_FLAGS -DCORSAC_CS_PROFILE_GENERATE -fcs-profile-generate"')
out_lines.append('export LDFLAGS="$LDFLAGS -fcs-profile-generate -Wl,--lto-cs-profile-generate"')
out_lines.append('ac_add_options --enable-optimize="$CORSAC_OPT_FLAGS"')
print("\n".join(out_lines))
PYEOF
}

render_generate_mozconfig() {
  python3 - "$mozconfig_src" "$abi_slug" <<'PYEOF'
import pathlib, re, sys
src = pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")
abi_slug = sys.argv[2]
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_PROFILE:-\}\".*?\nfi\n?", "", src, flags=re.S)
src = re.sub(r"if \[ -n \"\$\{CORSAC_PGO_JARLOG:-\}\".*?\nfi\n?", "", src, flags=re.S)
out_lines = []
for line in src.splitlines():
    if "MOZ_OBJDIR=" in line:
        out_lines.append(f"mk_add_options MOZ_OBJDIR=@TOPSRCDIR@/../obj-corsac-{abi_slug}-pgo-gen")
    elif "--enable-lto=" in line:
        continue
    elif line.startswith("export LDFLAGS="):
        continue
    else:
        out_lines.append(line)
out_lines.append("")
out_lines.append("# Clang 21 + Rust 1.94.1 cross-language PGO instrumentation (activates MOZ_PGO_RUST=1).")
out_lines.append("ac_add_options --enable-profile-generate=cross")
print("\n".join(out_lines))
PYEOF
}

render_collect_config() {
  cat <<EOF
env:
  LLVM_PROFILE_FILE: "/data/user/0/${EXAMPLE_PKG}/files/pgo/default_%p_random_%m.profraw"
  MOZ_JAR_LOG_FILE: "/data/user/0/${EXAMPLE_PKG}/files/pgo/en-US.log"
prefs:
  toolkit.shutdown.fastShutdownStage: 0
  network.http.http3.enable: true
  network.http.http3.enable_0rtt: true
  javascript.options.experimental.self_hosted_cache: true
  dom.script_loader.experimental.navigation_cache: true
  dom.script_loader.experimental.navigation_cache.check_memory_pressure: true
  media.autoplay.default: 0
  media.autoplay.blocking_policy: 0
  media.block-autoplay-until-in-foreground: false
EOF
  if [[ "$build_abi" == "arm64-v8a" ]]; then
    cat <<EOF
  dom.ipc.processCount: 4
  fission.webContentIsolationStrategy: 1
  javascript.options.spectre.disable_for_isolated_content: true
  browser.cache.memory.capacity: 65536
  image.mem.surfacecache.max_size_kb: 131072
  media.memory_cache_max_size: 32768
  javascript.options.mem.gc_parallel_marking: true
  javascript.options.mem.gc_parallel_marking_threshold_mb: 8
  gfx.canvas.accelerated: true
  gfx.canvas.accelerated.async-present: true
  gfx.webrender.allow-partial-present-buffer-age: true
  layout.css.backdrop-filter.enabled: true
  layout.css.scroll-driven-animations.enabled: true
EOF
  else
    cat <<EOF
  dom.ipc.processCount: 1
  fission.webContentIsolationStrategy: 2
  browser.cache.memory.capacity: 16384
  image.mem.surfacecache.max_size_kb: 32768
  media.memory_cache_max_size: 8192
  gfx.canvas.accelerated.async-present: false
  layout.css.backdrop-filter.enabled: false
  layout.css.scroll-driven-animations.enabled: false
EOF
  fi
}

adb_cmd() {
  if [[ -n "$device_serial" ]]; then
    "$ADB" -s "$device_serial" "$@"
  else
    "$ADB" "$@"
  fi
}

is_example_running() {
  local ps_out ps_lines
  ps_out="$(adb_cmd shell ps -A 2>/dev/null | tr -d '\r' || true)"
  ps_lines="$(printf '%s\n' "$ps_out" | wc -l | tr -d ' ')"
  if [[ "$ps_lines" -le 2 ]]; then
    ps_out="$(adb_cmd shell ps 2>/dev/null | tr -d '\r' || true)"
  fi
  printf '%s\n' "$ps_out" | grep -q "$EXAMPLE_PKG"
}

run_generate() {
  verify_llvm_match
  if [[ ! -f "$mozconfig_src" ]]; then
    echo "Missing $mozconfig_src." >&2
    exit 1
  fi

  local patch14_status="no"
  if is_patch_0014_applied; then
    patch14_status="yes"
  fi
  local patch17_status="no"
  if is_patch_0017_applied; then
    patch17_status="yes"
  fi

  if [[ "$dry_run" -eq 1 ]]; then
    echo "PGO_STAGE=generate"
    echo "CS_PGO=$cs_pgo"
    echo "PATCH_0014_APPLIED=$patch14_status"
    echo "PATCH_0017_APPLIED=$patch17_status"
    echo "PGO_ABI=$build_abi"
    echo "RUSTUP_TOOLCHAIN=${RUSTUP_TOOLCHAIN:-default}"
    echo "RUST_VERSION=$RUST_ACTUAL_VERSION"
    echo "RUST_LLVM_VERSION=$RUST_LLVM_VERSION"
    echo "CLANG_VERSION=$CLANG_VERSION"
    echo "MOZ_PGO_RUST=1"
    echo "MOZCONFIG_SRC=$mozconfig_src"
    echo "GEN_OBJDIR=$ACTIVE_GEN_OBJDIR"
    echo "PGO_ABI_DIR=$PGO_ABI_DIR"
    echo "GEN_APK=$ACTIVE_GEN_APK"
    echo "--- GENERATED MOZCONFIG ---"
    if [[ "$cs_pgo" -eq 1 ]]; then
      render_cs_generate_mozconfig
    else
      render_generate_mozconfig
    fi
    return 0
  fi

  if [[ "$cs_pgo" -eq 1 ]]; then
    verify_patch_0017_applied
    if [[ ! -f "$MERGED_PROFDATA" ]]; then
      echo "Missing stage-1 profile $MERGED_PROFDATA; run --generate/--collect without --cs-pgo first." >&2
      exit 1
    fi
  fi

  if [[ ! -x "$GECKO_DIR/mach" ]]; then
    echo "Missing $GECKO_DIR/mach; run ./scripts/fetch-esr153.sh first." >&2
    exit 1
  fi

  mkdir -p "$PGO_ABI_DIR"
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

  if [[ "$cs_pgo" -eq 1 ]]; then
    render_cs_generate_mozconfig >"$GECKO_DIR/mozconfig"
  else
    render_generate_mozconfig >"$GECKO_DIR/mozconfig"
  fi

  (
    cd "$GECKO_DIR"
    export MOZCONFIG="$GECKO_DIR/mozconfig"
    unset CORSAC_PGO_PROFILE CORSAC_PGO_JARLOG || true
    if [[ "$no_build" -eq 0 ]]; then
      ./mach build
    fi
    ./mach gradle :geckoview_example:assembleDebug
  )

  local apk_out_dir="$ACTIVE_GEN_OBJDIR/gradle/build/mobile/android/geckoview_example/outputs/apk/debug"
  local apk_src
  apk_src="$(find "$apk_out_dir" -type f -name '*debug*.apk' 2>/dev/null | sort | tail -n 1 || true)"
  if [[ -z "$apk_src" || ! -f "$apk_src" ]]; then
    echo "No geckoview_example debug APK found under $apk_out_dir" >&2
    exit 1
  fi

  local gen_zip_entries
  gen_zip_entries="$(unzip -Z1 "$apk_src")"
  if ! printf '%s\n' "$gen_zip_entries" | grep -qx "lib/${build_abi}/libxul.so"; then
    echo "Built APK missing lib/${build_abi}/libxul.so: $apk_src" >&2
    exit 1
  fi

  cp "$apk_src" "$ACTIVE_GEN_APK"
  cleanup_generate
  trap - EXIT INT TERM

  if [[ "$keep_objdir" -eq 0 && -d "$ACTIVE_GEN_OBJDIR" ]]; then
    rm -rf "$ACTIVE_GEN_OBJDIR"
  fi

  local apk_size apk_sha
  apk_size="$(stat -c '%s' "$ACTIVE_GEN_APK")"
  apk_sha="$(sha256sum "$ACTIVE_GEN_APK" | awk '{print $1}')"
  echo "PGO_GEN_ABI=$build_abi"
  echo "CS_PGO=$cs_pgo"
  echo "PGO_GEN_APK=$ACTIVE_GEN_APK"
  echo "PGO_GEN_APK_SIZE_BYTES=$apk_size"
  echo "PGO_GEN_APK_SHA256=$apk_sha"
}

run_collect() {
  local patch14_status="no"
  if is_patch_0014_applied; then
    patch14_status="yes"
  fi

  if [[ "$dry_run" -eq 1 ]]; then
    echo "PGO_STAGE=collect"
    echo "CS_PGO=$cs_pgo"
    echo "SKIP_ONLINE=$skip_online"
    echo "PATCH_0014_APPLIED=$patch14_status"
    echo "PGO_ABI=$build_abi"
    echo "ADB_SERIAL=${device_serial:-auto}"
    echo "PGO_ABI_DIR=$PGO_ABI_DIR"
    echo "GEN_APK=$ACTIVE_GEN_APK"
    echo "RAW_DIR=$ACTIVE_RAW_DIR"
    echo "OUTPUT_PROFDATA=$ACTIVE_PROFDATA"
    echo "SP3_PORT=$SP3_PORT"
    echo "HTTP_PORT=$HTTP_PORT"
    echo "SPEEDOMETER_WAIT_S=$speedometer_wait_s"
    echo "STYLEBENCH_WAIT_S=$stylebench_wait_s"
    echo "ARES6_WAIT_S=$ares6_wait_s"
    echo "MOTIONMARK_WAIT_S=$motionmark_wait_s"
    echo "--- GECKOVIEW CONFIG YAML ---"
    render_collect_config
    return 0
  fi

  verify_llvm_match
  verify_patch_0014_applied

  if [[ "$cs_pgo" -eq 1 && ! -f "$MERGED_PROFDATA" ]]; then
    echo "Missing stage-1 profile $MERGED_PROFDATA; run standard --collect first." >&2
    exit 1
  fi
  if [[ ! -f "$ACTIVE_GEN_APK" ]]; then
    echo "Missing $ACTIVE_GEN_APK; run $0 --generate $( [[ "$cs_pgo" -eq 1 ]] && echo '--cs-pgo ' )--abi=$build_abi first." >&2
    exit 1
  fi
  local collect_zip_entries
  collect_zip_entries="$(unzip -Z1 "$ACTIVE_GEN_APK")"
  if ! printf '%s\n' "$collect_zip_entries" | grep -qx "lib/${build_abi}/libxul.so"; then
    echo "Instrumented APK does not contain lib/${build_abi}/libxul.so: $ACTIVE_GEN_APK" >&2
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

  if [[ -n "$device_serial" ]]; then
    if ! "$ADB" -s "$device_serial" get-state >/dev/null 2>&1; then
      echo "ADB device '$device_serial' is not online." >&2
      exit 1
    fi
  else
    local dev_count
    dev_count="$("$ADB" devices | awk 'NR>1 && $2=="device" {c++} END {print c+0}')"
    if [[ "$dev_count" -ne 1 ]]; then
      echo "Expected exactly 1 connected adb device (or pass --serial=<id>), found $dev_count" >&2
      exit 1
    fi
  fi

  local device_model device_abi device_abilist
  device_model="$(adb_cmd shell getprop ro.product.model | tr -d '\r')"
  device_abi="$(adb_cmd shell getprop ro.product.cpu.abi | tr -d '\r')"
  device_abilist="$(adb_cmd shell getprop ro.product.cpu.abilist | tr -d '\r')"
  if ! printf '%s\n' "$device_abilist" | tr ',' '\n' | grep -qx "$build_abi"; then
    echo "Connected device ($device_model, abilist=$device_abilist) does not support ABI $build_abi." >&2
    exit 1
  fi
  echo "Target device: $device_model (primary=$device_abi, abilist=$device_abilist, collecting=$build_abi)"

  mkdir -p "$ACTIVE_RAW_DIR"
  rm -f "$ACTIVE_RAW_DIR"/*.profraw "$ACTIVE_RAW_DIR/en-US.log" "$ACTIVE_PROFDATA" "$ACTIVE_PROFILE_META"
  if [[ "$cs_pgo" -eq 0 ]]; then
    rm -f "$JARLOG_FILE"
  fi

  local server_pid=""
  local tmp_cfg=""
  local installed=0

  cleanup_collect() {
    if [[ -n "${server_pid:-}" ]]; then
      kill "$server_pid" >/dev/null 2>&1 || true
      wait "$server_pid" >/dev/null 2>&1 || true
    fi
    adb_cmd reverse --remove "tcp:$HTTP_PORT" >/dev/null 2>&1 || true
    adb_cmd reverse --remove "tcp:$SP3_PORT" >/dev/null 2>&1 || true
    adb_cmd shell rm -f "$DEVICE_CONFIG" >/dev/null 2>&1 || true
    adb_cmd shell svc power stayon false >/dev/null 2>&1 || true
    if [[ "${installed:-0}" -eq 1 ]]; then
      adb_cmd uninstall "$EXAMPLE_PKG" >/dev/null 2>&1 || true
    fi
    if [[ -n "${tmp_cfg:-}" && -f "$tmp_cfg" ]]; then
      rm -f "$tmp_cfg"
    fi
  }
  trap cleanup_collect EXIT INT TERM

  echo "Installing instrumented $EXAMPLE_PKG ($build_abi)..."
  adb_cmd install -r "$ACTIVE_GEN_APK"
  installed=1

  adb_cmd shell run-as "$EXAMPLE_PKG" rm -rf files/pgo
  adb_cmd shell run-as "$EXAMPLE_PKG" mkdir -p files/pgo

  tmp_cfg="$(mktemp)"
  render_collect_config >"$tmp_cfg"
  adb_cmd push "$tmp_cfg" "$DEVICE_CONFIG" >/dev/null

  python3 - \
    "$GECKO_DIR/build/pgo" \
    "$GECKO_DIR/third_party/webkit/PerformanceTests" \
    "$GECKO_DIR/testing/talos/talos" \
    "$HTTP_PORT" \
    "$SP3_PORT" \
    "$PGO_ROOT/extensions" <<'PYEOF' &
import functools, http.server, os, re, signal, socketserver, sys, threading

pgo_docroot = os.path.abspath(sys.argv[1])
perfroot = os.path.abspath(sys.argv[2])
talosroot = os.path.abspath(sys.argv[3])
http_port = int(sys.argv[4])
sp3_port = int(sys.argv[5])
ext_root = os.path.abspath(sys.argv[6])
sp3_docroot = os.path.join(perfroot, "Speedometer3")

def build_sample_pdf():
    objects = []
    objects.append(b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    objects.append(b"2 0 obj\n<< /Type /Pages /Kids [3 0 R 4 0 R 5 0 R] /Count 3 >>\nendobj\n")
    page_contents = [
        (3, 6, b"BT /F1 18 Tf 54 740 Td (Corsac PGO Multi-Page PDF Sample - Page 1) Tj ET\n0.15 0.45 0.78 rg 54 620 480 80 re f\n0 0 0 rg BT /F1 12 Tf 54 580 Td (Exercises PDF.js parser, worker, Canvas2D rasterizer, and text layer.) Tj ET\n"),
        (4, 7, b"BT /F1 18 Tf 54 740 Td (Corsac PGO Multi-Page PDF Sample - Page 2) Tj ET\n0.85 0.47 0.14 rg 54 520 220 160 re f\n0.2 0.6 0.3 rg 300 520 220 160 re f\n0 0 0 rg BT /F1 12 Tf 54 480 Td (Vector rectangles and font shaping across multiple scrolled pages.) Tj ET\n"),
        (5, 8, b"BT /F1 18 Tf 54 740 Td (Corsac PGO Multi-Page PDF Sample - Page 3) Tj ET\n0.3 0.3 0.3 rg 54 600 480 2 re f\n0 0 0 rg BT /F1 12 Tf 54 560 Td (Final page validating smooth paging and text selection geometry.) Tj ET\n"),
    ]
    for page_id, content_id, _ in page_contents:
        objects.append(
            f"{page_id} 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 9 0 R >> >> /Contents {content_id} 0 R >>\nendobj\n".encode("ascii")
        )
    for _, content_id, stream in page_contents:
        objects.append(
            f"{content_id} 0 obj\n<< /Length {len(stream)} >>\nstream\n".encode("ascii") + stream + b"endstream\nendobj\n"
        )
    objects.append(b"9 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")
    buf = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets = [0]
    for obj in objects:
        offsets.append(len(buf))
        buf.extend(obj)
    xref_off = len(buf)
    buf.extend(f"xref\n0 {len(offsets)}\n".encode("ascii"))
    buf.extend(b"0000000000 65535 f \n")
    for off in offsets[1:]:
        buf.extend(f"{off:010d} 00000 n \n".encode("ascii"))
    buf.extend(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref_off}\n%%EOF\n".encode("ascii"))
    return bytes(buf)

SAMPLE_PDF_BYTES = build_sample_pdf()
EXT_WORKLOAD_HTML = b"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Corsac Extension DOM Workload</title>
<style id="base-theme">
  :root { --bg: #ffffff; --fg: #18181b; --card: #f4f4f5; --border: #d4d4d8; --accent: #d97724; }
  body { margin: 0; font-family: sans-serif; background: var(--bg); color: var(--fg); }
  .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 12px; padding: 12px; }
  .card { background: var(--card); border: 1px solid var(--border); padding: 10px; }
  .ad-slot { background: #fee2e2; padding: 8px; }
</style></head><body><main class="grid" id="grid"></main>
<script>
const grid = document.getElementById("grid");
const frag = document.createDocumentFragment();
for (let i = 0; i < 420; i++) {
  const el = document.createElement("article");
  el.className = i % 7 === 0 ? "card ad-slot" : "card";
  el.dataset.idx = String(i);
  el.innerHTML = "<h3>Item " + i + "</h3><p>Dynamic content node for cosmetic filtering and theme rewriting.</p>";
  frag.appendChild(el);
}
grid.appendChild(frag);
// Simulate uBlock-style cosmetic filter injection + MutationObserver sweeps.
const cosmetic = document.createElement("style");
cosmetic.textContent = ".ad-slot, [data-ad] { display: none !important; }";
document.head.appendChild(cosmetic);
const obs = new MutationObserver((records) => {
  for (const r of records) {
    for (const n of r.addedNodes) {
      if (n.nodeType === 1 && n.matches && n.matches(".ad-slot")) n.remove();
    }
  }
});
obs.observe(grid, { childList: true, subtree: true });
for (let i = 0; i < 40; i++) {
  const ad = document.createElement("div");
  ad.className = "ad-slot";
  ad.setAttribute("data-ad", "1");
  grid.appendChild(ad);
}
// Simulate Dark Reader-style dynamic CSS variable + filter pass.
setTimeout(() => {
  const root = document.documentElement.style;
  root.setProperty("--bg", "#0b0d10");
  root.setProperty("--fg", "#e5e7eb");
  root.setProperty("--card", "#161b22");
  root.setProperty("--border", "#30363d");
  document.body.style.filter = "contrast(1.03)";
  document.body.getBoundingClientRect();
}, 400);
</script></body></html>
"""

AV1_PLAYBACK_HTML = b"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Corsac AV1 Playback</title></head>
<body style="margin:0;background:#000">
<video id="v" src="/talos/tests/video/clips/testsrc.1080p.60fps.av1.short.mp4" autoplay muted loop playsinline width="640" height="360"></video>
</body></html>
"""

TALOS_SHIM_SCRIPT = b"""<script>
window.TalosPowersContent = window.TalosPowersContent || { focus: function(cb) { setTimeout(function() { if (cb) cb(); }, 50); } };
window.TalosContentProfiler = window.TalosContentProfiler || {
  subtestStart: function() { return Promise.resolve(); },
  subtestEnd: function() { return Promise.resolve(); },
  mark: function() { return Promise.resolve(); },
  pause: function() { return Promise.resolve(); },
  resume: function() { return Promise.resolve(); },
  finishTest: function() { return Promise.resolve(); },
};
window.tpRecordTime = window.tpRecordTime || function() {};
</script>"""

class PgoHandler(http.server.SimpleHTTPRequestHandler):
    extensions_map = {
        **http.server.SimpleHTTPRequestHandler.extensions_map,
        ".wasm": "application/wasm",
        ".mjs": "application/javascript",
        ".mp4": "video/mp4",
        ".webm": "video/webm",
        ".pdf": "application/pdf",
    }

    def do_GET(self):
        clean = self.path.split("?", 1)[0].split("#", 1)[0]
        if clean == "/corsac-pgo/sample.pdf":
            self.send_response(200)
            self.send_header("Content-Type", "application/pdf")
            self.send_header("Content-Length", str(len(SAMPLE_PDF_BYTES)))
            self.end_headers()
            self.wfile.write(SAMPLE_PDF_BYTES)
            return
        if clean == "/corsac-pgo/ext-workload.html":
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(EXT_WORKLOAD_HTML)))
            self.end_headers()
            self.wfile.write(EXT_WORKLOAD_HTML)
            return
        if clean == "/corsac-pgo/av1-playback.html":
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(AV1_PLAYBACK_HTML)))
            self.end_headers()
            self.wfile.write(AV1_PLAYBACK_HTML)
            return
        if clean.startswith("/corsac-pgo/ext/") and clean.endswith(".xpi"):
            fname = os.path.basename(clean)
            fpath = os.path.join(ext_root, fname)
            if os.path.isfile(fpath):
                data = open(fpath, "rb").read()
                self.send_response(200)
                self.send_header("Content-Type", "application/x-xpinstall")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
                return
        if clean.startswith("/talos/tests/") and clean.endswith((".html", ".htm")):
            local_path = self.translate_path(self.path)
            if os.path.isfile(local_path):
                data = open(local_path, "rb").read()
                if re.search(rb"<head[^>]*>", data, flags=re.I):
                    data = re.sub(rb"(<head[^>]*>)", rb"\1\n" + TALOS_SHIM_SCRIPT, data, count=1, flags=re.I)
                else:
                    data = TALOS_SHIM_SCRIPT + b"\n" + data
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)
                return
        super().do_GET()

    def translate_path(self, path):
        clean = path.split("?", 1)[0].split("#", 1)[0]
        if clean.startswith("/webkit/PerformanceTests"):
            rel = clean[len("/webkit/PerformanceTests"):].lstrip("/")
            return os.path.join(perfroot, rel)
        if clean.startswith("/talos"):
            rel = clean[len("/talos"):].lstrip("/")
            return os.path.join(talosroot, rel)
        return super().translate_path(path)

    def log_message(self, format, *args):
        pass

class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, format, *args):
        pass

class ReuseServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

main_srv = ReuseServer(("127.0.0.1", http_port), functools.partial(PgoHandler, directory=pgo_docroot))
sp3_srv = ReuseServer(("127.0.0.1", sp3_port), functools.partial(QuietHandler, directory=sp3_docroot))

stop_event = threading.Event()
def handle_term(signum, frame):
    stop_event.set()
    threading.Thread(target=main_srv.shutdown, daemon=True).start()
    threading.Thread(target=sp3_srv.shutdown, daemon=True).start()

signal.signal(signal.SIGTERM, handle_term)
signal.signal(signal.SIGINT, handle_term)

t_sp3 = threading.Thread(target=sp3_srv.serve_forever, daemon=True)
t_sp3.start()
try:
    main_srv.serve_forever()
finally:
    sp3_srv.server_close()
    main_srv.server_close()
PYEOF
  server_pid="$!"
  sleep 1

  adb_cmd reverse "tcp:$HTTP_PORT" "tcp:$HTTP_PORT"
  adb_cmd reverse "tcp:$SP3_PORT" "tcp:$SP3_PORT"
  adb_cmd shell svc power stayon usb
  adb_cmd shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  adb_cmd logcat -c

  open_url() {
    local url="$1"
    local wait_s="$2"
    local safe_url
    safe_url="'${url//\'/\'\\\'\'}'"
    echo "PGO workload: $url (${wait_s}s)"
    adb_cmd shell am start -a android.intent.action.VIEW -d "$safe_url" -n "$EXAMPLE_ACTIVITY" >/dev/null
    sleep "$wait_s"
  }

  local base="http://127.0.0.1:${HTTP_PORT}"
  local sp3_base="http://127.0.0.1:${SP3_PORT}"

  open_url "${sp3_base}/index.html?startAutomatically=true" "$speedometer_wait_s"
  open_url "${base}/webkit/PerformanceTests/StyleBench/index.html?gecko" "$stylebench_wait_s"
  open_url "${base}/webkit/PerformanceTests/ARES-6/index.html?gecko" "$ares6_wait_s"
  if [[ "$motionmark_wait_s" -gt 0 ]]; then
    open_url "${base}/webkit/PerformanceTests/MotionMark/developer.html?suite-name=MotionMark&test-interval=6&display=minimal&tiles=big&controller=fixed&frame-rate=60&kalman-process-error=1&kalman-measurement-error=4&time-measurement=performance" "$motionmark_wait_s"
  fi

  local page
  for page in \
    talos/tests/perf-reftest-singletons/bloom-basic.html \
    talos/tests/perf-reftest-singletons/attr-selector-1.html \
    talos/tests/perf-reftest-singletons/slow-selector-1.html \
    talos/tests/perf-reftest-singletons/style-sharing.html \
    talos/tests/perf-reftest-singletons/abspos-reflow-1.html \
    talos/tests/perf-reftest-singletons/deeply-nested-grid-1.html \
    talos/tests/perf-reftest-singletons/svg-text-textLength-1.html \
    talos/tests/perf-reftest-singletons/tiny-traversal-singleton.html; do
    open_url "${base}/${page}" 3
  done

  for page in blueprint/sample.html blueprint/forms.html blueprint/grid.html blueprint/elements.html; do
    open_url "${base}/${page}" 4
    adb_cmd shell input swipe 540 1600 540 600 300 >/dev/null 2>&1 || true
    sleep 1
  done

  for page in \
    js-input/3d-thingy.html \
    js-input/crypto-otp.html \
    js-input/sunspider/3d-cube.html \
    js-input/sunspider/3d-raytrace.html \
    js-input/sunspider/crypto-aes.html \
    js-input/sunspider/string-tagcloud.html; do
    open_url "${base}/${page}" 4
  done

  open_url "${base}/corsac-pgo/sample.pdf" 8
  for _ in 1 2 3; do
    adb_cmd shell input swipe 540 1650 540 450 300 >/dev/null 2>&1 || true
    sleep 2
  done

  open_url "${base}/webkit/PerformanceTests/wasm-godot/index.html" "$wasm_wait_s"
  open_url "${base}/talos/tests/webgl/benchmarks/terrain/perftest.html" 12
  open_url "${base}/talos/tests/canvas2d/benchmarks/video/video_upload.html" 10
  open_url "${base}/talos/tests/offscreencanvas/benchmarks/video/2d_h264_worker.html" 8
  open_url "${base}/talos/tests/offscreencanvas/benchmarks/video/2d_vp9_worker.html" 8
  open_url "${base}/talos/tests/offscreencanvas/benchmarks/video/2d_av1_worker.html" 8
  open_url "${base}/talos/tests/video/video_playback.html" 16
  open_url "${base}/corsac-pgo/av1-playback.html" 8

  open_url "${base}/talos/tests/pdfpaint/tracemonkey.pdf" 10
  for _ in 1 2 3; do
    adb_cmd shell input swipe 540 1650 540 450 300 >/dev/null 2>&1 || true
    sleep 2
  done
  open_url "${base}/talos/tests/pdfpaint/bug1722807_page2.pdf" 8
  for _ in 1 2; do
    adb_cmd shell input swipe 540 1650 540 450 300 >/dev/null 2>&1 || true
    sleep 2
  done

  open_url "${base}/talos/tests/scroll/tiled.html" 6
  for _ in 1 2 3 4; do
    adb_cmd shell input swipe 540 1650 540 450 300 >/dev/null 2>&1 || true
    sleep 1
  done
  open_url "${base}/talos/tests/layout/benchmarks/displaylist_mutate.html" 8

  open_url "${base}/webkit/PerformanceTests/webaudio/index.html?raptor" 15
  open_url "${base}/talos/tests/dromaeo/dom-query.html?dom-query" 12
  open_url "${base}/talos/tests/dromaeo/cssquery-jquery.html?cssquery-jquery" 12

  open_url "${base}/corsac-pgo/ext-workload.html" 6
  for _ in 1 2; do
    adb_cmd shell input swipe 540 1650 540 450 300 >/dev/null 2>&1 || true
    sleep 1
  done

  if [[ "$skip_online" -eq 0 ]]; then
    open_url "https://en.wikipedia.org/wiki/Corsac_fox" 10
    for _ in 1 2 3; do
      adb_cmd shell input swipe 540 1700 540 500 300 >/dev/null 2>&1 || true
      sleep 2
    done
    open_url "https://github.com/mozilla-firefox/firefox" 8
    for _ in 1 2; do
      adb_cmd shell input swipe 540 1700 540 500 300 >/dev/null 2>&1 || true
      sleep 2
    done
    open_url "https://m.youtube.com/" 8
    for _ in 1 2; do
      adb_cmd shell input swipe 540 1700 540 500 300 >/dev/null 2>&1 || true
      sleep 2
    done
    open_url "https://www.reddit.com/r/android/" 8
    for _ in 1 2 3; do
      adb_cmd shell input swipe 540 1700 540 500 300 >/dev/null 2>&1 || true
      sleep 2
    done
    open_url "https://old.reddit.com/r/technology/" 6
    for _ in 1 2; do
      adb_cmd shell input swipe 540 1700 540 500 300 >/dev/null 2>&1 || true
      sleep 2
    done
    open_url "https://gemini.google.com/app" 8
    open_url "https://www.iana.org/domains/reserved" 5
    open_url "https://example.com/" 4
  fi

  echo "Triggering clean Gecko shutdown to dump .profraw files..."
  adb_cmd shell am start -a "${EXAMPLE_PKG}.SHUTDOWN" -n "$EXAMPLE_ACTIVITY" >/dev/null

  local waited=0
  while [[ "$waited" -lt 30 ]]; do
    if ! is_example_running; then
      break
    fi
    sleep 1
    waited=$((waited + 1))
  done
  sleep 2
  echo "WAIT_EXIT_SECONDS=$waited"

  local dump_hits
  dump_hits="$(adb_cmd logcat -d | grep -c "Calling __llvm_profile_dump()" || true)"
  echo "PROFRAW_DUMP_LOG_HITS=$dump_hits"

  # Android 6 adb shell converts LF to CRLF on stdout; exec-out preserves binary tar streams.
  adb_cmd exec-out run-as "$EXAMPLE_PKG" tar -cf - -C files/pgo . | tar -xf - -C "$ACTIVE_RAW_DIR/"

  local -a profraw_files=()
  local f
  for f in "$ACTIVE_RAW_DIR"/*.profraw; do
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

  if [[ "$cs_pgo" -eq 1 ]]; then
    "$LLVM_PROFDATA" merge -o "$ACTIVE_PROFDATA" "$MERGED_PROFDATA" "${profraw_files[@]}"
  else
    "$LLVM_PROFDATA" merge -o "$ACTIVE_PROFDATA" "${profraw_files[@]}"
  fi
  sanitize_profdata_zero_counters "$ACTIVE_PROFDATA"
  if [[ -s "$ACTIVE_RAW_DIR/en-US.log" ]]; then
    cp "$ACTIVE_RAW_DIR/en-US.log" "$JARLOG_FILE"
    echo "JARLOG_BYTES=$(stat -c '%s' "$JARLOG_FILE")"
  else
    echo "JARLOG_BYTES=0"
  fi

  local rust_funcs merged_sha collected_at
  rust_funcs="$("$LLVM_PROFDATA" show --all-functions "$ACTIVE_PROFDATA" | grep -cE '(_ZN[0-9]+(style|webrender|geckoservo|selectors|encoding_rs)|(style|webrender|geckoservo|selectors|encoding_rs)[._])' || true)"
  merged_sha="$(sha256sum "$ACTIVE_PROFDATA" | awk '{print $1}')"
  collected_at="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

  cat >"$ACTIVE_PROFILE_META" <<EOF
PROFILE_ABI=$build_abi
CS_PGO=$cs_pgo
STAGE1_PROFDATA=$( [[ "$cs_pgo" -eq 1 ]] && printf '%s' "$MERGED_PROFDATA" || printf '' )
RUST_VERSION=$RUST_ACTUAL_VERSION
CLANG_VERSION=$CLANG_VERSION
DEVICE_MODEL="$device_model"
DEVICE_ABI=$device_abi
PROFRAW_COUNT=${#profraw_files[@]}
RUST_PROFILED_FUNCTIONS=$rust_funcs
MERGED_PROFDATA_SHA256=$merged_sha
COLLECTED_AT_UTC=$collected_at
EOF

  echo "MERGED_PROFDATA=$ACTIVE_PROFDATA"
  echo "MERGED_PROFDATA_BYTES=$(stat -c '%s' "$ACTIVE_PROFDATA")"
  echo "MERGED_PROFDATA_SHA256=$merged_sha"
  echo "RUST_PROFILED_FUNCTIONS=$rust_funcs"
  echo "PROFILE_META=$ACTIVE_PROFILE_META"
  "$LLVM_PROFDATA" show --topn=10 "$ACTIVE_PROFDATA"

  if [[ "${#profraw_files[@]}" -lt 2 ]]; then
    echo "WARNING: Only 1 .profraw file found (child processes may not have flushed cleanly)." >&2
    exit 1
  fi

  cleanup_collect
  trap - EXIT INT TERM
}

run_use() {
  verify_llvm_match
  if [[ ! -f "$mozconfig_src" ]]; then
    echo "Missing $mozconfig_src." >&2
    exit 1
  fi

  local patch14_status="no"
  if is_patch_0014_applied; then
    patch14_status="yes"
  fi
  local patch17_status="no"
  if is_patch_0017_applied; then
    patch17_status="yes"
  fi

  if [[ "$dry_run" -eq 1 ]]; then
    echo "PGO_STAGE=use"
    echo "CS_PGO=$cs_pgo"
    echo "PATCH_0014_APPLIED=$patch14_status"
    echo "PATCH_0017_APPLIED=$patch17_status"
    echo "PGO_ABI=$build_abi"
    echo "RUSTUP_TOOLCHAIN=${RUSTUP_TOOLCHAIN:-default}"
    echo "RUST_VERSION=$RUST_ACTUAL_VERSION"
    echo "RUST_LLVM_VERSION=$RUST_LLVM_VERSION"
    echo "CLANG_VERSION=$CLANG_VERSION"
    echo "MOZ_PGO_RUST=1"
    echo "CORSAC_PGO_PROFILE=$ACTIVE_PROFDATA"
    echo "CORSAC_PGO_JARLOG=$JARLOG_FILE"
    echo "MOZCONFIG_SRC=$mozconfig_src"
    echo "--- EFFECTIVE MOZCONFIG ---"
    cat "$mozconfig_src"
    return 0
  fi

  verify_patch_0014_applied

  if [[ ! -f "$ACTIVE_PROFDATA" ]]; then
    echo "Missing $ACTIVE_PROFDATA; run $0 --collect $( [[ "$cs_pgo" -eq 1 ]] && echo '--cs-pgo ' )--abi=$build_abi first." >&2
    exit 1
  fi
  if [[ -f "$ACTIVE_PROFILE_META" ]]; then
    local meta_abi
    meta_abi="$(
      set -a
      # shellcheck disable=SC1090
      source "$ACTIVE_PROFILE_META"
      set +a
      printf '%s' "${PROFILE_ABI:-}"
    )"
    if [[ -n "$meta_abi" && "$meta_abi" != "$build_abi" ]]; then
      echo "Cross-ABI PGO mismatch: $ACTIVE_PROFDATA belongs to $meta_abi, not $build_abi." >&2
      exit 1
    fi
  fi

  mkdir -p "$PGO_ABI_DIR"
  export CORSAC_PGO_PROFILE="$ACTIVE_PROFDATA"
  if [[ -s "$JARLOG_FILE" ]]; then
    export CORSAC_PGO_JARLOG="$JARLOG_FILE"
  fi
  "$REPO_ROOT/scripts/build-geckoview.sh" --abi="$build_abi" 2>&1 | tee "$ACTIVE_USE_BUILD_LOG"
  local backend_warns
  backend_warns="$(grep -c '\[-Wbackend-plugin\]' "$ACTIVE_USE_BUILD_LOG" || true)"
  echo "PGO_USE_ABI=$build_abi"
  echo "CS_PGO=$cs_pgo"
  echo "PGO_BACKEND_PLUGIN_WARNINGS=$backend_warns"
  echo "PGO_USE_BUILD_LOG=$ACTIVE_USE_BUILD_LOG"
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
