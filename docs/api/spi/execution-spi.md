# Execution engine SPI

**Source:** `io.github.dp3510.core.execution.spi`
**Audience:** contributors — **engine-internal contracts, NOT consumer API**
**Built-in implementations:** the `execution/` modules listed per contract

These eleven interfaces are the service-provider seams *inside* the execution
engine: built-in strategy/scheduler/pool modules implement them and sibling
engine modules consume them. Consumers program against
[interfaces/execution.md](../interfaces/execution.md) instead. The SPI
types deliberately lack the `Lx` prefix and several reference internal run
models (`WorkloadRun`, `TaskRun`, `ExecutionTask`), which is why they live in
`execution/spi/` rather than `interfaces/`.

## Run dispatch & scheduling

### `ExecutionSchedulerInt` — workload-run dispatcher

```java
public interface ExecutionSchedulerInt {
    public ProcessingResult<Boolean> scheduleWorkload(WorkloadRun run, LxWorkloadContextInt workloadContext);
    public ProcessingResult<Boolean> markTaskRunRunning(String taskRunId);
    public ProcessingResult<Boolean> markTaskRunFinished(String taskRunId, TaskRunOutcome outcome);
    public ProcessingResult<TaskRunState> fetchTaskRunState(String taskRunId);
    public ProcessingResult<Map<String, TaskRunState>> fetchWorkloadStates(String workloadRunId);
    public ProcessingResult<Boolean> releaseWorkload(String workloadRunId);
}
```

Implemented by `ExecutionSchedulerModule`. Translates the run's resolved
`ExecutionStrategyType`/`TaskSchedulingMode` into strategy-module or
task-scheduler-module pool submissions and registers task runs as `QUEUED`.
**Async contract:** returns once work is ACCEPTED, not when it finishes.

> **Diagnostic projection warning (D6/ki-12):** the `mark*`/`fetch*` bookkeeping
> uses the separate `TaskRunState` enum (`QUEUED`/`RUNNING`/`COMPLETED`/
> `FAILED`/`CANCELLED`/`TERMINATED`), may lag the authoritative
> `LifecycleControllerInt` track, and has no production consumers — lifecycle
> truth is `LxExecutionManagerInt.fetchWorkloadStates()` plus
> `LxExecutionListenerInt` events.

### `ExecutionStrategyInt` — work spreading

```java
public interface ExecutionStrategyInt {
    public ExecutionStrategyType getType();
    public ProcessingResult<Boolean> executeWorkload(WorkloadRun run, LxWorkloadContextInt workloadContext);
}
```

How a workload run's work is spread over workers (batch distribution vs
upfront partitioning, §4.6). Implemented by `BatchDistributionStrategyModule`
and `PartitioningStrategyModule`; consumed by the scheduler/manager. Same
async-acceptance contract as the scheduler.

### `TaskSchedulerInt` — task-level scheduling

```java
public interface TaskSchedulerInt {
    public TaskSchedulingMode getMode();
    public ProcessingResult<Boolean> scheduleTasks(List<TaskRun> taskRuns, LxWorkloadContextInt workloadContext);
}
```

Sibling role of `ExecutionStrategyInt` inside a workload run. Implemented by
`SequentialTaskSchedulerModule` and `ParallelTaskSchedulerModule`; injected as
a list into `ExecutionSchedulerModule` (multi-impl role — not a singleton
typed slot).

### Dispatch accounting contract (engine-internal)

All three dispatching SPIs above (`ExecutionSchedulerInt`,
`ExecutionStrategyInt`, `TaskSchedulerInt`) participate in the engine's
mark-based dispatch accounting. Each `TaskRun` carries an engine-internal
`TaskDispatchState` (`NOT_SUBMITTED` → `SUBMISSION_IN_PROGRESS` → `ACCEPTED` |
`REJECTED`) claimed through the synchronized `tryMark*` check-and-set methods:

- `tryMarkSubmissionStarted()` before each `WorkerPoolInt.submit` call;
- `tryMarkDispatchAccepted()` immediately after a successful `submit` return —
  the submit return is the atomic accept-or-reject linearization point;
- `tryMarkDispatchRejected()` plus a synthesized `FAILED` terminal outcome when
  `submit` returns an error.

`WorkerPoolInt.submit` implementations MUST decide acceptance atomically:
return an error when the task was not accepted; never enqueue and then report
failure. A worker that starts a task proves acceptance —
`tryMarkExecutionStarted()` retro-marks an unmarked slot `ACCEPTED`, so a
foreign scheduler that submits without marking is still accounted honestly.

Each `WorkloadRun` carries a shared `pendingTaskCount` armed by the manager
(`ExecutionManagerModule`) before dispatch; dispatcher modules decrement it on
every terminal slot. On a `scheduleWorkload` error the manager reconciles by
state, never by terminal-event count: `REJECTED` slots are failed exactly once,
`ACCEPTED`/ambiguous slots are left untouched for real terminal events or
explicit force-finalization, and only proven-zero-accepted dispatches return
`runWorkload` an error. A non-conforming foreign scheduler that returns an
error without marking any slot leaves the run tracked until force-finalization
— an accepted limitation (conservative fallback; see
[known-issues](../../operations/known-issues.md)).

## Worker pool & permits

### `WorkerPoolInt` — bounded dispatch pool

```java
public interface WorkerPoolInt {
    public ProcessingResult<ExecutionPermitInt> acquirePermit(String ownerId, int maxConcurrency);
    public ProcessingResult<Boolean> releasePermit(ExecutionPermitInt permit);
    public ProcessingResult<Boolean> submit(ExecutionTask task);
    public ProcessingResult<Integer> getActiveWorkerCount();
    public ProcessingResult<Integer> getQueuedCount();
    public ProcessingResult<Boolean> shutdown(long timeoutMillis);  // drain + stop; idempotent
    public ProcessingResult<Boolean> isShutdown();
}
```

Implemented by `ExecutionWorkerPoolModule`. Owns permit gating, daemon worker
threads and drain shutdown; submitters only queue `ExecutionTask` units.
`acquirePermit` blocks with cancellation checks until a permit is granted or
the wait is cancelled; the granted count is `min(demand, pool ceiling, live
perf ceiling)` — since adaptive-policy-targets s1 that min also includes the
live `LxAdaptiveRuntimeStateInt.getConcurrencyCeiling()` directive (tighten-only
for held permits). The work queue is `PriorityAwareWorkerQueue` (s3): 10 FIFO
lanes on the Thread priority scale sharing the `EXECUTION_MODULE_QUEUE_CAPACITY`
bound, with time-based aging (`EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS`)
bounding starvation at ≈ 9 × step. `ExecutionTask` gained an additive
`priorityHint` ctor arg (1..10; `<= 0` = unspecified → adaptive
`WORKER_PRIORITY` directive or default lane) — a forward seam, no producer
sets it yet; the level is stamped into the queue entry at submit time, so
directive changes affect only subsequently submitted tasks. `ModuleManager.getExecutionWorkerPool()` was removed in 2.0.0 — a
dangerous-use internal wiring surface; consumers must obtain execution
capability through `ModuleManager.getExecutionManager()`
(`LxExecutionManagerInt`) or `ModuleManager.getModule(WorkerPoolInt.class)`
instead.

### `ExecutionPermitInt` — opaque permit handle

```java
public interface ExecutionPermitInt {
    public String getPermitId();
    public String getOwnerId();
    public int getMaxConcurrency();   // the post-clamp grant the permit was acquired for
}
```

Handle returned by `acquirePermit` (implementation: `WorkerPermit` inside
`ExecutionWorkerPoolModule`). Pass it back to `releasePermit`; never construct
one yourself.

## Data & cycles

### `BatchDistributorInt` — batch hand-off

```java
public interface BatchDistributorInt {
    public ProcessingResult<Boolean> offerBatch(Object batch);      // error once finish() called or closed
    public ProcessingResult<Object> takeBatch(long timeoutMillis);  // waits; error when finished AND drained
    public ProcessingResult<Boolean> finish();                      // idempotent
}
```

Work-conserving contract: batches go to whichever worker asks next; the
producer calls `finish()` when no more batches will be offered, workers drain
the remainder, and only then observe the terminal error from `takeBatch`.
Implemented by `WorkloadBatchDistributor` inside
`BatchDistributionStrategyModule`.

### `DatasetPartitionerInt` — dataset slicing

```java
public interface DatasetPartitionerInt {
    public ProcessingResult<Integer> resolvePartitionCount(Object dataset, int maxPartitions); // must return [1, maxPartitions]
    public ProcessingResult<Object> fetchPartition(Object dataset, int partitionIndex, int partitionCount);
}
```

Partitioning must be **deterministic** for a given `(dataset, maxPartitions)`
pair. Implemented by `PartitioningStrategyModule` (which also implements
`ExecutionStrategyInt`).

### `CycleControllerInt` — cycle loop

```java
public interface CycleControllerInt {
    public ProcessingResult<CycleRunOutcome> runCycles(TaskRun taskRun, LxCycleProcessorInt processor, LxExecutionContextInt context);
    public ProcessingResult<Boolean> releaseWorkloadData(WorkloadRun workloadRun);
}
```

Implemented by `CycleControllerModule`; consumed by the execution
manager/sibling engine modules. Loop outcome (`COMPLETED|CANCELLED|TERMINATED|
FAILED`) is returned as a **success** payload — `success=false` is reserved
for contract violations detected before the loop started. `releaseWorkloadData`
is the workload-finalization hook for `SHARED_*` strategies — idempotent,
runs on success AND failure paths; the manager MUST NOT call `runCycles` for
a runId afterwards. Obtain via `ModuleManager.getExecutionCycleController()`.

## Resolution & lifecycle

### `ConfigurationResolverInt` — profile resolution

```java
public interface ConfigurationResolverInt {
    public ProcessingResult<LxExecutionProfileInt> resolve(
        LxWorkloadInt workload,
        LxTaskInt task,
        ExecutionModule global,
        LxPerformanceConstraintsInt perfConstraints
    );
}
```

Implemented only by `ExecutionProfileResolverModule`; consumed once per task
per run. **Purity contract:** `resolve` is a pure function of its arguments —
same inputs always produce an equal profile; NO `ModuleManager` reads, no
time/random. Perf ceilings arrive as the explicit `perfConstraints` parameter
(`null` treated as the unconstrained sentinel). Obtain via
`ModuleManager.getExecutionResolver()`.

### `LifecycleControllerInt` — per-run state machine

```java
public interface LifecycleControllerInt {
    public String getRunId();
    public ExecutionLifecycleState getState();
    public String getStateReason();
    public long getCreatedAtNanos();
    public long getStateChangedAtNanos();
    public long getFinishedAtNanos();
    public boolean isTerminal();
    public ProcessingResult<ExecutionLifecycleState> transition(ExecutionLifecycleState targetState, String reason);
    public ProcessingResult<String> subscribe(LifecycleListenerInt listener);      // returns subscription id
    public ProcessingResult<Boolean> unsubscribe(String subscriptionId);
    public ProcessingResult<WorkloadStateSnapshot> fetchSnapshot();
    public default ProcessingResult<Boolean> recordCancellationObservation(long requestedAtNanos, long acknowledgedAtNanos, String lastCheckpointLocation);
}
```

One instance **per workload run and per task run**, created by the execution
manager — never a `ModuleManager` module. `transition` is a check-and-set
against the allowed-transition table; illegal transitions return an error
naming `[from] -> [to]`. This is the authoritative lifecycle track behind
`LxExecutionManagerInt.fetchWorkloadStates()`.

`recordCancellationObservation` (lifecycle-hardening b-06) is a **default**
no-op success so foreign implementations of this engine-internal SPI stay
source-compatible; `LifecycleControllerModule` overrides it to store the
cancel requested/acknowledged stamps that surface through `fetchSnapshot()`
(the first acknowledgement hops the lifecycle `STOP_REQUESTED → STOPPING`,
`cancel-acknowledged`). Non-positive stamps leave recorded values untouched.

### `LifecycleListenerInt` — transition notifications

```java
public interface LifecycleListenerInt {
    public void onStateChanged(ExecutionLifecycleState previousState, ExecutionLifecycleState newState, String reason);
}
```

Notified by `LifecycleControllerModule` **after** the transition lock is
released. Implementations must not block (set flags / cancel tokens) and must
never throw into the transitioning thread.

---

**Last verified:** 2.0.0 — 2026-12-23
