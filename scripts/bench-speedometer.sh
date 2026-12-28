#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"
SP3_DIR="$REPO_ROOT/upstream/gecko/third_party/webkit/PerformanceTests/Speedometer3"

RUNS=3
ITERATIONS=""
PACKAGE="io.github.word_sys.corsac"
ACTIVITY="io.github.word_sys.corsac/.ui.BrowserActivity"
COMPARE_PACKAGE=""
COMPARE_LABEL=""
BASELINE=""
PORT=8000
TIMEOUT_S=300
COOLDOWN_S=20
WARMUP_WAIT_S=5
SERIAL=""
JSON_OUT=""
DRY_RUN=0

usage() {
  cat >&2 <<'EOF'
Usage: scripts/bench-speedometer.sh [options]
Options:
  --runs <N>              Number of runs per browser (default: 3)
  --iterations <N>        Override Speedometer 3.1 iterationCount (default: 10)
  --package <pkg>         Primary package name (default: io.github.word_sys.corsac)
  --activity <comp>       Primary launch component (default: io.github.word_sys.corsac/.ui.BrowserActivity)
  --compare-firefox       Also benchmark org.mozilla.firefox and print comparison table
  --compare-package <pkg> Also benchmark an alternate browser package
  --baseline <score>      Numeric baseline score (e.g. 8.19) to compare Corsac median against
  --port <port>           Local HTTP server port forwarded via adb reverse (default: 8000)
  --timeout <seconds>     Per-run timeout waiting for benchmark results (default: 300)
  --cooldown <seconds>    Cooldown wait before Run 1 and between runs (default: 20)
  --warmup-wait <seconds> Cold-start warmup wait per browser before cooldown (default: 5)
  -s, --serial <id>       ADB device serial (required if multiple devices are connected)
  --json-out <path>       Write structured JSON results to <path>
  --dry-run               Validate Speedometer 3.1 files and print config without ADB
  -h, --help              Show this help message
EOF
  exit 2
}

while [[ "$#" -gt 0 ]]; do
  case "$1" in
    --runs)
      [[ "$#" -ge 2 ]] || usage
      RUNS="$2"
      shift 2
      ;;
    --iterations)
      [[ "$#" -ge 2 ]] || usage
      ITERATIONS="$2"
      shift 2
      ;;
    --package)
      [[ "$#" -ge 2 ]] || usage
      PACKAGE="$2"
      shift 2
      ;;
    --activity)
      [[ "$#" -ge 2 ]] || usage
      ACTIVITY="$2"
      shift 2
      ;;
    --compare-firefox)
      COMPARE_PACKAGE="org.mozilla.firefox"
      COMPARE_LABEL="Firefox"
      shift
      ;;
    --compare-package)
      [[ "$#" -ge 2 ]] || usage
      COMPARE_PACKAGE="$2"
      COMPARE_LABEL="$2"
      shift 2
      ;;
    --baseline)
      [[ "$#" -ge 2 ]] || usage
      BASELINE="$2"
      shift 2
      ;;
    --port)
      [[ "$#" -ge 2 ]] || usage
      PORT="$2"
      shift 2
      ;;
    --timeout)
      [[ "$#" -ge 2 ]] || usage
      TIMEOUT_S="$2"
      shift 2
      ;;
    --cooldown)
      [[ "$#" -ge 2 ]] || usage
      COOLDOWN_S="$2"
      shift 2
      ;;
    --warmup-wait)
      [[ "$#" -ge 2 ]] || usage
      WARMUP_WAIT_S="$2"
      shift 2
      ;;
    -s|--serial)
      [[ "$#" -ge 2 ]] || usage
      SERIAL="$2"
      shift 2
      ;;
    --json-out)
      [[ "$#" -ge 2 ]] || usage
      JSON_OUT="$2"
      shift 2
      ;;
    --dry-run)
      DRY_RUN=1
      shift
      ;;
    -h|--help)
      usage
      ;;
    *)
      usage
      ;;
  esac
done

if ! [[ "$RUNS" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --runs must be a positive integer, got '$RUNS'." >&2
  exit 2
fi
if [[ -n "$ITERATIONS" ]] && ! [[ "$ITERATIONS" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --iterations must be a positive integer, got '$ITERATIONS'." >&2
  exit 2
fi
if ! [[ "$PORT" =~ ^[1-9][0-9]*$ ]] || (( PORT < 1024 || PORT > 65535 )); then
  echo "FAIL: --port must be between 1024 and 65535, got '$PORT'." >&2
  exit 2
fi
if ! [[ "$TIMEOUT_S" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --timeout must be a positive integer, got '$TIMEOUT_S'." >&2
  exit 2
fi
if ! [[ "$COOLDOWN_S" =~ ^[0-9]+$ ]]; then
  echo "FAIL: --cooldown must be a non-negative integer, got '$COOLDOWN_S'." >&2
  exit 2
fi
if ! [[ "$WARMUP_WAIT_S" =~ ^[0-9]+$ ]]; then
  echo "FAIL: --warmup-wait must be a non-negative integer, got '$WARMUP_WAIT_S'." >&2
  exit 2
fi
if [[ -n "$BASELINE" ]] && ! [[ "$BASELINE" =~ ^[0-9]+(\.[0-9]+)?$ ]]; then
  echo "FAIL: --baseline must be a positive number, got '$BASELINE'." >&2
  exit 2
fi
if [[ ! -f "$SP3_DIR/index.html" ]]; then
  echo "FAIL: Speedometer 3.1 not found at $SP3_DIR/index.html." >&2
  exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL: python3 is required." >&2
  exit 1
fi

SP3_URL="http://127.0.0.1:${PORT}/index.html?startAutomatically=true"
if [[ -n "$ITERATIONS" ]]; then
  SP3_URL="${SP3_URL}&iterationCount=${ITERATIONS}"
fi

if [[ "$DRY_RUN" -eq 1 ]]; then
  echo "SP3_DIR=$SP3_DIR"
  echo "SP3_URL=$SP3_URL"
  echo "RUNS=$RUNS"
  echo "ITERATIONS=${ITERATIONS:-10 (default)}"
  echo "PRIMARY_PACKAGE=$PACKAGE"
  echo "PRIMARY_ACTIVITY=$ACTIVITY"
  echo "COMPARE_PACKAGE=${COMPARE_PACKAGE:-none}"
  echo "BASELINE=${BASELINE:-none}"
  echo "TIMEOUT_S=$TIMEOUT_S"
  echo "COOLDOWN_S=$COOLDOWN_S"
  echo "WARMUP_WAIT_S=$WARMUP_WAIT_S"
  echo "ADB_SERIAL=${SERIAL:-auto}"
  echo "JSON_OUT=${JSON_OUT:-none}"
  echo "INJECTION_MARKER=$(grep -c '</body>' "$SP3_DIR/index.html" || true)"
  echo "bench-speedometer: DRY-RUN PASS"
  exit 0
fi

ADB_BIN=""
if command -v adb >/dev/null 2>&1; then
  ADB_BIN="$(command -v adb)"
elif [[ -x "$ANDROID_SDK_ROOT/platform-tools/adb" ]]; then
  ADB_BIN="$ANDROID_SDK_ROOT/platform-tools/adb"
else
  echo "FAIL: adb not found in PATH or $ANDROID_SDK_ROOT/platform-tools/adb" >&2
  exit 1
fi

if [[ -z "$SERIAL" ]]; then
  device_count="$("$ADB_BIN" devices | awk 'NR>1 && $2=="device" {count++} END {print count+0}')"
  if [[ "$device_count" -ne 1 ]]; then
    echo "FAIL: expected exactly 1 connected adb device (or pass -s <serial>), found $device_count." >&2
    "$ADB_BIN" devices >&2
    exit 1
  fi
fi

python3 - \
  "$SP3_DIR" \
  "$SP3_URL" \
  "$PORT" \
  "$RUNS" \
  "$TIMEOUT_S" \
  "$COOLDOWN_S" \
  "$WARMUP_WAIT_S" \
  "$ADB_BIN" \
  "$SERIAL" \
  "$PACKAGE" \
  "$ACTIVITY" \
  "$COMPARE_PACKAGE" \
  "$COMPARE_LABEL" \
  "$BASELINE" \
  "$JSON_OUT" <<'PYEOF'
import functools
import http.server
import json
import os
import signal
import socketserver
import statistics
import subprocess
import sys
import threading
import time

(
    sp3_dir,
    sp3_url,
    port_s,
    runs_s,
    timeout_s,
    cooldown_s,
    warmup_wait_s,
    adb_bin,
    serial,
    primary_pkg,
    primary_activity,
    compare_pkg,
    compare_label,
    baseline_s,
    json_out,
) = sys.argv[1:16]

port = int(port_s)
runs = int(runs_s)
timeout = int(timeout_s)
cooldown = int(cooldown_s)
warmup_wait = int(warmup_wait_s)
baseline = float(baseline_s) if baseline_s else None

adb_prefix = [adb_bin] + (["-s", serial] if serial else [])

def adb(*args, check=True):
    return subprocess.run(
        adb_prefix + list(args),
        check=check,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )

def get_prop(name):
    res = adb("shell", "getprop", name, check=False)
    return res.stdout.strip().replace("\r", "") or "unknown"

state_lock = threading.Lock()
active_run_id = 0
result_event = threading.Event()
latest_result = None

INJECT_TEMPLATE = """<script>
(() => {
  const __corsacRunId = __RUN_ID__;
  let sent = false;
  const timer = setInterval(() => {
    if (sent) return;
    const bc = globalThis.benchmarkClient;
    if (!bc || !bc._hasResults) return;
    sent = true;
    clearInterval(timer);
    const metrics = bc.metrics || {};
    const scoreMetric = metrics.Score || {};
    const geomeanMetric = metrics.Geomean || {};
    const suites = {};
    for (const [name, metric] of Object.entries(metrics)) {
      if (name === "Score" || name === "Geomean" || name.includes("/")) continue;
      if (metric && typeof metric.mean === "number") {
        suites[name] = metric.mean;
      }
    }
    const payload = {
      runId: __corsacRunId,
      score: typeof scoreMetric.mean === "number" ? scoreMetric.mean : null,
      delta: typeof scoreMetric.delta === "number" ? scoreMetric.delta : null,
      iterations: Array.isArray(scoreMetric.values) ? scoreMetric.values : [],
      geomeanMs: typeof geomeanMetric.mean === "number" ? geomeanMetric.mean : null,
      geomeanIterationsMs: Array.isArray(geomeanMetric.values) ? geomeanMetric.values : [],
      scoreText: (document.getElementById("result-number") || {}).textContent || "",
      confidenceText: (document.getElementById("confidence-number") || {}).textContent || "",
      suites,
      userAgent: navigator.userAgent || "",
    };
    fetch("/__corsac_sp3_result", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    }).catch(() => {});
  }, 500);
})();
</script>
</body>"""

index_path = os.path.join(sp3_dir, "index.html")
with open(index_path, "r", encoding="utf-8") as fh:
    raw_index_html = fh.read()
if "</body>" not in raw_index_html:
    raise SystemExit(f"FAIL: </body> not found in {index_path}")

class Sp3Handler(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        clean_path = self.path.split("?", 1)[0].split("#", 1)[0]
        if clean_path in ("/", "/index.html"):
            with state_lock:
                rid = active_run_id
            injected = raw_index_html.replace(
                "</body>",
                INJECT_TEMPLATE.replace("__RUN_ID__", str(rid)),
                1,
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(injected)))
            self.end_headers()
            self.wfile.write(injected)
            return
        super().do_GET()

    def do_POST(self):
        global latest_result
        if self.path != "/__corsac_sp3_result":
            self.send_error(404)
            return
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length) if length > 0 else b"{}"
        try:
            payload = json.loads(body.decode("utf-8"))
        except json.JSONDecodeError:
            self.send_error(400)
            return
        with state_lock:
            if payload.get("runId") == active_run_id:
                latest_result = payload
                result_event.set()
        self.send_response(204)
        self.end_headers()

    def log_message(self, format, *args):
        pass

class ReuseServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True

server = ReuseServer(("127.0.0.1", port), functools.partial(Sp3Handler, directory=sp3_dir))
server_thread = threading.Thread(target=server.serve_forever, daemon=True)
server_thread.start()

def cleanup():
    server.shutdown()
    server.server_close()
    adb("reverse", "--remove", f"tcp:{port}", check=False)
    adb("shell", "svc", "power", "stayon", "false", check=False)

def handle_signal(signum, frame):
    cleanup()
    sys.exit(130)

signal.signal(signal.SIGTERM, handle_signal)
signal.signal(signal.SIGINT, handle_signal)

def fmt_opt(val, digits=2):
    return f"{val:.{digits}f}" if isinstance(val, (int, float)) else "N/A"

try:
    device_model = get_prop("ro.product.model")
    android_release = get_prop("ro.build.version.release")
    android_sdk = get_prop("ro.build.version.sdk")
    device_abi = get_prop("ro.product.cpu.abi")
    print(f"DEVICE_MODEL={device_model}")
    print(f"ANDROID_RELEASE={android_release}")
    print(f"ANDROID_SDK={android_sdk}")
    print(f"DEVICE_ABI={device_abi}")
    print(f"SP3_URL={sp3_url}")
    print(f"RUNS={runs}")
    print(f"WARMUP_WAIT_S={warmup_wait}")
    print(f"COOLDOWN_S={cooldown}")

    adb("reverse", f"tcp:{port}", f"tcp:{port}")
    adb("shell", "svc", "power", "stayon", "usb", check=False)
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP", check=False)
    adb("shell", "wm", "dismiss-keyguard", check=False)

    targets = [("Corsac", primary_pkg, primary_activity)]
    if compare_pkg:
        targets.append((compare_label or compare_pkg, compare_pkg, None))

    report = {
        "deviceModel": device_model,
        "androidRelease": android_release,
        "androidSdk": android_sdk,
        "deviceAbi": device_abi,
        "url": sp3_url,
        "runsPerTarget": runs,
        "warmupWaitSeconds": warmup_wait,
        "cooldownSeconds": cooldown,
        "baseline": baseline,
        "targets": {},
    }

    safe_sp3_url = "'" + sp3_url.replace("'", "'\\''") + "'"
    run_counter = 0
    for label, pkg, component in targets:
        print(f"\n=== Benchmarking {label} ({pkg}) ===")
        if warmup_wait > 0:
            adb("shell", "am", "force-stop", pkg, check=False)
            adb("shell", "run-as", pkg, "rm", "-rf", "files/sessions", check=False)
            print(f"[{label}] Cold-start warmup ({warmup_wait}s)...", flush=True)
            if component:
                adb("shell", "am", "start", "-n", component, check=False)
            else:
                adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1", check=False)
            time.sleep(warmup_wait)
            adb("shell", "am", "force-stop", pkg, check=False)
        if cooldown > 0:
            print(f"[{label}] Cooldown wait ({cooldown}s)...", flush=True)
            time.sleep(cooldown)

        target_runs = []
        for idx in range(1, runs + 1):
            run_counter += 1
            adb("shell", "am", "force-stop", pkg, check=False)
            adb("shell", "run-as", pkg, "rm", "-rf", "files/sessions", check=False)
            time.sleep(2 if idx == 1 else max(2, cooldown))
            with state_lock:
                active_run_id = run_counter
                latest_result = None
                result_event.clear()

            launch_cmd = ["shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", safe_sp3_url]
            if component:
                launch_cmd.extend(["-n", component])
            else:
                launch_cmd.extend(["-p", pkg])
            adb(*launch_cmd)

            print(f"[{label}] Run {idx}/{runs} started (waiting up to {timeout}s)...", flush=True)
            if not result_event.wait(timeout=timeout):
                raise SystemExit(f"FAIL: timed out after {timeout}s waiting for {label} run {idx}.")

            with state_lock:
                res = dict(latest_result)

            if not isinstance(res.get("score"), (int, float)):
                raise SystemExit(f"FAIL: invalid Speedometer score payload for {label} run {idx}: {res}")

            target_runs.append(res)
            iters = ", ".join(f"{v:.2f}" for v in res.get("iterations", []) if isinstance(v, (int, float)))
            print(
                f"[{label}] Run {idx}/{runs}: score={res['score']:.2f} "
                f"±{fmt_opt(res.get('delta'))} geomean={fmt_opt(res.get('geomeanMs'))}ms "
                f"iter=[{iters}]"
            )

        scores = [r["score"] for r in target_runs]
        geomeans = [r["geomeanMs"] for r in target_runs if isinstance(r.get("geomeanMs"), (int, float))]
        median_score = statistics.median(scores)
        mean_score = statistics.mean(scores)
        median_geomean = statistics.median(geomeans) if geomeans else None
        median_run = min(target_runs, key=lambda r: abs(r["score"] - median_score))

        print(
            f"[{label}] Summary: min={min(scores):.2f} median={median_score:.2f} "
            f"mean={mean_score:.2f} max={max(scores):.2f} geomean_median={fmt_opt(median_geomean)}ms"
        )
        suites = median_run.get("suites") or {}
        if suites:
            slowest = sorted(suites.items(), key=lambda kv: kv[1], reverse=True)[:5]
            print(f"[{label}] Slowest suites (median run): " + ", ".join(f"{k}={v:.1f}ms" for k, v in slowest))

        report["targets"][label] = {
            "package": pkg,
            "summary": {
                "minScore": min(scores),
                "medianScore": median_score,
                "meanScore": mean_score,
                "maxScore": max(scores),
                "medianGeomeanMs": median_geomean,
            },
            "runs": target_runs,
        }

    corsac_median = report["targets"]["Corsac"]["summary"]["medianScore"]
    if compare_pkg or baseline is not None:
        print("\n=== Comparison Summary ===")
        print("| Target | Median Score | Delta vs Reference | % Diff |")
        print("| :--- | ---: | ---: | ---: |")
        if compare_pkg:
            ref_label = compare_label or compare_pkg
            ref_score = report["targets"][ref_label]["summary"]["medianScore"]
            diff = corsac_median - ref_score
            pct = (diff / ref_score) * 100.0 if ref_score else 0.0
            print(f"| Corsac | {corsac_median:.2f} | {diff:+.2f} vs {ref_label} | {pct:+.1f}% |")
            print(f"| {ref_label} | {ref_score:.2f} | 0.00 | 0.0% |")
        if baseline is not None:
            diff = corsac_median - baseline
            pct = (diff / baseline) * 100.0 if baseline else 0.0
            print(f"| Corsac | {corsac_median:.2f} | {diff:+.2f} vs baseline | {pct:+.1f}% |")
            print(f"| Baseline | {baseline:.2f} | 0.00 | 0.0% |")

    if json_out:
        out_dir = os.path.dirname(os.path.abspath(json_out))
        if out_dir:
            os.makedirs(out_dir, exist_ok=True)
        with open(json_out, "w", encoding="utf-8") as fh:
            json.dump(report, fh, indent=2)
        print(f"\nJSON_OUT={json_out}")

    print("\nbench-speedometer: PASS")
finally:
    cleanup()
PYEOF
