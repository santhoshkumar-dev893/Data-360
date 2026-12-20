#!/usr/bin/env bash
# Stop hook: if backend files changed and tests fail, block Claude from finishing and show it the failure.
# Exit 0 = allow stop. Exit 2 = block, and stderr is fed back to Claude.
set -uo pipefail
input=$(cat)
# Already continuing because of this hook once: let it stop, to avoid an endless loop.
if printf '%s' "$input" | grep -q '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then exit 0; fi

root=$(git rev-parse --show-toplevel 2>/dev/null) || exit 0
cd "$root" || exit 0
# Only when backend code changed (staged, unstaged or untracked).
[ -n "$(git status --porcelain -- backend/src backend/pom.xml 2>/dev/null)" ] || exit 0

if ! command -v mvn >/dev/null 2>&1; then
  echo "Backend files changed but Maven is not installed here, so tests were not run. Say so in your summary." >&2
  exit 2
fi

if ! out=$(cd backend && mvn -q -B test 2>&1); then
  echo "Backend tests are failing. Fix them before finishing. Last lines of the Maven output:" >&2
  printf '%s\n' "$out" | tail -40 >&2
  exit 2
fi
exit 0
