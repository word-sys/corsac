#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
PATCH_DIR="$REPO_ROOT/patches"
SERIES_FILE="$PATCH_DIR/series"

if [[ ! -d "$GECKO_DIR/.git" ]]; then
  echo "Missing git repo at $GECKO_DIR; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if ! git -C "$GECKO_DIR" merge-base --is-ancestor "$ESR_COMMIT" HEAD; then
  echo "HEAD in $GECKO_DIR does not descend from pinned ESR_COMMIT=$ESR_COMMIT." >&2
  exit 1
fi

if [[ -n "$(git -C "$GECKO_DIR" status --porcelain --untracked-files=no)" ]]; then
  echo "Uncommitted tracked changes present in $GECKO_DIR; commit or discard before exporting." >&2
  exit 1
fi

mkdir -p "$PATCH_DIR"
find "$PATCH_DIR" -maxdepth 1 -type f -name '*.patch' -delete

git -C "$GECKO_DIR" format-patch \
  --no-signature \
  --zero-commit \
  --numbered \
  --output-directory "$PATCH_DIR" \
  "${ESR_COMMIT}..HEAD" >/dev/null

{
  cat <<'EOF'
# SPDX-License-Identifier: MPL-2.0
# Ordered patch series applied sequentially via `git am --3way` onto upstream esr153.
# Naming: NNNN-kebab-case-summary.patch — one isolated API 23 or Corsac concern per patch.
EOF
  find "$PATCH_DIR" -maxdepth 1 -type f -name '*.patch' -printf '%f\n' | LC_ALL=C sort
} > "$SERIES_FILE"

count="$(find "$PATCH_DIR" -maxdepth 1 -type f -name '*.patch' | wc -l | tr -d ' ')"
echo "export-patches: exported $count patches"
