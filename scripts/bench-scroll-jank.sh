#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

MOZBUILD_STATE_PATH="${MOZBUILD_STATE_PATH:-$HOME/.mozbuild}"
ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$MOZBUILD_STATE_PATH/android-sdk-linux}}"

RUNS=3
SWIPES=12
SWIPE_MS=180
SETTLE_MS=450
PORT=8765
LOAD_WAIT=4
PACKAGE="io.github.word_sys.corsac"
COMPONENT="io.github.word_sys.corsac/.ui.BrowserActivity"
SERIAL=""
JSON_OUT=""
DRY_RUN=0

usage() {
  cat >&2 <<'EOF'
Usage: scripts/bench-scroll-jank.sh [options]
Options:
  --runs <N>            Number of benchmark runs (default: 3)
  --swipes <N>          Number of alternating scroll swipes per run (default: 12)
  --swipe-ms <ms>       Touch swipe duration in milliseconds (default: 180)
  --settle-ms <ms>      Settle delay between swipes in milliseconds (default: 450)
  --port <port>         Local HTTP server port forwarded via adb reverse (default: 8765)
  --load-wait <seconds> Seconds to wait after launching page before swiping (default: 4)
  --package <pkg>       Application package name (default: io.github.word_sys.corsac)
  --activity <comp>     Launch component (default: io.github.word_sys.corsac/.ui.BrowserActivity)
  -s, --serial <id>     ADB device serial (required if multiple devices are connected)
  --json-out <path>     Write structured JSON results to <path>
  --dry-run             Validate config and run parser/page self-tests without ADB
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
    --swipes)
      [[ "$#" -ge 2 ]] || usage
      SWIPES="$2"
      shift 2
      ;;
    --swipe-ms)
      [[ "$#" -ge 2 ]] || usage
      SWIPE_MS="$2"
      shift 2
      ;;
    --settle-ms)
      [[ "$#" -ge 2 ]] || usage
      SETTLE_MS="$2"
      shift 2
      ;;
    --port)
      [[ "$#" -ge 2 ]] || usage
      PORT="$2"
      shift 2
      ;;
    --load-wait)
      [[ "$#" -ge 2 ]] || usage
      LOAD_WAIT="$2"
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
if ! [[ "$SWIPES" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --swipes must be a positive integer, got '$SWIPES'." >&2
  exit 2
fi
if ! [[ "$SWIPE_MS" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --swipe-ms must be a positive integer, got '$SWIPE_MS'." >&2
  exit 2
fi
if ! [[ "$SETTLE_MS" =~ ^[0-9]+$ ]]; then
  echo "FAIL: --settle-ms must be a non-negative integer, got '$SETTLE_MS'." >&2
  exit 2
fi
if ! [[ "$PORT" =~ ^[1-9][0-9]*$ ]] || (( PORT < 1024 || PORT > 65535 )); then
  echo "FAIL: --port must be between 1024 and 65535, got '$PORT'." >&2
  exit 2
fi
if ! [[ "$LOAD_WAIT" =~ ^[1-9][0-9]*$ ]]; then
  echo "FAIL: --load-wait must be a positive integer, got '$LOAD_WAIT'." >&2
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

TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/corsac-scroll-jank.XXXXXX")"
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

cat > "$TMP_DIR/scroll_helper.py" <<'PYEOF'
import http.server
import json
import math
import os
import re
import socketserver
import sys
import urllib.parse


def build_scroll_html(card_count: int = 120) -> str:
    cards = []
    for i in range(1, card_count + 1):
        accent = ["#2563eb", "#0f766e", "#7c3aed", "#b45309"][i % 4]
        tag = ["Layout", "Raster", "Compositor", "Typography"][i % 4]
        cards.append(
            f'<article class="card">'
            f'<div class="card-head">'
            f'<svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">'
            f'<rect x="2" y="2" width="16" height="16" fill="{accent}"/>'
            f'<path d="M6 10h8M10 6v8" stroke="#ffffff" stroke-width="2"/>'
            f'</svg>'
            f'<span class="tag" style="color:{accent}">{tag}</span>'
            f'<span class="idx">#{i:03d}</span>'
            f'</div>'
            f'<h2>Card Headline {i}: Scroll &amp; Composite Workload</h2>'
            f'<p>Self-contained feed item designed to exercise APZ scrolling, text rasterization, '
            f'sticky headers, inline SVG icons, and CSS grid/flex layout without network jitter.</p>'
            f'<div class="meta-grid">'
            f'<div><strong>Batch</strong><span>{((i - 1) // 10) + 1}</span></div>'
            f'<div><strong>Columns</strong><span>2-up</span></div>'
            f'<div><strong>Target</strong><span>60+ fps</span></div>'
            f'</div>'
            f'</article>'
        )
    cards_html = "\n".join(cards)
    return f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Corsac Scroll Benchmark</title>
<style>
  :root {{
    --bg: #f4f6f8;
    --surface: #ffffff;
    --border: #d0d7de;
    --text: #111827;
    --muted: #4b5563;
  }}
  * {{ box-sizing: border-box; }}
  body {{
    margin: 0;
    font-family: sans-serif;
    background: var(--bg);
    color: var(--text);
    line-height: 1.45;
  }}
  header {{
    position: sticky;
    top: 0;
    z-index: 10;
    background: #111827;
    color: #ffffff;
    padding: 12px 16px;
    border-bottom: 1px solid #374151;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }}
  header h1 {{
    margin: 0;
    font-size: 16px;
    font-weight: 700;
  }}
  main {{
    padding: 12px;
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(280px, 1fr));
    gap: 12px;
  }}
  .card {{
    background: var(--surface);
    border: 1px solid var(--border);
    padding: 14px;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }}
  .card-head {{
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    font-weight: 700;
    text-transform: uppercase;
  }}
  .card-head .idx {{
    margin-left: auto;
    color: var(--muted);
  }}
  .card h2 {{
    margin: 0;
    font-size: 16px;
  }}
  .card p {{
    margin: 0;
    font-size: 14px;
    color: var(--muted);
  }}
  .meta-grid {{
    display: grid;
    grid-template-columns: repeat(3, 1fr);
    gap: 6px;
    padding-top: 8px;
    border-top: 1px solid var(--border);
    font-size: 12px;
  }}
  .meta-grid div {{
    display: flex;
    flex-direction: column;
  }}
</style>
</head>
<body>
<header>
  <h1>Corsac Scroll Benchmark</h1>
  <span>{card_count} cards</span>
</header>
<main>
{cards_html}
</main>
</body>
</html>
"""


def percentile_nearest(values: list[float], pct: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    rank = max(1, math.ceil((pct / 100.0) * len(ordered)))
    return ordered[rank - 1]


def parse_profiledata_frames(text: str) -> list[float]:
    lines = text.splitlines()
    in_section = False
    header = None
    flags_idx = -1
    intended_idx = -1
    completed_idx = -1
    durations_ms: list[float] = []

    for raw in lines:
        line = raw.strip()
        if line == "---PROFILEDATA---":
            if in_section:
                in_section = False
                header = None
            else:
                in_section = True
                header = None
            continue
        if not in_section or not line:
            continue
        parts = [p.strip() for p in line.split(",")]
        if header is None:
            header = parts
            if "Flags" in header and "IntendedVsync" in header and "FrameCompleted" in header:
                flags_idx = header.index("Flags")
                intended_idx = header.index("IntendedVsync")
                completed_idx = header.index("FrameCompleted")
            else:
                flags_idx = -1
            continue
        if flags_idx < 0 or len(parts) <= max(flags_idx, intended_idx, completed_idx):
            continue
        try:
            flags = int(parts[flags_idx])
            intended = int(parts[intended_idx])
            completed = int(parts[completed_idx])
        except ValueError:
            continue
        if flags != 0 or intended <= 0 or completed < intended:
            continue
        durations_ms.append((completed - intended) / 1_000_000.0)
    return durations_ms


def parse_framestats(text: str, frame_budget_ms: float = 16.67) -> dict:
    total_m = re.search(r"Total frames rendered:\s*(\d+)", text)
    janky_m = re.search(r"Janky frames:\s*(\d+)\s*\(([\d.]+)%\)", text)
    p50_m = re.search(r"50th percentile:\s*(\d+)ms", text)
    p90_m = re.search(r"90th percentile:\s*(\d+)ms", text)
    p95_m = re.search(r"95th percentile:\s*(\d+)ms", text)
    p99_m = re.search(r"99th percentile:\s*(\d+)ms", text)

    if total_m and janky_m and p50_m and p90_m and p95_m and p99_m:
        return {
            "source": "summary",
            "frames": int(total_m.group(1)),
            "janky": int(janky_m.group(1)),
            "jank_pct": round(float(janky_m.group(2)), 2),
            "p50_ms": float(p50_m.group(1)),
            "p90_ms": float(p90_m.group(1)),
            "p95_ms": float(p95_m.group(1)),
            "p99_ms": float(p99_m.group(1)),
        }

    durations = parse_profiledata_frames(text)
    if durations:
        janky = sum(1 for d in durations if d > frame_budget_ms)
        frames = len(durations)
        return {
            "source": "profiledata",
            "frames": frames,
            "janky": janky,
            "jank_pct": round((janky * 100.0) / frames, 2),
            "p50_ms": round(percentile_nearest(durations, 50.0), 2),
            "p90_ms": round(percentile_nearest(durations, 90.0), 2),
            "p95_ms": round(percentile_nearest(durations, 95.0), 2),
            "p99_ms": round(percentile_nearest(durations, 99.0), 2),
        }

    return {
        "source": "empty",
        "frames": 0,
        "janky": 0,
        "jank_pct": 0.0,
        "p50_ms": 0.0,
        "p90_ms": 0.0,
        "p95_ms": 0.0,
        "p99_ms": 0.0,
    }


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


def run_server(port: int) -> None:
    page_bytes = build_scroll_html(120).encode("utf-8")

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            parsed = urllib.parse.urlparse(self.path)
            if parsed.path == "/healthz":
                body = b"ok\n"
                self.send_response(200)
                self.send_header("Content-Type", "text/plain; charset=utf-8")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
                return
            if parsed.path == "/scroll-bench.html":
                self.send_response(200)
                self.send_header("Content-Type", "text/html; charset=utf-8")
                self.send_header("Cache-Control", "no-store")
                self.send_header("Content-Length", str(len(page_bytes)))
                self.end_headers()
                self.wfile.write(page_bytes)
                return
            self.send_response(404)
            self.end_headers()

        def log_message(self, format: str, *args) -> None:
            return

    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.TCPServer(("127.0.0.1", port), Handler) as httpd:
        httpd.serve_forever()


def run_selftest() -> None:
    html = build_scroll_html(120)
    assert html.count('class="card"') == 120, "expected 120 cards in scroll HTML"
    assert "position: sticky" in html, "expected sticky header"
    assert "<svg" in html, "expected inline SVG icon"
    assert "http://" not in html and "https://" not in html, "expected zero external URLs"

    sample_summary = """
Total frames rendered: 120
Janky frames: 12 (10.00%)
50th percentile: 9ms
90th percentile: 15ms
95th percentile: 19ms
99th percentile: 28ms
"""
    parsed_summary = parse_framestats(sample_summary)
    assert parsed_summary["source"] == "summary"
    assert parsed_summary["frames"] == 120
    assert parsed_summary["janky"] == 12
    assert parsed_summary["jank_pct"] == 10.0
    assert parsed_summary["p50_ms"] == 9.0
    assert parsed_summary["p99_ms"] == 28.0

    sample_csv = """
---PROFILEDATA---
Flags,IntendedVsync,Vsync,OldestInputEvent,NewestInputEvent,HandleInputStart,AnimationStart,PerformTraversalsStart,DrawStart,SyncQueued,SyncStart,IssueDrawCommandsStart,SwapBuffers,FrameCompleted
0,1000000000,1000000000,0,0,0,0,0,0,0,0,0,0,1008000000
0,1016666666,1016666666,0,0,0,0,0,0,0,0,0,0,1029666666
0,1033333332,1033333332,0,0,0,0,0,0,0,0,0,0,1055333332
1,1049999998,1049999998,0,0,0,0,0,0,0,0,0,0,1099999998
---PROFILEDATA---
"""
    parsed_csv = parse_framestats(sample_csv)
    assert parsed_csv["source"] == "profiledata"
    assert parsed_csv["frames"] == 3
    assert parsed_csv["janky"] == 1
    assert parsed_csv["jank_pct"] == 33.33
    assert parsed_csv["p50_ms"] == 13.0
    assert parsed_csv["p99_ms"] == 22.0
    print("SELFTEST=OK (html=120 cards, summary_parser=OK, profiledata_parser=OK)")


def summarize(results_path: str, json_out: str, meta_json: str) -> None:
    with open(results_path, "r", encoding="utf-8") as fh:
        runs = [json.loads(line) for line in fh if line.strip()]
    meta = json.loads(meta_json)
    jank_stats = stats_triplet([float(r["jank_pct"]) for r in runs])
    p50_stats = stats_triplet([float(r["p50_ms"]) for r in runs])
    p90_stats = stats_triplet([float(r["p90_ms"]) for r in runs])
    p95_stats = stats_triplet([float(r["p95_ms"]) for r in runs])
    p99_stats = stats_triplet([float(r["p99_ms"]) for r in runs])

    print("=== Summary ===")
    print(f"Janky (%) : min={jank_stats['min']} median={jank_stats['median']} max={jank_stats['max']}")
    print(f"p50  (ms) : min={p50_stats['min']} median={p50_stats['median']} max={p50_stats['max']}")
    print(f"p90  (ms) : min={p90_stats['min']} median={p90_stats['median']} max={p90_stats['max']}")
    print(f"p95  (ms) : min={p95_stats['min']} median={p95_stats['median']} max={p95_stats['max']}")
    print(f"p99  (ms) : min={p99_stats['min']} median={p99_stats['median']} max={p99_stats['max']}")

    if json_out:
        out_dir = os.path.dirname(os.path.abspath(json_out))
        if out_dir:
            os.makedirs(out_dir, exist_ok=True)
        payload = {
            "meta": meta,
            "runs": runs,
            "summary": {
                "jank_pct": jank_stats,
                "p50_ms": p50_stats,
                "p90_ms": p90_stats,
                "p95_ms": p95_stats,
                "p99_ms": p99_stats,
            },
        }
        with open(json_out, "w", encoding="utf-8") as fh:
            json.dump(payload, fh, indent=2)
            fh.write("\n")
        print(f"JSON_OUT={json_out}")


def main() -> None:
    cmd = sys.argv[1]
    if cmd == "serve":
        run_server(int(sys.argv[2]))
    elif cmd == "selftest":
        run_selftest()
    elif cmd == "parse":
        run_idx = int(sys.argv[2])
        raw_path = sys.argv[3]
        out_jsonl = sys.argv[4]
        with open(raw_path, "r", encoding="utf-8", errors="replace") as fh:
            data = parse_framestats(fh.read())
        data["run"] = run_idx
        with open(out_jsonl, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(data) + "\n")
        print(
            f"Run {run_idx}: source={data['source']} frames={data['frames']} "
            f"janky={data['janky']} ({data['jank_pct']}%) "
            f"p50={data['p50_ms']}ms p90={data['p90_ms']}ms "
            f"p95={data['p95_ms']}ms p99={data['p99_ms']}ms"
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
  echo "RUNS=$RUNS SWIPES=$SWIPES SWIPE_MS=$SWIPE_MS SETTLE_MS=$SETTLE_MS"
  echo "PORT=$PORT LOAD_WAIT=${LOAD_WAIT}s"
  if [[ -n "$JSON_OUT" ]]; then
    echo "JSON_OUT=$JSON_OUT"
  fi
  python3 "$TMP_DIR/scroll_helper.py" selftest
  echo "bench-scroll-jank: dry-run OK"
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
echo "RUNS=$RUNS SWIPES=$SWIPES SWIPE_MS=$SWIPE_MS SETTLE_MS=$SETTLE_MS PORT=$PORT LOAD_WAIT=${LOAD_WAIT}s"

wm_out="$(adb_cmd shell wm size | tr -d '\r')"
screen_wh="$(printf '%s\n' "$wm_out" | awk '/Override size:/ {print $3; found=1; exit} /Physical size:/ {phys=$3} END {if (!found && phys!="") print phys}')"
if [[ "$screen_wh" =~ ^([0-9]+)x([0-9]+)$ ]]; then
  screen_w="${BASH_REMATCH[1]}"
  screen_h="${BASH_REMATCH[2]}"
else
  screen_w=1080
  screen_h=1920
fi
swipe_x=$(( screen_w / 2 ))
y_bottom=$(( screen_h * 75 / 100 ))
y_top=$(( screen_h * 25 / 100 ))
echo "SCREEN=${screen_w}x${screen_h} swipe_x=$swipe_x y_bottom=$y_bottom y_top=$y_top"

python3 "$TMP_DIR/scroll_helper.py" serve "$PORT" &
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

results_jsonl="$TMP_DIR/results.jsonl"
: > "$results_jsonl"
settle_sec="$(python3 -c "print(f'{${SETTLE_MS}/1000.0:.3f}')")"

for ((i = 1; i <= RUNS; i++)); do
  url="http://127.0.0.1:${PORT}/scroll-bench.html?run=${i}"
  adb_cmd shell am start -W -a android.intent.action.VIEW -d "$url" -n "$COMPONENT" >/dev/null
  sleep "$LOAD_WAIT"
  adb_cmd shell dumpsys gfxinfo "$PACKAGE" reset >/dev/null

  for ((s = 1; s <= SWIPES; s++)); do
    if (( s % 2 == 1 )); then
      adb_cmd shell input swipe "$swipe_x" "$y_bottom" "$swipe_x" "$y_top" "$SWIPE_MS"
    else
      adb_cmd shell input swipe "$swipe_x" "$y_top" "$swipe_x" "$y_bottom" "$SWIPE_MS"
    fi
    sleep "$settle_sec"
  done

  raw_file="$TMP_DIR/gfxinfo_${i}.txt"
  adb_cmd shell dumpsys gfxinfo "$PACKAGE" framestats | tr -d '\r' > "$raw_file"
  python3 "$TMP_DIR/scroll_helper.py" parse "$i" "$raw_file" "$results_jsonl"
done

meta_json="$(python3 -c "import json; print(json.dumps({'device_model': '''${model:-unknown}''', 'android_release': '''${release:-unknown}''', 'android_sdk': '''${sdk:-unknown}''', 'package': '''$PACKAGE''', 'runs': $RUNS, 'swipes': $SWIPES, 'swipe_ms': $SWIPE_MS, 'settle_ms': $SETTLE_MS}))")"
python3 "$TMP_DIR/scroll_helper.py" summarize "$results_jsonl" "$JSON_OUT" "$meta_json"
echo "bench-scroll-jank: PASS ($RUNS runs)"
