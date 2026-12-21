# EXE-07 review — round 1

- Step: EXE-07 — ExecutionWorkerPoolModule + ExecutionSchedulerModule (+ ExecutionSchedulerInt SPI, TaskRunState)
- Stage: implementation
- Review round: 2 (re-review after B-1 fix)
- Date: 2026-12-15
- Verdict: **APPROVED**

## Round 2 — B-1 fix verification (2026-12-15)

Fix independently re-inspected in `ExecutionWorkerPoolModule.java`:

- `acquirePermitUnits` (lines ~329–399): `synchronized (permitGate)` block now contains ONLY `resolveLiveCeiling()` + `heldUnits`/`grant` math + `permits.tryAcquire(grant,0)` + `WorkerPermit` construction; the `InterruptedException` catch inside the monitor now only sets a boolean flag. Every `ProcessingResult` (success, interrupted-WARNING, cancelled-WARNING, shutdown-WARNING, outer EXCEPTION) is constructed AFTER monitor release; interrupt flag restored outside the lock.
- `resolveLiveCeiling` (lines ~439–448): try/catch removed — failures propagate to the outer catch which builds the EXCEPTION result outside the lock.
- `fetchPerformanceConstraints` (lines ~512–522): now `ModuleManager.existModule` guard + quiet `ModuleManager.getModule` (lock-free CHM read, no `ProcessingResult`) + all-0 sentinel fallback — zero log emission per call; comment documents the T-0002 rationale. Live per-attempt re-read preserved → tighten-only semantics unchanged (ceiling read still inside the same atomic section as check-and-acquire, so a tightened ceiling cannot be overshot).
- Confirmed no other `synchronized`/ProcessingResult-under-lock remains in the file; `getModule`'s internal catch only fires on impossible CHM/cast failure.

Reviewer evidence (round 2):
- `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionWorkerPoolAndSchedulerTest` (in-repo) → **8/8 green**.
- Isolated `/tmp/exe07-verify` refreshed rsync + `mvn -B -ntp -f core/pom.xml clean verify` → **BUILD SUCCESS, Tests run: 758, Failures: 0, Errors: 0, Skipped: 0** (~29 s, jar built, jacoco 235 classes). Suite grew 750→758 from concurrent sibling steps; zero failures — no sibling turbulence this run.

B-1 resolved. All acceptance criteria met; non-blocking observations from round 1 stand as EXE-11 handoff notes (RUNNING-state producer wiring, effectiveSchedulingMode/ParallelTaskSchedulerModule reachability, opt-in owner-token registration, partial-grant semantics). **EXE-07 APPROVED.**

---

## Round 1 record (superseded)

## Evidence inspected

- `execution/ExecutionWorkerPoolModule.java` (622 lines, full read), `execution/ExecutionSchedulerModule.java` (481 lines, full read), `execution/spi/{ExecutionSchedulerInt,WorkerPoolInt,ExecutionPermitInt,TaskSchedulerInt,ExecutionStrategyInt}.java`, `execution/models/{TaskRunState,ExecutionTask,TaskRunOutcome,WorkloadRun,TaskRun}.java`, `execution/ExecutionCancellationToken.java` (`awaitCheckpoint`/`checkpoint` semantics), `execution/TaskRunExecutionSupport.java` + `SequentialTaskSchedulerModule.java` (dispatch/notify integration), `execution/ExecutionStrategySelector.java`, `core/ModuleManager{,Module}.java` (`getModule`/`existModule`/`requireModule`), `tools/debugging/ProcessingResult.java` (ctor emits log unless suppressed), test `execution/ExecutionWorkerPoolAndSchedulerTest.java` (666 lines, full read).
- Plan: `sections/05-execution-engine.md` §5.3 + EXE-07 block, `sections/04-execution-contracts.md` §4.4 step 7 / §4.6, `STATUS.md` EXE-07 row + implementer notes (line ~307) + EXE-17 deviation note (deferred SPI wiring).
- Commands run by reviewer:
  - `git status` / `git log` — execution/ tree fully untracked, no commits, HEAD `295d4cd` (consistent with pipeline).
  - `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionWorkerPoolAndSchedulerTest` → **8/8 green** (surefire report verified).
  - Isolated verify: rsync `core/` (minus target) → `/tmp/exe07-verify`, `mvn -B -ntp -f core/pom.xml clean verify` → 750 tests, **1 failure**: `LifecycleControllerModuleTest.testConcurrentTransitionsHaveExactlyOneWinner` (EXE-09-owned, previously documented flaky). Re-ran `-Dtest=LifecycleControllerModuleTest` standalone → **8/8 green**. Failure unrelated to EXE-07.

## What checks out (verified independently)

- **Pool structure**: manual `ThreadPoolExecutor(core==max==poolCeiling, LinkedBlockingQueue(queueCapacity))`, AbortPolicy → `RejectedExecutionException` → WARNING error on full queue (§5.3/§4.6 backpressure contract). Boot ceiling = min(EXECUTION_MODULE_MAX_CONCURRENCY, availableProcessors−reservedCores[≥1], perf maxWorkerThreads, maxRealCores; 0/neg→unconstrained), resolved once — matches §5.3.
- **Daemon threads**: factory produces `execution-worker-<poolId>-<n>`, `setDaemon(true)` before start, uncaught-exception handler → `ProcessingResult.error(EXCEPTION)`; `getDefaultWorkerPriority` re-read live per creation, clamped, >0 applied. Test proves daemon+name.
- **Permit gate math**: `grant = min(demand, liveCeiling − heldUnits)` with `heldUnits = poolCeiling − availablePermits()`; check-and-`tryAcquire(0)` inside `synchronized(permitGate)` is atomic vs other acquirers — tightened ceilings cannot be overshot. Held permits never revoked (tighten-only). Double-release guarded by `AtomicBoolean` CAS → WARNING, no permit inflation (tested).
- **Live re-read**: every loop iteration re-resolves ceiling via ModuleManager (existModule guard avoids requireModule error spam while PERF-03 module absent; private all-0 sentinel fallback — consistent with PERF-03's consumer-side-fallback note).
- **Cancellation**: owner token (concrete `registerOwnerToken`/`unregisterOwnerToken` helpers — SPI has no token param, flagged judgment call) → `checkpoint("worker-pool-acquire-permit")` + `awaitCheckpoint(50ms)` slices; verified against `ExecutionCancellationToken.awaitCheckpoint` pinned semantics (success+data=false = timeout → loop; success=false = cancel/interrupt → WARNING, interrupt flag restored by token). ≤50 ms granularity meets ≤100 ms acceptance. No-token path `Thread.sleep(50)` still shutdown-responsive.
- **Shutdown**: CAS flag → `executor.shutdown()` → `awaitTermination(timeout)` → on timeout `shutdownNow()` + active-count report (`data=false`) → idempotent second call; InterruptedException restores flag + shutdownNow. Submit-after-shutdown rejected (tested).
- **Permit-failure-runs-task deviation**: `runSubmittedTask` runs `task.run()` even when `acquirePermit` fails (cancel/shutdown/interrupt). Read the logic: worker always proceeds to the task whose own cancellation checkpoints produce the terminal notification — preserves EXE-04's exactly-once `onWorkloadFinished` guarantee and removes a hang class (a task whose permit wait was cancelled would otherwise never notify). No new hang: the thread always exits after `task.run()` returns/throws; throwable caught → EXCEPTION log, never silent thread death. Acceptable deviation.
- **Scheduler**: `scheduleWorkload` validates → resolves single `ExecutionStrategyType` across non-null profiles (null profiles ignored, none→WARNING+SEQUENTIAL_SINGLE fallback, mixed→error) → `registerRunBookkeeping` (all taskRuns QUEUED + taskRunId→workloadRunId CHM index + internal `SchedulerBookkeepingListener` added once per run via `scheduledRuns` guard) → SEQUENTIAL_SINGLE→first SEQUENTIAL-mode `TaskSchedulerInt.scheduleTasks` / BATCH_DISTRIBUTION|PARTITIONING→matching `ExecutionStrategyInt.executeWorkload` / none→error. Bookkeeping terminal transitions driven by listener `onTaskRunFinished` (outcome→TaskRunState map) + `onWorkloadFinished` sweep folding still-live entries to TERMINATED; `markTaskRunRunning` rejects terminal/unknown; `fetchWorkloadStates` LinkedHashMap snapshot; `releaseWorkload` idempotent. End-to-end test proves listener-driven FAILED states on the real pool.
- **SPI**: `ExecutionSchedulerInt` invented signature is minimal and sane (async-accept `scheduleWorkload` + bookkeeping API); `...Int` without `Lx` prefix in `execution/spi/` per §4.1 boundary; EXE-11 extension path OK (manager can call mark*/fetch* or the SPI can grow).
- **TaskRunState**: QUEUED/RUNNING + four terminal values mirroring `TaskRunOutcome`; mapping correct (default→TERMINATED).
- **Scope**: only execution/ + spi + models/TaskRunState + test + STATUS.md; no commits.

## Blocking findings

### B-1 — `ProcessingResult` construction + INFO log emission inside `synchronized (permitGate)` on every poll iteration (T-0002 + log spam) — **RESOLVED in round 2**

`ExecutionWorkerPoolModule.acquirePermitUnits` lines ~337–356: inside the monitor, `resolveLiveCeiling()` → `fetchPerformanceConstraints()` → `ModuleManager.requireModule(LxPerformanceConstraintsInt.class)` returns `ProcessingResult.success(LogStatus.INFO, "The required typed module [...] was retrieved.")`. `ProcessingResult`'s constructor calls `tryOutPut()` for every non-suppressed result (`ProcessingResult.java:84-88`), so **each loop iteration emits an INFO log while holding `permitGate`**. In production `PerformanceConstraintsModule` IS registered as `LxPerformanceConstraintsInt` (PERF-03, `ModuleBuilderControllerModule.java:129`), so every permit waiter logs ~20 lines/sec ("required typed module retrieved") for the entire wait, plus one line per granted acquisition and per submitted task — continuous log spam in exactly the saturated-pool scenario the gate exists for. Additionally `ProcessingResult.error(...)` inside the `InterruptedException` catch and inside `resolveLiveCeiling`'s catch also construct+log under the monitor — the T-0002 pattern (no `ProcessingResult` construction/logging inside locks) that EXE-09's review enforced on `transitionLock`.

Requested change (stays inside the step, preserves §5.3 live-read semantics):
- Replace `ModuleManager.requireModule(...)` with the quiet accessor `ModuleManager.getModule(LxPerformanceConstraintsInt.class)` (already guarded by the existing `existModule` check; `getModule` is a lock-free `TYPED_MODULES.get` with no `ProcessingResult`). Still a live per-attempt read — tighten-only semantics unchanged.
- Restructure so the synchronized block contains only: live-ceiling read, `heldUnits`/`grant` computation, `permits.tryAcquire`. Construct and return every `ProcessingResult` (success and the InterruptedException error) **after** releasing `permitGate`.

## Non-blocking observations

1. **RUNNING state has no automatic producer.** `LxExecutionListenerInt` has only finished-events; `markTaskRunRunning`/`markTaskRunFinished` have zero production callers — task runs go QUEUED→terminal directly. Acceptable for a skeleton step, but EXE-11 must wire `markTaskRunRunning` (or the bookkeeping will never show RUNNING) — carry to EXE-11 notes.
2. **`effectiveSchedulingMode` is never consulted.** `scheduleSequential` hard-requires a `SEQUENTIAL`-mode `TaskSchedulerInt`, so `ParallelTaskSchedulerModule` (PARALLEL) is unreachable through `ExecutionSchedulerModule`, and §5.3's "translates ExecutionStrategyType + TaskSchedulingMode" is only half-implemented. If the EXE-05 resolver can emit `SEQUENTIAL_SINGLE` strategy + PARALLEL/MIXED mode, dispatch silently ignores the mode. Flag for EXE-11/resolver consistency or a scheduler follow-up — not blocking this step since the assigned mapping (SEQUENTIAL_SINGLE→SEQUENTIAL scheduler) is implemented as specified.
3. **Owner-token registration is opt-in via concrete helpers.** Without `registerOwnerToken(runId, token)` (EXE-11 wiring), a cancelled owner's permit wait degrades to the `Thread.sleep(50)` path — still shutdown-responsive but NOT cancel-responsive until a permit frees (the task's own checkpoints then produce CANCELLED). Exactly-once preserved either way; document the wiring requirement for EXE-11.
4. **`SchedulerBookkeepingListener.onTaskRunFinished` re-puts unconditionally** — a notification arriving after `releaseWorkload` would orphan a `taskRunStates` entry with no workload index that a later `releaseWorkload` cannot reach. Near-impossible under the exactly-once/ordering contract (onWorkloadFinished is last); a `containsKey` guard would make it airtight. Optional.
5. **Partial grants**: `grant = min(demand, available)` returns immediately with less than requested when partially satisfiable (e.g. demand 4, available 1 → 1-unit permit). Consistent with the SPI doc ("the granted count is min(demand, pool ceiling, live perf ceiling)") but callers must read `getMaxConcurrency()` for the actual grant — EXE-11 note.
6. Style: three enhanced-for loops over `entrySet()` in `ExecutionSchedulerModule` (lines 232, 258, 466) — tolerated per EXE-09 approved precedent (`LifecycleControllerModule` same pattern); index-loop preference noted only.
7. Sibling turbulence: isolated verify's sole failure is the known EXE-09 `LifecycleControllerModuleTest` concurrency flake (passes standalone); not EXE-07 scope.

## Re-review requirement

Yes — after B-1 is fixed (quiet `getModule` read + results constructed outside `permitGate`), re-run `mvn -B -ntp -f core/pom.xml test -Dtest=ExecutionWorkerPoolAndSchedulerTest` and a full verify; a focused re-review of `acquirePermitUnits` suffices.
