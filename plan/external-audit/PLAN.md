# PLAN — external-audit

- slug: `external-audit`
- created: 2026-12-15
- last-updated: 2026-12-15 (scope expanded: two roadmap documents merged; gate decisions folded in)
- STATUS: APPROVED — EXECUTING (fix steps approved + all pinned decisions resolved; maturity/docs programs appended per user merge of roadmap documents A+B on 2026-12-15)

## 1. Goal and outcome

Verify the external deep-engineering audit of `DP-3510/core` (done — six research artifacts under `research/`, all findings confirmed or downgraded against source), fix every confirmed defect, fix CI, and — per the user's 2026-12-15 merge of two roadmap documents — run the maturity program (roadmap A: audit baseline → correctness → testing infrastructure → reliability → compatibility/security → performance → maturity, target 9/10) and the documentation-ecosystem program (roadmap B: docs audit → IA/template → subsystem docs → diagrams/config reference → traceability+doc CI → onboarding → maintenance). One-sentence outcome: defects fixed on `dev` with regression tests, CI verified green, then incremental maturity and docs programs executed phase-by-phase under the roadmap hard rules (backward compat fundamental, evidence-based, approval before architectural changes).

## 2. Confirmed scope and explicit non-goals

In scope:

- The 13 CONFIRMED DEFECTS listed in the planning assignment, verified in `research/*.md` (all line refs spot-checked against `main` HEAD during planning).
- Regression tests for each fix, matching existing JUnit style under `core/src/test/java`.
- A docs consistency pass for behavior that changes observably (fix-12).
- Explicit CI coverage: pub-01 (ci.yml dev trigger) + ci-01 (post-publication green-CI verification + conditional investigation of the two reported flaky test failures).
- **Maturity program (roadmap A, merged 2026-12-15):** mat-01..mat-12 — P0 baseline/feature inventory, P1 correctness residual, P2 testing infrastructure (inventory, traceability, coverage, profiles, concurrency/negative tests), P3–P6 as EPIC steps decomposed at each phase gate (see `sections/04-maturity-program.md`).
- **Docs ecosystem program (roadmap B, merged 2026-12-15):** doc-01..doc-07 — P0 audit, P1 IA/template, P2 gap-fill, P3 diagrams+config reference, P4 traceability+doc CI, P5 onboarding, P6 maintenance EPIC (see `sections/05-docs-ecosystem.md`).
- Roadmap hard rules apply to all new work: preserve architecture, backward compat fundamental, evidence-based, no speculative changes, incremental phases with exit criteria, approval before architectural changes.

Overlap exclusions (verified — NOT duplicated here):

- `plan/execution-management/` (APPROVED-EXECUTING) owns the `docs/2.0.0/` rewrite (DOC-01..10), perf/memory/GC docs, log-session + task-logging + audit-command docs, progress/MESSAGE + command-naming conventions, SDK docs, and release/verification mechanics. doc-*/mat-* steps reference those outputs; detailed overlap map in `sections/05-docs-ecosystem.md`.
- `plan/nested-progress-bars/` (CORE_DONE) owns progress-nesting docs (CORE-08).
- API-compat gate = existing decision D17 (not duplicated); SDK compat matrix = execution-management section 15.

Non-goals:

- No implementation of POTENTIAL RISK / accepted-design items — they are inventoried in `sections/03-hardening-backlog.md` and `sections/02-decision-points.md` only (unless a decision promotes one).
- No public API signature changes, no renames, no "modern" Java idioms, no new dependencies (unless a decision approves — D17/D21–D28 gate the build-affecting ones).
- No commits/pushes during planning; publication only on `dev`, per repo rule.
- No changes outside `/home/main/Projects/Repositories/own/sdks/core`.
- mat-09..mat-12 and doc-07 are EPIC placeholders — no implementation commitment until their phase-gate decomposition (recorded plan-tree convention deviation in STATUS.md).

## 3. Current-state constraints (evidence)

- Repo rule (`AGENTS.md`): all changes first on `dev`; merge to `main` only after green CI on `dev`. `dev` branch exists locally and on origin.
- CI (`.github/workflows/ci.yml`): single `verify` job on push/PR — `git diff --check`, Temurin JDK 21, `mvn -B -ntp -f core/pom.xml clean verify`. Quality gate = compile (`-Xlint:all -Werror`) + unit tests + jacoco upload (no gate). No API-compat check.
- **Publication blocker noted (verification critic F2):** the committed ci.yml on `dev` triggers only on `main`; the working tree on the current `main` checkout contains an UNCOMMITTED edit adding `dev` to the push/PR triggers. The "green CI on dev" gate requires this change committed on `dev` — see step pub-01 and §12. Ownership of that pre-existing edit must be confirmed with the user before it is committed.
- Confirmed defect sites (verified during planning):
  - `execution/ExecutionManagerModule.java:257` capacity check vs `:412` `inFlightRuns.incrementAndGet()`; outer `catch (Exception e)` at `:448` does not roll back `activeRuns.put`/`inFlightRuns` (`:411-412`).
  - `execution/ExecutionCancellationToken.java:123` `checkpointVersion++` on `volatile long`; `trackCurrentThread`/`untrackCurrentThread` (`:280-296`) have zero call sites in `src/main` → `interruptTrackedThreads` (`:299-314`) is dead code.
  - `secrets/SecretManagerModule.java:40` `put` overwrites `char[]` without zeroing; `get`/`use`/`useAndClear` copy via `Arrays.copyOf` (`:76-80,142-146,168-172`) racing `remove`/`clear` `Arrays.fill(secret,'\0')` (`:97-99,122-126`).
  - `tools/network/HttpResponseBodyReaderModule.java:39-51` unbounded `ByteArrayOutputStream` + `toByteArray()` second copy; stall-timeout only, no size cap.
  - `modules/perf/GcControllerModule.java:230-235` window check and `:242-244` `addLast` under separate `POLICY_LOCK` blocks; cooldown read/write `:216-218,246` lock-free.
  - `modules/perf/PerfMetricsRegistryModule.java:412-434` `closeScope` keeps series forever; per-taskRun scope keys → unbounded `SERIES` growth.
  - `terminal/TerminalModule.java:342` catches `Exception` only → `Error` kills the terminal thread.
  - `terminal/TerminalCommandControllerModule.java:99-101` constructs `ProcessingResult.error` inside `synchronized (COMMAND_LOCK)` — violates the repo's own T-0002 no-ProcessingResult-inside-lock rule.
  - `lifecycle/ShutdownControllerModule.java:53-84` single try/catch: `performanceMonitor.stop()` throwing skips perf stop, file-logging stop, and `SHUTDOWN_HANDLER.shutdown(status)` (System.exit).
  - `core/ModuleManagerModule.java:376-397` `storeFixedRootModule(Class,String,T)` public, zero fixed-root validation, null clears entries; concrete registry reachable via `ModuleManager.getModule(ModuleManagerModule.class)` (`ModuleManagerModule.java:63-64`, test asserts self-registration).
  - `core/ModuleManagerModule.java:88` `isFixedRootType` omits `LxProgressControllerInt` while key `"terminal-progress-controller"` is fixed-root (`:30-35`); `ModuleManager.setTerminalProgressController` stores both (`ModuleManager.java:464-470`) → replace/remove desynchronizes the pair.
- CHANGELOG declares no backward compatibility from 1.5.x for the 2.0.0-beta line — API-compat gate, if approved, is beta-to-beta only.

## 4. Conventions implementation must follow

- DP-3510 style (`/home/main/.codex/skills/dp3510-java-style/SKILL.md`): `ProcessingResult<T>` returns on all operational methods; `catch (Exception e) → ProcessingResult.error(LogStatus.EXCEPTION, "...", e)`; never throw; validators return `boolean` after logging their own error; no Javadoc/Lombok/records/`var`/streams/lambdas/`Optional`/enhanced-for; 4-space indent, `catch`/`else` on new line; params one per line; import header comment sections; UPPER_CASE member sections; `// VALIDATORS` right after getters/setters.
- Lock discipline (T-0002, verified in `research/concurrency-contracts-time.md`): never construct `ProcessingResult` inside a lock/monitor — compute the outcome inside, build the result after release.
- Tests may use normal JUnit idioms; follow existing layout under `core/src/test/java/io/github/dp3510/core/…`.
- Keep existing identifiers incl. misspellings; no renames unasked.
- Branch/workflow: work on `dev`; never commit to `main`; split commits by concern.

## 5. Proposed structure — files to change

| File | Steps |
|---|---|
| `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` | fix-01 |
| `core/src/main/java/io/github/dp3510/core/execution/ExecutionCancellationToken.java` | fix-02 |
| `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java` (and/or `ExecutionWorkerPoolModule.java`/`ExecutionTask.java` — implementer picks the narrowest correct site) | fix-03 |
| `core/src/main/java/io/github/dp3510/core/secrets/SecretManagerModule.java` | fix-04 |
| `core/src/main/java/io/github/dp3510/core/tools/network/HttpResponseBodyReaderModule.java`, `NetworkRequestSenderModule.java`, + config surface per decision D10 | fix-05 |
| `core/src/main/java/io/github/dp3510/core/modules/perf/GcControllerModule.java` | fix-06 |
| `core/src/main/java/io/github/dp3510/core/modules/perf/PerfMetricsRegistryModule.java` (+ possibly `WorkloadMetricSeries.java`) | fix-07 |
| `core/src/main/java/io/github/dp3510/core/terminal/TerminalModule.java`, `core/src/main/java/io/github/dp3510/core/terminal/TerminalCommandControllerModule.java` (fix-08 covers BOTH the `TerminalModule:342` loop catch and the command-thread `executeCommand` catch at ~:228 — commands run on `terminal-command-<name>` threads, not in the loop; fix-09 restructures `startCommand` in the same file and is serialized after fix-08) | fix-08, fix-09 |
| `core/src/main/java/io/github/dp3510/core/lifecycle/ShutdownControllerModule.java` | fix-10 |
| `core/src/main/java/io/github/dp3510/core/core/ModuleManagerModule.java`, possibly `core/ModuleManager.java` | fix-11 |
| `docs/2.0.0/**`, `CHANGELOG.md` (fix-12 only — gap-fill/extended-hierarchy docs belong to doc-* program, sequenced after execution-management DOC-* lands) | fix-12 |
| `.github/workflows/ci.yml` (dev trigger commit; doc-validation step only via gated doc-05) | pub-01, ci-01, doc-05 |
| `core/pom.xml` (jacoco summary mat-05, test profiles mat-06 — additive only) | mat-05, mat-06 |
| `plan/external-audit/research/{maturity-baseline,feature-inventory,feature-test-matrix,docs-inventory,feature-doc-matrix,p1-exit-review}.md` (new planning artifacts) | mat-01..04, doc-01, doc-05 |
| `docs/**` extended hierarchy + `docs/2.0.0/` gap-fill pages (exact paths per doc-02/D24) | doc-02..07 |
| `core/src/test/java/**` new coverage (concurrency/lifecycle/negative tiers) | mat-03, mat-07, mat-08, ci-01 (conditional) |
| Tests under `core/src/test/java/io/github/dp3510/core/{execution,secrets,tools/network,modules/perf,terminal,lifecycle,core}/` | per-step, embedded |

## 6. Ecosystem integration plan

- `core` is the L0 public library (`io.github.dp-3510:core:2.0.0-beta-01-SNAPSHOT`); downstream repos (`infra-plane-integration-sdk`, services) consume it. All planned fixes are internal-behavioral; approved behavior changes (D7/D10/D18/D19/D20) are flagged in §9.
- **Sibling-initiative overlap (verified 2026-12-15):** `execution-management` (APPROVED-EXECUTING, branch `2.0.0-beta-01`) concurrently rewrites `docs/2.0.0/` and the module/config naming; `nested-progress-bars` is CORE_DONE. doc-*/mat-* steps consume their outputs as inputs and never re-author owned pages — see `sections/05-docs-ecosystem.md` overlap map. Publication stays on `dev`; merge-order vs `2.0.0-beta-01` branch is an orchestrator concern recorded in STATUS.md.
- Decision-gated items (D21–D28 roadmap additions; D17 API-compat) can add build/CI surface — each gated individually in sections/02.
- No cross-repo edits authorized; sibling repos are read-only research roots only if needed.

## 7. Data contracts, remote-config, remote-report

- Not relevant beyond one additive possibility: if D10 approves a configurable HTTP body cap, the knob enters through the existing env-config module pattern (`*Configurations` + `builders/env/*` + `Parse.toX`), additive field only — no contract break.
- No remote-config or remote-report design changes.

## 8. Deployment plan

Not relevant — `core` is a Maven library, not a deployable service. No image changes.

## 9. Control and operational surface

- No new terminal commands or endpoints.
- Observable log changes: new WARNING/ERROR messages on previously-silent failure paths (slot rollback, shutdown step isolation, registry guard rejections). All follow `"Sentence with [values]."` convention.
- Behavioral surfaces consumers may notice (all user-approved 2026-12-15): interrupt escalation now actually interrupts tracked threads (D19 = enable, fix-03); `runWorkload` ceiling is a hard atomic limit for `EXECUTION_MODULE_MAX_WORKLOADS > 0` and unlimited for `<= 0` (D20 resolved — also fixes the latent `0`-rejects-everything bug); closed metric scopes are evicted on close and become non-queryable (D18 = evict-on-close, fix-07); HTTP response bodies above a configurable cap fail (D10 = configurable cap, fix-05); `storeFixedRootModule` rejects invalid keys/types and null-clearing of fixed roots, `LxProgressControllerInt` is fixed-root (D7 = option a, fix-11); command/terminal `Error`s now log instead of killing threads silently (fix-08).

## 10. Step decomposition

Detailed schemas: defect/pub/CI steps in `sections/01-defect-fixes.md`; maturity program in `sections/04-maturity-program.md`; docs program in `sections/05-docs-ecosystem.md`. Waves by independence (`touches` domains do not overlap within a wave):

- Wave 1 (execution engine, ordered): fix-01 admission atomicity+rollback + `<=0`=unlimited semantics (D20 resolved) → fix-02 checkpoint version → fix-03 thread tracking (D19 resolved: ENABLE).
- Wave 2 (secrets/network): fix-04 secret races; fix-05 HTTP configurable cap (D10 resolved).
- Wave 3 (perf): fix-06 GC rate-limit atomicity; fix-07 series evict-on-close (D18 resolved).
- Wave 4 (terminal, serialized same-file): fix-08 terminal+command-thread Throwable catches → fix-09 command-lock result (depends_on fix-08).
- Wave 5 (lifecycle/registry): fix-10 shutdown step isolation; fix-11 registry fixed-root integrity per D7 option (a).
- Wave 6: fix-12 docs consistency; fix-13 full verification sweep.
- Publication: pub-01 (ci.yml dev trigger, first commit on dev) → push → **ci-01** (verify green CI on dev; conditional investigation of the two reported flaky failures — see step for evidence).
- Wave 7 (maturity P0–P2, sequential-ish): mat-01 baseline → mat-02 feature inventory → mat-03 P1 residual sweep → mat-04 traceability matrix → mat-05 coverage report → mat-06 test profiles (GATED D21; depends_on mat-05 — pom edits serialized) → mat-07 concurrency/lifecycle tests → mat-08 negative/config tests.
- Wave 8 (maturity P3–P5 EPICS — decompose at each phase gate): mat-09 reliability, mat-10 compat&security (D17+D27), mat-11 performance (D26).
- Wave 9 (docs P0–P5): doc-01 inventory → doc-02 IA/template (GATED D24; recommend deciding after execution-management DOC-* lands) → doc-03 gap-fill (+Javadoc sync) → doc-04 diagrams+config ref → doc-05 traceability+doc CI (GATED D25) → doc-06 onboarding (depends_on doc-04 — serialized inside the undecided D24 tree).
- Wave 10: mat-12 maturity close-out (D28) — consumes doc-01..doc-06 outputs + mat-10/mat-11 (depends_on doc-06). Decomposed per `research/mat-12-decomposition.md` into mat-12a..e: a (guarantees registry) / b (reproducible-builds evidence) / c (docs consistency) / d (release-verification delta + exit matrix) all APPROVED 2026-12-17; e (STATUS close-out + doc-07 handoff) IMPLEMENTED — see STATUS.md rows.
- Wave 11: doc-07 maintenance EPIC — consumes mat-12 guarantees registry (depends_on mat-12; single direction, no cycle). UNBLOCKED by mat-12e — handoff inputs in `research/mat-12-doc07-handoff.md` (registry page, docs-consistency residuals incl. docs/2.0.0 migration scope-gap decision, GAP/OPS list).

## 11. Verification plan

Exact commands (from `.github/workflows/ci.yml` and repo layout):

- Per-step targeted tests during implementation:
  `mvn -B -ntp -f core/pom.xml test -Dtest=<TestClass>` from repo root `/home/main/Projects/Repositories/own/sdks/core`.
- Full gate before any push (same as CI):
  `git diff --check` then `mvn -B -ntp -f core/pom.xml clean verify` from repo root.
- Regression coverage required per defect (see `sections/01-defect-fixes.md` acceptance criteria): concurrent admission overshoot, slot-leak rollback, checkpoint-version race, tracked-thread interrupt, secret put/clear race, GC concurrent evaluators, series growth bound, terminal loop survives Error, ProcessingResult outside COMMAND_LOCK, shutdown continues after stop() failure, fixed-root guard bypass attempts.
- Post-publication: ci-01 verifies the GitHub `verify` job green on `dev` (run id + conclusion into STATUS.md); the two reported failures (`ExecutionWorkerPoolAndSchedulerTest.livePerfCeilingTightensNewAcquisitions`, `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner`, CI run 2026-12-15T22:07Z) are investigated ONLY if they reproduce — both pass locally on `035aeac` and likely reflect a stale run.
- Maturity program adds (per-step): JaCoCo coverage summary extraction (`core/target/site/jacoco/`), optional test profiles `mvn -f core/pom.xml verify -P<profile>` (mat-06, gated D21), deterministic concurrency tests (no sleeps-as-sync).
- Docs program adds (gated D25): markdown/link/Mermaid validation command in CI; `git diff --check` still applies to docs.
- Optional (decision D17 → mat-10): japicmp/revapi API-compat gate — baseline beta-to-beta only.

## 12. Publication plan

- Purpose branch: `dev` (repo rule — never start on `main`).
- Work type: `fix`.
- **Publication prep (step pub-01, FIRST — APPROVED by user 2026-12-15):** the committed ci.yml on `dev` triggers only on `main`; the working tree on the current `main` checkout already contains an uncommitted edit adding `dev` to the CI triggers. The user confirmed all initiative changes go on `dev` only (public-repo rule reaffirmed) and approved committing this ci.yml dev-trigger edit on `dev` as the first publication commit (e.g., `Trigger CI on dev branch pushes.`) so the dev-CI gate is real. Implementers switch from the `main` checkout to `dev` preserving the dirty tree; untracked `AGENTS.md`/`orch/` stay untouched.
- Commit split (one commit per wave/concern, capitalized sentence ending with period, per style):
  0. `Trigger CI on dev branch pushes.` (pub-01 — ci.yml only)
  1. `Fixed execution admission atomicity and run-slot rollback.` (fix-01)
  2. `Fixed cancellation checkpoint versioning and thread tracking.` (fix-02, fix-03 — interrupt escalation enablement approved via D19)
  3. `Fixed secret store rotation and clear races.` (fix-04)
  4. `Bounded HTTP response body buffering.` (fix-05 — configurable cap per D10)
  5. `Fixed GC rate-limit check-and-record atomicity.` (fix-06)
  6. `Evicted closed perf metric series on scope close.` (fix-07 — per D18)
  7. `Hardened terminal and command loops against Errors.` (fix-08, fix-09)
  8. `Isolated shutdown steps and hardened fixed-root registry.` (fix-10, fix-11 — per D7 option a)
  9. `Updated docs for audit-driven behavior changes.` (fix-12)
  10+. Maturity/docs program commits grouped per phase as they land (mat-01.. artifacts are plan-tree files — committed with their phase; doc-* pages grouped per program wave; each gated build change is its own commit). Exact split finalized at each phase gate.
- Push point: fix steps → push to `origin dev` after all APPROVED + `clean verify` green → ci-01 confirms GitHub CI green. Maturity/docs phases push per-phase after their gate criteria pass. Merge to `main` only after green GitHub CI on `dev`, and only on explicit user request.

## 13. Open questions

**RESOLVED by user gate 2026-12-15** (details + rationale in `sections/02-decision-points.md`): D7 = option (a) registry hardening; D10 = configurable HTTP cap; D18 = evict-on-close; D19 = ENABLE interrupt escalation; D20 = ceiling confirmed with `<=0`=unlimited / `>0`=hard-ceiling semantics; pub-01 = approved (ci.yml dev-trigger committed first on `dev`).

**STILL OPEN (non-blocking — gate no implementation steps; fix-12 documents them as known limitations unless trivially safe):**

- D1 TaskRun outcome overwrite race semantics.
- D2 Late `onTaskRunFinished` after shutdown force-finalize (temporal contract).
- D3 `forceFinalizeRun` emits no `onWorkloadFinished` on shutdown — contract question.
- D4 OOM-specific handling / degraded state / low-allocation reporting — scope.
- D5 Cooperative-only cancellation — whether to add isolation for unresponsive tasks (built on D19 outcome).
- D6 Triple divergent state tracks — consolidate vs document.
- D8 Seeded modules removable by consumers → bootstrap NPE — gate vs document.
- D9 Core-level lifecycle gating / shutdown guard / TERMINATED state / bootstrap rollback — architectural additions.
- D11 Retry: backoff/jitter and failure-class filtering — additive config vs default changes.
- D12 TrustEveryOne client fallback for Vault secret fetch — policy.
- D13 Secret→String escapes — document vs partial mitigation.
- D14 Static registry retention after shutdown with custom ShutdownHandler; test reset hook.
- D15 OUTPUT_LOCK held over blocking I/O — document only (architectural).
- D16 `success(WARNING)` vs `error(WARNING)` inconsistency — document convention.
- D17 CI API-compat gate (japicmp/revapi) — add or not.
- D20 sub-question (non-blocking, default recorded): env builder rejects `EXECUTION_MODULE_MAX_WORKLOADS < 1`, so `0`=unlimited is reachable only via programmatic construction — keep builder as-is (documented limitation) unless the user wants env parity for unlimited.

**OPEN — roadmap-merge additions (2026-12-15; gate maturity/docs steps, detailed in sections/02-decision-points.md):**

- D21 Maven test profiles + coverage-threshold enforcement (gates mat-06; mat-05 reporting ungated).
- D22 JCStress/property-based testing (optional mat-07 scope).
- D23 Mutation testing (optional mat-08 scope).
- D24 Docs hierarchy: **RESOLVED (b) 2026-12-16** — full top-level `docs/{architecture,core,api,guides,operations,testing,reference,development}/` split; doc-02 recorded the concrete tree, migration map, and template (`docs/README.md`, `docs/DOCUMENTATION_STANDARDS.md`, `docs/templates/subsystem-page.md`, `docs/MIGRATION_MAP.md`); `docs/2.0.0/` migrates per map and stays as frozen snapshot (doc-06 codifies).
- D25 Doc-validation CI tooling + blocking policy (gates doc-05).
- D26 JMH dependency + perf regression thresholds (gates mat-11 detail).
- D27 Vuln scanning + SBOM tooling (gates mat-10 detail; D17 also gates its API-compat part).
- D28 Reproducible-builds/release-verification scope vs execution-management §17 (gates mat-12 detail).

## 14. Status

APPROVED — EXECUTING. Fix steps (fix-01..fix-13, pub-01, ci-01) approved with all pinned decisions resolved 2026-12-15; user merged roadmap documents A (maturity) + B (docs ecosystem) into this initiative — mat-01..mat-12 and doc-01..doc-07 appended (P3–P6 phases are EPIC-level, decomposed at each phase gate per roadmap incremental rule). Execution begins with fix wave 1 on `dev`.
