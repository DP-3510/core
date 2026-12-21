# Review — exec-2 (round 1)

- Step: `exec-2` — Permit wait bound + task-state API (F18, F19)
- Stage: implementation review
- Date: 2026-12-18
- Verdict: **APPROVED**

## Evidence inspected

- `git diff` of the step's production files on `dev` (uncommitted):
  - `core/src/main/java/io/github/dp3510/core/modules/ExecutionModule.java`
  - `core/src/main/java/io/github/dp3510/core/builders/env/modules/ExecutionModuleBuilder.java`
  - `core/src/main/java/io/github/dp3510/core/execution/ExecutionWorkerPoolModule.java` (full read of `acquirePermitUnits` lines 355–493, ctor 90–105, `resolveLiveCeiling`/`fetchPerformanceConstraints` comments)
  - `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java` (`fetchWorkloadStates` 846–862, new `fetchWorkloadStateMap` 864–887, activeRuns write sites)
  - `core/src/main/java/io/github/dp3510/core/interfaces/execution/LxExecutionManagerInt.java` (full file)
- Test diffs: `ExecutionModuleTest.java`, `ExecutionModuleBuilderTest.java`, `ExecutionWorkerPoolAndSchedulerTest.java` (3 new F18 tests + F42 test from exec-1), `ExecutionManagerModuleTest.java` (new `testFetchWorkloadStateMapReflectsConcurrentRuns`).
- Docs: new `docs/reference/configuration/variables/execution/EXECUTION_MODULE_PERMIT_WAIT_{ENABLED,MILLIS}.md`, index/README updates, `docs/core/execution/configuration.md`, `docs/api/interfaces/execution.md`, `docker/java-21/core-env/execution.env.example`.
- Plan: `plan/audit-remediation-c/PLAN.md` step exec-2 (acceptance: bounded/unbounded wait modes via config; immutable Map<String,state> snapshot API; additive only); `reviews/review-exec-1.md` (F31/F38/F42 in the same files already APPROVED — explains the non-exec-2 hunks present in the diffs).
- Reviewer-run verification: `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionModuleTest,ExecutionModuleBuilderTest,ExecutionWorkerPoolAndSchedulerTest,ExecutionManagerModuleTest' -DfailIfNoTests=false` → **BUILD SUCCESS**, 64 tests, 0 failures/errors (ExecutionModuleTest 7, ExecutionModuleBuilderTest 14, ExecutionWorkerPoolAndSchedulerTest 18, ExecutionManagerModuleTest 25).

## Acceptance criteria check

1. **Bounded/unbounded wait modes via config (F18)** — PASS.
   - `ExecutionModule`: new `public final` fields `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` (default `false`) and `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` (default `30000L`); no-arg ctor sets the same defaults; 13-arg ctor delegates to the new 15-arg ctor with `false`/`30000L` — old signature and semantics preserved (BC).
   - `ExecutionModuleBuilder`: parses `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` (parseBoolean, default false) and `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` (parseLong, default 30000), both included in the all-success check; `validateInputArgs` rejects `< 0` millis; builds via the 15-arg ctor.
   - `ExecutionWorkerPoolModule`: fields resolved once in ctor (`permitWaitEnabled`, `permitWaitMillis` clamped `Math.max(0, …)`). In `acquirePermitUnits`: `waitStartedNanos = System.nanoTime()` and `permitWaitBoundNanos = enabled ? MILLISECONDS.toNanos(millis) : -1` before the loop.
   - **Deadline math**: `System.nanoTime()` difference vs bound is the correct monotonic idiom (no wall-clock, no overflow issue for realistic bounds); `TimeUnit.MILLISECONDS.toNanos` saturates rather than overflowing. Check placement is once per loop iteration, AFTER the shutdown check, ceiling read, gate attempt, interrupt check, and the token `checkpoint`/`awaitCheckpoint` (or `Thread.sleep`) — so cancellation, interrupt and shutdown all retain prompt WARNING exits and win over the timeout within the same iteration. Overshoot bounded by `PERMIT_WAIT_SLICE_MILLIS` (50 ms) — documented.
   - **Timeout path leaks nothing**: the deadline check sits after the synchronized grant block; at that point either `grantedPermit != null` (already returned success) or nothing was acquired — `tryAcquire` success always pairs with `createWorkerPermit` and an immediate return, and the `catch (Throwable)` release path (F31/hard-A) is untouched. Returning a WARNING error consumes zero permit units — verified by the new test asserting the ceiling is intact for `owner-c` after a timeout.
   - **Unbounded path**: `permitWaitBoundNanos == -1` makes the deadline `if` permanently false; the only additions are two cheap local computations per call. Semantics identical to pre-change ("byte-for-byte" comment is slightly loose — two `long` locals are computed — but behavior is unchanged).
   - Edge: `PERMIT_WAIT_MILLIS=0` + enabled still completes one 50 ms slice before the first deadline check fires — explicitly documented in the new env-var doc page ("at most one 50 ms wait slice"). Acceptable.
2. **Immutable Map<String,state> snapshot API (F19)** — PASS.
   - `LxExecutionManagerInt.fetchWorkloadStateMap()` is a `default` method returning an error `ProcessingResult` — existing third-party implementors stay source- and binary-compatible (additive interface method).
   - `ExecutionManagerModule` override iterates `this.activeRuns.values()` — the identical weakly-consistent CHM sweep used by `fetchWorkloadStates()` (lines 850 vs 875), so retention semantics match exactly (only tracked runs; finalized runs are removed from `activeRuns` and drop out). No lock is taken — consistent with the existing `fetchWorkloadStates` contract; the comment correctly describes the weakly-consistent live-view semantics.
   - Result is `new LinkedHashMap` populated from `snapshot.getRunId()` → snapshot, wrapped in `Collections.unmodifiableMap` — callers cannot mutate engine state; the backing map is not shared. Keyed by run id; test asserts `stateMap.get(runResult.getData())` non-null and `snapshot.getRunId()` equals the run id.
   - Exception path returns `LogStatus.EXCEPTION` per convention.
3. **Additive only** — PASS. No existing signatures removed; the only behavioral change is opt-in (`PERMIT_WAIT_ENABLED` defaults false) plus one new interface default method and one override.

## Non-blocking observations

1. `LxExecutionManagerInt.java:138–139` — the default method calls `ProcessingResult.error(...)` once and discards the result, then returns a second identical `ProcessingResult.error(...)`. Since result construction emits the log, every call on an unsupported implementation logs the same ERROR twice. Recommend collapsing to a single `return ProcessingResult.error(...)` (or keeping the first call only if an explicit pre-return log is intended — but then the message would still double). Cosmetic; does not affect the contract.
2. `ExecutionWorkerPoolModule` and `ExecutionManagerModule` diffs also contain exec-1 hunks (F31 ceiling hoist, F38 shutdown admission gate, F42 putIfAbsent) — those were reviewed and APPROVED separately in `reviews/review-exec-1.md`; not part of this step's acceptance and not re-litigated here.
3. `fetchWorkloadStateMap` keys by `snapshot.getRunId()` rather than the `activeRuns` CHM key; they are the same value today (runId is the run identity, asserted by test). If a future snapshot ever reported a different id, entries could collide — a `stateMap.put(activeRun-key…)` alternative would be marginally more robust, but current behavior is correct.

## Re-review required?

No — unless the orchestrator wants the trivial double-`ProcessingResult.error` cleanup in `LxExecutionManagerInt` folded into a follow-up; it does not block acceptance.
