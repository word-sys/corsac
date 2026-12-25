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

check_only=0
for arg in "$@"; do
  case "$arg" in
    --check)
      check_only=1
      ;;
    *)
      echo "Usage: $0 [--check]" >&2
      exit 2
      ;;
  esac
done

if [[ ! -d "$GECKO_DIR/.git" ]]; then
  echo "Missing git repo at $GECKO_DIR; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if [[ ! -f "$SERIES_FILE" ]]; then
  echo "Missing patch series file: $SERIES_FILE" >&2
  exit 1
fi

if ! git -C "$GECKO_DIR" cat-file -e "${ESR_COMMIT}^{commit}" 2>/dev/null; then
  echo "Pinned commit $ESR_COMMIT not present in $GECKO_DIR; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

patches=()
while IFS= read -r raw || [[ -n "$raw" ]]; do
  line="$(printf '%s' "$raw" | sed 's/^[[:space:]]*//; s/[[:space:]]*$//')"
  [[ -z "$line" || "$line" == \#* ]] && continue
  if [[ ! -f "$PATCH_DIR/$line" ]]; then
    echo "Missing patch file listed in series: $PATCH_DIR/$line" >&2
    exit 1
  fi
  patches+=("$line")
done < "$SERIES_FILE"

tmp_wt=""
cleanup_patch_check() {
  if [[ -n "$tmp_wt" ]]; then
    git -C "$GECKO_DIR" worktree remove --force "$tmp_wt" >/dev/null 2>&1 || rm -rf "$tmp_wt"
  fi
}

if [[ "$check_only" -eq 1 ]]; then
  if [[ "${#patches[@]}" -eq 0 ]]; then
    echo "apply-patches: check OK (0 patches)"
    exit 0
  fi

  tmp_wt="$(mktemp -d "${TMPDIR:-/tmp}/corsac-patch-check.XXXXXX")"
  trap cleanup_patch_check EXIT

  git -C "$GECKO_DIR" worktree add --quiet --detach "$tmp_wt" "$ESR_COMMIT"
  for p in "${patches[@]}"; do
    if ! git -C "$tmp_wt" -c user.name="Corsac Patch" -c user.email="corsac@local" \
      am --3way --whitespace=nowarn "$PATCH_DIR/$p"; then
      echo "FAILED PATCH: $p" >&2
      git -C "$tmp_wt" am --abort >/dev/null 2>&1 || true
      exit 1
    fi
  done
  echo "apply-patches: check OK (${#patches[@]} patches)"
  exit 0
fi

if [[ -d "$GECKO_DIR/.git/rebase-apply" ]]; then
  git -C "$GECKO_DIR" am --abort >/dev/null 2>&1 || true
fi

git -C "$GECKO_DIR" reset --hard "$ESR_COMMIT"
git -C "$GECKO_DIR" clean -fdx -e mozconfig

for p in "${patches[@]}"; do
  if ! git -C "$GECKO_DIR" -c user.name="Corsac Patch" -c user.email="corsac@local" \
    am --3way --whitespace=nowarn "$PATCH_DIR/$p"; then
    echo "FAILED PATCH: $p" >&2
    git -C "$GECKO_DIR" am --abort >/dev/null 2>&1 || true
    git -C "$GECKO_DIR" reset --hard "$ESR_COMMIT"
    exit 1
  fi
done

echo "apply-patches: applied ${#patches[@]} patches onto $ESR_COMMIT"
