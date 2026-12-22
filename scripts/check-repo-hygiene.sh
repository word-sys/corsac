#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

failed=0

while IFS= read -r -d '' file; do
  case "$file" in
    .idea/*|*/.idea/*|.vscode/*|*/.vscode/*|*.code-workspace|local.properties|*/local.properties|*.aar|*.apk|*.aab|upstream/*|gecko/*|obj-*|*.keystore|*.jks)
      echo "FORBIDDEN TRACKED PATH: $file" >&2
      failed=1
      ;;
  esac
done < <(git ls-files -z)

for gradle_file in \
  "gradle/libs.versions.toml" \
  "settings.gradle.kts" \
  "build.gradle.kts" \
  "app/build.gradle.kts"
do
  [[ -f "$gradle_file" ]] || continue
  if grep -inE 'androidx\.compose|org\.jetbrains\.kotlin\.plugin\.compose|mozilla\.components|\bfenix\b|\bglean\b|\bnimbus\b|com\.google\.android\.gms|play-services-|com\.google\.firebase|arm64-v8a|x86_64|["'\'']x86["'\'']' "$gradle_file" >&2; then
    echo "FORBIDDEN DEPENDENCY OR ABI IN: $gradle_file" >&2
    failed=1
  fi
done

if [[ "$failed" -ne 0 ]]; then
  exit 1
fi

echo "check-repo-hygiene: OK"
