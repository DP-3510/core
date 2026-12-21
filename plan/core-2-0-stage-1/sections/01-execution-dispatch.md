# Section 01 — AUD-001 Execution Engine partial-dispatch correctness

Planner: P-A. Scope: remediation design and minimal-step decomposition for audit AUD-001 only. Evidence base: `research/execution-dispatch.md` (R1, read fully), `research/prior-art-lifecycle.md` §2.3/§3, `STATUS.md`, `PLAN.md`, and direct source reads cited inline. No implementation is performed by this section.

Audit requirement summary reproduced faithfully: distinguish Dispatch/Submission/Execution/Terminal states; `terminalTaskCount == 0` must NOT prove nothing was accepted; a failure submitting a later task must not finalize already-accepted tasks; a workload reaches a terminal outcome only after all accepted tasks reach terminal outcomes or through explicit force-finalization; terminal outcome/notification/resource release stays exactly-once; acceptance needs a defined linearization point; deterministic tests (CountDownLatch/CyclicBarrier, no `Thread.sleep`) must cover first/middle/last rejection, accepted-blocked-then-failure, completion before/after failure handling, cancellation during partial dispatch, shutdown during partial dispatch, simultaneous completions, capacity exhaustion, worker-pool failure, and exactly-once verification.

---

## 1. Design decision and rationale

### D-EXE-1 — Primary accounting model: per-`TaskRun` dispatch-state claim + one shared run-level pending-slot counter

Chosen model: **(a) per-`TaskRun` submission-state claim**, backed by **one `WorkloadRun`-level `pendingTaskCount`** that every terminal accounting path decrements. Rejected candidates:

- **(b) `acceptedTaskCount` on `ActiveWorkloadRun` only** — insufficient: a count cannot distinguish *which* slots are safe to fail, cannot express REJECTED vs NOT_SUBMITTED vs ambiguous foreign submissions, and still leaves the scheduler-local `remainingTaskRuns` counters free to finalize early. It also cannot be written correctly by foreign `TaskSchedulerInt`/`ExecutionStrategyInt` implementations that only see `TaskRun`/`WorkloadRun`.
- **(c) richer `scheduleWorkload` result** — rejected as primary because it breaks the `ExecutionSchedulerInt.scheduleWorkload → ProcessingResult<Boolean>` SPI signature (`spi/ExecutionSchedulerInt.java:49-52`) and every `ExecutionStrategyInt`/`TaskSchedulerInt` signature, forcing all foreign implementations to recompile and still not helping schedulers that return `error` after partial acceptance unless they also report per-slot detail. Kept as a possible later SPI enrichment, not Stage-1.

Why per-`TaskRun` state is the right linearization object:

- The defect is exactly the conflation of *terminal notification count* (`ActiveWorkloadRun.terminalTaskCount`, written only at `ExecutionManagerModule.java:2146`, read only at `:598`) with *accepted submission*. Acceptance is a per-slot fact; store it on the slot.
- `TaskRun` already owns the exactly-once terminal lattice (`trySetTerminalOutcome` first-wins synchronized claim `TaskRun.java:122-135`, `tryClaimTerminalNotification` `:105-107`, `tryClaimObservabilityFinishedEmitted` `:142-144`). Dispatch state joins that lattice instead of adding a parallel truth.
- Foreign SPI implementations (`ExecutionSchedulerInt`, `ExecutionStrategyInt`, `TaskSchedulerInt`, `WorkerPoolInt` under `execution/spi/`) already receive `TaskRun`/`WorkloadRun` objects, so they can mark acceptance without any signature change.

Acceptance linearization point (defined): **the successful return of `WorkerPoolInt.submit(ExecutionTask)`**. Immediately after `submitResult.getSuccess()` the dispatcher calls `taskRun.tryMarkDispatchAccepted()` as the next non-throwing statement. `tryMarkDispatchAccepted`/`tryMarkDispatchRejected`/`tryMarkSubmissionStarted` are synchronized check-and-set methods on `TaskRun` that allocate nothing and log nothing, so there is no throwing operation between the submit success and the acceptance claim. A slot that reaches a worker without a prior mark is retro-marked by `TaskRunExecutionSupport.runTaskRunAndNotify` via `tryMarkExecutionStarted()` — execution start is proof of acceptance.

### D-EXE-2 — Dispatch state is engine-internal; terminal/execution states stay derived

Add `models/TaskDispatchState` enum: `NOT_SUBMITTED`, `SUBMISSION_IN_PROGRESS`, `ACCEPTED`, `REJECTED`. It is deliberately separate from `TaskRunState` (`models/TaskRunState.java:19-32`), which is documented diagnostic-only scheduler bookkeeping that may lag (`ExecutionSchedulerInt.java:24-29`, `TaskRunState.java:13-15`).

Mapping to the audit state vocabulary:

| Audit state | Engine representation |
|---|---|
| NOT_SUBMITTED | `TaskRun.dispatchState == NOT_SUBMITTED`, `outcome == null`, lifecycle still `READY` (`runWorkload` creates task lifecycles at `READY`, `ExecutionManagerModule.java:461-463`). |
| SUBMISSION_IN_PROGRESS | `dispatchState == SUBMISSION_IN_PROGRESS` between `tryMarkSubmissionStarted()` and the submit result; transient on the dispatch thread. |
| ACCEPTED | `dispatchState == ACCEPTED` after submit success or worker-start proof; may be QUEUED in the pool (not yet RUNNING). |
| RUNNING / EXECUTION | derived, not stored: `startedAtNanos > 0` (`TaskRunExecutionSupport.java:207-217`) and/or bound lifecycle `RUNNING`. |
| COMPLETED / FAILED / CANCELLED / TERMINATED | existing `TaskRun.outcome` (`TaskRunOutcome`) + `finishedAtNanos`/`errorMessage`, claimed first-wins by `trySetTerminalOutcome`; consumer terminal event via `tryClaimTerminalNotification`. |
| REJECTED | `dispatchState == REJECTED` for pool rejection, capacity/shutdown rejection, or a slot proven undispatched by its owning dispatcher; terminal FAILED outcome is still synthesized exactly once by `failTaskRunDispatch`. |

Nothing in `TaskRunResult`/`WorkloadRunResult`/`LxExecutionListenerInt` changes: consumers still see only terminal outcomes. Dispatch state is engine-internal diagnostic/accounting, like `ActiveWorkloadRun` itself (`ActiveWorkloadRun.java:16-21`).

### D-EXE-3 — One shared `WorkloadRun.pendingTaskCount` replaces per-dispatcher `remainingTaskRuns` counters

Today every built-in dispatcher allocates its own `AtomicInteger remainingTaskRuns` (`ParallelTaskSchedulerModule.java:107`, `SequentialTaskSchedulerModule.java:108`, `BatchDistributionStrategyModule.java:91`, `PartitioningStrategyModule.java:104`) and `ExecutionManagerModule.failAllTaskRuns` allocates yet another fresh counter (`ExecutionManagerModule.java:990`). That is why a manager-side fail-all can fire `onWorkloadFinished` while accepted workers are still live: the fresh counter reaches zero independently of the scheduler counter.

Change: `WorkloadRun` owns `pendingTaskCount` (`AtomicInteger`, armed once to `taskRuns.size()` before dispatch) plus `tryArmPendingTaskCount(int)`. Every slot is accounted **exactly once** against this shared counter:

- accepted slot → `runTaskRunAndNotify` `finally` → `completeTaskRunSlot(run, run.getPendingTaskCount())`;
- rejected/undispatched slot → `failTaskRunDispatch`/`completeTaskRunSlot` with the same counter;
- null slot → `completeTaskRunSlot(run, run.getPendingTaskCount())` directly (never through `failTaskRunDispatch`, whose null-`taskRun` path would decrement with `run == null` and could consume the last slot without firing — `TaskRunExecutionSupport.java:144-145,193-195`).

`completeTaskRunSlot` still calls `fireWorkloadFinished(run)` only when the shared counter transitions to zero (`TaskRunExecutionSupport.java:102-116,383-471`), and `fireWorkloadFinished`/`notifyWorkloadFinishedListeners` remain gated by `WorkloadRun.tryClaimFinishedNotification()` (`WorkloadRun.java:94-96`, `TaskRunExecutionSupport.java:395`, `ExecutionManagerModule.java:1402`). Net effect: workload terminal notification can only happen after every built slot has exactly one terminal accounting, i.e. after all accepted tasks terminated and all unaccepted slots were synthesized — satisfying "workload terminal only after all accepted tasks reach terminal outcomes" for every conforming dispatch path. Explicit force-finalization (`forceFinalizeRun`, `ExecutionManagerModule.java:1043-1162`) remains the separate escape and keeps its suppress-notification-then-stamp-FAILED semantics.

Arming is idempotent: `ExecutionManagerModule` arms after the task list is built; each built-in dispatcher also calls `run.tryArmPendingTaskCount(taskRuns.size())` as a fallback so leaf schedulers/strategies remain correct when driven directly by tests without the manager. `tryArm` only sets the counter when it is still `-1`, so double-arm with the same size is a no-op.

### D-EXE-4 — Built-in dispatchers reconcile before returning an error; the manager never guesses

Every built-in dispatch loop gets a catch-path reconciliation helper `TaskRunExecutionSupport.reconcileUndispatchedTaskRuns(run, taskRuns, run.getPendingTaskCount(), reason)`:

- `taskRun == null` → `completeTaskRunSlot(run, pending)`;
- `outcome != null` → already accounted, skip;
- `dispatchState == ACCEPTED` → live/accepted, skip (this is the AUD-001 fix);
- otherwise (`NOT_SUBMITTED`, `SUBMISSION_IN_PROGRESS`, `REJECTED` with no outcome) → `tryMarkDispatchRejected()` then `failTaskRunDispatch(taskRun, pending, reason)`.

Because built-in dispatchers mark `ACCEPTED` immediately after every successful `submit`, a non-accepted slot at reconciliation time is proven undispatched **under the `WorkerPoolInt.submit` atomic accept/reject contract**: `submit` either returns success (accepted) or returns an error/throws before acceptance (`ExecutionWorkerPoolModule.java:172-211` only returns errors for null task/runnable, shutdown, or `RejectedExecutionException`; it never throws after `executor.execute` succeeds). A foreign `WorkerPoolInt` that enqueues and then throws violates that contract; that case is covered by the conservative fallback in D-EXE-6, not by falsifying the slot.

`ExecutionManagerModule.runWorkload` (`:595-608`) replaces the `terminalTaskCount == 0` heuristic with mark-based reconciliation:

1. Always run the narrow `failDispatchRejectedTaskRuns` pass first: it synthesizes FAILED only for slots explicitly `REJECTED` with `outcome == null` (foreign conforming schedulers may mark rejected without synthesizing), plus null-slot accounting. It never touches `NOT_SUBMITTED`, `SUBMISSION_IN_PROGRESS`, or `ACCEPTED`.
2. Count `provenAccepted` = `dispatchState == ACCEPTED || startedAtNanos > 0`.
3. Count `ambiguous` = `outcome == null && (NOT_SUBMITTED || SUBMISSION_IN_PROGRESS)`.
4. Decision:
   - `provenAccepted > 0` → partial dispatch: log WARNING, return success with runId (existing partial-path contract at `:605-610`). Accepted tasks finalize through listeners; unaccepted marked slots were already synthesized; ambiguous slots are left untouched (see D-EXE-6).
   - `provenAccepted == 0 && ambiguous == 0` → zero-accepted proven (every slot terminal or REJECTED): return the existing `could not be dispatched` error. The run has already finalized exactly once through the shared counter.
   - `provenAccepted == 0 && ambiguous > 0` → acceptance unknown (non-conforming foreign scheduler): do **not** synthesize failures for ambiguous slots; log WARNING and return success with runId so the run stays tracked and can still finish via real terminal events or explicit force-finalization. This is the safe fallback — it never marks a possibly-accepted task FAILED.

`failAllTaskRuns` (`:984-1000`) is replaced by the shared-counter reconcile for the pre-dispatch `buildError` path (`:583-586`): at that point no slot can be accepted, so `reconcileUndispatchedTaskRuns` fails every slot exactly once through `run.getPendingTaskCount()`.

### D-EXE-5 — Semantic conflict resolution: keep first-wins CAS, change who is allowed to claim

`TaskRunExecutionSupportTerminalOutcomeTest.testDispatchFailureWinsOverInFlightWorkerExactlyOnce` (`:126-169`) pins `trySetTerminalOutcome`/`tryClaimTerminalNotification` as first-wins: a FAILED claim can preempt an in-flight worker and the worker's later COMPLETED loses. **Decision: the test stays**, but its meaning is narrowed in comments/docs to *mechanism*, not *policy*:

- The CAS claim remains the terminal linearization point for genuine terminal writers: worker completion, explicit dispatch rejection of a never-accepted slot, shutdown `forceFinalizeRun`, and the opt-in abandon watchdog.
- AUD-001 remediation removes the *caller* that could invoke `failTaskRunDispatch` on an ACCEPTED slot from the schedule-error path. After the fix, no dispatch-reconciliation path calls `trySetTerminalOutcome(FAILED)` on a slot whose `dispatchState == ACCEPTED` or whose worker has started (`startedAtNanos > 0`). Therefore the exception-escape path can no longer falsify an accepted task; the in-flight FAILED-claim remains possible only through explicit force-finalization/shutdown semantics, which the audit explicitly allows ("or explicit force-finalization").
- Add a regression assertion that `reconcileUndispatchedTaskRuns`/`failDispatchRejectedTaskRuns` skip an ACCEPTED in-flight slot (EXE-06), so the policy is pinned separately from the CAS mechanism test.

### D-EXE-6 — Foreign/non-conforming SPI fallback is conservative and explicit

Foreign `ExecutionSchedulerInt`/`ExecutionStrategyInt`/`TaskSchedulerInt` implementations are not forced to report acceptance through a new result type. The contract update (EXE-08 docs + SPI comments) states they SHOULD mark `TaskRun` dispatch state (`tryMarkSubmissionStarted`/`tryMarkDispatchAccepted`/`tryMarkDispatchRejected`) and SHOULD reconcile undispatched slots with `reconcileUndispatchedTaskRuns` before returning an error.

Fallback when they do not:

- Manager counts only **proven** acceptance (`ACCEPTED` or `startedAtNanos > 0`). Bare `NOT_SUBMITTED`/`SUBMISSION_IN_PROGRESS` is ambiguous and is never synthesized FAILED by the manager.
- If a foreign scheduler accepts work without marking and returns error, the accepted task still runs and reports through the normal listener path; the manager did not falsify it. If no terminal events ever arrive, the run remains in `activeRuns` until `requestWorkloadCancellation`/`requestGlobalShutdown`/abandon-watchdog force-finalizes it — exactly the audit's "explicit force-finalization" escape.
- Trade-off (documented, open question OQ-1): a foreign scheduler that returns error after accepting *nothing* and marks *nothing* leaves the run tracked until force-finalization rather than failing fast. This is the price of never finalizing a possibly-accepted task; built-in paths always reconcile, so the hang is confined to doubly-non-conforming foreign SPI use.

`WorkerPoolInt.submit` contract is tightened in docs only: implementations MUST be atomic accept-or-reject — return `error` before acceptance, never enqueue-then-throw. Built-in `ExecutionWorkerPoolModule.submit` already satisfies this (`:193-206`).

---

## 2. Exact change list (file:line anchors)

Production changes:

1. `core/src/main/java/io/github/dp3510/core/execution/models/TaskDispatchState.java` — NEW enum `NOT_SUBMITTED`, `SUBMISSION_IN_PROGRESS`, `ACCEPTED`, `REJECTED`.
2. `core/src/main/java/io/github/dp3510/core/execution/models/TaskRun.java`
   - add `private volatile TaskDispatchState dispatchState` near `:27-33`;
   - init `NOT_SUBMITTED` in ctor `:36-49`;
   - add synchronized `tryMarkSubmissionStarted()`, `tryMarkDispatchAccepted()`, `tryMarkDispatchRejected()`, `tryMarkExecutionStarted()` and `getDispatchState()` in OTHER after `tryClaimObservabilityFinishedEmission` (`:142-144`). Acceptance may be claimed after an instant completion only when execution evidence exists (`outcome != null && startedAtNanos > 0`), because submit-success is the linearization point but a synthesized/force-finalized terminal outcome with no worker start must not be retro-labeled ACCEPTED; rejection is denied once `ACCEPTED`; execution-start may claim `ACCEPTED` from any non-accepted non-terminal state as proof of acceptance.
3. `core/src/main/java/io/github/dp3510/core/execution/models/WorkloadRun.java`
   - add `private final AtomicInteger pendingTaskCount = new AtomicInteger(-1);` near `:30`;
   - init in ctor `:33-43`;
   - add `tryArmPendingTaskCount(int)`, `getPendingTaskCount()`, `isPendingTaskCountArmed()` in OTHER before `tryClaimFinishedNotification` (`:89-96`).
4. `core/src/main/java/io/github/dp3510/core/execution/TaskRunExecutionSupport.java`
   - `runTaskRunAndNotify`: after the `outcome != null` early return (`:57-62`) call `taskRun.tryMarkExecutionStarted()` before tracking/execution;
   - add `reconcileUndispatchedTaskRuns(...)` and `failDispatchRejectedTaskRuns(...)` after `failTaskRunDispatch` (`:136-196`);
   - keep `completeTaskRunSlot`/`fireWorkloadFinished`/`tryClaimFinishedNotification` lattice unchanged (`:102-116`,`:378-471`).
5. `core/src/main/java/io/github/dp3510/core/execution/ParallelTaskSchedulerModule.java` — replace local counter `:107`; arm `run.tryArmPendingTaskCount(taskRuns.size())`; per slot `tryMarkSubmissionStarted()` before `workerPool.submit` (`:124`), `tryMarkDispatchAccepted()` on success, `tryMarkDispatchRejected()`+`failTaskRunDispatch` on error (`:126-132`); catch (`:140-142`) calls `reconcileUndispatchedTaskRuns` before returning error.
6. `core/src/main/java/io/github/dp3510/core/execution/SequentialTaskSchedulerModule.java` — same pattern for the single group submission (`:107-132`): arm, mark all `SUBMISSION_IN_PROGRESS` before submit, all `ACCEPTED` on success, all `REJECTED`+fail on error, catch reconcile.
7. `core/src/main/java/io/github/dp3510/core/execution/BatchDistributionStrategyModule.java` — same per-task pattern as Parallel (`:91-129`); null slot keeps `completeTaskRunSlot(run, pending)` (`:101`); catch reconcile (`:133-135`).
8. `core/src/main/java/io/github/dp3510/core/execution/PartitioningStrategyModule.java` — shared counter (`:104`); per partition mark group `SUBMISSION_IN_PROGRESS` before submit (`:137`), group `ACCEPTED` on success, group `REJECTED`+per-slot fail on error (`:139-154`); catch reconcile across all task runs (`:162-164`).
9. `core/src/main/java/io/github/dp3510/core/execution/ExecutionSchedulerModule.java` — after empty check/`registerRunBookkeeping` (`:138-148`) add `run.tryArmPendingTaskCount(taskRuns.size())` fallback; no signature changes.
10. `core/src/main/java/io/github/dp3510/core/execution/ExecutionManagerModule.java`
    - arm `run.tryArmPendingTaskCount(builtTaskRuns.size())` after `builtTaskRuns` registration loop (`:517-526`);
    - replace `failAllTaskRuns` (`:984-1000`) with shared-counter `reconcileUndispatchedTaskRuns` for the `buildError` path (`:583-586`);
    - rewrite schedule-error branch (`:595-608`) per D-EXE-4; add private counters/helpers `countProvenAcceptedTaskRuns`, `countAmbiguousTaskRuns`, `failDispatchRejectedTaskRunsQuietly` near other tools;
    - do not change `requestWorkloadCancellation` (`:658-701`), `requestGlobalShutdown` (`:703-756`), `forceFinalizeRun` (`:1043-1162`), `rollbackEscapedRun` (`:1201-1233`), or `RunAggregationListener` (`:2119-2238`) except keeping them compatible with the shared counter.

SPI/doc-comment changes (same step as implementation where noted): `execution/spi/ExecutionSchedulerInt.java`, `ExecutionStrategyInt.java`, `TaskSchedulerInt.java`, `WorkerPoolInt.java` javadoc-lite comments documenting the marking contract and atomic submit accept/reject — no signature changes.

Test changes:

- `core/src/test/java/io/github/dp3510/core/execution/ExecutionManagerDispatchFailureRegressionTest.java` — update `FailingScheduler` (`:611-664`) to mark every `TaskRun` `REJECTED` before returning the zero-dispatch error (proving zero acceptance); update `testSequentialDispatchRejectionFailsEverySlotExactlyOnce` (`:278-327`) expectation to `runWorkload` error for proven zero-accepted while listener events still fire exactly once; keep partial-dispatch test (`:209-271`) on the success path.
- `core/src/test/java/io/github/dp3510/core/execution/TaskRunExecutionSupportTerminalOutcomeTest.java` — keep `testDispatchFailureWinsOverInFlightWorkerExactlyOnce` (`:126-169`); narrow its header comment to CAS-mechanism scope and add policy note (D-EXE-5).
- Any other test fake implementing `ExecutionSchedulerInt`/`ExecutionStrategyInt`/`TaskSchedulerInt` and returning dispatch errors must mark `REJECTED`/`ACCEPTED` to express intent (grep `scheduleWorkload`/`executeWorkload`/`scheduleTasks` error returns under `core/src/test`).
- NEW deterministic test classes in EXE-06/EXE-07 (names fixed there).

Docs changes (EXE-08): `docs/api/spi/execution-spi.md`, `docs/core/execution/ExecutionSchedulerModule.md`, `docs/core/execution/batch-and-data-strategies.md` if it describes dispatch counters, `docs/architecture/README.md` execution flow mermaid (`:311-334`), `docs/operations/known-issues.md` execution section (`:164-210`) to record the conservative foreign-SPI fallback, `docs/testing/guarantees-registry.md` execution table (`:37-50`) to add/adjust the partial-dispatch guarantee row. Do NOT edit frozen `docs/2.0.0/**`.

---

## 3. Step decomposition

### Step EXE-01 — Dispatch-state and shared-counter primitives
- id: EXE-01
- stage: implementation
- title: TaskDispatchState + TaskRun marks + WorkloadRun pendingTaskCount + support helpers
- goal: Add the accounting primitives without changing dispatcher/manager behavior yet.
- depends_on: []
- touches: [execution/models/TaskDispatchState.java (new), execution/models/TaskRun.java, execution/models/WorkloadRun.java, execution/TaskRunExecutionSupport.java, execution/spi/*.java comments]
- inputs: [this section §1 D-EXE-1..D-EXE-4, research/execution-dispatch.md §2.4/§3, models/TaskRun.java, models/WorkloadRun.java, TaskRunExecutionSupport.java]
- outputs: [TaskDispatchState enum, TaskRun dispatch-state methods, WorkloadRun pendingTaskCount arm/get, TaskRunExecutionSupport.reconcileUndispatchedTaskRuns + failDispatchRejectedTaskRuns + worker-start mark, SPI contract comments]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` passes with `-Werror`.
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='TaskRunExecutionSupportCancellationTest'` passes (support helpers do not break existing cancellation paths).
  - Inspection: no dispatcher/manager call sites changed yet; `terminalTaskCount` read at `ExecutionManagerModule.java:598` still present pending EXE-04.
- size: one model group + one support class.

### Step EXE-02 — Instrument task schedulers (SEQUENTIAL/PARALLEL)
- id: EXE-02
- stage: implementation
- title: Mark and reconcile in SequentialTaskSchedulerModule and ParallelTaskSchedulerModule
- goal: Both `TaskSchedulerInt` built-ins mark ACCEPTED/REJECTED on the shared pending counter and reconcile on exception.
- depends_on: [EXE-01]
- touches: [execution/ParallelTaskSchedulerModule.java, execution/SequentialTaskSchedulerModule.java]
- inputs: [EXE-01 outputs, §2 items 5-6]
- outputs: [instrumented Parallel/Sequential schedulers using `run.getPendingTaskCount()` and dispatch-state marks]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` passes.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` passes (untagged classes; run again with `-Pall-tests` if any tagged cases are selected).
- size: two sibling scheduler modules, one concern.

### Step EXE-03 — Instrument execution strategies + scheduler arm fallback
- id: EXE-03
- stage: implementation
- title: Mark and reconcile in BatchDistribution/Partitioning strategies; arm fallback in ExecutionSchedulerModule
- goal: Both `ExecutionStrategyInt` built-ins mark per-TaskRun/partition-group acceptance on the shared counter; `ExecutionSchedulerModule` arms the counter for direct-use fallback.
- depends_on: [EXE-01]
- touches: [execution/BatchDistributionStrategyModule.java, execution/PartitioningStrategyModule.java, execution/ExecutionSchedulerModule.java]
- inputs: [EXE-01 outputs, §2 items 7-9]
- outputs: [instrumented Batch/Partitioning strategies, scheduler `tryArmPendingTaskCount` fallback]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` passes.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionStrategyAndSchedulersTest,ExecutionWorkerPoolAndSchedulerTest'` passes.
- size: two strategy modules + one scheduler arm line; independent of EXE-02 (disjoint files).

### Step EXE-04 — Manager schedule-error reconciliation
- id: EXE-04
- stage: implementation
- title: Replace terminalTaskCount heuristic with mark-based partial-dispatch handling
- goal: `runWorkload` distinguishes proven-zero-accepted, partial-accepted, and ambiguous foreign dispatch; `failAllTaskRuns` uses the shared counter.
- depends_on: [EXE-02, EXE-03]
- touches: [execution/ExecutionManagerModule.java]
- inputs: [EXE-01..03 outputs, §1 D-EXE-4/D-EXE-6, §2 item 10]
- outputs: [armed pendingTaskCount before dispatch, shared-counter buildError fail path, rewritten `:595-608` branch + counting helpers]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -DskipTests compile` and `mvn -B -ntp -f core/pom.xml test-compile` pass.
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionManagerFaultInjectionTest'` passes (Throwable/Error rollback path unchanged).
  - Inspection: `ExecutionManagerModule.java` no longer reads `getTerminalTaskCount()` for the dispatch decision; grep shows the only remaining `terminalTaskCount` uses are the field/getter/increment diagnostic.
- size: one orchestrator error branch + helpers.

### Step EXE-05 — Update existing dispatch-failure tests to the marking contract
- id: EXE-05
- stage: tests
- title: Align regression/fault-injection fakes and zero-accepted expectations
- goal: Existing tests express acceptance intent through dispatch-state marks; proven-zero-accepted `runWorkload` returns error while events still fire exactly once.
- depends_on: [EXE-04]
- touches: [execution/ExecutionManagerDispatchFailureRegressionTest.java, execution/ExecutionManagerFaultInjectionTest.java, execution/TaskRunExecutionSupportTerminalOutcomeTest.java, any other execution test fake returning dispatch errors]
- inputs: [EXE-04 outputs, §2 test changes, D-EXE-5]
- outputs: [updated fakes marking REJECTED for intended zero-dispatch, narrowed CAS test comment, corrected zero-accepted expectation]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml test -Dtest='ExecutionManagerDispatchFailureRegressionTest,ExecutionManagerFaultInjectionTest,ExecutionListenerFaultInjectionTest'` passes.
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='TaskRunExecutionSupportTerminalOutcomeTest,TaskRunExecutionSupportCancellationTest'` passes.
- size: one test-contract alignment pass.

### Step EXE-06 — Deterministic partial-dispatch accounting tests
- id: EXE-06
- stage: tests
- title: New ExecutionManagerPartialDispatchAccountingTest — rejection matrix, blocked-then-failure, completion ordering, simultaneous completions, capacity/worker-pool failure, exactly-once
- goal: Pin AUD-001 acceptance semantics with latch/barrier-driven tests (no `Thread.sleep`).
- depends_on: [EXE-05]
- touches: [execution/ExecutionManagerPartialDispatchAccountingTest.java (new), test-support fakes reused from ExecutionManagerDispatchFailureRegressionTest or a shared support class if extraction is cleaner]
- inputs: [audit scenario list §header, EXE-04/05 outputs, test matrix §4]
- outputs: [new deterministic test class covering audit scenarios S1-S8 below]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='ExecutionManagerPartialDispatchAccountingTest'` passes.
  - Tests use `CountDownLatch`/`CyclicBarrier`/`ExecutorService` futures with timeouts; grep finds no `Thread.sleep` in the new file.
- size: one new test class, one concern.

### Step EXE-07 — Cancellation/shutdown/foreign-fallback dispatch tests
- id: EXE-07
- stage: tests
- title: ExecutionManagerDispatchReconciliationTest — cancellation during partial dispatch, shutdown during partial dispatch, non-conforming foreign scheduler fallback, mid-dispatch exception escape
- goal: Prove accepted tasks are never finalized by dispatch-error paths and explicit force-finalization remains the only escape for ambiguous foreign submissions.
- depends_on: [EXE-06]
- touches: [execution/ExecutionManagerDispatchReconciliationTest.java (new)]
- inputs: [EXE-04/06 outputs, D-EXE-5/D-EXE-6, audit scenarios S9-S12 below]
- outputs: [new deterministic test class; tagged `@Tag("concurrency")` where races are exercised]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='ExecutionManagerDispatchReconciliationTest'` passes.
  - `mvn -B -ntp -f core/pom.xml -Pall-tests test -Dtest='ShutdownUnderLoadTest,ExecutionManagerModuleTest'` still passes.
- size: one new test class for lifecycle/fallback interleavings.

### Step EXE-08 — SPI comments and evergreen docs
- id: EXE-08
- stage: docs
- title: Document dispatch-state contract, shared pending counter, atomic submit, and conservative foreign fallback
- goal: Publish the new engine-internal contract and the accepted foreign-SPI limitation.
- depends_on: [EXE-06, EXE-07]
- touches: [docs/api/spi/execution-spi.md, docs/core/execution/ExecutionSchedulerModule.md, docs/core/execution/batch-and-data-strategies.md, docs/architecture/README.md, docs/operations/known-issues.md, docs/testing/guarantees-registry.md, execution/spi javadoc comments if not already done in EXE-01]
- inputs: [EXE-01..07 outputs, §2 docs list, tools/docs/README.md freshness rule]
- outputs: [updated evergreen docs with `**Last verified:**` footers preserved/updated, guarantees-registry row for partial-dispatch correctness]
- acceptance:
  - `bash tools/docs/check-docs.sh` passes.
  - No edits under `docs/2.0.0/**`.
- size: one documentation pass over the execution surface.

### Step EXE-09 — Full verification sweep
- id: EXE-09
- stage: tests
- title: Targeted + default + concurrency verification for AUD-001
- goal: Prove the remediation with exact discovered Maven commands before review/publication planning.
- depends_on: [EXE-08]
- touches: [no source edits; verification only — any failure routes back to the responsible EXE step]
- inputs: [all prior EXE outputs, core/pom.xml profiles `concurrency-tests`/`all-tests` at `core/pom.xml:440-470`]
- outputs: [verification evidence for STATUS.md]
- acceptance:
  - `mvn -B -ntp -f core/pom.xml clean verify` passes.
  - `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests test -Dtest='ExecutionManagerPartialDispatchAccountingTest,ExecutionManagerDispatchReconciliationTest,ExecutionManagerDispatchFailureRegressionTest,TaskRunExecutionSupportTerminalOutcomeTest,TaskRunExecutionSupportCancellationTest,ShutdownUnderLoadTest'` passes.
  - Optional broader gate if time permits: `mvn -B -ntp -f core/pom.xml -Pconcurrency-tests verify`.
- size: verification only.

---

## 4. Test matrix — audit scenarios → steps

| # | Audit scenario | Step | Deterministic mechanism | Key assertions |
|---|---|---|---|---|
| S1 | first rejection (ordinal 0) with later accepts | EXE-06 | `SelectiveRejectingWorkerPool`-style ordinal rejection + BATCH_DISTRIBUTION | rejected slot FAILED once; accepted slots COMPLETE; `runWorkload` success; one `onWorkloadFinished` |
| S2 | middle rejection | EXE-06 | reject ordinal 1 of 3+ | same exactly-once counts; no accepted slot carries `schedule-failed` |
| S3 | last rejection after all accepts | EXE-06 | reject final ordinal | all earlier tasks COMPLETE before/without false FAILED; workload FAILED once |
| S4 | all rejected / capacity exhaustion | EXE-06 | reject every ordinal or tiny queue/permit ceiling | proven zero-accepted → `runWorkload` error; every slot FAILED once; no active run |
| S5 | accepted-blocked-then-failure | EXE-06 | accepted task waits on `CountDownLatch`; scheduler/pool fails a later submit | blocked accepted task is NOT marked FAILED by dispatch error; after release it COMPLETED; workload finishes once after it |
| S6 | completion before failure handling | EXE-06 | fast accepted task completes before scheduler returns error | recorded COMPLETED is not overwritten; dispatchState remains ACCEPTED |
| S7 | completion after failure handling | EXE-06 | accepted task released after `scheduleWorkload` error returned | late COMPLETED wins honestly; no duplicate notifications |
| S8 | simultaneous completions | EXE-06 | `CyclicBarrier` releases N accepted tasks together | shared `pendingTaskCount` fires `onWorkloadFinished` exactly once; counts exact |
| S9 | worker-pool failure (shutdown/full queue) mid-dispatch | EXE-06/EXE-07 | pool `isShutdown`/bounded queue rejects later submits | accepted-before-failure tasks finish honestly; rejected slots FAILED once |
| S10 | cancellation during partial dispatch | EXE-07 | `requestWorkloadCancellation` while accepted task blocked | cooperative CANCELLED outcomes; no dispatch-error FAILED on accepted slots; exactly-once finish |
| S11 | shutdown during partial dispatch | EXE-07 | `requestGlobalShutdown(drain)` while accepted task blocked | drain → escalation → `forceFinalizeRun`; one `onWorkloadFinished`; straggler emits nothing post-finalize; resources released |
| S11b | mid-dispatch exception escape (built-in) | EXE-07 | `WorkerPoolInt`/strategy fake throws `RuntimeException` after an accepted submit | dispatcher catch reconciles: accepted skipped, undispatched failed; no `terminalTaskCount==0` fail-all |
| S12 | non-conforming foreign scheduler fallback | EXE-07 | `ExecutionSchedulerInt` fake submits to real pool but never marks TaskRun and returns error | manager does NOT synthesize FAILED for ambiguous slots; accepted task completes honestly; run finalizes via listener or explicit `requestGlobalShutdown`; documented conservative path |
| S13 | exactly-once verification | EXE-06/EXE-07 | listener counters + `getActiveRunCount` + `awaitTermination` across all above | per-slot `onTaskRunFinished` == slot count; `onWorkloadFinished` == 1; `activeRuns` empty; no leaked `execution-worker-*` threads |

---

## 5. Open questions and assumptions

- **OQ-1 (accepted risk):** conservative fallback for a foreign scheduler that returns error, accepts nothing, and marks nothing leaves the run tracked until explicit force-finalization. Assumption: engine-internal SPIs are updated to the marking contract and foreign implementers are expected to conform; if the owner wants fail-fast for this case, the alternative is a richer `scheduleWorkload` result (rejected as primary in D-EXE-1) or a bounded dispatch-reconciliation timeout (non-deterministic, not chosen).
- **OQ-2:** `runWorkload` returns success+WARNING for the ambiguous-foreign case (run still tracked) rather than error+untracked-run; confirm this contract wording is acceptable, since returning error while keeping a live run would orphan the runId from the caller.
- **OQ-3:** dispatch state is engine-internal only; no consumer snapshot exposes `TaskDispatchState`. Assumption: audit requires internal correctness, not a new public state API.
- **OQ-4:** `ActiveWorkloadRun.terminalTaskCount` becomes diagnostic-only after EXE-04 (still incremented by `RunAggregationListener.onTaskRunFinished` at `:2146`, no longer read for decisions). Assumption: keep it for observability; removal is out of scope.
- **Assumption:** `WorkerPoolInt.submit` is atomic accept-or-reject; built-in `ExecutionWorkerPoolModule.submit` satisfies this (`:193-206`). Foreign pools that enqueue-then-throw are non-conforming and fall under D-EXE-6.
- **Assumption:** `tryArmPendingTaskCount` uses `-1` as unarmed sentinel; empty workloads never arm because `completeEmptyRun` (`:1002-1031`) handles them without task slots.
