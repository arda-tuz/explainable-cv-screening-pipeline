#!/usr/bin/env bash
# scripts/check-prompt-lock.sh - DEC-STG-03: lines of prompts.lock that exist on main are immutable.
set -euo pipefail
LOCK=backend/ecsp-infrastructure/src/main/resources/prompts/prompts.lock
git fetch --quiet origin main
if git diff --unified=0 origin/main -- "$LOCK" | grep -E '^-[0-9a-f]{64}  ' ; then
  echo "ERR-PROMPT-LOCK: a released prompt or schema pin was changed or removed; create a new version instead." >&2
  exit 1
fi
