# AUD-001 — Execution Engine: Partial Dispatch Correctness — current-state analysis

## 1. Mandate and scope

Verify, against current source in `/home/main/Projects/Repositories/own/sdks/core`, whether the audit claim still reproduces: `ExecutionManagerModule` uses `activeRun.getTerminalTaskCount().get() == 0` as proof "nothing was dispatched" after a `scheduleWorkload` error, so a mid-dispatch failure could invoke `failAllTaskRuns()` while an accepted task is still executing. Scope: `core/src/main/java/io/github/dp3510/core/execution/**` plus its tests.

## 2. Confirmed facts

### 2.1 Dispatch flow

- `ExecutionManagerModule.runWorkload` builds every `TaskRun` (with `LifecycleControllerInt`, token, profile, adapter) before dispatch — `ExecutionManagerModule.java:444-498` — attaches consumer listeners (`:528`), reserves an in-flight slot via CAS (`tryReserveInFlightSlot`, `:540`, impl `:1171-1189`), publishes into `activeRuns` inside `admissionGate` (`:563-568`), registers `RunAggregationListener` (`:547`), then calls `scheduler.scheduleWorkload(run, workloadContext)` at `:595`.
- `ExecutionSchedulerModule.scheduleWorkload` (`ExecutionSchedulerModule.java:128-158`) validates, resolves a single `ExecutionStrategyType`, calls `registerRunBookkeeping` (`:148`, marks every task run `QUEUED`, attaches `SchedulerBookkeepingListener` once via `scheduledRuns.putIfAbsent` at `:363-364`), then delegates: `SEQUENTIAL_SINGLE` → `TaskSchedulerInt.scheduleTasks`; `BATCH_DISTRIBUTION`/`PARTITIONING` → `ExecutionStrategyInt.executeWorkload`.
- "Accepted" = `WorkerPoolInt.submit(ExecutionTask)` returning success. In `ExecutionWorkerPoolModule.submit` (`ExecutionWorkerPoolModule.java:172-211`), acceptance = `executor.execute(...)` not throwing `RejectedExecutionException` (`:193-204`); rejections: null task/runnable, `shutdownFlag`/`isShutdown` (`:186-189`), full bounded queue (`:201-203`). Permits are acquired on the worker thread inside `runSubmittedTask` (`:461-510`), not at submit — a permit failure still runs the task (`:483-488`).
- Every rejection path in the built-in dispatchers now **synchronously synthesizes** a FAILED terminal result via `TaskRunExecutionSupport.failTaskRunDispatch`: `ParallelTaskSchedulerModule.java:124-132`, `SequentialTaskSchedulerModule.java:124-131` (whole-run rejection fails every slot), `BatchDistributionStrategyModule.java:117-125`, `PartitioningStrategyModule.java:137-154`.
- `failTaskRunDispatch` (`TaskRunExecutionSupport.java:136-196`) claims the slot via `taskRun.trySetTerminalOutcome(FAILED,...)` (first-wins, `TaskRun.java:122-135`), claims `tryClaimTerminalNotification()` (`TaskRun.java:105-107`) and fires `onTaskRunFinished`; a `finally` calls `completeTaskRunSlot` (`:102-116`) which decrements the scheduler's `remainingTaskRuns` and calls `fireWorkloadFinished` (`:383-471`) on zero, gated by `run.tryClaimFinishedNotification()` (`WorkloadRun.java:94-96`, claim at `TaskRunExecutionSupport.java:395`).

### 2.2 Every read/write of `terminalTaskCount`

- Write: only `RunAggregationListener.onTaskRunFinished` — `ExecutionManagerModule.java:2146` (`incrementAndGet`).
- Read: only `ExecutionManagerModule.java:598` — `if (activeRun.getTerminalTaskCount().get() == 0) { failAllTaskRuns(...) } else { WARNING; aggregate via listeners }` (`:595-608`).
- Field: `ActiveWorkloadRun.java:34,57,70`.

### 2.3 Does the audit scenario still reproduce?

**Partially mitigated, not eliminated.** The `terminalTaskCount == 0` linearization at `ExecutionManagerModule.java:598` still exists, and the test header documents it as the intended precondition ("fails WITHOUT dispatching or notifying any slot — the exact precondition of the manager's terminalTaskCount==0 -> failAllTaskRuns branch", `ExecutionManagerDispatchFailureRegressionTest.java:607-610`).

- **Normal rejection path: CLOSED.** Because `failTaskRunDispatch` fires `onTaskRunFinished` synchronously on the scheduling thread, any `submit` rejection increments `terminalTaskCount` to ≥1 **before** `scheduleWorkload` returns; the manager then takes the WARNING/aggregation path (`:605-607`). `ExecutionManagerDispatchFailureRegressionTest.testPartialDispatchAggregatesThroughListeners` (`:209-271`) pins this.
- **Residual hole 1 — mid-dispatch exception escape.** If an unchecked `Exception` escapes inside a dispatch loop *after* a submit was accepted but before any terminal notification (e.g., `new ExecutionTask(...)`/lambda allocation throwing `RuntimeException`, a foreign `WorkerPoolInt.submit` that throws instead of returning an error result), the `catch (Exception)` in the scheduler/strategy (`ParallelTaskSchedulerModule.java:140`, `BatchDistributionStrategyModule.java:133`, `PartitioningStrategyModule.java:162`, `ExecutionSchedulerModule.java:155`) returns an error with `terminalTaskCount == 0` while the accepted task may already be running on a worker. The manager then calls `failAllTaskRuns` (`:601`), which claims `trySetTerminalOutcome(FAILED)` on the in-flight slot, fires its notification, and (fresh counter → `fireWorkloadFinished` → `RunAggregationListener.onWorkloadFinished`, `:2203-2237`) **finalizes the run — removes it from `activeRuns`, decrements `inFlightRuns`, releases shared data/scheduler bookkeeping, counts down the completion latch — while the accepted task still executes**. The straggler's real outcome is later silently discarded (`TaskRunExecutionSupport.java:272-279`, `:80-81`). This is exactly the audit's defect class.
- **Residual hole 2 — foreign SPI implementations.** `ExecutionSchedulerInt`, `ExecutionStrategyInt`, `TaskSchedulerInt`, `WorkerPoolInt` are public SPIs (`execution/spi/`). A third-party scheduler returning an error mid-dispatch without synthesizing per-slot notifications hits the same `terminalTaskCount==0 → failAllTaskRuns` trap. The count==0 check conflates "notified" with "accepted" — `terminalTaskCount` counts *terminal events*, not *accepted submissions*.
- Note: `Throwable`/Error escapes do NOT reach `failAllTaskRuns` — they hit `runWorkload`'s `catch (Throwable)` (`:612-620`) → `rollbackEscapedRun` (`:1201-1233`) → `forceFinalizeRun` (`:1043-1162`), which suppresses per-task notifications before stamping FAILED outcomes — the documented "abandon" semantics.

### 2.4 State model

- Per-task: `TaskRun` holds volatile `outcome`/`startedAtNanos`/`finishedAtNanos`/`errorMessage` plus two CAS claims: `terminalNotificationSent` (consumer `onTaskRunFinished` exactly-once) and `observabilityFinishedEmitted` (LOG-06 bracket) — `TaskRun.java:27-33,105-144`. Authoritative state derives from bound `LifecycleControllerInt` (`:64-78`); `ExecutionLifecycleState` enum + transition walker `driveLifecycleToTerminal` (`ExecutionManagerModule.java:1995-2042`). Outcomes: `TaskRunOutcome` COMPLETED/FAILED/CANCELLED/TERMINATED.
- Per-run: `WorkloadRun` holds `outcome`, `finishedNotificationSent` CAS (`WorkloadRun.java:28-30,94-96`); `ActiveWorkloadRun` adds `completionLatch` (CountDownLatch(1)), `terminalTaskCount`, `finalized` CAS, cancellation timestamps (`ActiveWorkloadRun.java:30-38`). Scheduler bookkeeping `TaskRunState` (QUEUED/RUNNING/COMPLETED/FAILED/CANCELLED/TERMINATED) is a diagnostic projection only (`ExecutionSchedulerModule.java:37-42`).
- Terminal funnel: scheduler-side `remainingTaskRuns` counter → `fireWorkloadFinished`; manager-side synthesized results and `forceFinalizeRun`; all gated by `run.tryClaimFinishedNotification()` and `activeRun.finalized` CAS — exactly-once across paths.
- Slot release: `RunAggregationListener.onWorkloadFinished` (`:2203-2237`) — finalized CAS, lifecycle terminal, metrics, `activeRuns.remove`, `inFlightRuns--`, latch `countDown()` in `finally`.

### 2.5 Cancellation and shutdown during partial dispatch

- `requestWorkloadCancellation` (`:658-701`): lifecycle → `STOP_REQUESTED`, workload token cancel (cooperative), `markRunCancellationRequested` arms the abandon watchdog (`:1668-1682`).
- `requestGlobalShutdown` (`:703-756`): `shutdownInitiated`, cancel all runs, drain `awaitTermination`, escalate `interruptThreads=true`, `workerPool.shutdown`, then `forceFinalizeRun` on remaining (`:746-749`). `forceFinalizeRun` (`:1043-1162`) claims every slot's notification without firing, stamps FAILED outcomes on open slots, fires exactly one `onWorkloadFinished`.
- Shutdown racing dispatch: the dispatch window is not fenced — a `runWorkload` can publish to `activeRuns` and submit while `requestGlobalShutdown` sweeps; `submit` then fails on `shutdownFlag` → per-slot `failTaskRunDispatch` → `terminalTaskCount>0` → WARNING path. New runs are rejected earlier by the `shutdownInitiated` check at `:356`.

### 2.6 Prior fixes coverage vs. gaps

Covered: atomic admission reservation (`tryReserveInFlightSlot` — fix-01), unregister TOCTOU gate (`admissionGate` — fix), escape rollback (`rollbackEscapedRun`), exactly-once notification claims (D1/D2/D3/ki-09, EXE-13), synthesized rejection notifications (DEV-001), worker-thread tracking for interrupt escalation (ki-16/D19 — fix-03 class work), permit-gate unit-leak fix (hard-A/R-4), deterministic concurrency tests (mat-07 class): `ExecutionManagerDispatchFailureRegressionTest` (4 tests incl. barrier-started concurrent failure wave + slot-leak probe), `ExecutionWorkerPoolAndSchedulerTest` (latch-based force-stop, submit-racing-shutdown storm, permit-gate Error injection), `TaskRunExecutionSupportTerminalOutcomeTest` (`testConcurrentTerminalOutcomeClaimsExactlyOneWins`, `testDispatchFailureWinsOverInFlightWorkerExactlyOnce` — **which characterizes the in-flight FAILED-claim as intended**), `ShutdownUnderLoadTest`, `ExecutionEngineSoakTest`, `ExecutionManagerFaultInjectionTest.testSchedulerDispatchErrorRollsBackWithSingleFailedNotification`.

Not covered: no deterministic test injects a mid-dispatch exception escape (accepted submit, zero notifications, scheduler error) — the residual hole in §2.3; no admitted-vs-terminated accounting exists anywhere.

## 3. Implementation implications

- The defect is the conflation of *notification count* with *acceptance count*. Linearization-point candidates: (a) an explicit `acceptedTaskCount`/`admittedTaskCount` on `ActiveWorkloadRun` incremented by the dispatch layer per successful `submit` (requires threading the counter through `ExecutionSchedulerInt`/`TaskSchedulerInt`/`ExecutionStrategyInt` — SPI change — or recording acceptance on `TaskRun` itself via a new CAS/flag written by schedulers at submit-success); (b) keep `terminalTaskCount` but have `failAllTaskRuns` skip slots that provably reached a worker — weaker, still racy; (c) move the zero-dispatch decision onto per-slot `outcome == null` counting only *unsubmitted* slots, which requires knowing submission state — same as (a).
- Cleanest fit with the codebase's module style: add a submission-state field on `TaskRun` (e.g., `dispatchAccepted` set by dispatchers after `submit` success, or a `TaskRunState`-like claim `tryMarkDispatched()`), letting `runWorkload`'s error branch compute "accepted but unterminated" precisely; `failAllTaskRuns` would then only claim never-accepted slots. Alternative: return an explicit accepted-count from `scheduleWorkload` via a richer result type (breaks the `ProcessingResult<Boolean>` SPI signature — larger contract change).
- Whatever is chosen must keep `TaskRun`-monitor/`trySetTerminalOutcome`/`tryClaimTerminalNotification`/`tryClaimFinishedNotification`/`finalized` CAS as the terminal guards — they are the existing exactly-once linearization points.

## 4. Contradictions, risks, open questions

- `testDispatchFailureWinsOverInFlightWorkerExactlyOnce` (`TaskRunExecutionSupportTerminalOutcomeTest.java:126-169`) characterizes a mid-flight FAILED claim as *intended* — AUD-001 remediation must decide whether that semantic is acceptable for the exception-escape path (arguably not: the task's real outcome is falsified) or reserved for genuine rejections/shutdown.
- The residual reachability is narrow in built-in dispatchers (needs an `Exception` — not `Error` — escaping between submits; `workerPool.submit` itself never throws) but trivially reachable for foreign SPI implementations.
- Open: whether `failAllTaskRuns`'s fresh `remaining` counter racing a live scheduler counter can ever double-fire — currently prevented by `tryClaimFinishedNotification`; keep as invariant.
- Research note: the `plan/` tree DOES exist in the working tree (created by orchestrator before this wave); this report's earlier caveat about a missing `plan/` directory was a tooling artifact of the read-only research environment, not a repo fact.

## 5. Sources inspected

- `execution/ExecutionManagerModule.java` (full, 2240 lines)
- `execution/ExecutionSchedulerModule.java`, `ParallelTaskSchedulerModule.java`, `SequentialTaskSchedulerModule.java`, `BatchDistributionStrategyModule.java`, `PartitioningStrategyModule.java`, `ExecutionWorkerPoolModule.java`, `TaskRunExecutionSupport.java` (full or dispatch-relevant ranges)
- `execution/models/{ActiveWorkloadRun,TaskRun,WorkloadRun}.java`
- Tests: `ExecutionManagerDispatchFailureRegressionTest` (full), `TaskRunExecutionSupportTerminalOutcomeTest` (:120-259), plus test-name census of `ExecutionManagerModuleTest`, `ExecutionWorkerPoolAndSchedulerTest`, `ExecutionManagerFaultInjectionTest`, `ExecutionListenerFaultInjectionTest`, `ShutdownUnderLoadTest`, `ExecutionEngineSoakTest`, `TaskRunExecutionSupportCancellationTest`

## Headline answer for planners

The audit's mechanism (`terminalTaskCount == 0` as "nothing accepted" proof at `ExecutionManagerModule.java:598`) is still in the code, but all *designed* rejection paths now synthesize per-slot FAILED notifications before returning, so the trap only fires on an exception escape mid-dispatch or a non-conforming foreign scheduler/strategy. The fix should replace the count==0 heuristic with explicit accepted-submission accounting on `TaskRun`/`ActiveWorkloadRun`; the exactly-once CAS lattice (outcome/notification/finished/finalized claims) already prevents double-notification but does not prevent marking an in-flight task FAILED or finalizing a live run.
