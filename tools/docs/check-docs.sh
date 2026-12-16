#!/usr/bin/env bash
# doc-05 / D25 — blocking documentation checks for DP-3510/core.
# Runs four validators over every committable markdown file:
#   1. markdownlint-cli2    — style/structure lint (.markdownlint-cli2.jsonc:
#                             base rule config + per-area overrides)
#   2. check-links.py       — internal relative-link resolution (files + anchors)
#   3. check-mermaid.mjs    — ```mermaid fenced-block syntax via mermaid-cli (mmdc)
#   4. check-freshness.py   — `Last verified` footer presence/parse/staleness on
#                             evergreen docs/ pages + registry Status enum
#                             (doc-07b; frozen docs/<version>/ trees exempt)
# Exits non-zero on the first failing stage; CI runs this as a required job.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

mapfile -t MD_FILES < <("$ROOT/tools/docs/list-md-files.sh")

echo "== markdownlint (${#MD_FILES[@]} files) =="
"$ROOT/tools/docs/node_modules/.bin/markdownlint-cli2" "${MD_FILES[@]}"

echo "== internal link check =="
python3 "$ROOT/tools/docs/check-links.py" "${MD_FILES[@]}"

echo "== mermaid syntax check =="
node "$ROOT/tools/docs/check-mermaid.mjs" "${MD_FILES[@]}"

echo "== freshness check =="
python3 "$ROOT/tools/docs/check-freshness.py" "${MD_FILES[@]}"

echo "docs checks: OK"
