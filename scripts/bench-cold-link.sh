#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"

RUNS=5
PORT=8766
TIMEOUT_S=30
COOLDOWN_S=2
PACKAGE="io.github.word_sys.corsac"
COMPONENT="io.github.word_sys.corsac/.ui.BrowserActivity"
SERIAL=""
JSON_OUT=""
CLEAN_PRIMARY=0
DRY_RUN=0

usage() {
  cat >&2 <<'EOF'
Usage: scripts/bench-cold-link.sh [options]
Options:
  --runs <N>            Number of cold-link iterations (default: 5)
  --port <port>         Local HTTP server port forwarded via adb reverse (default: 8766)
  --timeout <seconds>   Per-run timeout waiting for FCP beacon (default: 30)
  --cooldown <seconds>  Wait after force-stop before launching each run (default: 2)
  --package <pkg>       Application package name (default: io.github.word_sys.corsac)
  --activity <comp>     Launch component (default: io.github.word_sys.corsac/.ui.BrowserActivity)
  --clean-primary       Run pm clear on the target package before run 1
  -s, --serial <id>     ADB device serial (required if multiple devices are connected)
  --json-out <path>     Write structured JSON results to <path>
  --dry-run             Validate config and run server/beacon self-test without ADB
  -h, --help            Show this help message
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
    --package)
      [[ "$#" -ge 2 ]] || usage
      PACKAGE="$2"
      shift 2
      ;;
    --activity)
      [[ "$#" -ge 2 ]] || usage
      COMPONENT="$2"
      shift 2
      ;;
    --clean-primary)
      CLEAN_PRIMARY=1
      shift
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
if [[ -z "$PACKAGE" || -z "$COMPONENT" ]]; then
  echo "FAIL: --package and --activity must not be empty." >&2
  exit 2
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL: python3 is required." >&2
  exit 1
fi

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/corsac-cold-link.XXXXXX")"
SERVER_PID=""
REVERSE_ACTIVE=0
ADB_BIN=""

adb_cmd() {
  if [[ -n "$SERIAL" ]]; then
    "$ADB_BIN" -s "$SERIAL" "$@"
  else
    "$ADB_BIN" "$@"
  fi
}

cleanup() {
  if [[ -n "$SERVER_PID" ]]; then
    kill "$SERVER_PID" >/dev/null 2>&1 || true
    wait "$SERVER_PID" >/dev/null 2>&1 || true
  fi
  if [[ "$REVERSE_ACTIVE" -eq 1 && -n "$ADB_BIN" ]]; then
    adb_cmd reverse --remove "tcp:$PORT" >/dev/null 2>&1 || true
  fi
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

cat > "$TMP_DIR/cold_link_helper.py" <<'PYEOF'
import http.server
import json
import os
import socketserver
import sys
import threading
import time
import urllib.parse
import urllib.request


def build_cold_link_html(run_id: str) -> str:
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Corsac Cold-Link FCP Bench</title>
<style>
  body {{
    margin: 0;
    padding: 24px;
    font-family: sans-serif;
    background: #ffffff;
    color: #111827;
  }}
  h1 {{ margin: 0 0 12px 0; font-size: 22px; }}
  p {{ margin: 0 0 10px 0; font-size: 15px; line-height: 1.5; }}
</style>
</head>
<body>
  <main>
    <h1>Corsac Cold-Link Benchmark (Run {run_id})</h1>
    <p>Measuring cold ACTION_VIEW launch to First Contentful Paint using PerformanceObserver.</p>
    <p id="status">Waiting for paint timing...</p>
  </main>
  <script>
  (function () {{
    var runId = {json.dumps(run_id)};
    var sent = false;

    function sendBeaconPayload(fcpMs, fcpSource) {{
      if (sent) return;
      sent = true;
      var nav = (performance.getEntriesByType && performance.getEntriesByType("navigation")[0]) || null;
      var dclMs = nav ? nav.domContentLoadedEventEnd : null;
      var loadMs = nav ? nav.loadEventEnd : null;
      var payload = JSON.stringify({{
        run: runId,
        fcp_ms: fcpMs,
        dom_content_loaded_ms: dclMs,
        load_ms: loadMs,
        fcp_source: fcpSource
      }});
      var statusEl = document.getElementById("status");
      if (statusEl) statusEl.textContent = "Reported " + fcpSource + ": " + Math.round(fcpMs) + " ms";
      var url = "/beacon?run=" + encodeURIComponent(runId);
      if (window.fetch) {{
        fetch(url, {{
          method: "POST",
          headers: {{ "Content-Type": "application/json" }},
          body: payload,
          keepalive: true
        }}).catch(function () {{
          if (navigator.sendBeacon) navigator.sendBeacon(url, payload);
        }});
      }} else if (navigator.sendBeacon) {{
        navigator.sendBeacon(url, payload);
      }}
    }}

    if (window.PerformanceObserver) {{
      try {{
        var observer = new PerformanceObserver(function (list) {{
          var entries = list.getEntries();
          for (var i = 0; i < entries.length; i++) {{
            if (entries[i].name === "first-contentful-paint") {{
              observer.disconnect();
              sendBeaconPayload(entries[i].startTime, "first-contentful-paint");
              return;
            }}
          }}
        }});
        observer.observe({{ type: "paint", buffered: true }});
      }} catch (e) {{
        // Fallback timer below will report via requestAnimationFrame.
      }}
    }}

    setTimeout(function () {{
      if (sent) return;
      requestAnimationFrame(function () {{
        requestAnimationFrame(function () {{
          sendBeaconPayload(performance.now(), "raf-fallback");
        }});
      }});
    }}, 2000);
  }})();
  </script>
</body>
</html>
"""


def make_handler(out_dir: str):
    state_lock = threading.Lock()
    state: dict[str, dict[str, float]] = {}

    class Handler(http.server.BaseHTTPRequestHandler):
        def _send(self, code: int, body: bytes, content_type: str = "text/plain; charset=utf-8") -> None:
            self.send_response(code)
            self.send_header("Content-Type", content_type)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self) -> None:
            parsed = urllib.parse.urlparse(self.path)
            qs = urllib.parse.parse_qs(parsed.query)
            if parsed.path == "/healthz":
                self._send(200, b"ok\n")
                return
            if parsed.path == "/cold-link":
                run_id = qs.get("run", ["1"])[0]
                now_ms = time.monotonic() * 1000.0
                with state_lock:
                    entry = state.setdefault(run_id, {})
                    entry.setdefault("http_req_ms", now_ms)
                html = build_cold_link_html(run_id).encode("utf-8")
                self._send(200, html, "text/html; charset=utf-8")
                return
            self._send(404, b"not found\n")

        def do_POST(self) -> None:
            parsed = urllib.parse.urlparse(self.path)
            qs = urllib.parse.parse_qs(parsed.query)
            run_id = qs.get("run", ["1"])[0]
            content_len = int(self.headers.get("Content-Length", "0") or "0")
            raw_body = self.rfile.read(content_len) if content_len > 0 else b"{}"

            if parsed.path == "/start-run":
                now_ms = time.monotonic() * 1000.0
                with state_lock:
                    state[run_id] = {"launch_ms": now_ms}
                self._send(200, json.dumps({"run": run_id, "recorded": True}).encode("utf-8"), "application/json")
                return

            if parsed.path == "/beacon":
                beacon_ms = time.monotonic() * 1000.0
                try:
                    payload = json.loads(raw_body.decode("utf-8"))
                except ValueError:
                    payload = {}
                with state_lock:
                    entry = state.get(run_id, {})
                    launch_ms = entry.get("launch_ms")
                    http_req_ms = entry.get("http_req_ms")
                result = {
                    "run": int(run_id) if str(run_id).isdigit() else run_id,
                    "cold_launch_to_fcp_ms": round(beacon_ms - launch_ms, 2) if launch_ms is not None else None,
                    "launch_to_http_ms": (
                        round(http_req_ms - launch_ms, 2)
                        if launch_ms is not None and http_req_ms is not None
                        else None
                    ),
                    "page_fcp_ms": round(float(payload["fcp_ms"]), 2) if payload.get("fcp_ms") is not None else None,
                    "dom_content_loaded_ms": (
                        round(float(payload["dom_content_loaded_ms"]), 2)
                        if payload.get("dom_content_loaded_ms") is not None
                        else None
                    ),
                    "load_ms": round(float(payload["load_ms"]), 2) if payload.get("load_ms") is not None else None,
                    "fcp_source": payload.get("fcp_source", "unknown"),
                }
                out_path = os.path.join(out_dir, f"run_{run_id}.json")
                tmp_path = out_path + ".tmp"
                with open(tmp_path, "w", encoding="utf-8") as fh:
                    json.dump(result, fh)
                os.replace(tmp_path, out_path)
                self._send(200, b"ok\n")
                return

            self._send(404, b"not found\n")

        def log_message(self, format: str, *args) -> None:
            return

    return Handler


def stats_triplet(values: list[float]) -> dict:
    ordered = sorted(values)
    n = len(ordered)
    if n == 0:
        return {"min": 0.0, "median": 0.0, "max": 0.0}
    if n % 2 == 1:
        median = ordered[n // 2]
    else:
        median = (ordered[n // 2 - 1] + ordered[n // 2]) / 2.0
    return {
        "min": round(ordered[0], 2),
        "median": round(median, 2),
        "max": round(ordered[-1], 2),
    }


def run_server(port: int, out_dir: str) -> None:
    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.TCPServer(("127.0.0.1", port), make_handler(out_dir)) as httpd:
        httpd.serve_forever()


def run_selftest(out_dir: str) -> None:
    socketserver.TCPServer.allow_reuse_address = True
    httpd = socketserver.TCPServer(("127.0.0.1", 0), make_handler(out_dir))
    ephemeral_port = httpd.server_address[1]
    thread = threading.Thread(target=httpd.serve_forever, daemon=True)
    thread.start()
    try:
        base = f"http://127.0.0.1:{ephemeral_port}"
        health = urllib.request.urlopen(f"{base}/healthz", timeout=3).read().decode("utf-8").strip()
        assert health == "ok", f"unexpected healthz response: {health}"

        req_start = urllib.request.Request(f"{base}/start-run?run=1", data=b"", method="POST")
        urllib.request.urlopen(req_start, timeout=3).read()
        time.sleep(0.01)

        html = urllib.request.urlopen(f"{base}/cold-link?run=1", timeout=3).read().decode("utf-8")
        assert "PerformanceObserver" in html, "expected PerformanceObserver in HTML"
        assert "first-contentful-paint" in html, "expected first-contentful-paint in HTML"
        time.sleep(0.01)

        beacon_body = json.dumps({
            "run": "1",
            "fcp_ms": 142.5,
            "dom_content_loaded_ms": 120.0,
            "load_ms": 160.0,
            "fcp_source": "first-contentful-paint",
        }).encode("utf-8")
        req_beacon = urllib.request.Request(
            f"{base}/beacon?run=1",
            data=beacon_body,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        urllib.request.urlopen(req_beacon, timeout=3).read()

        out_path = os.path.join(out_dir, "run_1.json")
        with open(out_path, "r", encoding="utf-8") as fh:
            res = json.load(fh)
        assert res["cold_launch_to_fcp_ms"] is not None and res["cold_launch_to_fcp_ms"] >= 0.0
        assert res["launch_to_http_ms"] is not None and res["launch_to_http_ms"] >= 0.0
        assert res["page_fcp_ms"] == 142.5
        assert res["fcp_source"] == "first-contentful-paint"
        print(
            f"SELFTEST=OK (cold_launch_to_fcp_ms={res['cold_launch_to_fcp_ms']} "
            f"launch_to_http_ms={res['launch_to_http_ms']} page_fcp_ms={res['page_fcp_ms']})"
        )
    finally:
        httpd.shutdown()
        httpd.server_close()
        thread.join(timeout=2)


def summarize(results_path: str, json_out: str, meta_json: str) -> None:
    with open(results_path, "r", encoding="utf-8") as fh:
        runs = [json.loads(line) for line in fh if line.strip()]
    meta = json.loads(meta_json)

    cold_vals = [float(r["cold_launch_to_fcp_ms"]) for r in runs if r.get("cold_launch_to_fcp_ms") is not None]
    http_vals = [float(r["launch_to_http_ms"]) for r in runs if r.get("launch_to_http_ms") is not None]
    fcp_vals = [float(r["page_fcp_ms"]) for r in runs if r.get("page_fcp_ms") is not None]
    total_vals = [float(r["activity_total_ms"]) for r in runs if r.get("activity_total_ms") is not None]

    cold_stats = stats_triplet(cold_vals)
    http_stats = stats_triplet(http_vals)
    fcp_stats = stats_triplet(fcp_vals)
    total_stats = stats_triplet(total_vals)

    print("=== Summary (ms) ===")
    print(f"ColdLaunchToFCP   : min={cold_stats['min']} median={cold_stats['median']} max={cold_stats['max']}")
    print(f"LaunchToHttpReq   : min={http_stats['min']} median={http_stats['median']} max={http_stats['max']}")
    print(f"PageFCP           : min={fcp_stats['min']} median={fcp_stats['median']} max={fcp_stats['max']}")
    print(f"ActivityTotalTime : min={total_stats['min']} median={total_stats['median']} max={total_stats['max']}")

    if json_out:
        out_dir = os.path.dirname(os.path.abspath(json_out))
        if out_dir:
            os.makedirs(out_dir, exist_ok=True)
        payload = {
            "meta": meta,
            "runs": runs,
            "summary": {
                "cold_launch_to_fcp_ms": cold_stats,
                "launch_to_http_ms": http_stats,
                "page_fcp_ms": fcp_stats,
                "activity_total_ms": total_stats,
            },
        }
        with open(json_out, "w", encoding="utf-8") as fh:
            json.dump(payload, fh, indent=2)
            fh.write("\n")
        print(f"JSON_OUT={json_out}")


def main() -> None:
    cmd = sys.argv[1]
    if cmd == "serve":
        run_server(int(sys.argv[2]), sys.argv[3])
    elif cmd == "selftest":
        run_selftest(sys.argv[2])
    elif cmd == "record":
        run_path = sys.argv[2]
        out_jsonl = sys.argv[3]
        total_ms = int(sys.argv[4]) if sys.argv[4].isdigit() else None
        wait_ms = int(sys.argv[5]) if sys.argv[5].isdigit() else None
        with open(run_path, "r", encoding="utf-8") as fh:
            data = json.load(fh)
        data["activity_total_ms"] = total_ms
        data["activity_wait_ms"] = wait_ms
        with open(out_jsonl, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(data) + "\n")
        print(
            f"Run {data['run']}: ColdLaunchToFCP={data['cold_launch_to_fcp_ms']}ms "
            f"LaunchToHttpReq={data['launch_to_http_ms']}ms "
            f"PageFCP={data['page_fcp_ms']}ms ({data['fcp_source']}) "
            f"ActivityTotalTime={total_ms}ms"
        )
    elif cmd == "summarize":
        summarize(sys.argv[2], sys.argv[3], sys.argv[4])
    else:
        raise SystemExit(f"Unknown helper command: {cmd}")


if __name__ == "__main__":
    main()
PYEOF

if [[ "$DRY_RUN" -eq 1 ]]; then
  echo "PACKAGE=$PACKAGE"
  echo "COMPONENT=$COMPONENT"
  echo "RUNS=$RUNS PORT=$PORT TIMEOUT_S=$TIMEOUT_S COOLDOWN_S=$COOLDOWN_S CLEAN_PRIMARY=$CLEAN_PRIMARY"
  if [[ -n "$JSON_OUT" ]]; then
    echo "JSON_OUT=$JSON_OUT"
  fi
  python3 "$TMP_DIR/cold_link_helper.py" selftest "$TMP_DIR"
  echo "bench-cold-link: dry-run OK"
  exit 0
fi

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

get_prop() {
  adb_cmd shell getprop "$1" | tr -d '\r'
}

model="$(get_prop ro.product.model)"
release="$(get_prop ro.build.version.release)"
sdk="$(get_prop ro.build.version.sdk)"

echo "DEVICE_MODEL=${model:-unknown}"
echo "ANDROID_RELEASE=${release:-unknown}"
echo "ANDROID_SDK=${sdk:-unknown}"
echo "PACKAGE=$PACKAGE"
echo "COMPONENT=$COMPONENT"
echo "RUNS=$RUNS PORT=$PORT TIMEOUT_S=$TIMEOUT_S COOLDOWN_S=$COOLDOWN_S CLEAN_PRIMARY=$CLEAN_PRIMARY"

python3 "$TMP_DIR/cold_link_helper.py" serve "$PORT" "$TMP_DIR" &
SERVER_PID="$!"
server_ready=0
for _ in $(seq 1 30); do
  if python3 -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:${PORT}/healthz', timeout=1).read()" >/dev/null 2>&1; then
    server_ready=1
    break
  fi
  sleep 0.1
done
if [[ "$server_ready" -ne 1 ]]; then
  echo "FAIL: local HTTP server did not become ready on port $PORT." >&2
  exit 1
fi

adb_cmd reverse "tcp:$PORT" "tcp:$PORT" >/dev/null
REVERSE_ACTIVE=1

adb_cmd shell input keyevent KEYCODE_WAKEUP >/dev/null
adb_cmd shell wm dismiss-keyguard >/dev/null

if [[ "$CLEAN_PRIMARY" -eq 1 ]]; then
  adb_cmd shell pm clear "$PACKAGE" >/dev/null
fi

results_jsonl="$TMP_DIR/results.jsonl"
: > "$results_jsonl"

for ((i = 1; i <= RUNS; i++)); do
  adb_cmd shell am force-stop "$PACKAGE"
  if (( COOLDOWN_S > 0 )); then
    sleep "$COOLDOWN_S"
  fi
  python3 -c "import urllib.request; r = urllib.request.Request('http://127.0.0.1:${PORT}/start-run?run=${i}', data=b'', method='POST'); urllib.request.urlopen(r, timeout=3).read()" >/dev/null

  url="http://127.0.0.1:${PORT}/cold-link?run=${i}"
  am_out="$(adb_cmd shell am start -W -a android.intent.action.VIEW -d "$url" -n "$COMPONENT" | tr -d '\r')"
  total_ms="$(printf '%s\n' "$am_out" | awk '/^TotalTime:/ {print $2; exit}')"
  wait_ms="$(printf '%s\n' "$am_out" | awk '/^WaitTime:/ {print $2; exit}')"

  run_json="$TMP_DIR/run_${i}.json"
  deadline=$(( $(date +%s) + TIMEOUT_S ))
  while [[ ! -f "$run_json" ]]; do
    if (( $(date +%s) >= deadline )); then
      echo "FAIL: timed out after ${TIMEOUT_S}s waiting for FCP beacon on run $i." >&2
      exit 1
    fi
    sleep 0.1
  done

  python3 "$TMP_DIR/cold_link_helper.py" record "$run_json" "$results_jsonl" "${total_ms:-}" "${wait_ms:-}"
done

meta_json="$(python3 -c "import json; print(json.dumps({'device_model': '''${model:-unknown}''', 'android_release': '''${release:-unknown}''', 'android_sdk': '''${sdk:-unknown}''', 'package': '''$PACKAGE''', 'runs': $RUNS, 'port': $PORT, 'clean_primary': $CLEAN_PRIMARY}))")"
python3 "$TMP_DIR/cold_link_helper.py" summarize "$results_jsonl" "$JSON_OUT" "$meta_json"
echo "bench-cold-link: PASS ($RUNS runs)"
