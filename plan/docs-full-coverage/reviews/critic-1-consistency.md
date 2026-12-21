# PLAN CRITIC 1 — internal consistency — docs-full-coverage

**Verdict: GAPS-FOUND** — 3 material gaps, several minor inconsistencies.
Slug algorithm, doc-path grammar, block-kind legality, nested-type
convention, type-page activation rule all verified consistent.

## Material gaps

- **G1** — Section 02 never instructs content steps to touch
  `api-coverage-pending.txt` or use `--only`: step schema `touches`/
  `outputs`/`acceptance` contain zero references; pending file would never
  shrink; ModuleManager `FQN/<slug>` split protocol never triggers.
  Owner: section 02 step schema + acceptance checklist.
- **G2** — Content steps declare `depends_on: []` but require dg-01/dg-02
  (checker, manifest, pending file) and dg-05 (stage-5 wired). Owner:
  section 02 step schema → `depends_on: [dg-05]`.
- **G3** — Member-page template fence is ` ```java ` not ` ```java signature `
  (line ~110); checker only scans the exact `java signature` info string →
  every member page would fail coverage. Owner: section 02 template.

## Minor inconsistencies

- M1 PLAN dg-03 dep `[dg-01]` vs section 01 `—` → PLAN fix (dg-03 parallel).
- M2 PLAN dg-04 dep missing dg-01 → PLAN fix.
- M3 section 02 header says "all 360" vs Decision 2 "~368 incl. nested" → normalize.
- M4 PLAN "~680 members" for W1 vs section-02 table sum ~810 → PLAN fix.
- M5 package-README owners unnamed for `core/` (→ content-14) and
  `execution/` (→ content-17) → section 02 fix.
- M6 "content-42 empties pending file" imprecise — file empties by
  content-37; content-42 proves it → section 01 wording (low).
- M7 STATUS step table empty → orchestrator (done).

## Verified consistent

Slug algorithm, doc-path grammar, block-kind legality, nested-type
convention, pending semantics, dg-07↔content-42 dep, enum-constant
exclusion, ~2,550–2,600 member count, 49 total steps.
