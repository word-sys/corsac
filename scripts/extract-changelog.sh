#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CHANGELOG_PATH="$REPO_ROOT/CHANGELOG.md"
fallback_note=0
raw_version=""

usage() {
  cat <<EOF
Usage: $0 [--changelog=PATH] [--fallback-note] <version-or-tag>

Extract the matching Keep a Changelog "## [<version>]" section from CHANGELOG.md
to stdout (stripping a leading "v" and optional "-esr*" suffix).

Options:
  --changelog=PATH  Path to CHANGELOG.md (default: CHANGELOG.md in repo root)
  --fallback-note   Print a draft fallback note instead of failing when missing/empty
  -h, --help        Show this help message
EOF
}

emit_fallback() {
  local raw="$1"
  local normalized="$2"
  cat <<EOF
_Draft release notes for \`$raw\` (version \`$normalized\`): no matching \`## [$normalized]\` section was found in \`CHANGELOG.md\` yet. Finalize \`CHANGELOG.md\` before publishing this release._
EOF
}

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --fallback-note)
      fallback_note=1
      ;;
    --changelog=*)
      CHANGELOG_PATH="${arg#--changelog=}"
      if [[ -z "$CHANGELOG_PATH" ]]; then
        echo "Empty path supplied to --changelog" >&2
        exit 2
      fi
      ;;
    -*)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
    *)
      if [[ -n "$raw_version" ]]; then
        echo "Unexpected extra argument: $arg" >&2
        usage >&2
        exit 2
      fi
      raw_version="$arg"
      ;;
  esac
done

if [[ -z "$raw_version" ]]; then
  usage >&2
  exit 2
fi

version="${raw_version#[vV]}"
version="${version%%-esr*}"

if [[ -z "$version" ]]; then
  echo "Normalized version is empty for input: $raw_version" >&2
  exit 2
fi

if [[ ! -f "$CHANGELOG_PATH" ]]; then
  if [[ "$fallback_note" -eq 1 ]]; then
    emit_fallback "$raw_version" "$version"
    exit 0
  fi
  echo "Changelog file not found: $CHANGELOG_PATH" >&2
  exit 1
fi

extracted="$(awk -v ver="$version" '
  BEGIN {
    prefix = "## [" ver "]"
    plen = length(prefix)
    in_section = 0
    found = 0
    count = 0
  }
  {
    if (!in_section) {
      if (substr($0, 1, plen) == prefix) {
        next_ch = substr($0, plen + 1, 1)
        if (next_ch == "" || next_ch == " " || next_ch == "\t" || next_ch == "\r") {
          in_section = 1
          found = 1
          next
        }
      }
      next
    }

    if ($0 ~ /^## \[/ || $0 ~ /^\[[^]]+\]:[[:space:]]/) {
      exit 0
    }

    lines[++count] = $0
  }
  END {
    if (!found) exit 0
    start = 1
    while (start <= count && lines[start] ~ /^[[:space:]]*$/) start++
    end = count
    while (end >= start && lines[end] ~ /^[[:space:]]*$/) end--
    for (i = start; i <= end; i++) {
      print lines[i]
    }
  }
' "$CHANGELOG_PATH")"

if [[ -z "$extracted" ]]; then
  if [[ "$fallback_note" -eq 1 ]]; then
    emit_fallback "$raw_version" "$version"
    exit 0
  fi
  echo "Section '## [$version]' is missing or empty in $CHANGELOG_PATH" >&2
  exit 1
fi

printf '%s\n' "$extracted"
