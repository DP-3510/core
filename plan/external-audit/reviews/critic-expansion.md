# Critic verdict — EXPANSION review (maturity + docs programs + ci-01)

- Lens: plan-expansion correctness — step schema completeness, dependency/wave sanity, overlap-exclusion accuracy vs sibling initiatives, decision-point gating integrity, ci-01 factual accuracy, roadmap hard-rule preservation, consistency with the approved fix-step content.
- Plan reviewed: `plan/external-audit/PLAN.md`, `sections/02-decision-points.md` (D21–D28 + checklist), `sections/04-maturity-program.md`, `sections/05-docs-ecosystem.md`, `STATUS.md`; cross-checked `sections/01-defect-fixes.md` (ci-01) and prior `reviews/`.
- Target repo verified at: `/home/main/Projects/Repositories/own/sdks/core` @ `main` HEAD `035aeac`; sibling plans `plan/execution-management/`, `plan/nested-progress-bars/`.
- Verdict: **CHANGES** (one blocking scheduling defect + four required minor corrections)

## Findings (severity-ordered)

### F1 — BLOCKING: circular `depends_on` between mat-12 and doc-07

- Locations: `sections/04-maturity-program.md` mat-12 (`depends_on: [mat-10, mat-11, doc-07]`, ~line 196); `sections/05-docs-ecosystem.md` doc-07 (`depends_on: [doc-05, mat-12]`, ~line 125); PLAN.md §10 waves 8 vs 10.
- Evidence: mat-12 lists doc-07 as a dependency while doc-07 lists mat-12 as a dependency — a direct 2-cycle. doc-07's own `inputs`/`goal` state it consumes "the guarantees registry from mat-12", so the real edge is doc-07 → mat-12. The reverse edge appears to come from mat-12's "Docs consistency pass → overlaps doc-* program; consumes their outputs" — but that refers to doc-01..doc-06 outputs, not doc-07 (which cannot exist before mat-12).
- Consequence: the pair is unschedulable; no wave ordering can satisfy both edges. This violates the plan-format rule that steps be ordered through `depends_on`.
- Required correction: remove `doc-07` from mat-12's `depends_on` (keep `[mat-10, mat-11]`; optionally add `doc-06` if the docs-consistency pass should wait for onboarding/versioning docs). Reword mat-12's docs-consistency bullet to say it consumes doc-01..doc-06 outputs and that doc-07 later integrates the guarantees registry. Keep doc-07 → mat-12 unchanged. Wave numbering (mat-12 in wave 8, doc-07 in wave 10) then becomes consistent.

### F2 — Required: ci-01 `touches` cites a non-existent test path

- Location: `sections/01-defect-fixes.md` ci-01 `touches` (~line 250): `core/src/test/java/io/github/dp3510/core/lifecycle/LifecycleControllerModuleTest.java`.
- Evidence: that file does not exist. The actual test is `core/src/test/java/io/github/dp3510/core/execution/LifecycleControllerModuleTest.java` (contains `testConcurrentTransitionsHaveExactlyOneWinner` at :162). The `lifecycle/` test package contains only `ShutdownControllerModuleTest.java`.
- Consequence: `touches` is the conflict-domain declaration used for wave independence and implementer navigation; a wrong path can send a fresh-context agent to create/hunt the wrong file.
- Required correction: change the path to `core/src/test/java/io/github/dp3510/core/execution/LifecycleControllerModuleTest.java`.

### F3 — Required: mat-05 and mat-06 both touch `core/pom.xml` with no ordering

- Locations: `sections/04-maturity-program.md` mat-05 `touches: [core/pom.xml (jacoco report config only — additive), …]`; mat-06 `touches: [core/pom.xml (profiles + surefire groups/excludes), …]`. Neither lists the other in `depends_on`; PLAN.md §10 places both in "Wave 7 (sequential-ish)".
- Evidence: plan-format.md requires same-wave steps to have non-overlapping `touches` domains or be ordered via `depends_on`. Two steps editing the same pom concurrently will conflict.
- Required correction: add `mat-05` to mat-06's `depends_on` (mat-06 already depends on mat-04; mat-05 also depends on mat-04, so this serializes the two pom edits deterministically), or explicitly mark them serialized in PLAN.md §10 wave text.

### F4 — Required: doc-06 vs doc-04 `touches` overlap under the D24 IA

- Locations: `sections/05-docs-ecosystem.md` doc-04 `touches: [docs pages per D24 IA + configuration reference page]`; doc-06 `touches: [docs onboarding page + versioning note]`, `depends_on: [doc-02, doc-03]` — no dependency on doc-04.
- Evidence: both write new pages inside the same not-yet-decided docs tree (D24). The roadmap-B required hierarchy puts onboarding under `development/` and the versioning note could land in the same index/README areas doc-04/doc-02 touch. Distinct filenames are likely but not guaranteed; the plan's own convention treats `docs/**`-level domains conservatively elsewhere (doc-05 explicitly depends on doc-03 AND doc-04).
- Required correction: either add `doc-04` to doc-06's `depends_on`, or narrow doc-06's `touches` to the specific onboarding/versioning filenames once D24 fixes paths (record that narrowing in the step). Low risk either way — flagging because the plan otherwise serializes doc steps carefully.

### F5 — Required (small): roadmap-B "JavaDoc sync for public API" has no owning step

- Location: `sections/05-docs-ecosystem.md` overlap map line ~21 lists "JavaDoc-sync discipline for the 83+11 public interfaces" under "Genuinely NEW work", but no step's `acceptance` assigns it: doc-02 defines the template, doc-03 fills subsystem pages, doc-04 does diagrams/config reference.
- Evidence: roadmap B's requirement list (section 05 header) includes "JavaDoc sync for public API"; the deliverable is real work (auditing/fixing Javadoc on the public surface) and is neither excluded to execution-management nor claimed by a step.
- Required correction: assign it explicitly — either fold "Javadoc coverage/audit of public interfaces" into doc-03's gap-fill scope (it already covers per-subsystem pages) or doc-04, with an acceptance line; or record it as a consciously deferred item with rationale in the overlap map.

## Verified-as-sound items (mandate checklist)

1. **Step schema completeness** — ci-01 and all of mat-01..12, doc-01..07 carry every schema field (`id`, `stage`, `title`, `goal`, `depends_on`, `touches`, `inputs`, `outputs`, `acceptance`, `size`) plus `backward-compat impact`. Acceptance criteria are observable (exact `mvn` commands, artifact paths, count-vs-test assertions). Sizes are sane for near phases; P3–P6 are deliberately EPIC-sized.
2. **EPIC marking** — mat-09..mat-12 and doc-07 are all titled "EPIC … decompose at phase gate" with acceptance criteria requiring a fresh decomposition pass at the phase gate; the deviation is recorded in both STATUS.md and sections/04 header. doc-03 is honestly labeled "EPIC-lite … sub-split at gate if the gap list exceeds ~8 pages". Apart from F1, the dependency DAG is acyclic and wave-consistent (mat-01..08 chain, doc-01→02→03→04→05→06, doc-07 last).
3. **Overlap exclusions accurate** — spot-checked: `plan/execution-management/` STATUS state line reads "APPROVED — EXECUTING" and its PLAN §2/§5 confirm it owns the full `docs/2.0.0/` rewrite ("docs/2.0.0 detailed with examples", DOC-01..10, sections 07–17 covering perf/logging/network/conventions/SDK/release). `plan/nested-progress-bars/` STATUS = CORE_DONE with CORE-08 = TerminalProgress.md nesting docs. The doc-*/mat-* steps consistently "reference, never re-author" those outputs (doc-03 depends on execution-management DOC-* completion; mat-10/mat-11/mat-12 defer API-compat matrix, perf-module runtime config, and release mechanics respectively). No roadmap deliverable found that is both excluded and needed — except the JavaDoc-sync gap in F5.
4. **D21–D28 genuinely gated** — all eight are build/compat-sensitive (new Maven profiles, test-scoped deps JCStress/jqwik/PIT/JMH, docs IA affecting every doc-* path, CI doc-validation, vuln/SBOM tooling, reproducible-builds scope), all marked OPEN in both the section headers and the §13/§02 checklists, and each maps to the correct gating step(s): D21→mat-06 (+mat-05 thresholds, mat-05 itself ungated as reporting-only — justified), D22→mat-07 optional, D23→mat-08 optional, D24→doc-02→doc-03..07 (transitive), D25→doc-05, D26→mat-11, D27→mat-10, D28→mat-12. D17 correctly noted as additionally gating mat-10's API-compat part. None silently decided.
5. **ci-01 factual accuracy** — both named tests exist (`ExecutionWorkerPoolAndSchedulerTest.java:509`, `LifecycleControllerModuleTest.java:162`); commits `2e37adc` ("Fixed lifecycle race test to use sink transition targets") and `035aeac` ("Fixed CI-order-sensitive test isolation issues") are real and are the two most recent commits on HEAD, hardening exactly those tests; the step's conditional-investigation design (verify green run → investigate only on reproduction, no speculative fixes, production races escalate) is the correct posture. One caveat (non-blocking): the reported CI failure timestamp 2026-12-15T22:07Z is ~1h *after* those hardening commits' author timestamps (22:04/22:09 +0100 ≈ 21:0xZ), so "stale run" is plausible but not proven — ci-01's design already handles either outcome.
6. **Roadmap hard rules preserved** — PLAN.md §1/§2 and both section headers restate: architecture preserved, backward compat fundamental, evidence-based, no speculative changes, incremental phases with exit criteria, approval before architectural changes. mat-09's "possibly core/src/main (only test seams — no behavior change without escalation)" and doc-05's "recommend advisory-first" honor the approval-before-change rule.
7. **No contradiction with approved fix-step content** — mat-01 correctly depends on fix-13 (post-fix baseline); mat-03 depends on all fix-01..11 + ci-01 and is explicitly a residual sweep, not a re-do; fix-12 remains the sole owner of audit-driven behavior-change docs and doc-03 depends on it; D7/D10/D18/D19/D20 resolutions are referenced consistently (mat-03 inputs, doc-03 post-fix-05 cap note). PLAN.md §10 wave ordering matches the section-level `depends_on` except for the F1 cycle.

## Open questions / unverified assumptions

- Whether the 2026-12-15T22:07Z CI run was actually on a pre-`035aeac` commit cannot be verified from the repo alone; ci-01's acceptance handles both cases, so this does not block.
- execution-management's STATUS header line says `STATUS: IN_REVIEW` while its state line says `APPROVED — EXECUTING`; external-audit's "APPROVED-EXECUTING" label matches the state line and the observed executing step table — treated as accurate enough, noted for the orchestrator's merge-order awareness (publication is on `dev` while execution-management works branch `2.0.0-beta-01`; doc-03's external dependency is prose-only, which is acceptable since cross-initiative step ids cannot appear in `depends_on`).

## Required revision summary

Fix F1 (break the mat-12↔doc-07 cycle — remove doc-07 from mat-12 `depends_on`), F2 (correct ci-01 test path to `execution/LifecycleControllerModuleTest.java`), F3 (serialize mat-05→mat-06 pom edits), F4 (order or narrow doc-06 vs doc-04), F5 (assign JavaDoc-sync ownership). All are small, localized edits; a focused re-check of the touched lines suffices — no full re-critique round needed unless the planner's revision introduces new content.
