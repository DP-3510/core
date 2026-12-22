#!/usr/bin/env bash
# Emits the repo-relative paths of every markdown file that would be committed:
# tracked files plus untracked files not excluded by .gitignore, minus local-only
# orchestration state (orch/ is never committed per orch/README.md; plan/ trees
# are internal initiative working artifacts, not documentation — same exclusion
# class as orch/, added 2026-12-22 after plan trees were committed in bd6d183
# produced ~2080 markdownlint violations unrelated to docs quality).
# target/ is covered by .gitignore.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

{
    git ls-files '*.md'
    git ls-files --others --exclude-standard '*.md'
} | grep -v '^orch/' | grep -v '^plan/' | sort -u
