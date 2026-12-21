# Research: Execution engine — admission, dispatch, worker pool, lifecycle

Verified against `main` (~2.0.0-beta). Paths relative to `core/src/main/java/io/github/dp3510/core/`.

## CLAIM A — workload admission (ExecutionManagerModule)

**A.1 Non-atomic check-then-act on the capacity counter — CONFIRMED DEFECT.**

- Check: `if (this.inFlightRuns.get() >= executionModule.EXECUTION_MODULE_MAX_WORKLOADS)` at `execution/ExecutionManagerModule.java:257`.
- Reservation: `this.inFlightRuns.incrementAndGet()` at `execution/ExecutionManagerModule.java:412`, ~155 lines later, after validation, token creation, per-task build, and listener registration.
- Required interleaving: N threads pass line 257 while `inFlightRuns == MAX-1` (or any value ≤ MAX-1); all N then increment at line 412 → active runs exceed `EXECUTION_MODULE_MAX_WORKLOADS`. There is no CAS loop (`getAndIncrement` + bound check) and no other gate.
- Consequence: the configured max-concurrent-workloads ceiling is advisory, not enforced; overshoot bounded by concurrent caller count.
- Severity suggestion: Medium (functional ceiling violation; recovery is automatic once runs finalize).

**A.2 Slot leak if an exception/Error escapes between registration and dispatch — CONFIRMED DEFECT (structural).**

- `activeRuns.put(runId, activeRun)` (line 411) and `inFlightRuns.incrementAndGet()` (line 412) happen before `failAllTaskRuns` / `scheduleWorkload` (lines 419–431).
- The outer `catch (Exception e)` at lines 448–450 returns an error WITHOUT removing the `activeRuns` entry, decrementing `inFlightRuns`, or counting down `completionLatch`. The only cleanup paths are `RunAggregationListener.onWorkloadFinished` (lines 1598–1624) and `forceFinalizeRun` (lines 853–895) — both reachable only via listener events or `requestGlobalShutdown`.
- Trigger: any unchecked exception/Error escaping the body between lines 411–446. All internal helpers are ProcessingResult-wrapped, so this realistically requires an `Error` (e.g., OOME) or an SPI implementation violating the no-throw convention. Leaked run permanently consumes one capacity slot and hangs `awaitTermination`/`runWorkloadSync` until timeout.
- Severity suggestion: Medium-Low (narrow trigger, permanent leak when hit).

**A.3 Duplicate workload IDs — NOT A DEFECT.** `registerWorkload` uses `putIfAbsent` at line 198 (atomic); the earlier `containsKey` at line 188 is a redundant fast-path, harmless.

**A.4 Failed initialization after registration — NOT A DEFECT.** `workload.validate()` runs before `putIfAbsent` (lines 191–198); a workload is only in `registeredWorkloads` after full registration success.

**A.5 Counter underflow / double-release — NOT A DEFECT.** `inFlightRuns.decrementAndGet()` executes only inside `RunAggregationListener.onWorkloadFinished` (line 1616) and `forceFinalizeRun` (line 881), each guarded by the shared `finalized` AtomicBoolean CAS (lines 857, 1598) → exactly once per run. `ExecutorCompletionLatch.countDown()` is also idempotent-safe (line 1624 `finally`).

**A.6 Concurrent completion + removal — NOT A DEFECT.** `activeRuns.remove(runId, activeRun)` is the keyed-remove form (lines 880, 1615); both removers serialize on the same `finalized` CAS.

**A.7 Every failure path releases its reservation exactly once — CONFIRMED for all designed paths.** Post-increment failures (`buildError` line 419, empty-run line 426, schedule-failure lines 433–443) route through `failAllTaskRuns`/`completeEmptyRun` → `fireWorkloadFinished` → `RunAggregationListener.onWorkloadFinished` → finalize+decrement. The only uncovered path is A.2.

**A.8 `unregisterWorkload` TOCTOU — POTENTIAL RISK.** The "no active run for this workloadId" scan (lines 216–221) and `registeredWorkloads.remove` (line 223) are not atomic; a `runWorkload` can pass the `registeredWorkloads.get` at line 252 between the scan and the remove, producing a run for an unregistered workload. Benign for correctness (the run still finalizes normally) but weakens the unregister contract.

## CLAIM B — worker pool (ExecutionWorkerPoolModule)

**B.1 Queue capacity enforcement — NOT A DEFECT.** Bounded `LinkedBlockingQueue` (line 91); rejection caught as `RejectedExecutionException` → WARNING result (lines 197–200). The shutdown-flag precheck race (line 182 vs `execute` at 190) collapses into the same rejection catch.

**B.2 Permit acquisition/release exactly-once — NOT A DEFECT (for all normal paths).** Acquisition is atomic inside `permitGate` monitor: live-ceiling read + grant math + `tryAcquire` in one critical section (`ExecutionWorkerPoolModule.java:343–358`). Release is in a `finally` (lines 422–425) and guarded by `WorkerPermit.markReleased` CAS (lines 153, 610–612) → a permit can never be double-released; every granted permit is released in `runSubmittedTask` finally. Wait-loop exits on shutdown flag (335), owner-token cancel (372–382), interrupt (363–367, 388–392).

**B.3 Dynamic concurrency limits — NOT A DEFECT.** `resolveLiveCeiling` re-reads `LxPerformanceConstraintsInt` each acquisition attempt via quiet `ModuleManager.getModule` (lines 439–448, 512–522); tighten-only semantics (held units never revoked) match the documented contract.

**B.4 Rejected dispatch → indefinite wait — NOT A DEFECT.** All four dispatchers synthesize terminal FAILED notifications on rejection: `SequentialTaskSchedulerModule.java:124–132`, `ParallelTaskSchedulerModule.java:126–132`, `BatchDistributionStrategyModule.java:119–125`, `PartitioningStrategyModule.java:139–154`, via `TaskRunExecutionSupport.failTaskRunDispatch` (`TaskRunExecutionSupport.java:101–167`), which always consumes the remaining-slot counter in `finally` (line 165). When the counter hits 0, `fireWorkloadFinished` fires (line 86–87) → exactly-once claim at `WorkloadRun.tryClaimFinishedNotification` → latch countdown in the listener `finally` (ExecutionManagerModule:1624). Queue rejection cannot leave a workload waiting indefinitely.

**B.5 Remaining hang vectors — POTENTIAL RISK (two narrow ones):**
- (a) Direct `workerPool.shutdown()` (public SPI, lines 230–260) invoked outside `requestGlobalShutdown` purges queued-but-unstarted runnables via `shutdownNow` (line 244) → those slots' counters are never consumed → run hangs in `activeRuns` forever (only `requestGlobalShutdown`'s `forceFinalizeRun` repairs this, ExecutionManagerModule:569–572). Interleaving: `submit` accepted → `shutdownNow` drains queue before a worker picks the task up.
- (b) `runSubmittedTask` outer catch is `catch (Exception e)` only (line 427); an `Error` from `acquirePermit` (line 410) propagates before `task.run()` → the slot's `remainingTaskRuns` counter is never decremented → indefinite wait. The uncaught handler logs the death (lines 548–556) but nothing consumes the slot.

**B.6 Permit failure still runs the task — design note, POTENTIAL RISK (by design).** If `acquirePermit` fails (cancel/shutdown), `permitHeld=false` and the task still executes (lines 410–417, comment 413–415). During shutdown this can run work with zero permit accounting — intentional for exactly-once notification, but it means the concurrency ceiling is not enforced on the cancel/shutdown path.

**B.7 Worker survival — NOT A DEFECT.** Worker body catches `Throwable` from `task.run()` (419), permits released in `finally`, threads are daemon (`execution-worker-<poolId>-<n>`, line 540–541), uncaught handler logs (548–556). Note `task.run()` → `ExecutionTask.run()` → `Runnable.run()` → `runTaskRunAndNotify`, which is itself Throwable-isolated — double isolation.

## CLAIM C — lifecycle model

**Reconstructed state model (LifecycleControllerModule.java:26–38):**

| From | Allowed targets |
|---|---|
| REGISTERED | READY, FAILED |
| READY | RUNNING, FAILED |
| RUNNING | COMPLETED, FAILED, STOP_REQUESTED |
| STOP_REQUESTED | STOPPING, FAILED |
| STOPPING | STOPPED, FAILED |
| STOPPED, COMPLETED, FAILED | (terminal — none) |

- Enforcement: `volatile` state + `synchronized(transitionLock)` check-and-set (lines 135–147); rejected transitions return error `"Illegal lifecycle transition"` (line 150); listeners notified outside the lock (226–244). Transition ownership: only `ExecutionManagerModule` (`transition` at 268–269, `STOP_REQUESTED` at 514/543/689, `driveLifecycleToTerminal` walker at 1385–1432) and the same walker for per-task controllers (1566–1569).
- **Invalid transitions via the controller — NOT A DEFECT.** COMPLETED→RUNNING, FAILED→COMPLETED, STOPPED→RUNNING, and any second terminal transition are all rejected by the empty terminal sets. There is no restart contract (terminal = permanent).
- **Three parallel state tracks — POTENTIAL RISK (divergence, not invalid-transition defect):**
  1. `LifecycleControllerModule` per run/task (validated table above).
  2. `WorkloadRun.state` / `TaskRun.state` — plain `volatile` fields with **public setters bypassing the table entirely** (`models/TaskRun.java:58`, `models/WorkloadRun.java:52`). Writers: `TaskRunExecutionSupport.java:139, 181, 233, 253`; `ExecutionManagerModule.java:830, 952`; `TaskRunExecutionSupport.java:367`. These can encode transitions the controller forbids (e.g. `TaskRun` goes REGISTERED→RUNNING directly at line 181 while its controller is still READY; the controller is later walked READY→RUNNING→terminal by `driveLifecycleToTerminal`).
  3. Scheduler `taskRunStates` map (`ExecutionSchedulerModule.java:339, 447, 473`), a third `TaskRunState` model updated via listener events, with a QUEUED/RUNNING→TERMINATED sweep on workload finish (466–473).
- **Divergence scenario (confirmed reachable):** cancelled run completes naturally — `aggregateWorkloadResult`/`fireWorkloadFinished` set `run.setState(COMPLETED)` (ExecutionManagerModule:952, TaskRunExecutionSupport:367), but the controller sitting at STOP_REQUESTED can only reach STOPPED (walker hops 1412–1415). `fetchWorkloadStates` then reports STOPPED while `run.getState()` reports COMPLETED.
- **Outcome overwrite race — POTENTIAL RISK:** `failTaskRunDispatch` checks `getOutcome() != null` (line 128) then writes FAILED (138–141); an in-flight `executeTaskRun` later unconditionally writes its own outcome (line 232) and state (233), overwriting FAILED→COMPLETED. Notification ordering is still exactly-once (`tryClaimTerminalNotification`, TaskRun.java:82), but the recorded `TaskRun.outcome` can end as COMPLETED while the delivered `TaskRunResult` said FAILED → aggregation counts differ from notified events. Requires a task in flight while the manager fails the slot (real path: partial-dispatch `failAllTaskRuns`, ExecutionManagerModule:437, or shutdown race).

## Confirmed defects

1. **Non-atomic admission capacity check** (A.1) — `inFlightRuns.get() >= MAX` at ExecutionManagerModule:257, `incrementAndGet()` at :412. Concurrent `runWorkload` calls exceed `EXECUTION_MODULE_MAX_WORKLOADS`. Fix direction: CAS reserve (`getAndIncrement` with rollback-on-over-limit) or move the increment to a synchronized/gated section at line 257.
2. **Active-run slot leak on exception between registration and dispatch** (A.2) — catch at :448 doesn't undo `activeRuns.put`/`inFlightRuns.incrementAndGet` (lines 411–412) and doesn't count down the latch. Requires a compensating-failure block (mirror `forceFinalizeRun`) in the catch.

No other claim was confirmed as a defect; A.3–A.7, B.1–B.4, B.7, and the controller-level part of C are verified correctly implemented with explicit exactly-once guards (`tryClaimFinishedNotification`, `tryClaimTerminalNotification`, `finalized` CAS, `markReleased` CAS, `permitGate` monitor).

## Potential weaknesses (need more evidence / accepted-design)

- unregister-vs-run TOCTOU (A.8); direct pool shutdown bypassing `forceFinalizeRun` (B.5a); `Error`-level escape skipping slot consumption (B.5b); permit-free execution on cancel/shutdown path (B.6, documented intent); triple state-track divergence + outcome-overwrite race (C); non-fair `Semaphore` (line 85) allows acquisition-order starvation under contention; `acquirePermit` demand `Integer.MAX_VALUE` for `maxConcurrency<=0` grants the whole remaining ceiling to one owner (line 122).

## Sources inspected

`execution/ExecutionManagerModule.java` (full, 1628 lines), `ExecutionWorkerPoolModule.java` (full), `LifecycleControllerModule.java` (full), `TaskRunExecutionSupport.java` (full), `ExecutionSchedulerModule.java`, `ParallelTaskSchedulerModule.java`, `SequentialTaskSchedulerModule.java`, `BatchDistributionStrategyModule.java` (85–134), `PartitioningStrategyModule.java` (90–169), `ExecutionTaskProcessorAdapter.java` (full), `ExecutionStrategySelector.java`, `models/{TaskRun,WorkloadRun,ActiveWorkloadRun,ExecutionTask,ExecutionLifecycleState,TaskRunState}.java`, `ExecutionCancellationToken.java` (200–259). Tests exist under `core/src/test/java/io/github/dp3510/core/execution/` (not inspected in depth).
