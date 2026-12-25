#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

upload_abi="${TARGET_ABI:-armeabi-v7a}"
engine_tag="engine-${ESR_BRANCH}-${ESR_COMMIT:0:12}"
aar_path=""
skip_audit=0
dry_run=0

usage() {
  cat <<EOF
Usage: $0 [--abi=armeabi-v7a|arm64-v8a] [--tag <engine-tag>] [--aar <path>] [--skip-audit] [--dry-run]

Audit and upload a locally compiled prebuilt GeckoView AAR as a dedicated
GitHub pre-release asset (so CI never compiles GeckoView from scratch), then
print the exact ENGINE_RELEASE_TAG and GECKOVIEW_AAR_SHA256* pin for upstream.env.

Options:
  --abi=ABI           Target ABI: armeabi-v7a or arm64-v8a (default: $upload_abi)
  --tag <engine-tag>  Pre-release tag (default: $engine_tag)
  --aar <path>        Path to AAR file (default: app/libs/<aar-for-abi>)
  --skip-audit        Skip running engine audit scripts before upload
  --dry-run           Print command, size, SHA-256, and upstream.env pin snippet without uploading
  -h, --help          Show this help message
EOF
}

while [[ "$#" -gt 0 ]]; do
  case "$1" in
    -h|--help)
      usage
      exit 0
      ;;
    --abi=armeabi-v7a|--abi=arm64-v8a)
      upload_abi="${1#--abi=}"
      shift
      ;;
    --tag)
      if [[ "$#" -lt 2 || -z "$2" ]]; then
        echo "Missing value for --tag" >&2
        exit 2
      fi
      engine_tag="$2"
      shift 2
      ;;
    --tag=*)
      engine_tag="${1#--tag=}"
      if [[ -z "$engine_tag" ]]; then
        echo "Empty value for --tag" >&2
        exit 2
      fi
      shift
      ;;
    --aar)
      if [[ "$#" -lt 2 || -z "$2" ]]; then
        echo "Missing value for --aar" >&2
        exit 2
      fi
      aar_path="$2"
      shift 2
      ;;
    --aar=*)
      aar_path="${1#--aar=}"
      if [[ -z "$aar_path" ]]; then
        echo "Empty value for --aar" >&2
        exit 2
      fi
      shift
      ;;
    --skip-audit)
      skip_audit=1
      shift
      ;;
    --dry-run)
      dry_run=1
      shift
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

if [[ -z "$aar_path" ]]; then
  if [[ "$upload_abi" == "arm64-v8a" ]]; then
    aar_path="app/libs/${GECKOVIEW_AAR_NAME_ARM64:-geckoview-corsac-arm64.aar}"
  else
    aar_path="app/libs/${GECKOVIEW_AAR_NAME}"
  fi
fi

if [[ "$upload_abi" == "arm64-v8a" ]]; then
  sha_env_key="GECKOVIEW_AAR_SHA256_ARM64"
else
  sha_env_key="GECKOVIEW_AAR_SHA256"
fi

if [[ ! -f "$aar_path" ]]; then
  echo "ERROR: GeckoView AAR not found: $aar_path" >&2
  exit 1
fi

aar_size="$(wc -c < "$aar_path" | tr -d ' ')"
aar_sha="$(sha256sum "$aar_path" | awk '{print $1}')"

if [[ "$skip_audit" -eq 0 ]]; then
  if [[ "$dry_run" -eq 1 ]]; then
    ./scripts/audit-aar.sh --abi="$upload_abi" "$aar_path"
  else
    ./scripts/audit-aar.sh --abi="$upload_abi" "$aar_path"
    ./scripts/audit-symbols.sh --abi="$upload_abi" "$aar_path"
    ./scripts/audit-dex-api23.sh "$aar_path"
  fi
fi

release_notes="$(cat <<EOF
Prebuilt API-23-patched GeckoView engine artifacts (\`armeabi-v7a\` / \`arm64-v8a\`) for Corsac CI release builds.

- **Upstream base:** \`${ESR_TAG}\` (\`${ESR_COMMIT}\`)
- **Latest uploaded ABI:** \`${upload_abi}\` — \`$(basename "$aar_path")\` (\`${aar_size}\` bytes)
- **SHA-256 (\`${upload_abi}\`):** \`${aar_sha}\`
- **Toolchains:** NDK \`${ANDROID_NDK_VERSION}\`, Rust \`${RUST_VERSION}\`, JDK \`${JDK_MAJOR}\`
EOF
)"

gh_cmd=(
  gh release create "$engine_tag" "$aar_path"
  --prerelease
  --title "Corsac Engine $engine_tag ($ESR_TAG)"
  --notes "$release_notes"
)

if [[ "$dry_run" -eq 1 ]]; then
  echo "=== Engine AAR ($upload_abi) ==="
  echo "  path:   $aar_path"
  echo "  size:   $aar_size bytes"
  echo "  sha256: $aar_sha"
  echo ""
  echo "=== Command ==="
  printf '%q ' "${gh_cmd[@]}"
  echo ""
  echo ""
  echo "=== Pin these values in upstream.env ==="
  echo "ENGINE_RELEASE_TAG=$engine_tag"
  echo "${sha_env_key}=$aar_sha"
  echo ""
  echo "upload-engine-aar: dry-run OK (no remote changes made)"
  exit 0
fi

if ! command -v gh >/dev/null 2>&1; then
  echo "ERROR: GitHub CLI (gh) is required but not installed." >&2
  exit 1
fi

if ! gh auth status >/dev/null 2>&1; then
  echo "ERROR: gh is not authenticated; run 'gh auth login' first." >&2
  exit 1
fi

resolve_repo_slug() {
  local remote_url
  remote_url="$(git -C "$REPO_ROOT" remote get-url origin 2>/dev/null || true)"
  remote_url="${remote_url%.git}"
  if [[ "$remote_url" =~ ^https?://[^/]+/([^/]+/[^/]+)$ ]]; then
    printf '%s\n' "${BASH_REMATCH[1]}"
  elif [[ "$remote_url" =~ ^git@[^:]+:([^/]+/[^/]+)$ ]]; then
    printf '%s\n' "${BASH_REMATCH[1]}"
  elif [[ "$remote_url" =~ ^ssh://[^/]+/([^/]+/[^/]+)$ ]]; then
    printf '%s\n' "${BASH_REMATCH[1]}"
  fi
}

lookup_release_id() {
  local slug="$1"
  local target_tag="$2"
  gh api "repos/${slug}/releases?per_page=100" | python3 -c '
import json, sys
tag = sys.argv[1]
for rel in json.load(sys.stdin):
    if rel.get("tag_name") == tag:
        print(rel["id"])
        break
' "$target_tag"
}

repo_slug="$(resolve_repo_slug)"
if [[ -z "$repo_slug" ]]; then
  echo "ERROR: Could not determine GitHub owner/repo slug from git remote 'origin'." >&2
  exit 1
fi

release_id="$(lookup_release_id "$repo_slug" "$engine_tag")"
if [[ -n "$release_id" ]]; then
  gh release upload "$engine_tag" "$aar_path" --clobber
  gh api -X PATCH "repos/${repo_slug}/releases/${release_id}" \
    -f name="Corsac Engine $engine_tag ($ESR_TAG)" \
    -f body="$release_notes" \
    -F prerelease=true >/dev/null
  echo "upload-engine-aar: updated pre-release $engine_tag ($upload_abi)"
else
  "${gh_cmd[@]}"
  echo "upload-engine-aar: created pre-release $engine_tag ($upload_abi)"
fi

echo ""
echo "=== Pin these values in upstream.env ==="
echo "ENGINE_RELEASE_TAG=$engine_tag"
echo "${sha_env_key}=$aar_sha"
