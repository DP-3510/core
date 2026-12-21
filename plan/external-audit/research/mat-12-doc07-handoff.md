# mat-12 → doc-07 handoff note

Produced by mat-12e (final sub-step of the mat-12 P6 maturity close-out EPIC,
`research/mat-12-decomposition.md`). doc-07 (`sections/05-docs-ecosystem.md`
Step doc-07, ~lines 174-185) is the docs-maintenance EPIC — `depends_on:
[doc-05, mat-12]` — and is now unblocked: every mat-12 input it consumes has
landed. This note records what doc-07 inherits and the decisions it must make
at its phase gate.

## 1. Guarantees registry — location and format for mechanical consumption

- **Published page (evergreen):** `docs/testing/guarantees-registry.md`
  (mat-12a), indexed from `docs/testing/README.md` and the `docs/README.md`
  testing row (populated). Condensed 4-column tables —
  `Guarantee | Enforcing code | Proving test(s) | Status` — 61 entries across
  8 domains. Rollup: 48 covered / 5 partial / 8 documented-limitation.
  Carries the standard `Last verified` footer (`2.0.0-beta-01-SNAPSHOT —
  2026-12-17`) per `docs/DOCUMENTATION_STANDARDS.md`, so doc-07's freshness
  checks can consume it mechanically.
- **Research draft (audit depth):** `research/guarantees-registry.md` — same
  61 entries with claim IDs, verified `file:line` anchors, STATUS.md step-id
  evidence. `plan/` is gitignored; the published page references it as inline
  code (doc-05 precedent — never link to it).
- **Status semantics:** `partial` rows are honest thin-evidence markers
  (G-CON-06, G-MEM-08, G-NET-02, G-API-04, G-API-06) — doc-07 must not
  silently upgrade them; `documented-limitation` rows carry recorded decisions
  (D5, OUTPUT_LOCK design, D13 String-escape boundary, G-BLD-07
  non-bit-reproducibility, etc.).
- **Related evidence:** `research/feature-test-matrix.md` (mat-04, 229 rows —
  the registry cross-references its IDs rather than re-deriving coverage);
  `research/reproducible-builds-evidence.md` (mat-12b); `research/
  docs-consistency-report.md` (mat-12c); `research/mat-12-exit-evidence.md`
  (mat-12d).

## 2. Docs-consistency findings + the docs/2.0.0 migration scope gap

`research/docs-consistency-report.md` (mat-12c, APPROVED): `check-docs.sh`
green before and after; 5 evergreen fixes applied (docs/README.md IA cells,
module-dependency-graphs REN-04 command names, api/interfaces/logging.md +
api/README.md UR-wave drift, registry.md ur-01..20). Zero `docs/2.0.0/` edits.

**ORCHESTRATOR-FLAGGED GAP (decision required at doc-07 gate):** the residual
migration scope has **no owning step**. Most of the frozen `docs/2.0.0/` tree
was never copied into the evergreen `docs/` tree by doc-03..06 — per
MIGRATION_MAP still pending: `usage/`→`guides/`, `integration/`→
`guides/integration/`, `getting-started.md`/`migration.md`→`guides/`,
`known-issues.md`/`platform-support.md`/terminal-usage→`operations/`,
`execution/`/`performance/`/`network/`/`logging/`/`terminal/` deep-dives→
`core/` subdirs, `conventions/`→`reference/conventions/`, `components/` split
→`api/`+`core/`, `arguments/` per-var pages→`reference/configuration/
variables/` + 8 group READMEs. doc-07's spec covers maintenance
cadence/freshness/review ownership — NOT migration copies. **doc-07's phase
gate must decide: (a) new step `doc-08` (migration completion), or (b)
explicit scope amendment folding the copies into doc-07.** Already flagged in
STATUS.md deviation log (2026-12-17 orchestrator mat-12c flag).

Secondary residuals from the same report: `docs/MIGRATION_MAP.md` has no
status column (doc-07 recommended to add per-row status when consuming the
map); `docs/core/README.md` deep-dive paragraph stays future-tense until item
above lands.

## 3. Versioning conventions

`docs/development/versioning.md` (doc-06, APPROVED) is the evergreen
convention page: top-level `docs/` tree vs frozen `docs/<version>/`
snapshots, copy-not-move migration rule, release-cut reconciliation, stale-
page removal ownership (doc-07), `Last verified` footer semantics. doc-07's
maintenance process must align with it — do not contradict it.

## 4. check-docs CI gate

`bash tools/docs/check-docs.sh` = blocking gate (markdownlint-cli2 +
check-links.py + check-mermaid.mjs; `tools/docs/` pins
markdownlint-cli2@0.24.2 + mermaid-cli@12.2.0 via package-lock). Runs as the
required `docs` job in `.github/workflows/ci.yml` (doc-05, D25(b)). Current
state: 258 files, 0 lint issues, links OK with 2 documented known-violations
(`docs/guides/`, `docs/operations/` — planned dirs pending the migration
scope above), 20 mermaid blocks OK. doc-07 freshness lint (if decomposed)
extends this suite, not a parallel one.

## 5. "Uncommitted on dev" annotation sweep — publication-time task

Evergreen pages carry literally-true `uncommitted on dev` annotations today
(e.g. `docs/api/interfaces/registry.md`, mat-12a testing pages) because the
whole initiative is uncommitted on `dev`. These must be swept at the §17
publication commit (exec-mgmt `sections/17-verification-publication.md` §4) —
recorded in STATUS.md deviation log + docs-consistency-report §5.4. Not a
doc-07 deliverable per se, but the maintenance process should own the
convention going forward.

## 6. Open items needing decisions (from mat-12-exit-evidence.md)

Program-level exit criterion is **NOT YET SATISFIED** — P0/P1 MET, P2 MET
except GAP-4, P3 OPEN (mat-09d/e/f wave), P4/P5 PARTIAL. Residuals for the
orchestrator/user (full detail in `research/mat-12-exit-evidence.md` §GAP/OPS):

- **GAP-1** dependency convergence NOT delivered (no versions-maven-plugin /
  enforcer requireUpperBoundDeps / convergence audit) — needs gated
  build-change sub-step or explicit deferral (mat-12b escalation).
- **GAP-2** japicmp advisory→required flip (D17 post-baseline) unscheduled.
- **GAP-3** `research/compat-matrix.md` (mat-10 touches artifact) never
  produced — produce doc or amend spec record.
- **GAP-4** D22 JCStress/property-based testing resolved IMPLEMENT but zero
  scheduled steps/deps.
- **GAP-5** P3 incomplete — mat-09d/e/f pending/in-flight + EPIC-exit
  verification (`clean verify` + `-Pall-tests` + soak invariants).
- **GAP-6** P5 profiling (JFR/async-profiler) + regression-threshold policy
  undelivered (baseline §10 self-recorded).
- **GAP-7** mat-12c report was pending at mat-12d authoring time — RESOLVED
  (report landed, APPROVED); kept here for traceability.
- **OPS-1** NVD_API_KEY repo secret must be added by repo admin to activate
  the dep-check schedule lane.
- **OPS-2** `LxSubtaskInt`/`LxBatchGeneratorInt` dead/reserved consumer
  contracts — reserved/deprecate/remove decision (mat-07 escalation).
- **OPS-3** Publication-time re-verification (`clean verify` + `clean install`
  + release-shape dry run + SDK re-verify) pending by design.

## 7. doc-07 unblocked — what it still owns

Per spec: documented maintenance process (doc-PR review ownership, per-page
freshness markers, quarterly audit cadence) integrated with the doc-05 CI
gate and the mat-12 guarantees registry; minimum deliverable = process doc +
links; tooling (e.g. freshness lint) only via phase-gate decomposition.
Suggested consumption points: registry `Last verified` footer as the
freshness-marker mechanism, `docs/MIGRATION_MAP.md` status column, and the
§2 migration-scope decision above.
