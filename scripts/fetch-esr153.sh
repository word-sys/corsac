#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
source "$REPO_ROOT/upstream.env"
set +a

resolve_latest=0
depth=200

for arg in "$@"; do
  case "$arg" in
    --resolve-latest)
      resolve_latest=1
      ;;
    --depth=*)
      depth="${arg#--depth=}"
      if [[ ! "$depth" =~ ^[1-9][0-9]*$ ]]; then
        echo "Invalid depth: $depth" >&2
        exit 2
      fi
      ;;
    *)
      echo "Usage: $0 [--resolve-latest] [--depth=N]" >&2
      exit 2
      ;;
  esac
done

if [[ "$resolve_latest" -eq 0 ]]; then
  if [[ -z "${ESR_COMMIT:-}" || "$ESR_COMMIT" == "UNPINNED" ]]; then
    echo "ESR_COMMIT is unset or UNPINNED in upstream.env; run with --resolve-latest first." >&2
    exit 1
  fi
fi

GECKO_DIR="$REPO_ROOT/upstream/gecko"

if [[ ! -d "$GECKO_DIR/.git" ]]; then
  mkdir -p "$GECKO_DIR"
  git -C "$GECKO_DIR" init -q
  git -C "$GECKO_DIR" remote add origin "$ESR_REPO"
else
  git -C "$GECKO_DIR" remote set-url origin "$ESR_REPO"
fi

if [[ "$resolve_latest" -eq 1 ]]; then
  git -C "$GECKO_DIR" fetch --depth="$depth" --tags origin "$ESR_BRANCH"
  git -C "$GECKO_DIR" checkout --detach FETCH_HEAD
  sha="$(git -C "$GECKO_DIR" rev-parse HEAD)"
  tag="$(git -C "$GECKO_DIR" describe --tags --abbrev=0 HEAD 2>/dev/null || echo "NONE")"
  echo "ESR_COMMIT=$sha"
  echo "ESR_TAG=$tag"
else
  if ! git -C "$GECKO_DIR" cat-file -e "${ESR_COMMIT}^{commit}" 2>/dev/null; then
    git -C "$GECKO_DIR" fetch --depth="$depth" origin "$ESR_COMMIT" || \
      git -C "$GECKO_DIR" fetch --depth="$depth" origin "$ESR_BRANCH"
  fi
  git -C "$GECKO_DIR" checkout --detach "$ESR_COMMIT"
  echo "fetch-esr153: checked out $ESR_COMMIT"
fi
