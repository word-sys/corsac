#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

failed=0
checked=0

while IFS= read -r -d '' file; do
  [[ -f "$file" ]] || continue

  case "$file" in
    Readability.js|*/Readability.js|Readability-readerable.js|*/Readability-readerable.js)
      continue
      ;;
    *.kt|*.java|*.sh|*.kts|*.js)
      checked=$((checked + 1))
      if ! head -n 5 "$file" | grep -q 'SPDX-License-Identifier: MPL-2.0'; then
        echo "MISSING SPDX HEADER: $file" >&2
        failed=1
      fi
      ;;
  esac
done < <(git ls-files -z --cached --others --exclude-standard)

for branding_file in \
  "app/src/main/res/values/strings.xml" \
  "app/src/main/AndroidManifest.xml"
do
  [[ -f "$branding_file" ]] || continue
  if grep -inE 'org\.mozilla\.firefox|\bfirefox\b|\bfennec\b|\bfenix\b' "$branding_file" >&2; then
    echo "FORBIDDEN TRADEMARK STRING IN: $branding_file" >&2
    failed=1
  fi
done

if [[ "$failed" -ne 0 ]]; then
  exit 1
fi

echo "check-license-headers: OK ($checked files checked)"
