#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

require_exec() {
  local target="$1"
  if [[ ! -x "$target" ]]; then
    echo "Missing or non-executable target: $target" >&2
    exit 1
  fi
}

usage() {
  cat >&2 <<'EOF'
Usage: scripts/tasks.sh <command> [args...]
Commands:
  check
  verify-env
  fetch-esr
  apply-patches
  export-patches
  build-geckoview
  audit-symbols
  build-example
  build-app
  test
  release
  publish-release
EOF
}

cmd="${1:-}"
shift || true

case "$cmd" in
  check)
    ./scripts/check-repo-hygiene.sh
    ./scripts/check-license-headers.sh
    ;;
  verify-env)
    require_exec ./scripts/verify-host-env.sh
    exec ./scripts/verify-host-env.sh "$@"
    ;;
  fetch-esr)
    require_exec ./scripts/fetch-esr153.sh
    exec ./scripts/fetch-esr153.sh "$@"
    ;;
  apply-patches)
    require_exec ./scripts/apply-patches.sh
    exec ./scripts/apply-patches.sh "$@"
    ;;
  export-patches)
    require_exec ./scripts/export-patches.sh
    exec ./scripts/export-patches.sh "$@"
    ;;
  build-geckoview)
    require_exec ./scripts/build-geckoview.sh
    exec ./scripts/build-geckoview.sh "$@"
    ;;
  audit-symbols)
    require_exec ./scripts/audit-symbols.sh
    exec ./scripts/audit-symbols.sh "$@"
    ;;
  build-example)
    require_exec ./scripts/build-geckoview-example.sh
    exec ./scripts/build-geckoview-example.sh "$@"
    ;;
  build-app)
    require_exec ./gradlew
    exec ./gradlew :app:assembleDebug "$@"
    ;;
  test)
    require_exec ./gradlew
    exec ./gradlew :app:testDebugUnitTest "$@"
    ;;
  release)
    require_exec ./scripts/build-release.sh
    exec ./scripts/build-release.sh "$@"
    ;;
  publish-release)
    require_exec ./scripts/publish-release.sh
    exec ./scripts/publish-release.sh "$@"
    ;;
  *)
    usage
    exit 2
    ;;
esac
