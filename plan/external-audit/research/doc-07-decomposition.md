# doc-07(+doc-08) decomposition — P6 docs maintenance EPIC + migration completion (phase-gate plan)

Scope: `sections/05-docs-ecosystem.md` Step doc-07 (EPIC, ~lines 174-185): "Roadmap-B
P6 exit criteria: documented maintenance process (who reviews doc PRs, freshness
markers per page, quarterly audit cadence), integrated with the doc-validation CI
from doc-05 and the guarantees registry from mat-12." `depends_on: [doc-05, mat-12]`
— both APPROVED (STATUS.md). This document is the fresh planning pass required by
the doc-07 acceptance gate ("decomposes if the process needs tooling"); it
decomposes doc-07 AND resolves the orchestrator-flagged scope gap recorded in
`research/mat-12-doc07-handoff.md` §2 and the STATUS.md deviation log
(2026-12-17).

## 0. Inputs verified at gate time

- **Spec** (`sections/05-docs-ecosystem.md` doc-07): minimum deliverable = documented
  maintenance process + links; tooling (e.g. freshness lint) only via phase-gate
  decomposition — this document IS that decomposition.
- **mat-12 handoff** (`research/mat-12-doc07-handoff.md`, APPROVED chain mat-12a..e):
  guarantees registry at `docs/testing/guarantees-registry.md` (61 entries,
  `Last verified` footer `2.0.0-beta-01-SNAPSHOT — 2026-12-17`, honest
  covered/partial/documented-limitation statuses — never silently upgrade
  `partial` rows); versioning conventions in `docs/development/versioning.md`
  (stale-page definition + doc-07 ownership already assigned there, lines ~48-58);
  blocking CI gate `tools/docs/check-docs.sh` (markdownlint + check-links +
  check-mermaid; `check-links.py` `PLANNED_TARGETS = {docs/guides,
  docs/operations}` known-violations mechanism at lines 36-39, 242-279);
  "uncommitted on dev" annotation sweep owed at §17 publication (convention to be
  owned going forward); `docs/MIGRATION_MAP.md` lacks a status column.
- **Migration scope reality** (`docs/MIGRATION_MAP.md`, `docs/README.md`,
  `research/docs-consistency-report.md` §5): ~190 markdown files remain under
  frozen `docs/2.0.0/`; only `architecture/` (doc-04b) was fully migrated plus
  doc-03/04/06 gap-fill pages. Still pending per the map: `usage/` (8) →
  `guides/`, `integration/` (5) → `guides/integration/`, root
  `getting-started.md`/`migration.md` → `guides/`, `known-issues.md`/
  `platform-support.md`/`usage/terminal.md` → `operations/`,
  `execution/` (10) / `performance/` (10) / `network/` (2) / `logging/` (4) /
  `terminal/` (1) → `core/` subdirs, `conventions/` (4) →
  `reference/conventions/`, `components/` (42) → split `api/`+`core/`,
  `arguments/` (115 = 102 var pages + group READMEs) →
  `reference/configuration/variables/` + 8 group READMEs, root `README.md`
  superseded by `docs/README.md`.
- **Standards**: `docs/DOCUMENTATION_STANDARDS.md` (copy-not-move, `Last
  verified` footer, one canonical owner per fact, no deprecated stubs);
  `docs/templates/subsystem-page.md`; `docs/README.md` IA table + reading
  order + known-violation HTML comment (lines 31-40) currently routes new
  readers through `docs/2.0.0/`.

## 1. Decision: migration scope → NEW step doc-08 (not a doc-07 amendment)

**Recommendation: create `doc-08` — "Complete the docs/2.0.0 → evergreen
migration" — as a sibling step in `sections/05-docs-ecosystem.md`, and keep
doc-07 strictly process work.** Rationale:

1. **Different work class, different review profile.** doc-07's spec is process
   authoring (cadence, ownership, lint rules, registry integration) — small,
   judgment-heavy, reviewed as prose+tooling. The migration residual is ~190
   files of bulk copy-verify-repoint work with per-page factual re-verification
   against post-UR source — high volume, mechanical-but-risky (stale class names,
   renamed commands, drifted env vars are exactly what mat-12c found in the pages
   that DID land). Folding both into one EPIC would produce an unreviewable
   mega-step and blur the doc-07 acceptance criterion.
2. **Independent parallelism.** doc-08 touches `docs/{guides,operations,core,
   reference,api}/` + `check-links.py`; doc-07 touches `docs/development/` (or a
   top-level process page), `tools/docs/` freshness checker, `CONTRIBUTING.md`.
   They can run concurrently in separate waves — an amendment would serialize
   ~190 pages of copying behind process-doc review for no benefit.
3. **Clean dependency story.** doc-07's process doc must describe the
   steady-state maintenance regime; it does not need the migration finished to
   be written (freshness markers, cadence, and review ownership apply identically
   to copied and native pages). Conversely doc-08 benefits from doc-07's
   freshness-lint rules existing so copied pages are born compliant — but that
   is a soft ordering preference, not a hard dep; the `Last verified` footer
   rule already exists in DOCUMENTATION_STANDARDS.md.
4. **Spec fidelity.** doc-07's goal text names only maintenance process;
   amending it would require rewriting the approved spec record. A new doc-08
   row keeps doc-07's spec intact and gives the residual scope an owning step —
   exactly what the orchestrator flag and mat-12 handoff §2 demand.
5. **MIGRATION_MAP lifecycle.** The map is "deleted when the migration
   completes"; making doc-08 the executing step gives the map a single owner
   for its status column and final reconciliation, which doc-07 (a process
   step) should not absorb.

**Alternative rejected:** folding copies into doc-07 — rejected per points 1-2;
it would also force doc-07's "minimum deliverable = process doc" acceptance to
be re-litigated mid-flight.

**Orchestrator action required:** this decomposition assumes the orchestrator
adds a `doc-08` row to `sections/05-docs-ecosystem.md` + STATUS.md/PLAN.md wave
table (suggest wave parallel to doc-07, depends_on `[doc-02, doc-05]` — the map
and the CI gate; doc-03/04/06 already landed and are inputs not deps).

## 2. Sub-steps

Six sub-steps total: `doc-07a`, `doc-07b` (process + tooling) and
`doc-08a`..`doc-08d` (migration execution + reconciliation). All are
docs/tools work — **zero production-code changes**; the only non-docs file
touched is `tools/docs/check-links.py` (PLANNED_TARGETS removal) and possibly
`CONTRIBUTING.md` (one pointer line).

### Wave A — parallel-safe (disjoint file sets)

#### doc-08a — Migrate consumer-facing pages → `guides/` + `operations/`
- goal: copy + verify the consumer/operator surface per MIGRATION_MAP rows:
  `usage/` (8 pages) → `guides/` keeping names; `integration/` (5) →
  `guides/integration/`; root `getting-started.md`, `migration.md` → `guides/`;
  `known-issues.md`, `platform-support.md`, `usage/terminal.md` → `operations/`.
  Each copied page: `Last verified` footer per DOCUMENTATION_STANDARDS.md,
  factual claims re-verified against CURRENT `dev` source (post-UR rename wave —
  highest drift risk per mat-12c §4), template check, mermaid blocks validated.
  `guides/` + `operations/` READMEs authored as area indexes. `docs/2.0.0/`
  originals untouched (copy semantics).
- touches: `docs/guides/**` (new), `docs/operations/**` (new),
  `docs/MIGRATION_MAP.md` (status column — see doc-08d note; this step marks its
  rows), `STATUS.md`.
- inputs: `docs/2.0.0/{usage,integration,getting-started.md,migration.md,
  known-issues.md,platform-support.md}`, `docs/MIGRATION_MAP.md`,
  `docs/DOCUMENTATION_STANDARDS.md`, `docs/templates/`,
  `tools/docs/check-docs.sh`.
- acceptance:
  - Every MIGRATION_MAP row for these sources marked migrated in the status
    column (column added by this step if doc-08d hasn't landed — first doc-08
    step to run adds it; see §4 ordering note).
  - Every copied page has a `Last verified` footer and passes
    `bash tools/docs/check-docs.sh` (the two `PLANNED_TARGETS` known-violations
    for `docs/guides` + `docs/operations` remain VALID until doc-08d removes
    them — links now resolve to real dirs, which is fine; known-violation
    exclusion is by path prefix, not existence).
  - Zero edits under `docs/2.0.0/`; `docs/README.md` reading-order still routes
    through `2.0.0/` until doc-08d rewrites it (acceptable transitional state —
    recorded, not a defect).
  - Spot-check minimum: every `$ command`, env var, and class name in copied
    pages diffed against `core/src/main/java` (mat-12c sweep method).
- size: M (~20 pages).
- deps: doc-02 artifacts (landed). Parallel-safe vs doc-08b, doc-07a, doc-07b.
- backward-compat impact: none.

#### doc-08b — Migrate feature deep-dives → `core/` subdirs
- goal: copy `execution/` (10), `performance/` (10), `network/` (2),
  `logging/` (4), `terminal/` (1) → `core/{execution,performance,network,
  logging,terminal}/` per map; keep `examples/` subtrees; cross-link from the
  existing `core/` gap-fill pages and the components-split targets doc-08c will
  place (links may be added by doc-08c where it owns the target pages —
  coordinate via MIGRATION_MAP status, not by editing each other's files).
- touches: `docs/core/{execution,performance,network,logging,terminal}/**`
  (new), `docs/core/README.md` (deep-dive paragraph flips from future-tense to
  populated — the exact residual named in mat-12 handoff §2),
  `docs/MIGRATION_MAP.md` (status), `STATUS.md`.
- inputs: same as doc-08a + `docs/core/README.md` current content.
- acceptance: same shape as doc-08a — footers, check-docs green, zero
  `docs/2.0.0/` edits, identifier/env-var/command sweep clean, map rows marked.
- size: M (~27 pages + examples trees).
- deps: doc-02 artifacts. Parallel-safe vs doc-08a (disjoint dirs), doc-07a/b.
  NOT parallel-safe vs doc-08c on `docs/core/` index files — doc-08c is
  serialized after this step.
- backward-compat impact: none.

#### doc-07a — Maintenance process page + review/freshness ownership
- goal: author the documented maintenance process (doc-07's core deliverable).
  Recommended location: `docs/development/maintenance.md` (new page, indexed
  from `docs/development/README.md`) — alternatively top-level
  `docs/MAINTENANCE.md` if the implementer judges it cross-audience; either way
  it must be reachable from `docs/README.md` and `CONTRIBUTING.md`.
  Content outline (§3.1). Also add the one-line `CONTRIBUTING.md` pointer to
  the doc-check + freshness requirements for doc-touching PRs.
- touches: `docs/development/maintenance.md` (new) or `docs/MAINTENANCE.md`,
  `docs/development/README.md` (index row), `docs/README.md` (rules/reading
  pointer — coordinate: doc-08d also edits this file; assign the maintenance
  link line to whichever lands second, or keep doc-07a's edit to the
  `development/` row only and let doc-08d add the process link),
  `CONTRIBUTING.md` (pointer), `STATUS.md`.
- inputs: `docs/development/versioning.md` (stale-page rules — do NOT
  contradict; this page operationalizes them), `docs/DOCUMENTATION_STANDARDS.md`,
  `docs/testing/guarantees-registry.md` (consumption contract),
  `tools/docs/check-docs.sh`, mat-12 handoff §5 (uncommitted-annotation
  convention).
- acceptance:
  - Page documents: doc-PR review ownership (who approves doc changes — repo
    maintainer per AGENTS/STYLE_GUIDE; doc PRs reviewed like code, no
    docs-only auto-merge), freshness marker semantics (`Last verified` =
    claims re-verified against source, per DOCUMENTATION_STANDARDS.md), stale-
    page list ownership (the quarterly audit owns the stale list; behavior-
    changing steps own same-change updates per versioning.md), quarterly audit
    cadence (what the audit runs: check-docs.sh + freshness lint from doc-07b +
    registry status review + MIGRATION_MAP/doc-README drift check), guarantees-
    registry integration (registry `Last verified` footer is the freshness
    anchor; `partial`/`documented-limitation` rows are honest markers — audits
    may upgrade them ONLY with new proving-test evidence, never silently),
    and the "uncommitted on dev" annotation convention going forward
    (annotations are true-while-uncommitted; the §17 publication sweep owns
    removal — maintenance page records this so future pages don't invent a
    second convention).
  - Every factual claim in the page verified (commands, file paths, CI job
    names); `check-docs.sh` green.
- size: S–M (one page + two pointer edits).
- deps: doc-05, mat-12 (satisfied). Parallel-safe vs all doc-08 sub-steps
  (disjoint files except the noted `docs/README.md` coordination).
- backward-compat impact: none.

#### doc-07b — Freshness lint: extend the check-docs suite
- goal: the "freshness lint" the doc-07 spec allows via decomposition — NOT a
  parallel suite. Add a 4th stage to `tools/docs/check-docs.sh` (e.g.
  `tools/docs/check-freshness.py`): every committable `docs/**/*.md` page must
  (a) end with a `**Last verified:**` footer parseable as
  `<version> — <YYYY-MM-DD>`, (b) have a marker date not older than a configurable
  threshold (default suggestion: warn-at-180d / fail-at-365d — implementer picks
  and documents; frozen `docs/<version>/` trees are EXEMPT from staleness but NOT
  from footer-presence if they carry one — simplest honest rule: staleness check
  applies to evergreen top-level dirs only, per versioning.md), (c) the
  guarantees registry's `Status` column values restricted to the documented
  enum (covered/partial/documented-limitation) so audits can't invent statuses.
  Wire the script into `check-docs.sh` after check-mermaid; update the ci.yml
  `docs` job comment if it enumerates stages. Add the lint's own behavior to
  doc-07a's page if 07a hasn't landed (ordering note §4).
- touches: `tools/docs/check-freshness.py` (new), `tools/docs/check-docs.sh`,
  possibly `.github/workflows/ci.yml` (comment only — the job already runs the
  script), `docs/development/maintenance.md` (one paragraph, only if 07a landed
  first — otherwise doc-08d/07a-followup adds it), `STATUS.md`.
- inputs: `tools/docs/{check-docs.sh,check-links.py,list-md-files.sh}`,
  `docs/DOCUMENTATION_STANDARDS.md` footer spec, `docs/development/versioning.md`
  evergreen-vs-frozen rule, mat-12 handoff §4.
- acceptance:
  - `bash tools/docs/check-docs.sh` runs the new stage and stays green on the
    CURRENT tree (this forces either compliant footers everywhere or an
    explicit, documented exemption list — implementer must not silently
    whitelist; any exemption is enumerated in the script header + maintenance
    page).
  - Negative test demonstrated once (e.g. temp file with bad/missing footer →
    non-zero exit) and recorded in the review evidence.
  - ci.yml `docs` job unchanged in behavior (still one script invocation).
- size: S–M.
- deps: doc-07a preferred (page documents the lint) but not hard — can land
  first with the maintenance page updated by doc-08d or a follow-up edit.
  Parallel-safe vs doc-08* (disjoint files; `docs/README.md` untouched).
- backward-compat impact: none (CI gate tightened only for docs tree).

### Wave B — serialized (shared `docs/core/`, `docs/README.md`, MIGRATION_MAP)

#### doc-08c — Migrate `reference/` + `components/` split
- goal: the two heaviest map rows.
  1. `conventions/` (4) → `reference/conventions/` verbatim-ish + footers
     (canonical-owner rule preserved).
  2. `arguments/` (115: 102 per-var pages + group READMEs) →
     `reference/configuration/variables/<group>/` with the uniform group-README
     convention (backfill the 8 groups whose source coverage is only the master
     `arguments/README.md` table, per map notes); cross-link the consolidated
     `reference/configuration/README.md` (doc-04a) index to the variables tree.
  3. `components/` (42) split per map detail table: framework-internal modules →
     `core/{modules,bootstrap,...}` sub-areas; public utility surface → `api/`
     pages cross-checked against the real `interfaces/`/`spi/` contracts (the
     map leaves the api/core call for ~11 utility pages "decided when api/
     pages are authored" — doc-03c Javadoc retrofit is now landed, so decide
     against current source and record each borderline page's target in the
     status column).
- touches: `docs/reference/conventions/**`, `docs/reference/configuration/
  variables/**` + its README, `docs/core/{modules,bootstrap,...}/**` additions,
  `docs/api/**` additions, `docs/MIGRATION_MAP.md` (status + borderline
  decisions), `STATUS.md`.
- inputs: `docs/2.0.0/{conventions,arguments,components}/`,
  `docs/api/` contract pages (post-doc-03c), `docs/reference/configuration/
  README.md`, MIGRATION_MAP split table.
- acceptance: same copy-verify shape; PLUS the 42 components each have a
  recorded target (no page silently dropped); the `arguments/` → `variables/`
  move preserves every env var name 1:1 (mechanical diff of var names vs
  `builders/env/*` source literals — the doc-06 verification method).
- size: L (~160 pages, but ~140 are mechanical per-var copies).
- deps: doc-08b (shares `docs/core/` tree — serialize to avoid index/dir
  conflicts). Parallel-safe vs doc-07a/b.
- backward-compat impact: none.

#### doc-08d — Migration reconciliation: indexes, map status, known-violations
- goal: close out the migration.
  1. `docs/README.md`: flip every IA `Status` cell to populated, rewrite the
     reading order to route through evergreen pages first (`guides/
     getting-started.md` → `guides/` → `core/execution/` quickstart, etc.),
     remove the transition-status blockquote + known-violation HTML comment.
  2. `tools/docs/check-links.py`: remove `docs/guides` + `docs/operations` from
     `PLANNED_TARGETS` (dirs now exist — keeping them would mask real broken
     links); re-run `check-docs.sh` green.
  3. `docs/MIGRATION_MAP.md`: complete the status column (every row migrated /
     superseded / exempt-with-reason — root `README.md` row = superseded by
     `docs/README.md` content port); do NOT delete the file (versioning.md:
     deleted at release cut when `docs/<version>/` snapshot is produced and
     inbound links repointed — that is §17 publication scope, not this step).
  4. `docs/2.0.0/README.md` + root pages: leave frozen; optionally add nothing
     (frozen tree is not edited — the evergreen index supersedes it).
  5. Update `docs/development/versioning.md` stale-page section pointer if
     doc-07a's maintenance page exists (one-line link, coordinate ordering).
- touches: `docs/README.md`, `tools/docs/check-links.py`,
  `docs/MIGRATION_MAP.md`, `docs/development/versioning.md` (optional line),
  `STATUS.md`.
- inputs: completed doc-08a/b/c outputs, doc-07a page (if landed).
- acceptance:
  - `check-docs.sh` green with ZERO known-violations exclusions for docs dirs.
  - `docs/README.md` contains no `*planned*` cells and no `docs/2.0.0/`-first
    reading order for evergreen-covered topics.
  - MIGRATION_MAP status column complete; file retained per versioning.md.
  - Zero `docs/2.0.0/` edits.
- size: S.
- deps: doc-08a, doc-08b, doc-08c (all map rows resolved). Parallel-safe vs
  doc-07b (disjoint: tools/docs/check-freshness.py vs check-links.py — both in
  tools/docs/ but different files; check-docs.sh itself is only edited by 07b,
  so no conflict).
- backward-compat impact: none.

## 3. Content outlines

### 3.1 doc-07a — `docs/development/maintenance.md` outline

1. **Scope** — what "maintenance" covers: evergreen `docs/` top-level tree only;
   `docs/<version>/` frozen snapshots are exempt (link versioning.md).
2. **Freshness markers** — `Last verified` footer semantics verbatim from
   DOCUMENTATION_STANDARDS.md; update ONLY on re-verification; behavior-changing
   PRs update affected pages in the same change (drift = defect).
3. **Stale-page list ownership** — the quarterly audit produces/owns the stale
   list (pages whose marker predates cited behavior or whose source anchors are
   gone); individual steps never self-declare staleness in a vacuum — they fix
   or flag via the audit.
4. **Review ownership** — doc PRs are code-reviewed like source (same
   maintainer review path; STYLE_GUIDE + DOCUMENTATION_STANDARDS are the
   checklist); no docs-only bypass; `check-docs.sh` is the objective gate.
5. **Quarterly audit cadence** — checklist: (a) `bash tools/docs/check-docs.sh`
   incl. freshness lint; (b) stale-page sweep by `Last verified` age +
   spot re-verification of oldest pages against source; (c) guarantees-registry
   status review — `partial` rows get a proving-test hunt or stay honestly
   partial; `documented-limitation` rows re-open only on new evidence;
   (d) IA drift check — `docs/README.md` statuses vs actual dirs,
   MIGRATION_MAP status column, reading-order validity; (e) output = audit
   note appended to the audit's research/STATUS record + fixes landed as normal
   reviewed doc PRs.
6. **Guarantees-registry integration** — registry is the canonical
   guarantee→code→test map; audits consume its `Last verified` footer as the
   freshness anchor; registry updates follow the same review rules; the
   published page (`docs/testing/guarantees-registry.md`) is canonical, the
   research draft is audit-depth only (never linked from docs/).
7. **Annotation conventions** — "uncommitted on dev" markers are true-while-
   uncommitted; §17 publication owns the sweep; do not proliferate ad-hoc
   status annotations — use `Last verified` + registry Status instead.
8. **Versioning interplay** — pointer to versioning.md for release-cut
   reconciliation and MIGRATION_MAP deletion timing.

### 3.2 doc-07b — freshness lint rules (check-freshness.py)

- Stage order in check-docs.sh: markdownlint → check-links → check-mermaid →
  check-freshness (last; cheapest-to-run order preserved).
- Rules: footer presence + parse; `Last verified` version string non-empty;
  date within threshold (evergreen dirs only); registry Status enum check
  (scoped to `docs/testing/guarantees-registry.md` table cells — keep the check
  narrow and documented, not a generic markdown parser).
- Exemptions: `docs/2.0.0/**` and any `docs/<version>/**` frozen trees;
  `docs/MIGRATION_MAP.md`, `docs/DOCUMENTATION_STANDARDS.md`,
  `docs/README.md` meta-pages IF they lack footers today — implementer must
  either add footers (preferred, standards say "every page") or enumerate
  exemptions explicitly in the script header AND the maintenance page.
- Output style: match existing stages — summary line
  `check-freshness: OK (N files scanned, M exemptions)`; non-zero on violation.

### 3.3 doc-08 migration execution plan (per sub-step, uniform)

For each map row: copy file → adjust links (relative paths change depth) →
add/refresh `Last verified` footer → verify claims vs current source (commands
vs `CommandSetterModule`, env vars vs `builders/env/*`, class names vs
post-UR tree, `$` commands vs registrations) → mermaid blocks through
check-mermaid → mark MIGRATION_MAP status → run `check-docs.sh` before commit.
Batch order inside doc-08c: conventions → arguments (largest, most mechanical)
→ components split last (needs api/core decisions). Per-step review = one
review file per sub-step under `plan/external-audit/reviews/` per house norm.

## 4. Execution order & parallel-safe waves

```
Wave A (parallel, 4 lanes):
  doc-08a  guides/+operations/            (docs/guides, docs/operations, MAP)
  doc-08b  core/ deep-dives               (docs/core/*, core/README, MAP)
  doc-07a  maintenance process page       (docs/development/, CONTRIBUTING,
                                          docs/README dev-row only)
  doc-07b  freshness lint                (tools/docs/check-freshness.py,
                                          check-docs.sh, ci.yml comment)

Wave B (serialized after 08b):
  doc-08c  reference/ + components split  (needs 08b's core/ tree settled;
                                          largest step — may itself be
                                          split 08c1/08c2 at dispatch if
                                          review size demands)

Wave C:
  doc-08d  reconciliation                 (after 08a+08b+08c; touches
                                          docs/README.md, check-links.py,
                                          MIGRATION_MAP final statuses)
```

Ordering notes:

- doc-07b before doc-08 completion is FINE and desirable: copied pages land
  born-compliant. If doc-08 lands first, doc-07b's first run will flag any
  non-compliant copied page — that is the lint working, not a conflict.
- `docs/README.md` is touched by doc-07a (dev-row link at most), doc-08a/b/c
  (status cells optional — recommended: leave IA cells to doc-08d only), and
  doc-08d (full rewrite). Rule: **doc-08a/b/c do NOT edit docs/README.md**;
  doc-07a limits itself to the `development/` row + a maintenance pointer;
  doc-08d owns the final IA/reading-order rewrite. This removes the only
  multi-writer file in Wave A.
- `docs/MIGRATION_MAP.md` status column: first doc-08 step to execute adds the
  column; all doc-08 steps append their rows' statuses; doc-08d verifies
  completeness. Single-column appends by parallel writers are merge-safe if
  each step owns distinct rows (they do — disjoint source dirs).
- doc-08c is the only step that may need internal splitting at dispatch
  (components-split decisions are judgment calls; arguments/ is mechanical).
  If split: 08c1 = conventions+arguments, 08c2 = components split — same wave
  order, 08c2 after 08c1 only if api/core index files collide.

## 5. Spec-coverage check vs doc-07 acceptance

| doc-07 spec requirement | Covered by |
|---|---|
| documented maintenance process | doc-07a |
| who reviews doc PRs | doc-07a §4 outline |
| freshness markers per page | doc-07a + doc-07b enforcement |
| quarterly audit cadence | doc-07a §5 outline |
| integrated with doc-05 CI | doc-07b extends check-docs.sh (same suite, ci.yml docs job) |
| integrated with mat-12 guarantees registry | doc-07a §6 outline; registry footer consumed by doc-07b |
| "decomposes if the process needs tooling" | doc-07b IS the sanctioned tooling sub-step |
| minimum deliverable = process doc + links | doc-07a alone satisfies; 07b/08* are the decomposed extras |
| orchestrator migration-scope flag | resolved by §1 decision → doc-08a..d |
| mat-12 handoff residuals | MIGRATION_MAP status column (08a-d), core/README future-tense flip (08b), uncommitted-annotation convention (07a §7), PLANNED_TARGETS cleanup (08d) |

## 6. Risks / open items for the orchestrator

1. **doc-08 row must be added** to `sections/05-docs-ecosystem.md` + STATUS.md +
   PLAN.md waves (suggest `depends_on: [doc-02, doc-05]`, wave parallel to
   doc-07). Without it the residual scope remains unowned — the exact defect
   mat-12c flagged.
2. **Threshold choice in doc-07b** (180d warn / 365d fail suggested) is a
   policy decision — reviewer should confirm or adjust at doc-07b review;
   recorded here as implementer-discretion with documentation requirement.
3. **components/ api-vs-core borderline pages** (~11 utility pages per map
   note) require per-page decisions against current `api/` contracts —
   doc-08c must record each decision in MIGRATION_MAP; escalate to orchestrator
   only if a page fits neither tree.
4. **"uncommitted on dev" sweep** remains a §17 publication-time task
   (handoff §5) — doc-07a only codifies the convention; do not schedule the
   sweep here.
5. **mat-12 GAP/OPS items** (GAP-1..7, OPS-1..3 in handoff §6) are
   program-level, NOT doc-07/doc-08 scope — they stay on the orchestrator's
   decision list; this decomposition deliberately does not absorb them.
