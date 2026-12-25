#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLE_FILE="$REPO_ROOT/app/build.gradle.kts"

usage() {
  cat <<EOF
Usage: $0 [--dry-run] [--gradle-file=PATH] <semver> <esr-point>

Atomically increment versionCode by 1 and set versionName = "<semver>-esr<esr-point>"
in app/build.gradle.kts, then print the diff.

Example:
  $0 0.1.0 153.2.0

Options:
  --dry-run            Print unified diff without modifying the target file
  --gradle-file=PATH   Target Gradle file (default: app/build.gradle.kts)
  -h, --help           Show this help message
EOF
}

dry_run=0
positional=()

for arg in "$@"; do
  case "$arg" in
    -h|--help)
      usage
      exit 0
      ;;
    --dry-run)
      dry_run=1
      ;;
    --gradle-file=*)
      GRADLE_FILE="${arg#--gradle-file=}"
      if [[ -z "$GRADLE_FILE" ]]; then
        echo "Empty path supplied to --gradle-file" >&2
        exit 2
      fi
      ;;
    -*)
      echo "Unknown option: $arg" >&2
      usage >&2
      exit 2
      ;;
    *)
      positional+=("$arg")
      ;;
  esac
done

if [[ "${#positional[@]}" -ne 2 ]]; then
  usage >&2
  exit 2
fi

semver="${positional[0]}"
esr_point="${positional[1]}"

if [[ ! "$semver" =~ ^[0-9]+\.[0-9]+\.[0-9]+([+-][0-9A-Za-z.-]+)?$ ]]; then
  echo "Invalid <semver>: '$semver' (expected e.g. 0.1.0, without leading 'v')" >&2
  exit 2
fi

if [[ ! "$esr_point" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
  echo "Invalid <esr-point>: '$esr_point' (expected e.g. 153.2.0, without leading 'esr')" >&2
  exit 2
fi

if [[ ! -f "$GRADLE_FILE" ]]; then
  echo "Target Gradle file not found: $GRADLE_FILE" >&2
  exit 1
fi

mapfile -t version_code_lines < <(grep -E '^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*[0-9]+[[:space:]]*$' "$GRADLE_FILE" || true)
if [[ "${#version_code_lines[@]}" -ne 1 ]]; then
  echo "Expected exactly one versionCode assignment in $GRADLE_FILE, found ${#version_code_lines[@]}." >&2
  exit 1
fi

current_code="$(printf '%s\n' "${version_code_lines[0]}" | sed -E 's/^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*([0-9]+)[[:space:]]*$/\1/')"
if [[ ! "$current_code" =~ ^[0-9]+$ ]]; then
  echo "Failed to parse current versionCode from $GRADLE_FILE." >&2
  exit 1
fi

next_code=$((current_code + 1))
next_name="${semver}-esr${esr_point}"

tmp_file="$(mktemp "${GRADLE_FILE}.XXXXXX")"
cleanup() {
  rm -f "$tmp_file"
}
trap cleanup EXIT

awk -v next_code="$next_code" -v next_name="$next_name" '
  /^[[:space:]]*versionCode[[:space:]]*=[[:space:]]*[0-9]+[[:space:]]*$/ {
    match($0, /^[[:space:]]*/)
    indent = substr($0, RSTART, RLENGTH)
    print indent "versionCode = " next_code
    code_count++
    next
  }
  /^[[:space:]]*versionName[[:space:]]*=[[:space:]]*"[^"]*"[[:space:]]*$/ {
    match($0, /^[[:space:]]*/)
    indent = substr($0, RSTART, RLENGTH)
    print indent "versionName = \"" next_name "\""
    name_count++
    next
  }
  { print }
  END {
    if (code_count != 1) {
      print "ERROR: expected 1 versionCode replacement, got " code_count > "/dev/stderr"
      exit 1
    }
    if (name_count != 1) {
      print "ERROR: expected 1 versionName replacement, got " name_count > "/dev/stderr"
      exit 1
    }
  }
' "$GRADLE_FILE" > "$tmp_file"

if [[ "$dry_run" -eq 1 ]]; then
  diff -u "$GRADLE_FILE" "$tmp_file" || true
  echo "bump-version: dry-run (versionCode $current_code -> $next_code, versionName -> $next_name; no files modified)"
  exit 0
fi

chmod --reference="$GRADLE_FILE" "$tmp_file" 2>/dev/null || true
mv "$tmp_file" "$GRADLE_FILE"

echo "bump-version: updated $GRADLE_FILE (versionCode $current_code -> $next_code, versionName -> $next_name)"
if git -C "$REPO_ROOT" ls-files --error-unmatch "$GRADLE_FILE" >/dev/null 2>&1; then
  git -C "$REPO_ROOT" diff -- "$GRADLE_FILE"
fi
