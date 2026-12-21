# Review — doc-07b: freshness lint (check-freshness.py, check-docs.sh stage 4)

Reviewer: independent subagent review
Date: 2026-12-17 (tree state: dev branch, doc tooling uncommitted in working tree)
Spec: `plan/external-audit/research/doc-07-decomposition.md` doc-07b (~§3.2)

## Verdict: CHANGES-NEEDED (one small required fix; everything else verified)

## What was verified

### 1. Rule implementation (`tools/docs/check-freshness.py`, read in full, 359 lines)

- **Footer presence/parse**: `FOOTER_RE` (lines 102–105) matches
  `**Last verified:** <version> — <YYYY-MM-DD>` outside fenced code
  (`FENCE_RE` handles ``` and ~~~ with matching-char close, lines 225–238).
  Verified empirically: a footer existing only inside a ``` fence is correctly
  reported as missing (exit 1).
- **Last-non-empty-line placement**: after finding the last footer match, any
  non-empty trailing line is a FAIL (lines 253–263). Verified: footer followed
  by trailing text → exit 1.
- **Version/date validation**: empty version or version containing `<`/`>`
  rejected (blocks literal `<version>` placeholders); `datetime.date.
  fromisoformat` rejects invalid dates like `2026-13-45`. Verified bad-date
  path returns exit 1.
- **Staleness**: `WARN_DAYS=180` → WARN, `FAIL_DAYS=365` → FAIL, future date →
  WARN. Verified: 2020-01-01 footer → "stale footer … (2541d ago > 365d)",
  exit 1. Matches decomposition's suggested defaults (implementer-discretion
  choice, documented in header §2).
- **Frozen trees**: `FROZEN_DIR_RE = ^docs/\d[^/]*/` (line 71) — matches spec
  "first segment after docs/ starts with a digit". Frozen pages skip presence
  and staleness but `check_frozen_footer` (lines 126–157) still fails a
  malformed last-line footer. Matches the implementer's documented (and
  spec-compatible) reading.
- **Templates**: `docs/templates/` exempt via `EXEMPT_PREFIXES`. Verified count:
  208 frozen + 1 template = 209 exemptions, matching the reported output.
- **Registry Status enum**: scoped to exactly `docs/testing/guarantees-registry.md`
  (line 96, 336–337); only table blocks whose header row has exactly 4 cells
  with last cell `status` (case-insensitive) are checked; data rows must end in
  `covered`/`partial`/`documented-limitation`. Verified by injecting a bad
  status row before the footer → "registry Status [invented] not in …", exit 1;
  file restored byte-identical afterwards (`cp` backup, re-verified OK).
- **Exit codes**: violations → 1; warnings-only → 0. Confirmed both directions.

### 2. Negative tests run by reviewer

| Test | Result |
|---|---|
| Temp `docs/tmp-review-noftr.md` with no footer | exit 1, "missing '**Last verified:' footer" |
| Footer not last non-empty line | exit 1 |
| Footer dated 2024-01-01 (>365d) | exit 1, stale |
| Footer only inside fenced block | exit 1, missing |
| Registry table with invented Status | exit 1, enum violation |
| Registry restored | exit 0 |

All temp files removed; `git status` clean of review artifacts.

### 3. FOOTER_PENDING_PREFIXES vs decomposition

List (lines 83–93) matches the doc-08 map exactly:
- `docs/guides/`, `docs/operations/` → doc-08a ✓
- `docs/core/{execution,performance,network,logging,terminal}/` → doc-08b ✓
- `docs/reference/conventions/`, `docs/reference/configuration/variables/` → doc-08c ✓

Currently yields 0 known violations (all in-flight pages already carry footers;
`docs/reference/conventions/` and `.../variables/` don't exist yet). doc-08c's
other targets (`docs/api/**`, `docs/core/{modules,bootstrap}/`) are not in the
baseline — correct, since those pages are already born-compliant (verified:
all 14 `docs/api` md files carry footers).

### 4. Integration

- `check-docs.sh`: stage 4 appended after check-mermaid (lines 28–29),
  `set -euo pipefail` propagates failure; header comment updated. Stage order
  matches spec (markdownlint → links → mermaid → freshness).
- `ci.yml`: docs job still invokes `bash tools/docs/check-docs.sh` once;
  doc-07b's change is comment-only (line 88). (The wider ci.yml diff —
  schedule trigger, vulnerability-scan job, docs job itself — belongs to
  doc-05/mat-10b, not this step.)
- `tools/docs/README.md`: stage 4 documented accurately.

### 5. Footer additions

`docs/{README,MIGRATION_MAP,DOCUMENTATION_STANDARDS}.md` and
`docs/core/README.md` all end with
`**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16` — correct format,
consistent with the version string used elsewhere.

### 6. Full gate

`bash tools/docs/check-docs.sh` → **GREEN**, exit 0: markdownlint 0 issues,
check-links OK (304 files), check-mermaid OK (20 blocks), freshness OK
(81 scanned / 209 exemptions / 0 known violations / 18 warnings — all
2026-12-17 future-date footers in doc-08a pages, self-resolving).

### 7. False-positive analysis

- Footer-like text inside ``` / ~~~ fences: excluded (verified).
- Table rows (`| **Last verified:** …`) and blockquotes (`> **Last verified:**`)
  cannot match `^\s*\*\*Last verified:` — no false positive.
- Registry check skips non-4-cell rows silently; a malformed 5-cell row with a
  bad status would escape — acceptable per spec's "narrow table-cell check,
  not a generic parser".
- Frozen pages with a malformed footer NOT on the last line pass silently —
  consistent with the documented "last non-empty line" scope.

## Required change (CHANGES-NEEDED)

**`FOOTER_PENDING_PREFIXES` is not documented where the script header claims it
is.** `check-freshness.py` lines 78–82 state the baseline is "mirrored on
docs/development/maintenance.md", but `maintenance.md` contains no mention of
the pending prefixes or the KNOWN-VIOLATION mechanism (verified by grep — the
only `guides/` hit is the directory list at line 15). `tools/docs/README.md`
doesn't mention it either. The analogous `check-links.py` `PLANNED_TARGETS`
baseline IS documented in `tools/docs/README.md` (line 19), so the precedent
for documenting such baselines exists.

Per doc-07-decomposition.md doc-07b acceptance — "any exemption is enumerated
in the script header + maintenance page" — and because doc-08d must empty this
list, the operational state page should name it. Required fix (one paragraph):

- Add a short paragraph to `docs/development/maintenance.md` (near the
  exemptions/threat model section, ~line 60) naming `FOOTER_PENDING_PREFIXES`
  as the temporary doc-08 in-flight baseline: missing footers under those
  prefixes report KNOWN-VIOLATION (non-failing), present footers are fully
  enforced, and doc-08d empties the list — OR correct the script header if the
  team decides the baseline need not be mirrored (but the KNOWN-VIOLATION
  pattern should still be discoverable from the maintenance page).
- Optionally mirror one line in `tools/docs/README.md` stage-4 bullet for
  parity with the PLANNED_TARGETS documentation.

## Non-blocking observations

- `check_registry_statuses` treats header `status` case-insensitively
  (`.lower()`, line 179) — slightly more lenient than the literal `Status`
  spec; harmless.
- `docs/tmp-review-noftr.md` and registry backup used during review were
  fully cleaned up; registry file verified byte-identical after restore.
