# EXE-10 review — CycleControllerModule (round 1, crash-resumed)

- Step: EXE-10 — CycleControllerModule (centralized cycle loop, sections/05 §5.6)
- Stage: implementation review, round 2 (fix re-review of B-1)
- Date: 2026-12-15
- Reviewer verdict: **APPROVED** (round 1 was CHANGES_REQUESTED — see below; round 2 verifies the B-1 fix only)

## Round 2 — B-1 fix verification (diff-scoped)

Changed hunks inspected: `CycleControllerModule.java` caller line ~442 (`reloadTaskData` now takes `CycleRunState state` instead of `LxDataHandleInt previousHandle`), the method body ~lines 591–638, and the new test + `FakeDataStrategy.failTaskPrepareAtCall` injection in `CycleControllerModuleTest.java` (~lines 92, 122, 648–679).

Verified against the four required properties:

- **(a) `state.dataHandle` nulled only on successful release** — line ~619–621: `if (releaseResult.getSuccess()) { state.dataHandle = null; prepareResult = dataStrategy.prepareTaskData(...); }`. The null assignment sits strictly inside the success branch, before `prepareTaskData`.
- **(b) prepare-failure path cannot double-release** — prepare failure (or exception, caught by the method's own try/catch) returns error → loop breaks FAILED → `finalizeCycleRun` line ~968 sees `state.dataHandle == null` → no second `releaseData`. Confirmed by grep: the only remaining `state.dataHandle` writes are init (236), reload-success assignment (450), and the new null-clear (620).
- **(c) release-failure path still retries at finalize** — `else` branch leaves `state.dataHandle` untouched → finalization's release attempt is preserved, exactly as requested.
- **(d) regression test is real** — `testReloadPrepareFailureReleasesHandleExactlyOnce` injects `failTaskPrepareAtCall = 2` (call 1 = initial prepare, call 2 = the reload prepare after cycle 0), asserts outcome FAILED, 1 processor call, 2 taskPrepares, and crucially `releases == 1` AND `releasedHandles.size() == 1` — a double release of the same handle would produce 2/2 and fail both assertions.

Scope check: main file 1127→1135 lines, test 820→854 lines; changes confined to the reload path, its javadoc comment, and the new test/injection — nothing else touched. No commits (HEAD 295d4cd).

Reviewer-produced evidence (round 2):
- `mvn -B -ntp -f core/pom.xml test -Dtest=CycleControllerModuleTest` → surefire `Tests run: 12, Failures: 0, Errors: 0`.
- Isolated `/tmp/exe10-rereview-verify` `mvn -B -ntp clean verify` → **BUILD SUCCESS, Tests run: 815, Failures: 0, Errors: 0, Skipped: 0**, jar built (~27s).

Round-1 blocking finding **RESOLVED**. Non-blocking observations from round 1 stand unchanged (none required action). No further review pass required.

---

## Round 1 record (superseded verdict: CHANGES_REQUESTED)

## Evidence inspected

- `core/src/main/java/io/github/dp3510/core/execution/CycleControllerModule.java` (1127 lines, read in full)
- `core/src/main/java/io/github/dp3510/core/execution/spi/CycleControllerInt.java`, `models/CycleRunOutcome.java`, `models/ExecutionCycle.java`, `models/ExecutionCheckpoint.java`, `models/ExecutionProfile.java`, `models/ExecutionDefaults.java`, `models/DataHandle.java`
- `core/src/main/java/io/github/dp3510/core/interfaces/LxDataStrategyInt.java`, `LxExecutionContextInt.java`, `LxWorkloadContextInt.java`, `LxProgressSessionInt.java`, `LxProgressControllerInt.java`, `LxCancellationConfigurationInt.java`, `LxCycleConfigurationInt.java`, `LxExecutionProfileInt.java`
- `core/src/main/java/io/github/dp3510/core/execution/AbstractDataStrategyModule.java`, `CopyPerTaskDataStrategyModule.java` (releaseData semantics of built-in strategies)
- `core/src/test/java/io/github/dp3510/core/execution/CycleControllerModuleTest.java` (820 lines, 11 tests, read in full)
- `plan/execution-management/sections/05-execution-engine.md` §5.6 + EXE-10 block; `plan/execution-management/STATUS.md` EXE-10 row + implementer notes
- `git status` / `git log`: no commits by this step (HEAD 295d4cd); all EXE-10 files untracked/new under `execution/` + `execution/` test + `plan/` STATUS — scope clean (massive sibling rename/migration churn in tree is other steps' work, not EXE-10's)

## Reviewer-produced verification (own evidence)

- `mvn -B -ntp -f core/pom.xml test -Dtest=CycleControllerModuleTest` → surefire `Tests run: 11, Failures: 0, Errors: 0`; live nested bars observed (`task-data-*` → `cycles-*` → `cycle-data-reload-*`)
- `mvn -B -ntp -f core/pom.xml test -Dtest='MemoryManagerModuleTest'` (sibling PERF-04b suite, known-issue check) → `Tests run: 12, Failures: 0` — the implementer-reported `testScopeBeginEndProducesPerScopeAllocationDelta` failure (expected 2000000 was 4000000) NO LONGER reproduces; sibling's in-flight fixes landed. Flag resolved, no action needed.
- Isolated full verify: `cp -r core/core /tmp/exe10-review-verify/core && mvn -B -ntp clean verify` → **BUILD SUCCESS, Tests run: 814, Failures: 0, Errors: 0, Skipped: 0**, jar built, jacoco 254 classes (~28s). No sibling turbulence this run.

## What was verified correct

- **§5.6 algorithm coverage**: init (profile resolve context→taskRun fallback, token fallback task→workload, EffectiveDataConfiguration task>workload>profile merge, defensive maxCycles re-check + `EXECUTION_MODULE_MAX_CYCLES` clamp via `ModuleManager.getExecutionModule()`), iterate loop order matches spec (maxCycles → `before-cycle-N` checkpoint → max-duration → ≤100 ms sliced interval sleep capped by remaining duration budget → termination condition → pre-check → processCycle → `after-cycle-N` checkpoint → metrics/progress → post-cycle early-termination → conditional reload → boundary checkpoint), exactly-once `finally` finalization (task-scope releaseData log-and-continue, SHARED_* deferred to `releaseWorkloadData`, progress complete/completeInterrupted/completeFailed, MESSAGE milestone + outcome metric).
- **Crash-resume bug fix is correct**: `cycle.isTerminationRequested()` is now honored post-cycle (captured after metrics/progress at line ~424, reload skipped via `moreCycles`, boundary checkpoint still saved, then TERMINATED break) — matches `ExecutionCycle` javadoc "ends the loop after this cycle completes". The pre-process check retained is dead code on a fresh cycle but harmless.
- **Scope-correct data prep**: `acquireSharedData` = CHM entry + CHM per-run lock + synchronized double-check → exactly one `prepareSharedData` per workload runId under concurrency; `prepareTaskData` per task run; `releaseWorkloadData` idempotent (map remove → release once; second call no-op success). `isSharedScope` keys on resolved `profile.getEffectiveDataStrategy()`, never raw config.
- **Checkpoints**: `token.checkpoint(...)` at before-cycle / after-cycle / before+after-data-reload / cycle-interval slices / before-cycle-finalize; boundary `context.saveCheckpoint(ExecutionCheckpoint(CYCLE_BOUNDARY, nextIndex, nextIndex))` per completed cycle.
- **Interval sleep**: `sleepCycleInterval` slices `min(remaining, 100 ms)`, checkpoint per slice, deadline capped by remaining max-duration budget, InterruptedException → flag restore + WARNING + cancel semantics.
- **Progress bars (OQ-5.4)**: bounded → `startStepProgress(total=effectiveMaxCycles)` + `updateSteps(cycleIndex)`; unbounded+duration → `startProgress` PERCENT + `updatePercent` capped at 99; truly unbounded → STEPS sliding window `UNBOUNDED_CYCLE_PROGRESS_WINDOW=100` internal constant (not env var, per OQ-5.4); per-cycle updates throttled at 250 ms (`PROGRESS_UPDATE_MIN_INTERVAL_NANOS`) since session calls construct log results; nested under `context.getTaskProgress()`; single-step bars for task-data prepare and per-cycle reload.
- **Contract**: `ProcessingResult<CycleRunOutcome>`; outcome FAILED/CANCELLED/TERMINATED returned as `success` payload per SPI doc; contract violations (bad args, missing strategy/token/data config, prepare failure, invalid maxCycles) → `success=false`; init/loop exceptions → `success=true` + FAILED payload + EXCEPTION log.
- **Deviations judged acceptable**: `isCheckpointingEnabled()` does not exist on any contract (verified — `LxCancellationConfigurationInt` has only `getCheckpointIntervalMillis`/`isCancellationEnabled`/`getShutdownTimeoutMillis`); gating boundary checkpoints on `profile.isCancellationEnabled()` is correct since `checkpointIntervalMillis=0` already means "engine-mandated locations only" (`ExecutionDefaults.DEFAULT_CHECKPOINT_INTERVAL_MILLIS=0`, interface javadoc) and cycle boundaries ARE mandated locations.
- **Style**: import sections, one-param-per-line, `catch`/`else` on new line, no streams/lambdas/var/Optional/enhanced-for in main file, validators before other functions, ProcessingResult discipline, kebab progress names, UPPER_SNAKE constants — all conform.
- **Tests**: 11 tests genuinely cover the acceptance bullets — bounded COMPLETED with ordered cycle indexes + 3 boundary checkpoints + metrics assertions; max-duration TERMINATED; 30 s interval cancel mid-sleep → CANCELLED in <10 s; RELOAD_PER_TASK 3-cycle distinct-handle swap (3 prepares / 3 releases); processor-failure FAILED + exactly-once release; SHARED_READ_ONLY two task runs → 1 sharedPrepares / 0 releases until `releaseWorkloadData` + idempotent second call; termination condition TERMINATED; early termination TERMINATED after 1 cycle; pre-cancelled token CANCELLED with 0 processor calls; prepare failure → success=false; arg/strategy/config validation errors.

## Findings

### Blocking

- **B-1 — Double `releaseData` on the same handle when a per-cycle reload's `prepareTaskData` fails after a successful `releaseData`.** In `runCycleLoop` (CycleControllerModule.java ~lines 435–457) `reloadTaskData(...)` internally calls `dataStrategy.releaseData(state.dataHandle, context)`; on success it calls `prepareTaskData`. If `prepareTaskData` then fails, `reloadTaskData` returns error, the loop breaks with FAILED — but `state.dataHandle` still references the handle that was *just released*. `finalizeCycleRun` (~line 960) then calls `releaseData(state.dataHandle, context)` a **second time on the same handle**. This violates the acceptance criterion "every exit path … releases data … exactly once" and relies on consumer `LxDataStrategyInt.releaseData` being idempotent — a property the SPI does not document (built-in strategies tolerate it: `AbstractDataStrategyModule.releaseData` is a no-op success, `CopyPerTaskDataStrategyModule` only evicts a workload-keyed cache, but consumer strategies may close real resources). Deterministic repro: RELOAD_PER_TASK + `isReloadPerCycle` + prepare fails on the reload attempt → `releaseData` invoked twice on handle H1. **Requested fix**: ensure the released handle cannot be released again — e.g., clear/mark `state.dataHandle` as released once `releaseData(previousHandle)` succeeds inside the reload path (before attempting `prepareTaskData`), or have `reloadTaskData` report the release so the caller nulls the stale reference; add a regression test (reload prepare failure → assert each handle is released at most once / `releases` count equals number of distinct prepared handles). Note the sibling sub-case is fine and should be preserved: `releaseData` *failing* during reload leaves `state.dataHandle` intact so finalization retries the release — that retry is desirable.

### Non-blocking observations

- The pre-`processCycle` `cycle.isTerminationRequested()` check (~line 385) is unreachable dead code on a freshly constructed `ExecutionCycle`; harmless, could be dropped or kept defensively — implementer's call.
- `releaseWorkloadData` removes the CHM entries *before* calling `releaseData`; a failed release cannot be retried and a subsequent call reports "nothing to release" success. Acceptable for an idempotent hook, but a retry-capable ordering (remove after successful release, or re-put on failure) would be more robust — EXE-11 should be aware the hook is fire-once.
- `profile.getCheckpointIntervalMillis()` is resolved into `ExecutionProfile` but never consulted by the controller — §5.6 mandates only boundary checkpoints, so this is in-scope-correct; flagging so EXE-11/orchestrator confirms interval-based (non-boundary) checkpointing is owned elsewhere if required.
- `EffectiveDataConfiguration.validate()` delegates to `taskData.validate()` when present and ignores `workloadData.validate()` — acceptable since the resolver already validated both aspects upstream.
- Per-cycle "outcome" is recorded once per run (`cycles.outcome.<outcome>`), not per cycle — a reasonable reading of §5.6 "record per-cycle metric (duration, outcome)"; duration is genuinely per-cycle.
- `isDataReusedAcrossTasks()` returns `true` when `profile == null` — dead branch (profile null-checked earlier); cosmetic.
- Void best-effort helpers (`updateCycleProgress`, `finalizeCycleProgress`, `recordCycleMetrics`, `saveCycleCheckpoint`, `finalizeSingleStepProgress`) catch+log internally rather than returning `ProcessingResult` — consistent with the finalization/best-effort style used by approved sibling modules; acceptable.

## Known-issue check (item 9)

The implementer-reported sibling failure `modules/perf/MemoryManagerModuleTest.testScopeBeginEndProducesPerScopeAllocationDelta` (expected 2000000 was 4000000) **no longer reproduces**: reviewer ran the single test and then the whole class → 12/12 green; the isolated full verify is 814/814 green. PERF-04b's concurrent fixes resolved it. No orchestrator action needed.

## Scope / process

- No commits (HEAD 295d4cd, same as sibling reviews). Files: `execution/CycleControllerModule.java`, `execution/spi/CycleControllerInt.java`, `execution/models/{CycleRunOutcome,ExecutionCycle,ExecutionCheckpoint}.java`, `execution/CycleControllerModuleTest.java`, `plan/.../STATUS.md` — all within declared touches ("execution/models/ cycle impls" covers the model classes). No overlap with sibling PERF-04b files.
- Isolated verify used because sibling agents run `mvn clean` in the shared module dir (documented turbulence pattern); in-repo targeted test run also succeeded this time.

## Recommendation

One focused fix cycle: resolve B-1 (stale-handle double release on reload-prepare failure) + one regression test, then a short re-review of the diff only — everything else verified clean against §5.6 and the acceptance criteria.
