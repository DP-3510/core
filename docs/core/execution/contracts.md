# Execution contracts

Every contract a consumer implements or receives lives under
`io.github.dp3510.core.interfaces` in a role subpackage
(`interfaces.execution`, `interfaces.configuration`, `interfaces.lifecycle`,
…) and ends with `Int`. Engine-internal run descriptors (`WorkloadRun`,
`TaskRun`, `ExecutionTask`) and engine SPIs (`execution/spi/`, `...Int`
without the `Lx` prefix) are **not** consumer contracts — they never appear
in consumer-facing signatures.

All methods that can fail return `ProcessingResult<T>`; consumers follow the
standard caller pattern (`if (!result.getSuccess()) …`). Validators return
`ProcessingResult<Boolean>` and log their own concrete failure before returning
`false`.

## Unit hierarchy

### `LxWorkloadInt` — the submitted top-level unit

```java
public interface LxWorkloadInt {
    String getWorkloadId();                                  // unique kebab/dot id — used in logs, progress names, module keys
    String getWorkloadName();                                // human-readable name
    ProcessingResult<List<LxTaskInt>> fetchTasks();          // called ONCE PER runWorkload invocation — fresh list each run
    LxWorkloadConfigurationInt getConfiguration();           // may return null -> resolver falls through to defaults
    ProcessingResult<Boolean> validate();                    // consumer-side validation; engine calls it before run
    default boolean isProgressReportingEnabled() { return true; } // false suppresses workload AND task progress bars for the run
}
```

A workload is a **definition, not a thread**. `fetchTasks()` runs once per run —
never cache the list inside the workload if the task set may change between runs.

`isProgressReportingEnabled()` defaults to `true` (BC-safe); returning `false`
suppresses BOTH the workload-level and every task-level terminal progress
session for that run — intended for perpetual maintenance workloads (scheduled
drain/poll drivers) where a completion fraction can never advance and a
0%-forever bar would repaint into fresh console/scrollback lines on every
cycle. The engine still finalizes metrics and cancellation normally; consumers
MUST keep null-checking `getWorkloadProgress()`/`getTaskProgress()` since the
sessions are simply never started.

### `LxTaskInt` — schedulable unit inside a workload

```java
public interface LxTaskInt {
    String getTaskId();                                      // unique within the workload
    LxTaskConfigurationInt getConfiguration();               // may return null -> falls through to workload/defaults
    ProcessingResult<Boolean> validate();
}
```

A task must **additionally** implement one of the processor roles below, or it is
rejected at validation:

- `LxTaskProcessorInt` — a plain one-shot task (`processTask`).
- `LxCycleProcessorInt` — a task that loops cycles (`processCycle`).

One task object may implement both; the engine prefers the cycle loop when
`LxCycleProcessorInt` is present (see `ExecutionTaskProcessorAdapter`).

### `LxSubtaskInt` — optional finer-grained unit

```java
public interface LxSubtaskInt {
    String getSubtaskId();
    ProcessingResult<Boolean> processSubtask(LxExecutionContextInt context);  // task-scoped context
}
```

Subtasks are produced by the task's own iteration (per-batch or per-item work
inside `processTask`). They execute **synchronously on the task's worker
thread** by default and nest under the task's progress session — they are not
independently scheduled.

> **Reserved API.** The engine does not dispatch `LxSubtaskInt` — the owning
> task calls `processSubtask` itself. The interface is a stable
> consumer-facing role contract: it keeps per-item work polymorphic today
> and leaves room for a future engine revision to dispatch subtasks natively
> without breaking implementors.

## Processor roles

### `LxTaskProcessorInt`

```java
ProcessingResult<Boolean> processTask(LxExecutionContextInt context);
```

The engine dispatches `processTask` on the resolved task-scoped context. Return
`success(data=true)` for success; any error result marks the task run failed
(subject to the workload's failure policy).

### `LxCycleProcessorInt`

```java
ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context);
```

One call per cycle iteration. Whether a task loops at all — and for how many
cycles — is decided entirely by its resolved `LxCycleConfigurationInt`
(`maxCycles`, `cycleIntervalMillis`, `maxDurationMillis`, `terminationCondition`).
The cycle object is cycle-scoped; the context stays task-scoped.

## Contexts — the only objects consumers receive

Two-level hierarchy: one `LxWorkloadContextInt` per workload run, one
`LxExecutionContextInt` per task run. Strategy/scheduler internals see only the
workload level; task code sees the full task level.

### `LxWorkloadContextInt` (workload scope)

| Method | Notes |
|--------|-------|
| `getWorkloadId()` | workload id of this run |
| `getCancellationToken()` | workload-level token — parent of all task tokens |
| `getWorkloadCancellationToken()` | explicit parent accessor; on task scope ALWAYS returns the parent even though `getCancellationToken()` is overridden to the task token |
| `getMetrics()` | workload-level `LxExecutionMetricsInt` handle |
| `getWorkloadProgress()` | **NULLABLE** — see null contract below |
| `getConfiguration()` | resolved effective workload-level config snapshot (post-clamp), not the raw consumer object |
| `requestWorkloadTermination(String reason)` | cooperative stop of remaining tasks; `reason` must be non-empty |

### `LxExecutionContextInt extends LxWorkloadContextInt` (task scope)

| Method | Notes |
|--------|-------|
| `getTaskId()` | task id of this run |
| `getProfile()` | resolved per-task `LxExecutionProfileInt` — **non-null** at task scope |
| `getTaskProgress()` | **NULLABLE** — see null contract below |
| `getCurrentCycle()` | null outside cycle processing |
| `fetchCheckpoint()` / `saveCheckpoint(LxExecutionCheckpointInt)` | in-run checkpoint store (see below) |
| `getTaskCancellationToken()` | child of the workload token |
| `getCancellationToken()` | covariant override — returns the **task** token at task scope |

**Progress null contract**: `getWorkloadProgress()`/`getTaskProgress()` return
`null` when no progress controller module is registered, progress was disabled
for the run via config, or the session failed to start (logged once). Consumers
MUST null-check before calling progress methods; the engine still finalizes
metrics and cancellation normally.

## `LxExecutionCycleInt` — cycle-scoped object

```java
long getCycleIndex();                    // 0-based
long getCycleStartedAtNanos();
LxDataHandleInt getData();               // strategy-produced data view
LxExecutionCheckpointInt getCheckpoint(); // latest saved boundary checkpoint, null if none
ProcessingResult<Boolean> requestEarlyTermination(String reason); // cooperative: ends the loop after this cycle
```

`requestEarlyTermination` is idempotent (first reason wins); the cycle
controller observes the flag once `processCycle` returns and ends the loop with
outcome `TERMINATED`.

## `LxExecutionProfileInt` — resolved per-task profile

The consumer-facing **read** contract for the immutable profile the engine
resolves once per task per run (deterministic: same inputs → equal profile).
`ExecutionProfile` (`execution/models/`) is the engine-side implementation;
consumers code against the `Int`.

| Group | Getters |
|-------|---------|
| concurrency | `getEffectiveMaxConcurrency()`, `getMaxParallelTasks()`, `getMaxParallelSubtasks()`, `getPreferredWorkerCount()`, `getResolvedWorkerCount()` |
| data | `getEffectiveDataStrategy()`, `getDataSourceId()`, `isReloadPerTask()`, `isReloadPerCycle()`, `isDataReusedAcrossTasks()` |
| cycle | `getMaxCycles()` (`-1` = unbounded), `getCycleIntervalMillis()`, `getMaxDurationMillis()` (`0` = unlimited), `getTerminationCondition()` |
| batch | `getBatchSize()` (`0` = unbounded/adaptive), `getMaxBatchesPerCycle()` (`0` = no cap), `getBatchDistributionMode()`, `isDynamicRebalanceEnabled()` |
| scheduling | `getEffectiveSchedulingMode()`, `getExecutionStrategy()` |
| resource | `getMaxHeapPercent()`, `getMaxDirectMemoryMb()`, `getCpuShare()`, `isGcPressureAdaptive()` — advisory to the perf module |
| cancellation | `getCheckpointIntervalMillis()`, `isCancellationEnabled()`, `getShutdownTimeoutMillis()` |

## Data and batch roles

### `LxDataSourceInt` — consumer-implemented dataset

```java
String getSourceId();
ProcessingResult<Object> load();                  // raw dataset; the engine treats it as opaque Object
ProcessingResult<Object> copyData(Object source); // COPY_PER_TASK: this task's own copy
ProcessingResult<Object> reload();                // RELOAD_PER_TASK: may delegate to load()
ProcessingResult<Boolean> validateSource(Object data);
```

Consumers cast the opaque `Object` back to their own type inside their
processors.

### `LxDataHandleInt` — strategy-produced data view

```java
int getPartitionCount();
ProcessingResult<Object> fetchPartition(int partitionIndex);
boolean isReloadRequired();
```

Consumers read data **only** through the handle so data strategies stay
interchangeable.

### `LxBatchGeneratorInt` — consumer-facing batch generation

```java
ProcessingResult<Boolean> hasNextBatch(LxDataHandleInt data, LxExecutionContextInt context);
ProcessingResult<Object> fetchNextBatch(LxDataHandleInt data, LxExecutionContextInt context); // error result when exhausted
```

Each batch is an opaque `Object` handed to distribution by the execution
strategy. See [batch-and-data-strategies.md](batch-and-data-strategies.md).

> **Reserved API.** The engine does not invoke `hasNextBatch`/`fetchNextBatch`
> — the owning task implements this role and calls the methods itself from
> inside `processCycle`/`processTask` (see
> [examples/batched-workload.md](examples/batched-workload.md)). Kept stable
> so batch pull stays polymorphic and a future engine revision can drive
> generation natively without breaking implementors.

### `LxCycleTerminationConditionInt` — early loop exit

```java
ProcessingResult<Boolean> shouldTerminate(LxExecutionCycleInt cycle, LxExecutionContextInt context); // data=true terminates
```

Evaluated once per cycle by the cycle controller; attach via
`LxCycleConfigurationInt.getTerminationCondition()`.

## Cancellation token — `LxCancellationTokenInt`

Tokens form a parent/child hierarchy: workload token → task token. A child
observes its own cancellation **plus every ancestor's** (cascade checked at
checkpoint time); cancelling a task token leaves siblings untouched.

| Method | Semantics |
|--------|-----------|
| `isCancellationRequested()` | volatile flag check |
| `getCancellationReason()` | null until cancellation was requested; first reason wins (idempotent) |
| `checkpoint(String location)` | **pure hot-path** cooperative check — returns `true` to continue, `false` once cancelled; records the location; MUST NOT allocate/log per call; safe for per-batch/per-cycle loops |
| `requestCancellation(String reason)` | idempotent; single-arg escalates via `Thread.interrupt()` on tracked threads (`interruptThreads=true`) |
| `requestCancellation(String reason, boolean interruptThreads)` | `interruptThreads=true` interrupts tracked threads — for long ops stuck in I/O; cooperative polling remains the primary mechanism. Engine task-run worker threads are tracked automatically for the duration of their run; foreign token implementations are not tracked and stay cooperative-only |
| `awaitCheckpoint(long timeoutMillis)` | parks until a checkpoint fires on THIS token, self/ancestor cancellation, or timeout. `timeoutMillis <= 0` = single non-parking check. Results: `success`+`data=true` → checkpoint fired; `success`+`data=false` → timeout; `success=false` (WARNING) → cancelled/interrupted (interrupt flag restored) |
| `getParentToken()` | parent in the hierarchy; null for root tokens |
| `registerCheckpoint(LxCancellationCheckpointInt)` | engine-internal hook notified at checkpoint locations; implementations must not block |

## Metrics handle — `LxExecutionMetricsInt`

Injected through the contexts (`getMetrics()`); consumers record their own
named metrics — the engine aggregates them into the per-workload/task metrics
registry. All writes are **quiet-path** operations and must never flood logs.

```java
ProcessingResult<Boolean> incrementCounter(String metricName, long delta);   // delta may be negative
ProcessingResult<Boolean> recordDurationNanos(String metricName, long durationNanos);
ProcessingResult<Boolean> setGauge(String metricName, long value);
```

## Checkpoints — `LxExecutionCheckpointInt`

Opaque in-run payload (`getCheckpointType()`, `getCheckpointIndex()`,
`getPayload()` — engine treats payload as `Object`). The engine saves one
`cycle-boundary` checkpoint per completed cycle when cancellation is enabled;
consumers read the latest via `fetchCheckpoint()`/`getCheckpoint()`. **In-run
resume only** — restart-resume is out of scope.

## Listener — `LxExecutionListenerInt`

```java
void onTaskRunFinished(TaskRunResult result);     // exactly once per task run, on the worker thread
void onWorkloadFinished(WorkloadRunResult result); // once per workload run, after all task runs are terminal
```

Invocation contract: exactly-once per run, invoked **outside all engine locks**;
listener exceptions are caught, logged via
`ProcessingResult.error(LogStatus.EXCEPTION, ...)`, and never propagated — a
throwing listener must not kill the pool thread or mask the run outcome.
Register via `LxExecutionManagerInt.addRunListener(workloadRunIdOrWorkloadId, listener)`.
Every built run reaches exactly one `onWorkloadFinished` — including runs
force-finalized by shutdown drain (`ABANDONED`, `shutdown-drain-exceeded` — the
shutdown path forces that outcome on still-open slots) and runs rejected at
admission — while per-task `onTaskRunFinished` stays suppressed for
post-finalize stragglers. Exactly-once holds, but the delivered result is
whichever outcome wins the shared `WorkloadRun.tryClaimFinishedNotification`
CAS, so a concurrently completing straggler can deliver the
honestly-aggregated result instead of the synthesized `ABANDONED`/
`shutdown-drain-exceeded` outcome (see
[multi-task-and-cancellation.md](multi-task-and-cancellation.md#drain-and-shutdown-behavior)
and [operations/known-issues.md](../../operations/known-issues.md)).

### Result snapshots (`execution/models/` — data carriers, not `Int` contracts)

`TaskRunResult`: `workloadRunId`, `workloadId`, `taskRunId`, `taskId`,
`taskIndex`, `outcome` (`TaskRunOutcome`: `COMPLETED|FAILED|CANCELLED|TERMINATED|ABANDONED`),
`durationNanos`, `itemsProcessed`, `errorMessage`, `failureResultSummary`.

`WorkloadRunResult`: `workloadRunId`, `workloadId`, `outcome`
(`WorkloadOutcome`: `COMPLETED|FAILED|CANCELLED|TERMINATED|ABANDONED`), `durationNanos`,
`totalTasks`, `completedTasks`, `failedTasks`, `cancelledTasks`,
`itemsProcessed`, `errorMessage`.

### `WorkloadStateSnapshot`

Immutable lifecycle snapshot (`runId`, `state`, `reason`, `createdAtNanos`,
`stateChangedAtNanos`, `finishedAtNanos`, `cancelRequestedAtNanos`,
`cancelAcknowledgedAtNanos`, `lastCheckpointLocation`) returned by
`fetchWorkloadStates()`/`fetchWorkloadStateMap()`. `isTerminal()` is true for
`COMPLETED`, `STOPPED`, `FAILED`, `ABANDONED`.

Cancellation vocabulary (b-06): `cancelRequestedAtNanos > 0` means a
cooperative cancel was requested (state `STOP_REQUESTED`);
`cancelAcknowledgedAtNanos > 0` means the engine observed the token at a
checkpoint/poll — `0` with a request stamp means "still cancelling or a
foreign token the engine cannot observe". `lastCheckpointLocation` is the last
checkpoint location recorded on the observing token (`null` when none ran).
The first acknowledgement hops the lifecycle `STOP_REQUESTED → STOPPING`
(`cancel-acknowledged`) via `LifecycleControllerInt.recordCancellationObservation`.
`ABANDONED` (in `ExecutionLifecycleState`, `TaskRunOutcome`,
`WorkloadOutcome`) means "declared terminal while the worker may still run" —
reachable from `REGISTERED`/`READY`/`RUNNING`/`STOP_REQUESTED`/`STOPPING`,
itself terminal.

**State-track authority:** `fetchWorkloadStates()` snapshots — driven by the
validated `LifecycleControllerModule` transition table — are the authoritative
lifecycle view. Since ki-12 (D6) the engine-internal `WorkloadRun`/`TaskRun`
models no longer carry their own volatile `state` mirror: `getState()` derives
from the `LifecycleControllerInt` bound at run build time (unbound instances
fall back to the recorded outcome), so the model view and the snapshot view
cannot diverge. The scheduler's `taskRunStates` bookkeeping behind
`ExecutionSchedulerInt.fetchTaskRunState`/`fetchWorkloadStates`/`markTaskRun*`
is a separate `TaskRunState`-enum diagnostic projection that may lag and has
no production consumers — treat it as observability-only. See
[operations/known-issues.md](../../operations/known-issues.md).

## `LxExecutionManagerInt` — the engine entry point

Obtained via `ModuleManager.getExecutionManager()` (lazy-initialized; see
[module-registry.md](../module-registry.md)). Full contract:

| Method | Semantics |
|--------|-----------|
| `registerWorkload(LxWorkloadInt)` | stores the definition; returns the workload id; duplicate registration is an error |
| `unregisterWorkload(String workloadId)` | removes the registration; error while a run is `RUNNING`/`STOP_REQUESTED`/`STOPPING` |
| `runWorkload(String workloadId)` | **async** — resolves profiles, prepares contexts, dispatches task runs, returns the workload **run id** on acceptance |
| `runWorkloadSync(String workloadId)` | blocks the caller until the run reaches a terminal outcome (bounded by the drain budget) |
| `requestWorkloadCancellation(String workloadRunId, String reason)` | cooperative cancellation of one run — accepts a workload **run id** or a workload id; propagates to the workload token and all task tokens; reports that cancellation was *requested* (the opt-in `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` watchdog finalizes unresponsive runs asynchronously — see [multi-task-and-cancellation.md](multi-task-and-cancellation.md#abandon-watchdog-opt-in)) |
| `requestGlobalShutdown(long drainTimeoutMillis)` | idempotent global drain: `STOP_REQUESTED` on every active run → cooperative token cancel → bounded wait → interrupt escalation for stragglers → worker-pool shutdown; never hangs past the drain + escalation budget |
| `fetchWorkloadStates()` | immutable `WorkloadStateSnapshot` list of currently tracked runs |
| `fetchWorkloadStateMap()` | same snapshots keyed by workload run id in an unmodifiable map; identical tracked-run retention |
| `fetchAbandonedRuns()` | **default method** returning an empty success list — source-compatible for foreign implementations; the engine overrides it with the bounded `AbandonedRunRecord` audit (abandon reason/timestamps, declared open worker-bound slots, uncapped late-arrival count + bounded `MAX_LATE_OUTCOMES_PER_RUN = 16` forensic sample, `isWorkerObservedComplete()`); bounded by `EXECUTION_MODULE_ABANDONED_RUNS_MAX` |
| `fetchWorkloadStateMap()` | same snapshots keyed by workload run id in an unmodifiable snapshot map; identical tracked-run retention — finalized runs drop out |
| `awaitTermination(long timeoutMillis)` | blocks until every active run is terminal or the timeout elapses |
| `addRunListener(String workloadRunId, LxExecutionListenerInt)` | consumer observability hook; `workloadRunId` accepts an active run id **or** a registered workload id (applies to every run of that workload); returns the target id |

## App activity — `LxAppActivityInt`

`ModuleManager.getAppActivity()` exposes the `IS_APP_ACTIVE` signal layer:

```java
boolean isAppActive();
ProcessingResult<String> subscribe(LxAppActivityListenerInt listener);   // returns subscription id
ProcessingResult<Boolean> unsubscribe(String subscriptionId);
ProcessingResult<Boolean> requestDeactivation(String reason);            // programmatic stop path (used by $ stop)
ProcessingResult<Boolean> requestActivation();
```

`LxAppActivityListenerInt.onAppActivityChanged(boolean active, String reason)`
must not block — implementations set flags / cancel tokens. The execution
manager subscribes internally: deactivation cancels every active workload's
token. See [multi-task-and-cancellation.md](multi-task-and-cancellation.md).

## Shutdown teardown roles — `LxTeardownInt` / `TeardownOwnership`

`interfaces/lifecycle/` adds the teardown contract the shutdown sequence
walks (see [bootstrap/ShutdownControllerModule.md](../bootstrap/ShutdownControllerModule.md)):
`LxTeardownInt` extends `LxStoppableInt` with `teardownOwnership()`
(`TeardownOwnership`: `APP`, `CORE_INFRA`, `EXTERNAL`) and `teardownOrder()`
(default `0`). The walk stops `APP` before `CORE_INFRA`, `teardownOrder()`
ascending, reverse registration (LIFO) within a class, `EXTERNAL`
audit-only; a plain `LxStoppableInt` runs as `CORE_INFRA`/`0` with a one-time
WARNING. `stop()` is now contractual: idempotent, re-entrant, non-blocking.

---

**Last verified:** 2.0.0 — 2026-12-23
