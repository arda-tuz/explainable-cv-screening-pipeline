#!/usr/bin/env bash
# scripts/check-prompt-lock.sh - DEC-STG-03: lines of prompts.lock that exist on main are immutable.
set -euo pipefail
LOCK=backend/ecsp-infrastructure/src/main/resources/prompts/prompts.lock
git rev-parse --verify --quiet origin/main >/dev/null || exit 0     # nothing released yet (before the first push)
if git diff --cached --unified=0 origin/main -- "$LOCK" | grep -E '^-[0-9a-f]{64}  ' ; then
  echo "ERR-PROMPT-LOCK: a released prompt or schema pin was changed or removed; create a new version instead." >&2
  exit 1
fi
