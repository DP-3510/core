# Review — PERF-04b (round 1)

- Step: PERF-04b — MemoryManagerModule policy layer (pressure machine + scope registry + temp-resource registry + gated cleanup points)
- Stage: implementation review
- Review round: 1
- Date: 2026-12-15
- Reviewer: reviewer-subagent
- Verdict: **APPROVED**

## Evidence inspected

Plan/spec: `plan/execution-management/sections/08-memory-gc-adaptive.md` §1.3–1.6 + PERF-04b step block (lines 137–151); `STATUS.md` PERF-04b row + implementer notes (crash-resume).

Implementation (all untracked, no commits — `git status`/`git log` confirmed; scope = `modules/perf/` + `modules/perf` tests + STATUS.md only):

- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryPressureMachine.java` (214 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryScopeRegistry.java` (241 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/TempResourceRegistry.java` (279 lines)
- `core/src/main/java/io/github/dp3510/core/modules/perf/MemoryManagerModule.java` (593 lines — PERF-04a file extended with policy side)
- `core/src/main/java/io/github/dp3510/core/interfaces/LxMemoryManagementInt.java` — contract surface complete (fetchPressureState, fetchLatestSample, isExplicitGcDisabled, beginScope/endScope, requestCleanup, register/release/sweepTempResources ×2, isActive)
- Tests: `MemoryPressureMachineTest` (6), `TempResourceRegistryTest` (4), `MemoryManagerModuleTest` (12 total, 4 new policy tests + FakeGcMonitoring)

Verification produced by THIS reviewer:

- `mvn -B -ntp -f core/pom.xml clean verify` → 814 tests, 1 failure: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (expected 1, was 2, round 4) — **EXE-09-owned sibling code** (`execution/` package, untracked, in-flight siblings). All PERF-04b suites green inside the same run: MemoryManagerModuleTest 12/12, MemoryPressureMachineTest 6/6, TempResourceRegistryTest 4/4 (surefire reports inspected).
- `mvn -B -ntp -f core/pom.xml test -Dtest='LifecycleControllerModuleTest#testConcurrentTransitionsHaveExactlyOneWinner'` → 1/1 PASS standalone — confirms known concurrency flake (EXE-04/EXE-06/EXE-08 notes already recorded this exact test as flaky turbulence).
- `grep -rn "System.gc" core/src/main/java/` → only `MemoryManagerModule.java:298` (consumer-side verdict execution, documented §1.6 synchronous cooperative pause) + pre-existing `GcCommand.java:24` operator override. `GcControllerModule` returns verdicts only — confirmed.
- `grep -rn "not assembled" core/src/` → no stub remnants in modules/perf (remaining hits are legit `LxPerfModuleInt` javadoc + one test comment).
- API existence verified: `ModuleManager.getModule(Class)`, `getModuleRegistry().storeModule`, `ProcessingResult.success(String,T)`/`errorWithoutOutput`, `GcRequestDecision.allow/deny`, `EnvironmentModule.of`, `PerformanceTuningModuleBuilder` env parsing.

## Acceptance criteria check

1. **Pressure transitions WARNING/CRITICAL with hysteresis** — PASS. `MemoryPressureMachine`: NORMAL→WARNING on any of heap%≥75 / non-heap / direct / alloc-rate (each 0-disabled, -1 never breaches); →CRITICAL on heap%≥90; escalation immediate; release requires every contributing input below threshold−margin (5pp percent, 5% byte/rate — module constants, plan fixes no values). `evaluated` flag gates `fetchPressureState` quiet read. Tests cover escalation matrix, hold+release hysteresis, disabled/negative inputs, null no-ops.
2. **Cleanup respects PERF_CLEANUP_* gates + heap threshold; sweep calls releasers; PRESSURE bypasses** — PASS. `requestCleanup` order: flag gate (`isCleanupGateEnabled`: AFTER_*→flag, MANUAL/PRESSURE always pass) → heap% threshold (PRESSURE bypasses; no-sample heap=-1 fails threshold for non-PRESSURE) → sweep gated by `PERF_TEMP_RESOURCE_SWEEP_ENABLED` → GC verdict via `ModuleManager.getModule(LxGcMonitoringInt.class)` null-tolerant lookup → `evaluateGcRequest` → allowed verdict executes `System.gc()` consumer-side (MANUAL→automatic=false, others automatic=true). Tests verify gate skip, threshold skip, MANUAL threshold behavior, PRESSURE bypass, deny/allow verdict paths with real `System.gc()` on allow.
3. **Scope begin/end produces per-scope allocation deltas** — PASS. `MemoryScopeRegistry` brackets per-thread `ThreadMXBean.getThreadAllocatedBytes` via `MemoryAllocationProbeInt` seam; ScopeSample cumulative/peak/sampleCount; duplicate-open and unknown-close rejected; peak concurrency tracked. Test asserts 2 000 000-byte delta via thread-aware fake probe.
4. **`mvn clean verify` green** — PARTIAL (turbulence): reproduced 814 tests with sole failure in sibling-owned flaky `LifecycleControllerModuleTest` (passes standalone; documented flake since EXE-04). All step-owned tests green. Not attributable to PERF-04b.

## Conformance details verified

- **T-0002 lock audit**: no `ProcessingResult` constructed inside registry locks — TempResourceRegistry releasers run outside `REGISTRY_LOCK` (lines 189–201), sweep result built after; `isSweepCandidate`→`isScopeOpen` nested acquisition order is consistently temp→scope, never reverse (deadlock-free); scope-registry `ProcessingResult`s built outside `REGISTRY_LOCK`.
- **Global sweep semantics**: expired entries always; owner-scoped entries only when owner closed/never-opened (`!isScopeOpen`); null-owner non-expired survive; null `SCOPE_REGISTRY` → owner-scoped survive (conservative). Per-entry releaser failure isolation verified by test.
- **CRITICAL→one PRESSURE cleanup per escalation**: `sampleTick` fires `requestCleanup(PRESSURE)` only when `nextState != previousState && nextState == CRITICAL`; held-CRITICAL evaluations return early — dedupe correct.
- **LxMemoryManagementInt**: signatures complete and coherent with §1.3–1.6; module implements it + LxStartableInt/LxStoppableInt (PERF-03 dispatch pattern).
- **Style**: ProcessingResult discipline throughout (errorWithoutOutput on quiet scope-marker/pressure reads), try/catch→ProcessingResult.error(EXCEPTION) wrapping, no Javadoc/`var`/streams/lambdas in main code, 4-space LF, section comments, `Result`-suffixed variables. One enhanced-for at `TempResourceRegistry.java:168` — see observations.

## Findings

Blocking: none.

Non-blocking observations:

1. `MemoryPressureMachine` class/method comments claim de-escalation "steps down one level per evaluation so a single noisy sample cannot flap the state" — not actually implemented: when every input releases simultaneously the machine can drop CRITICAL→NORMAL in one evaluation (e.g. heap 95→50). Hysteresis itself is correct per §1.4; either implement true step-down or correct the comment before PERF-06 consumes the state.
2. `TempResourceRegistry.java:168` uses enhanced-for; DP-3510 style prefers indexed loops, but identical usage already exists in APPROVED siblings (`GcMonitorModule`, `ExecutionSchedulerModule`) — consistent with de-facto codebase convention.
3. `MemoryScopeRegistry.SCOPES` map is unbounded across scopeIds (implementer already flagged; scopes are workload/task ids, bounded in practice).
4. `fetchScopeSample` returns the mutable `ScopeSample` outside the lock — internal/package-private surface, documented; acceptable.
5. `requestCleanup` returns `success(data=true)` even when sweep failed or GC denied — "evaluated" semantics; details carried in the message. Judgment call already flagged by implementer; acceptable.

## Verification evidence log

- Reviewer-run `mvn -B -ntp -f core/pom.xml clean verify`: BUILD FAILURE solely due to sibling `LifecycleControllerModuleTest` flake (814 tests, 1 failure); PERF-04b suites 22/22 green.
- Reviewer-run targeted `LifecycleControllerModuleTest#testConcurrentTransitionsHaveExactlyOneWinner`: PASS — flake confirmed.
- Greps for `System.gc`, `not assembled`, ModuleManager/ProcessingResult API existence: all verified.

## Recommendation

APPROVED. No re-review required. Orchestrator note: full-suite `clean verify` is currently red only because of the known EXE-09 lifecycle-test flake under sibling turbulence — re-run verify once EXE siblings settle before any publication step.
