# REVIEWER VERDICT — plan re-check after planner revision (round 1)

- Initiative: `external-audit`
- Scope: targeted re-check that every blocking/minor finding from `reviews/critic-correctness.md`, `reviews/critic-verification.md`, and `reviews/critic-sizing.md` was actually resolved in the revised artifacts (PLAN.md, sections/01-03, STATUS.md).
- Date: 2026-12-15
- Verdict: **APPROVED**

## Checklist results (all six mandated checks)

### 1. fix-03 gated on a decision item — RESOLVED

- `sections/01-defect-fixes.md` fix-03 (lines 44-58): title carries "— GATED on D19"; `depends_on: [user decision D19 in sections/02-decision-points.md]`; backward-compat field explicitly states the observable change is gated.
- `sections/02-decision-points.md` D19 (lines 162-171): new decision "Enable tracked-thread interrupt escalation (NEW — gates fix-03) — **[BLOCKS fix-03]**" with options (a) enable / (b) keep dead code / (c) remove dead code, recommendation, blast radius, and "Gates: **fix-03**". Checklist row present (line 194).
- D5 (lines 41-47) reworded: it now covers isolation *beyond* interrupts only, explicitly defers the enablement question to D19 ("fix-03 is gated on **D19**, not this item"), and no longer claims fix-03 ships regardless. PLAN.md §9 (line 91) and §10 (line 97) also say "only if D19 approves".

### 2. fix-01 ceiling behavior change recorded as explicit decision — RESOLVED

- `sections/02-decision-points.md` D20 (lines 173-181): "`EXECUTION_MODULE_MAX_WORKLOADS` becomes a hard ceiling (recorded decision — confirm at gate) — **[acknowledged by fix-01]**", options (a) approve as intended / (b) reject fix shape, gates fix-01. Checklist row present (line 195); PLAN.md §13 lists D20 (line 156).
- fix-01 backward-compat field (sections/01 line 26) names D20 explicitly. Satisfies critic-correctness F2's "conscious, recorded choice" requirement.

### 3. fix-08 covers the command-thread `Error` path — RESOLVED

- fix-08 (sections/01 lines 127-143): `touches` now includes `terminal/TerminalCommandControllerModule.java (executeCommand catch at ~:228)`; acceptance requires `catch (Throwable)` in BOTH `TerminalModule` loop (:326-345) AND `executeCommand` (~:228), with regression tests exercising both paths (loop-path seam via file-logging + command `processing()` throwing an `Error` subclass). Verified against source: `executeCommand` at `TerminalCommandControllerModule.java:220-240` indeed catches only `Exception` at ~:229 inside `try`/`finally` — the plan's description is accurate.
- fix-09 `depends_on: [fix-08]` (line 150) and the same-file serialization note (line 143) are present; PLAN.md §5 row and §10 wave-4 reflect the ordering.

### 4. Publication plan pub-01 + ci.yml claim — RESOLVED, claim verified independently

- PLAN.md §12 (lines 119-121): explicit FIRST step — "Publication prep (step pub-01, FIRST)" plus commit `0. Trigger CI on dev branch pushes.` (ci.yml only); flags the uncommitted local edit and the ownership-confirmation requirement ("do NOT sweep it into an initiative commit without confirmation; if declined, publication is blocked").
- `sections/01-defect-fixes.md` pub-01 (lines 227-241): full step schema; acceptance requires carrying the edit onto `dev`, committing first, confirming ownership, preserving the dirty tree, leaving untracked `AGENTS.md`/`orch/` untouched.
- **Independent verification (commands run by this reviewer):**
  - `git status --short` on the repo: ` M .github/workflows/ci.yml`, `?? AGENTS.md`, `?? orch/`; current branch `main`.
  - `git diff .github/workflows/ci.yml`: uncommitted edit changes `branches: [main]` → `branches: [main, dev]` in both `on.push` and `on.pull_request`.
  - `git show dev:.github/workflows/ci.yml | grep -n "branches" -A3` and same for `main`: BOTH committed versions show `branches: [main]` only — i.e., the committed ci.yml on `dev` does NOT trigger on `dev`, exactly as the plan claims.
  - The plan's description is accurate on every point.

### 5. Remaining critic clarifications — ALL RESOLVED

- fix-04 (line 72): deterministic primary assertion via reflection probe on private `SECRETS` map + explicitly labeled "bounded stress" concurrent loop. Matches critic-verification F3.
- fix-07 (lines 118-122): observation seam specified — additive package-private `seriesCount()`/size accessor preferred, reflection fallback; "bounded" otherwise unobservable. Matches F5.
- fix-11 (lines 183-191): `core/ModuleManager.java` marked REQUIRED in touches; acceptance names the exact reroute — `ModuleManager.setTerminalProgressController`/`initTerminalProgressController` through the 3-arg `storeFixedRootModule(Class, String, T)` (or documented `storeModule` exception) so typed+keyed entries are written atomically, plus a regression asserting `getTerminalProgressController()` returns the instance. Matches F4.
- fix-09 (line 156): explicit `grep -n "ProcessingResult" …` inspection command added. Matches sizing observation 2.
- fix-12 (lines 200-201): `depends_on` normalized to step ids `[fix-01 … fix-11]`; CHANGELOG.md entry marked REQUIRED. Matches correctness F4-nit and verification's CHANGELOG suggestion.
- Exact test class names in touches: fix-01 names `ExecutionManagerModuleTest`/`ExecutionManagerModuleModuleTest`; fix-02 `ExecutionCancellationTokenModuleTest`; fix-04 `SecretManagerModuleTest`; fix-06 `GcControllerModuleTest`; fix-07 `PerfMetricsRegistryModuleTest`; fix-08/09 `TerminalModuleTest`/`TerminalCommandControllerModuleTest`; fix-11 `ModuleManagerModuleTest`/`ModuleManagerRuntimeTest`. All verified to exist under `core/src/test/java` (`ModuleManagerRuntimeTest` lives in package `io.github.dp3510.core`, not `.core.core` — see observations). fix-10 still says "lifecycle tests" generically in touches but names `ShutdownControllerModuleTest` in acceptance — non-blocking. fix-03 names `ExecutionEngineIntegrationTest` (exists) "or a focused new test".

### 6. No regressions — CONFIRMED

- Step schema intact: all 14 steps (fix-01..fix-13 + pub-01) carry id/stage/title/goal/depends_on/touches/inputs/outputs/acceptance/size + backward-compat field.
- Decision list consistent: D1–D20 each appear exactly once in sections/02 (no dupes, no gaps); checklist table contains all D1–D20 plus pub-01; PLAN.md §13 open-questions list matches (D1–D20 + pub-01 ownership).
- STATUS.md history preserved: deviation log retains the original planner entry and appends the post-critic revision entry; step table P1 notes record prior verdicts and resolutions; verification evidence log and publication record sections intact.
- Step-to-defect map updated (lines 247-261) — defect #4 → fix-03 (GATED D19), defects #12/#13 → fix-11 (GATED D7).

## Non-blocking observations (do not hold the plan)

1. Checklist table ordering is cosmetic-odd: D19/D20 rows sit between D5 and D6 rather than at the end. Harmless.
2. fix-10 `touches` says "lifecycle tests" generically; acceptance names `ShutdownControllerModuleTest` (exists, sole file in `lifecycle/` test dir). Cosmetic.
3. fix-11 touches writes `core/ModuleManagerRuntimeTest.java`; the actual file is `core/src/test/java/io/github/dp3510/core/ModuleManagerRuntimeTest.java` (root test package, sibling of `core/ModuleManagerModuleTest.java`). Path shorthand only; acceptance names the class correctly.
4. fix-01 is not formally `depends_on` D20 (D20 is a "confirm at gate" recorded decision, not a blocking gate) — this matches critic-correctness F2's acceptable outcome ("recorded choice, not silent"); noted for orchestrator awareness only.
5. Sizing critic's remaining nits were all applied or are moot: fix-01 "infinite hang" reworded to bounded-by-drain-timeout language (line 22: "bounded, not infinite … persists until requestGlobalShutdown/forceFinalizeRun or the configured drain timeout").

## Evidence inspected

- `plan/external-audit/PLAN.md` (full), `sections/01-defect-fixes.md` (full), `sections/02-decision-points.md` (full), `sections/03-hardening-backlog.md`, `STATUS.md`, all three prior review files.
- Reviewer-run commands: `git status --short`, `git diff .github/workflows/ci.yml`, `git show dev:.github/workflows/ci.yml | grep -n "branches" -A3`, `git show main:.github/workflows/ci.yml | grep -n "branches" -A3`, `ls` of test dirs, `find` for `ModuleManagerRuntimeTest`, `sed` of `TerminalCommandControllerModule.executeCommand`.
- Source spot-checks: `TerminalCommandControllerModule.java:220-240` (Exception-only catch confirmed), `ModuleManagerModule.java:376,402` (storeFixedRootModule overloads exist).

## Required before approval

None. All blocking and minor findings from the three prior critiques are resolved in the artifacts; the ci.yml publication claim is independently verified accurate.

## Follow-up

No further review round required for this lens. The plan still awaits the user's decision answers (D7/D10/D18/D19/D20 + pub-01 ownership) before execution per its own gating — that is a user gate, not a review defect.
