#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UPSTREAM_ENV="$REPO_ROOT/upstream.env"
GECKO_DIR="$REPO_ROOT/upstream/gecko"
PATCH_DIR="$REPO_ROOT/patches"
SERIES_FILE="$PATCH_DIR/series"

dryrun_base="/tmp/corsac-rebase-dryrun"
tmp_wt=""
cleanup_dryrun() {
  if [[ -n "$tmp_wt" ]]; then
    git -C "$GECKO_DIR" worktree remove --force "$tmp_wt" >/dev/null 2>&1 || rm -rf "$tmp_wt"
    git -C "$GECKO_DIR" worktree prune >/dev/null 2>&1 || true
  fi
  rmdir "$dryrun_base" 2>/dev/null || true
}

usage() {
  cat <<EOF
Usage: $0 [--dry-run] [--depth=N] <new-esr153-tag-or-commit>

Fetch a new upstream esr153 tag or commit in upstream/gecko, check out detached
HEAD, apply patches/series with git am --3way, update upstream.env, and
re-export normalized patches via scripts/export-patches.sh.

Options:
  --dry-run   Test patch stack in a temporary worktree under /tmp/corsac-rebase-dryrun
              without modifying upstream/gecko, upstream.env, or patches/
  --depth=N   Fetch depth for remote git fetch (default: 1)
  -h, --help  Show this help message
EOF
}

update_upstream_env() {
  local new_commit="$1"
  local new_tag="$2"
  local tmp_env
  tmp_env="$(mktemp "${UPSTREAM_ENV}.XXXXXX")"

  awk -v commit="$new_commit" -v tag="$new_tag" '
    /^ESR_COMMIT=/ {
      print "ESR_COMMIT=" commit
      found_commit = 1
      next
    }
    /^ESR_TAG=/ {
      print "ESR_TAG=" tag
      found_tag = 1
      next
    }
    { print }
    END {
      if (!found_commit) print "ESR_COMMIT=" commit
      if (!found_tag) print "ESR_TAG=" tag
    }
  ' "$UPSTREAM_ENV" > "$tmp_env"

  chmod --reference="$UPSTREAM_ENV" "$tmp_env" 2>/dev/null || true
  mv "$tmp_env" "$UPSTREAM_ENV"
}

dry_run=0
depth=1
target=""

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --dry-run)
      dry_run=1
      ;;
    --depth=*)
      depth="${arg#--depth=}"
      if [[ ! "$depth" =~ ^[1-9][0-9]*$ ]]; then
        echo "Invalid depth: $depth" >&2
        exit 2
      fi
      ;;
    -*)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
    *)
      if [[ -n "$target" ]]; then
        echo "Unexpected extra argument: $arg" >&2
        usage >&2
        exit 2
      fi
      target="$arg"
      ;;
  esac
done

if [[ -z "$target" ]]; then
  usage >&2
  exit 2
fi

if [[ ! -f "$UPSTREAM_ENV" ]]; then
  echo "Missing upstream config: $UPSTREAM_ENV" >&2
  exit 1
fi

set -a
# shellcheck source=../upstream.env
source "$UPSTREAM_ENV"
set +a

if [[ ! -d "$GECKO_DIR/.git" ]]; then
  echo "Missing git repo at $GECKO_DIR; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

if [[ ! -f "$SERIES_FILE" ]]; then
  echo "Missing patch series file: $SERIES_FILE" >&2
  exit 1
fi

if [[ "$dry_run" -eq 0 ]]; then
  if [[ -d "$GECKO_DIR/.git/rebase-apply" || -d "$GECKO_DIR/.git/rebase-merge" ]]; then
    echo "A git am/rebase operation is already in progress in $GECKO_DIR." >&2
    echo "Finish it with 'git -C upstream/gecko am --continue' or abort with 'git -C upstream/gecko am --abort'." >&2
    exit 1
  fi

  if [[ -n "$(git -C "$GECKO_DIR" status --porcelain --untracked-files=no)" ]]; then
    echo "Uncommitted tracked changes present in $GECKO_DIR; commit or discard before rebasing." >&2
    exit 1
  fi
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

is_tag=0
new_commit=""
if git -C "$GECKO_DIR" rev-parse --verify --quiet "refs/tags/${target}^{commit}" >/dev/null; then
  is_tag=1
  new_commit="$(git -C "$GECKO_DIR" rev-parse --verify "refs/tags/${target}^{commit}")"
elif git -C "$GECKO_DIR" rev-parse --verify --quiet "${target}^{commit}" >/dev/null; then
  new_commit="$(git -C "$GECKO_DIR" rev-parse --verify "${target}^{commit}")"
else
  git -C "$GECKO_DIR" remote set-url origin "$ESR_REPO"
  if git -C "$GECKO_DIR" fetch --depth="$depth" --no-tags origin "refs/tags/${target}:refs/tags/${target}" 2>/dev/null; then
    is_tag=1
    new_commit="$(git -C "$GECKO_DIR" rev-parse --verify "refs/tags/${target}^{commit}")"
  else
    git -C "$GECKO_DIR" fetch --depth="$depth" --no-tags origin "$target"
    new_commit="$(git -C "$GECKO_DIR" rev-parse --verify "FETCH_HEAD^{commit}")"
  fi
fi

if [[ "$is_tag" -eq 1 ]]; then
  new_tag="$target"
else
  detected_tag="$(git -C "$GECKO_DIR" tag --points-at "$new_commit" | grep -E '^FIREFOX_153_' | sort -V | tail -n 1 || true)"
  if [[ -n "$detected_tag" ]]; then
    new_tag="$detected_tag"
  elif [[ "$new_commit" == "${ESR_COMMIT:-}" && -n "${ESR_TAG:-}" ]]; then
    new_tag="$ESR_TAG"
  else
    new_tag="NONE"
  fi
fi

total="${#patches[@]}"

if [[ "$dry_run" -eq 1 ]]; then
  mkdir -p "$dryrun_base"
  tmp_wt="$(mktemp -d "$dryrun_base/wt.XXXXXX")"
  trap cleanup_dryrun EXIT

  git -C "$GECKO_DIR" worktree add --quiet --detach "$tmp_wt" "$new_commit"
  for ((i = 0; i < total; i++)); do
    p="${patches[$i]}"
    if ! git -C "$tmp_wt" -c user.name="Corsac Patch" -c user.email="corsac@local" \
      am --3way --whitespace=nowarn "$PATCH_DIR/$p"; then
      echo "" >&2
      echo "FAILED PATCH (dry-run $((i + 1))/$total): $p" >&2
      echo "Target revision: $target ($new_commit, ESR_TAG=$new_tag)" >&2
      git -C "$tmp_wt" status --short >&2 || true
      git -C "$tmp_wt" am --abort >/dev/null 2>&1 || true
      exit 1
    fi
  done

  echo "rebase-esr: dry-run OK ($total patches apply cleanly onto $new_commit, ESR_TAG=$new_tag; no files modified)"
  exit 0
fi

git -C "$GECKO_DIR" checkout --detach "$new_commit"

for ((i = 0; i < total; i++)); do
  p="${patches[$i]}"
  if ! git -C "$GECKO_DIR" -c user.name="Corsac Patch" -c user.email="corsac@local" \
    am --3way --whitespace=nowarn "$PATCH_DIR/$p"; then
    cat >&2 <<EOF

FAILED PATCH ($((i + 1))/$total): $p
Target revision: $target ($new_commit, ESR_TAG=$new_tag)

git am has been left paused so you can resolve conflicts cleanly.
Recovery steps:
  1. Inspect conflicts:
       git -C upstream/gecko status
  2. Resolve conflicts, stage the files, and continue:
       git -C upstream/gecko add <resolved-files>
       git -C upstream/gecko am --continue
EOF
    if ((i + 1 < total)); then
      echo "  3. Apply remaining patches in order:" >&2
      for ((j = i + 1; j < total; j++)); do
        echo "       git -C upstream/gecko am --3way --whitespace=nowarn patches/${patches[$j]}" >&2
      done
    else
      echo "  3. No remaining patches after $p." >&2
    fi
    cat >&2 <<EOF
  4. Update upstream.env with:
       ESR_COMMIT=$new_commit
       ESR_TAG=$new_tag
  5. Re-export normalized patches:
       ./scripts/export-patches.sh

To abort and restore the previous pinned tree instead:
  git -C upstream/gecko am --abort && ./scripts/apply-patches.sh
EOF
    exit 1
  fi
done

update_upstream_env "$new_commit" "$new_tag"
"$REPO_ROOT/scripts/export-patches.sh"

echo "rebase-esr: applied $total patches onto $new_commit (ESR_TAG=$new_tag)"
echo "rebase-esr: updated upstream.env and re-exported patches/"
