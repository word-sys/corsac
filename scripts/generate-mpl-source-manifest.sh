#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

OUTPUT_PATH="$REPO_ROOT/dist/MPL-2.0-SOURCE-OFFER.txt"
TAG_OVERRIDE=""

usage() {
  cat <<EOF
Usage: $0 [--output=PATH] [--tag=TAG]

Generate the MPL-2.0 written source-offer and reproducible build manifest
(default: dist/MPL-2.0-SOURCE-OFFER.txt).

Options:
  --output=PATH  Output manifest path (default: dist/MPL-2.0-SOURCE-OFFER.txt)
  --tag=TAG      Explicit release tag override (default: exact tag at HEAD or UNTAGGED)
  -h, --help     Show this help message
EOF
}

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --output=*)
      OUTPUT_PATH="${arg#--output=}"
      if [[ -z "$OUTPUT_PATH" ]]; then
        echo "Empty path supplied to --output" >&2
        exit 2
      fi
      ;;
    --tag=*)
      TAG_OVERRIDE="${arg#--tag=}"
      if [[ -z "$TAG_OVERRIDE" ]]; then
        echo "Empty value supplied to --tag" >&2
        exit 2
      fi
      ;;
    *)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
  esac
done

set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

MOZCONFIG_PATH="$REPO_ROOT/mozconfig"
MOZCONFIG_ARM64_PATH="$REPO_ROOT/mozconfig-arm64"
SERIES_FILE="$REPO_ROOT/patches/series"
AAR_REL_PATH="app/libs/$GECKOVIEW_AAR_NAME"
AAR_PATH="$REPO_ROOT/$AAR_REL_PATH"
AAR_ARM64_REL_PATH="app/libs/${GECKOVIEW_AAR_NAME_ARM64:-geckoview-corsac-arm64.aar}"
AAR_ARM64_PATH="$REPO_ROOT/$AAR_ARM64_REL_PATH"

if [[ ! -f "$MOZCONFIG_PATH" ]]; then
  echo "Missing mozconfig: $MOZCONFIG_PATH" >&2
  exit 1
fi

if [[ ! -f "$SERIES_FILE" ]]; then
  echo "Missing patch series file: $SERIES_FILE" >&2
  exit 1
fi

corsac_repo_url="${CORSAC_REPO_URL:-$(git -C "$REPO_ROOT" remote get-url origin 2>/dev/null || echo 'https://github.com/word-sys/corsac.git')}"
corsac_commit="$(git -C "$REPO_ROOT" rev-parse HEAD)"
if [[ -n "$TAG_OVERRIDE" ]]; then
  corsac_tag="$TAG_OVERRIDE"
else
  corsac_tag="$(git -C "$REPO_ROOT" describe --tags --exact-match HEAD 2>/dev/null || echo 'UNTAGGED')"
fi

mozconfig_hash="$(sha256sum mozconfig)"
series_hash="$(sha256sum patches/series)"

if [[ -f "$AAR_PATH" ]]; then
  aar_hash="$(sha256sum "$AAR_REL_PATH")"
else
  echo "WARN: $AAR_REL_PATH not found locally; recording NOT_PRESENT_LOCALLY." >&2
  aar_hash="NOT_PRESENT_LOCALLY  $AAR_REL_PATH"
fi

mozconfig_arm64_hash=""
if [[ -f "$MOZCONFIG_ARM64_PATH" ]]; then
  mozconfig_arm64_hash="$(sha256sum mozconfig-arm64)"
fi

aar_arm64_hash=""
if [[ -f "$AAR_ARM64_PATH" ]]; then
  aar_arm64_hash="$(sha256sum "$AAR_ARM64_REL_PATH")"
fi

patch_hashes=()
while IFS= read -r raw || [[ -n "$raw" ]]; do
  line="$(printf '%s' "$raw" | sed 's/^[[:space:]]*//; s/[[:space:]]*$//')"
  [[ -z "$line" || "$line" == \#* ]] && continue
  patch_rel="patches/$line"
  if [[ ! -f "$REPO_ROOT/$patch_rel" ]]; then
    echo "Missing patch file listed in series: $REPO_ROOT/$patch_rel" >&2
    exit 1
  fi
  patch_hashes+=("$(sha256sum "$patch_rel")")
done < "$SERIES_FILE"

generated_utc="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
out_dir="$(dirname "$OUTPUT_PATH")"
mkdir -p "$out_dir"
tmp_out="$(mktemp "$out_dir/.mpl-source-offer.XXXXXX")"
cleanup() {
  rm -f "$tmp_out"
}
trap cleanup EXIT

{
  cat <<EOF
Corsac MPL-2.0 Source Code Availability & Build Manifest
Generated (UTC): $generated_utc

[Corsac Repository]
Repository URL: $corsac_repo_url
Git Commit SHA: $corsac_commit
Git Tag:        $corsac_tag
Target ABI:     $TARGET_ABI
Android MinSDK: $ANDROID_MIN_SDK

[Upstream Mozilla GeckoView Base]
Repository URL: $ESR_REPO
Branch:         $ESR_BRANCH
ESR_COMMIT:     $ESR_COMMIT
ESR_TAG:        $ESR_TAG

[Pinned Native & Build Toolchains]
ANDROID_NDK_VERSION: $ANDROID_NDK_VERSION
RUST_VERSION:        $RUST_VERSION
JDK_MAJOR:           $JDK_MAJOR

[Artifact & Build Configuration SHA-256]
$mozconfig_hash
$aar_hash
$series_hash
EOF
  if [[ -n "$mozconfig_arm64_hash" ]]; then
    printf '%s\n' "$mozconfig_arm64_hash"
  fi
  if [[ -n "$aar_arm64_hash" ]]; then
    printf '%s\n' "$aar_arm64_hash"
  fi
  cat <<EOF

[Patch Series SHA-256 (patches/series order)]
EOF
  for entry in "${patch_hashes[@]}"; do
    printf '%s\n' "$entry"
  done
  cat <<EOF

[MPL-2.0 Written Source-Availability Notice]
Corsac and all modifications to upstream Mozilla esr153 GeckoView sources are
licensed under the Mozilla Public License Version 2.0 (MPL-2.0).

Complete corresponding source code for Corsac — including the Android app
sources, ordered patch series (patches/), mozconfig, upstream.env, and
reproducible build scripts — is publicly available without charge at:
  $corsac_repo_url

The unmodified upstream GeckoView base source corresponding to ESR_COMMIT
($ESR_COMMIT, $ESR_TAG) is publicly available at:
  $ESR_REPO

In accordance with MPL-2.0 Section 3.2, you may obtain the full source code
and patch set at the repository URL above or by opening an issue on that
repository. Corsac is an independent project and is not affiliated with,
endorsed by, or sponsored by Mozilla.
EOF
} > "$tmp_out"

mv "$tmp_out" "$OUTPUT_PATH"
echo "generate-mpl-source-manifest: OK ($OUTPUT_PATH, ${#patch_hashes[@]} patches)"
