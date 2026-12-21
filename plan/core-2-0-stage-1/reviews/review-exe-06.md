# Review — EXE-06 Deterministic partial-dispatch accounting tests

- Step: EXE-06 (stage: tests), review round 1
- Date: 2026-12-17
- Verdict: **APPROVED**

## Evidence inspected

- `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerPartialDispatchAccountingTest.java` (1225 lines, read in full).
- Plan spec: `plan/core-2-0-stage-1/sections/01-execution-dispatch.md` §3 EXE-06 (lines 217-229) and §4 test matrix S1-S9 + S13 (lines 278-293).
- Production contract points: `ExecutionManagerModule.java:538` (`tryArmPendingTaskCount`), `:645` (`"could not be dispatched"` error), `:826` (`awaitTermination`), `:151` (`getActiveRunCount`); `ExecutionWorkerPoolModule.java:85-107,191-203` (ThreadPoolExecutor core==max==ceiling over `LinkedBlockingQueue(queueCapacity)`, `RejectedExecutionException` → WARNING error).
- `grep Thread.sleep` on the new file: **no matches**.
- Regression-test fakes (`ExecutionManagerDispatchFailureRegressionTest.java:468-740`) are all `private static class` — duplication into the new file is justified; no shared support class existed.
- Command run by reviewer (own evidence): `cd core && mvn -B -ntp -Pall-tests test -Dtest='ExecutionManagerPartialDispatchAccountingTest'` → **Tests run: 9, Failures: 0, Errors: 0, BUILD SUCCESS** (6.9s).

## Determinism analysis (per test)

- **S1/S2/S3 (ordinal rejections):** rejection is injected synchronously inside `WorkerPoolInt.submit` on the dispatch thread; accepted tasks are latch-free and complete on real pool workers. `awaitTermination(15000)` + `getActiveRunCount()==0` bound the tail. No sleeps, no unbounded waits.
- **S4 (all rejected):** asserts `runWorkload` error containing `"could not be dispatched"` (matches `ExecutionManagerModule.java:645`), proven-zero-accepted contract; every slot FAILED once with `"rejected"` message; all `TaskDispatchState.REJECTED`.
- **S5 (blocked-accepted-then-failure):** `startedLatch` proves the accepted task is inside `processTask`; it is parked on `releaseLatch` so `outcome==null` and `taskFinishedCount==1` assertions cannot race. Release → honest COMPLETED. Deterministic.
- **S6 (completion before failure handling):** the strongest test — `SelectiveRejectingWorkerPool.rejectGate` is awaited *inside the rejecting submit call*, and the gate is the listener's `completedSignal` counted down inside `onTaskRunFinished` **after** `taskResults.add`. This pins a real happens-before: the accepted task's COMPLETED notification provably precedes the dispatch error return. Assertions verify notification order (`taskResults.get(0)` = fast COMPLETED, `get(1)` = rejected FAILED), preserved `COMPLETED` outcome + `ACCEPTED` mark, and worker-start nanos evidence. Not implementation trivia — it is the audit's core ordering claim.
- **S7 (completion after failure handling):** both accepted tasks parked on one `releaseLatch`; only the rejected slot may have notified when `runWorkload` returns. Late COMPLETED wins exactly once. Deterministic.
- **S8 (simultaneous completions):** `CyclicBarrier(parties)` with `parties = min(4, poolCeiling)` guarantees all accepted tasks can be inside `processTask` concurrently; barrier/`releaseLatch`/`startedLatch` waits are all timeout-bounded (30s) so a broken interleaving fails the test rather than hanging. Exercises the shared `pendingTaskCount` race via observable contract: exactly one `onWorkloadFinished`, exact completed/failed split.
- **S9 (real pool capacity rejection):** `ExecutionWorkerPoolModule` with ceiling=1, queue=1 — verified against `ExecutionWorkerPoolModule.java:85-107`: first submit hands the task directly to the new worker (never queued), second fills the single queue slot, third hits genuine `RejectedExecutionException`. Because `blockedTask` parks on `releaseLatch`, the worker/queue occupancy cannot decay before later submits — fully deterministic. Asserts mid-dispatch state (`taskFinishedCount==1`, `outcome==null` on accepted slots, `REJECTED`+`FAILED` on the capacity-rejected slot) before releasing.

## Contract fidelity

- Asserts the real contract: `TaskDispatchState` marks (REJECTED vs ACCEPTED) on the authoritative `WorkloadRun` captured by a delegating `CapturingScheduler`, terminal `TaskRunOutcome`s, exactly-once listener accounting (`onTaskRunFinished` per slot, one `onWorkloadFinished`, exact `WorkloadRunResult` split), `processCalls` execution counts, and `activeRuns==0`. `pendingTaskCount` itself is private; the observable exactly-once finish notification is the correct proxy — this is not a weakened assertion.
- Fakes do not bypass the code under test: `SelectiveRejectingWorkerPool` and `CapturingScheduler` delegate every call to the real `ExecutionWorkerPoolModule` / `ExecutionSchedulerModule`; the manager, scheduler strategies, and pool submit path all execute for real. S9 uses the unwrapped real pool.
- Coverage matches the assignment: S1-S9 + S13 exactly-once. S10-S12 are explicitly assigned to EXE-07 per plan §4 — no scope gap.

## Findings

No blocking findings.

Non-blocking observations:

1. `FakeListener.workloadLatch` (line 985, 998, 1019) is counted down but never awaited — dead field; `manager.awaitTermination` is the actual sync point. Harmless.
2. `SelectiveRejectingWorkerPool.submit` returns `LogStatus.ERROR` for rejections while the real pool uses `LogStatus.WARNING` (`ExecutionWorkerPoolModule.java:202-203`). The manager contract keys on `getSuccess()`/marks, not log status, and S9 covers the real WARNING path — cosmetic only.
3. Style conformance is good: 4-space indent, import section comments, `catch` on new line, indexed loops (no streams/lambdas/enhanced-for in test bodies), timeout-bounded gate waits, `@AfterEach` drains tracked pools to protect the global `execution-worker-*` thread scan.

## Verification evidence produced by this reviewer

- `mvn -B -ntp -Pall-tests test -Dtest='ExecutionManagerPartialDispatchAccountingTest'` → 9/9 green (evidence above).
- `grep Thread.sleep` → clean.
- Manual determinism audit of every latch/barrier/gate as detailed above.

## Next action

EXE-06 accepted. Proceed to EXE-07 (cancellation/shutdown/foreign-fallback dispatch tests, S9-S12 remainder + S11b/S12) per plan order. No re-review required unless EXE-07 changes this file.
