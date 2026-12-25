#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

usage() {
  cat <<EOF
Usage: $0 --tag <vX.Y.Z> [options]

Build (optional), verify dist/ artifacts, extract CHANGELOG.md release notes,
and create or update a GitHub Release via gh CLI (draft by default).

Options:
  --tag <vX.Y.Z>         Release tag to create/update (required)
  --skip-build           Reuse existing verified dist/ artifacts
  --draft                Create/update as a draft release (default)
  --publish              Publish live immediately (mutually exclusive with --draft)
  --prerelease           Mark release as a pre-release
  --allow-unsigned       Allow uploading an unsigned APK
  --use-generated-notes  Fall back to gh --generate-notes if CHANGELOG.md section is missing
  --dry-run              Print command, assets, and notes preview without building or uploading
  -h, --help             Show this help message
EOF
}

tag=""
skip_build=0
is_draft=1
draft_flag_seen=0
publish_flag_seen=0
is_prerelease=0
allow_unsigned=0
use_generated_notes=0
dry_run=0

while [[ "$#" -gt 0 ]]; do
  case "$1" in
    -h|--help)
      usage
      exit 0
      ;;
    --tag)
      if [[ "$#" -lt 2 || -z "$2" ]]; then
        echo "Missing value for --tag" >&2
        exit 2
      fi
      tag="$2"
      shift 2
      ;;
    --tag=*)
      tag="${1#--tag=}"
      if [[ -z "$tag" ]]; then
        echo "Empty value for --tag" >&2
        exit 2
      fi
      shift
      ;;
    --skip-build)
      skip_build=1
      shift
      ;;
    --draft)
      draft_flag_seen=1
      is_draft=1
      shift
      ;;
    --publish)
      publish_flag_seen=1
      is_draft=0
      shift
      ;;
    --prerelease)
      is_prerelease=1
      shift
      ;;
    --allow-unsigned)
      allow_unsigned=1
      shift
      ;;
    --use-generated-notes)
      use_generated_notes=1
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

if [[ -z "$tag" ]]; then
  echo "ERROR: --tag <vX.Y.Z> is required." >&2
  usage >&2
  exit 2
fi

if [[ "$draft_flag_seen" -eq 1 && "$publish_flag_seen" -eq 1 ]]; then
  echo "ERROR: --draft and --publish are mutually exclusive." >&2
  exit 2
fi

if ! command -v gh >/dev/null 2>&1; then
  echo "ERROR: GitHub CLI (gh) is required but not installed." >&2
  exit 1
fi

set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

TARGET_ABI="${TARGET_ABI:-armeabi-v7a}"
DIST_DIR="$REPO_ROOT/dist"

# Pre-flight auth & clean-tree checks.
if [[ "$dry_run" -eq 1 ]]; then
  if ! gh auth status >/dev/null 2>&1; then
    echo "WARN [dry-run]: gh is not authenticated (run 'gh auth login' before real publish)."
  fi
  if [[ -n "$(git status --porcelain)" ]]; then
    echo "WARN [dry-run]: working tree is not clean (real publish requires a clean tree)."
  fi
else
  if ! gh auth status >/dev/null 2>&1; then
    echo "ERROR: gh is not authenticated; run 'gh auth login' first." >&2
    exit 1
  fi
  if [[ -n "$(git status --porcelain)" ]]; then
    echo "ERROR: Working tree has uncommitted or untracked files; commit or clean before releasing." >&2
    exit 1
  fi
fi

# Stage 1: Build release artifacts unless --skip-build.
if [[ "$skip_build" -eq 0 ]]; then
  if [[ "$dry_run" -eq 1 ]]; then
    echo "[dry-run] Would run: ./scripts/build-release.sh"
  else
    ./scripts/build-release.sh
  fi
fi

# Stage 2: Dynamically locate & verify dist/ per-ABI artifacts.
declare -a supported_abis=("armeabi-v7a" "arm64-v8a")
apk_paths=()
apk_rels=()
if [[ -d "$DIST_DIR" ]]; then
  for abi in "${supported_abis[@]}"; do
    mapfile -t abi_apks < <(find "$DIST_DIR" -maxdepth 1 -type f -name "corsac-*-${abi}-release.apk" | sort)
    if [[ "${#abi_apks[@]}" -gt 1 ]]; then
      echo "ERROR: Multiple release APKs found for ABI '${abi}' in dist/; remove stale files first:" >&2
      printf '  %s\n' "${abi_apks[@]}" >&2
      exit 1
    fi
    if [[ "${#abi_apks[@]}" -eq 1 ]]; then
      apk_paths+=("${abi_apks[0]}")
      apk_rels+=("dist/$(basename "${abi_apks[0]}")")
    fi
  done
fi

if [[ "${#apk_paths[@]}" -eq 0 ]]; then
  if [[ "$dry_run" -eq 1 && "$skip_build" -eq 0 ]]; then
    gradle_file="$REPO_ROOT/app/build.gradle.kts"
    version_name="$(sed -nE 's/^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"([^"]+)"[[:space:]]*$/\1/p' "$gradle_file" | head -n 1)"
    if [[ -z "$version_name" ]]; then
      echo "ERROR: Could not determine versionName from $gradle_file." >&2
      exit 1
    fi
    apk_rels+=("dist/corsac-${version_name}-${TARGET_ABI}-release.apk")
    echo "[dry-run] Staged APK not yet built; would stage ${apk_rels[0]}"
  else
    echo "ERROR: No release APK matching dist/corsac-*-<abi>-release.apk found." >&2
    exit 1
  fi
fi

if [[ "${#apk_paths[@]}" -gt 0 ]]; then
  if [[ ! -f "$DIST_DIR/SHA256SUMS" ]]; then
    echo "ERROR: Missing dist/SHA256SUMS." >&2
    exit 1
  fi
  (cd "$DIST_DIR" && sha256sum -c SHA256SUMS)

  if [[ ! -s "$DIST_DIR/MPL-2.0-SOURCE-OFFER.txt" ]]; then
    echo "ERROR: Missing or empty dist/MPL-2.0-SOURCE-OFFER.txt." >&2
    exit 1
  fi

  for idx in "${!apk_paths[@]}"; do
    is_signed=0
    if unzip -Z1 "${apk_paths[$idx]}" | grep -qE '^META-INF/.*\.(RSA|DSA|EC|SF)$'; then
      is_signed=1
    fi
    if [[ "$is_signed" -eq 0 && "$allow_unsigned" -eq 0 ]]; then
      echo "ERROR: Refusing to upload unsigned APK (${apk_rels[$idx]}); sign the release or pass --allow-unsigned." >&2
      exit 1
    fi
  done
fi

# Stage 3: Extract release notes.
notes_file="$(mktemp "${TMPDIR:-/tmp}/corsac-release-notes.XXXXXX.md")"
cleanup() {
  rm -f "$notes_file"
}
trap cleanup EXIT

use_gh_generated_notes=0
notes_footer() {
  cat <<EOF

---

### Verification & Source Availability (\`MPL-2.0\`)
- Verify downloads: \`sha256sum -c SHA256SUMS\`
- Corresponding source code, patch series, \`mozconfig\`, and pinned toolchain hashes are recorded in the attached \`MPL-2.0-SOURCE-OFFER.txt\` (\`MPL-2.0\`).
EOF
}

if [[ "$use_generated_notes" -eq 0 ]]; then
  "$REPO_ROOT/scripts/extract-changelog.sh" "$tag" > "$notes_file"
  notes_footer >> "$notes_file"
else
  if "$REPO_ROOT/scripts/extract-changelog.sh" "$tag" > "$notes_file" 2>/dev/null; then
    notes_footer >> "$notes_file"
  else
    use_gh_generated_notes=1
    notes_footer > "$notes_file"
  fi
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

lookup_release_by_tag() {
  local slug="$1"
  local target_tag="$2"
  gh api "repos/${slug}/releases?per_page=100" | python3 -c '
import json, sys
tag = sys.argv[1]
for rel in json.load(sys.stdin):
    if rel.get("tag_name") == tag:
        print(rel["id"], str(bool(rel.get("draft"))).lower())
        break
' "$target_tag"
}

# Stage 4: Build gh release command.
assets=("${apk_rels[@]}" "dist/SHA256SUMS" "dist/MPL-2.0-SOURCE-OFFER.txt")
gh_supports_verify_tag=0
if gh release create --help 2>/dev/null | grep -q -- '--verify-tag'; then
  gh_supports_verify_tag=1
fi

gh_cmd=(
  gh release create "$tag"
  "${assets[@]}"
  --title "Corsac $tag"
)

if [[ "$gh_supports_verify_tag" -eq 1 ]]; then
  gh_cmd+=(--verify-tag)
fi

if [[ "$use_gh_generated_notes" -eq 1 ]]; then
  gh_cmd+=(--generate-notes --notes-file "$notes_file")
else
  gh_cmd+=(--notes-file "$notes_file")
fi

if [[ "$is_draft" -eq 1 ]]; then
  gh_cmd+=(--draft)
fi
if [[ "$is_prerelease" -eq 1 ]]; then
  gh_cmd+=(--prerelease)
fi

if [[ "$dry_run" -eq 1 ]]; then
  if [[ "$gh_supports_verify_tag" -eq 0 ]]; then
    echo "INFO [dry-run]: local gh lacks --verify-tag; real publish will verify remote tag via git ls-remote."
  fi
  echo ""
  echo "=== Assets ==="
  printf '  - %s\n' "${assets[@]}"
  echo ""
  echo "=== Command ==="
  printf '%q ' "${gh_cmd[@]}"
  echo ""
  echo ""
  echo "=== Release Notes Preview ==="
  cat "$notes_file"
  echo ""
  echo "publish-release: dry-run OK (no remote changes made)"
  exit 0
fi

if [[ "$gh_supports_verify_tag" -eq 0 ]]; then
  if ! git -C "$REPO_ROOT" ls-remote --exit-code --tags origin "refs/tags/$tag" >/dev/null 2>&1; then
    echo "ERROR: Remote tag 'refs/tags/$tag' not found on origin; push the tag before publishing." >&2
    exit 1
  fi
fi

repo_slug="$(resolve_repo_slug)"
if [[ -z "$repo_slug" ]]; then
  echo "ERROR: Could not determine GitHub owner/repo slug from git remote 'origin'." >&2
  exit 1
fi

release_info="$(lookup_release_by_tag "$repo_slug" "$tag")"
if [[ -n "$release_info" ]]; then
  read -r release_id existing_draft <<< "$release_info"
  if [[ "$existing_draft" != "true" ]]; then
    echo "ERROR: Release '$tag' already exists and is published (immutable release safety)." >&2
    exit 1
  fi
  gh release upload "$tag" "${assets[@]}" --clobber
  draft_bool="true"
  if [[ "$is_draft" -eq 0 ]]; then
    draft_bool="false"
  fi
  prerelease_bool="false"
  if [[ "$is_prerelease" -eq 1 ]]; then
    prerelease_bool="true"
  fi
  gh api -X PATCH "repos/${repo_slug}/releases/${release_id}" \
    -f name="Corsac $tag" \
    -F body=@"$notes_file" \
    -F draft="$draft_bool" \
    -F prerelease="$prerelease_bool" >/dev/null
  echo "publish-release: updated draft release $tag"
else
  "${gh_cmd[@]}"
  echo "publish-release: created release $tag"
fi
