#!/usr/bin/env bash
# Emits the repo-relative paths of every markdown file that would be committed:
# tracked files plus untracked files not excluded by .gitignore, minus local-only
# orchestration state (orch/ is never committed per orch/README.md).
# plan/ and target/ are already covered by --exclude-standard / .gitignore.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

{
    git ls-files '*.md'
    git ls-files --others --exclude-standard '*.md'
} | grep -v '^orch/' | sort -u
