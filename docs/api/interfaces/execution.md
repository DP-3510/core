# Execution contracts

**Source:** `io.github.dp3510.core.interfaces.execution`
**Audience:** execution-engine consumers — workload/task/data authors
**Entry point:** `ModuleManager.getExecutionManager()` → `LxExecutionManagerInt`

The consumer-facing execution API. A **workload is a definition**: register it,
then run it explicitly. The engine resolves configuration hierarchically,
prepares data through strategy contracts, dispatches task runs to a bounded
worker pool, and reports completion through listeners and contexts.

## `LxWorkloadInt` — top-level unit

```java
public interface LxWorkloadInt {
    public String getWorkloadId();                        // unique kebab/dot id
    public String getWorkloadName();
    public ProcessingResult<List<LxTaskInt>> fetchTasks(); // called ONCE PER run — fresh list each run
    public LxWorkloadConfigurationInt getConfiguration();  // may return null
    public ProcessingResult<Boolean> validate();           // consumer-side validation, called before run
    public default boolean isProgressReportingEnabled();   // default true — false suppresses workload AND task progress bars for the run
}
```

## `LxTaskInt` + `LxTaskProcessorInt` — schedulable unit

```java
public interface LxTaskInt {
    public String getTaskId();                            // unique within the workload
    public LxTaskConfigurationInt getConfiguration();     // may return null
    public ProcessingResult<Boolean> validate();
}

public interface LxTaskProcessorInt {
    public ProcessingResult<Boolean> processTask(LxExecutionContextInt context);
}
```

A task object typically implements **both** — the engine dispatches
`processTask` on the task-scoped context. A task that implements
neither `LxTaskProcessorInt` nor `LxCycleProcessorInt` is rejected at validation.

## `LxSubtaskInt` — finer-grained unit

```java
public interface LxSubtaskInt {
    public String getSubtaskId();
    public ProcessingResult<Boolean> processSubtask(LxExecutionContextInt context);
}
```

Optional per-batch/per-item unit produced by the task's own iteration;
executed synchronously on the task's worker thread, nested under the task
progress session.

> **Reserved API.** The engine never calls `processSubtask` — the owning
> task invokes its subtasks itself inside `processTask`/`processCycle`.
> The contract is kept stable as a consumer-facing role interface so
> per-item work stays polymorphic and a future engine revision can dispatch
> subtasks natively without breaking implementors.

## `LxCycleProcessorInt` / `LxCycleTerminationConditionInt` — cycle loop

```java
public interface LxCycleProcessorInt {
    public ProcessingResult<Boolean> processCycle(LxExecutionCycleInt cycle, LxExecutionContextInt context);
}

public interface LxCycleTerminationConditionInt {
    public ProcessingResult<Boolean> shouldTerminate(LxExecutionCycleInt cycle, LxExecutionContextInt context);
}
```

`LxCycleProcessorInt` is consumer-supplied per-cycle work; whether a task loops
cycles at all is decided by its resolved cycle configuration. The termination
condition is evaluated once per cycle; return `data=true` to end the loop
early.

## `LxDataSourceInt` / `LxDataStrategyInt` / `LxDataHandleInt` — data plane

```java
public interface LxDataSourceInt {
    public String getSourceId();
    public ProcessingResult<Object> load();                 // raw dataset — engine treats it as opaque Object
    public ProcessingResult<Object> copyData(Object source); // COPY_PER_TASK
    public ProcessingResult<Object> reload();               // RELOAD_PER_TASK (may delegate to load())
    public ProcessingResult<Boolean> validateSource(Object data);
}

public interface LxDataStrategyInt {
    public DataStrategyType getType();
    public ProcessingResult<LxDataHandleInt> prepareSharedData(LxDataConfigurationInt config, LxWorkloadContextInt context);
    public ProcessingResult<LxDataHandleInt> prepareTaskData(LxDataConfigurationInt config, LxExecutionContextInt context);
    public ProcessingResult<Boolean> releaseData(LxDataHandleInt data, LxWorkloadContextInt context);
}

public interface LxDataHandleInt {
    public int getPartitionCount();
    public ProcessingResult<Object> fetchPartition(int partitionIndex);
    public boolean isReloadRequired();
}
```

`LxDataSourceInt` is the consumer-implemented dataset role — the engine never
interprets the payload; consumers cast it back inside their processor.
`LxDataStrategyInt` is the strategy role selected via `DataStrategyType`:
**scope rule** — `SHARED_*` strategies implement `prepareSharedData`
(workload scope, once per workload run); `COPY_PER_TASK`/`RELOAD_PER_TASK`
implement `prepareTaskData` (task scope, per task or per cycle when
`isReloadPerCycle`). A strategy invoked on the wrong scope must return
`ProcessingResult.error`. `releaseData` always runs during workload
finalization, on success AND failure paths.

## `LxBatchGeneratorInt` — batch pull role

```java
public interface LxBatchGeneratorInt {
    public ProcessingResult<Boolean> hasNextBatch(LxDataHandleInt data, LxExecutionContextInt context);
    public ProcessingResult<Object> fetchNextBatch(LxDataHandleInt data, LxExecutionContextInt context); // error when exhausted
}
```

> **Reserved API.** The engine never calls `hasNextBatch`/`fetchNextBatch`
> — the owning task implements this role and invokes the methods from its
> own cycle/task processing (see
> [the batched-workload example](../../core/execution/examples/batched-workload.md)).
> Kept stable so batch pull stays polymorphic and a future engine revision
> can drive batch generation natively without breaking implementors.

Consumer-facing batch generation role: pulls the next opaque batch out of a
strategy-produced data handle; the engine hands each batch to the execution
strategy as an opaque `Object`.

## `LxExecutionManagerInt` — the entry point

```java
public interface LxExecutionManagerInt {
    public ProcessingResult<String> registerWorkload(LxWorkloadInt workload);        // returns workload id; duplicate = error
    public ProcessingResult<Boolean> unregisterWorkload(String workloadId);          // rejected while a run is active
    public ProcessingResult<String> runWorkload(String workloadId);                  // async — returns run id on ACCEPTANCE
    public ProcessingResult<String> runWorkloadSync(String workloadId);              // bounded wait (EXECUTION_MODULE_SHUTDOWN_DRAIN_MS) until terminal outcome
    public ProcessingResult<Boolean> requestWorkloadCancellation(String workloadRunId, String reason);
    public ProcessingResult<Boolean> requestGlobalShutdown(long drainTimeoutMillis); // idempotent global drain
    public ProcessingResult<List<WorkloadStateSnapshot>> fetchWorkloadStates();
    public ProcessingResult<Map<String, WorkloadStateSnapshot>> fetchWorkloadStateMap(); // unmodifiable runId->snapshot map, same tracked-run retention
    public ProcessingResult<Boolean> awaitTermination(long timeoutMillis);
    public ProcessingResult<String> addRunListener(String workloadRunId, LxExecutionListenerInt listener);
    public default ProcessingResult<List<AbandonedRunRecord>> fetchAbandonedRuns();   // default: empty success list — BC-safe for foreign impls
}
```

`fetchAbandonedRuns()` (lifecycle-hardening b-05) exposes the bounded audit of
force-finalized (`ABANDONED`) runs — abandon reason/timestamps, declared open
worker-bound slots, an uncapped late-arrival count plus a bounded
`MAX_LATE_OUTCOMES_PER_RUN = 16` forensic sample, and
`isWorkerObservedComplete()`. It is a **default** method returning an empty
success list so foreign `LxExecutionManagerInt` implementations keep compiling;
`ExecutionManagerModule` overrides it. Retention is bounded by
`EXECUTION_MODULE_ABANDONED_RUNS_MAX` (default `1024`; `0` disables, `-1` is an
explicit unbounded-residency opt-in, overflow evicts oldest-by-`abandonedAtNanos`).

`WorkloadStateSnapshot` gained three trailing fields —
`cancelRequestedAtNanos`, `cancelAcknowledgedAtNanos`,
`lastCheckpointLocation` — distinguishing requested vs acknowledged
cancellation (`0` ack = "requested, never engine-observed"). The outcome enums
`ExecutionLifecycleState`, `TaskRunOutcome`, `WorkloadOutcome` gained
`ABANDONED` — "declared terminal while the worker may still run" — for
force-finalize paths (see
[multi-task-and-cancellation.md](../../core/execution/multi-task-and-cancellation.md)
and [contracts.md](../../core/execution/contracts.md#workloadstatesnapshot)).

**Usage** — the canonical flow from `ExecutionEngineIntegrationTest.java`:

```java
LxExecutionManagerInt manager = ModuleManager.getExecutionManager();

SampleWorkload workload = new SampleWorkload("wl-sequential", taskA, taskB, taskC);
AggregatingListener listener = new AggregatingListener();

manager.registerWorkload(workload);
manager.addRunListener("wl-sequential", listener);   // targetId = workload id -> applies to every run

ProcessingResult<String> runResult = manager.runWorkloadSync("wl-sequential");
// runResult.getData() = workload run id; bounded wait until terminal outcome (returns success+run id on timeout)

manager.awaitTermination(5000L);
manager.fetchWorkloadStates();   // empty once all runs are terminal
```

## `LxExecutionListenerInt` — run callbacks

```java
public interface LxExecutionListenerInt {
    public void onTaskRunFinished(TaskRunResult result);     // exactly once per task run
    public void onWorkloadFinished(WorkloadRunResult result); // once per workload run, after all tasks terminal
}
```

Invocation contract: exactly-once per run; invoked **outside** all engine
locks — on the worker thread for task runs, on the last-finishing worker for
the workload run. Listener exceptions are caught, logged via
`ProcessingResult.error(LogStatus.EXCEPTION, ...)`, and never propagated — a
throwing listener must not kill the pool thread.

## Contexts — `LxWorkloadContextInt` / `LxExecutionContextInt`

```java
public interface LxWorkloadContextInt {
    public String getWorkloadId();
    public LxCancellationTokenInt getCancellationToken();          // workload-level token (parent of all task tokens)
    public LxCancellationTokenInt getWorkloadCancellationToken();  // same object at workload scope; ALWAYS parent on task scope
    public LxExecutionMetricsInt getMetrics();
    public LxProgressSessionInt getWorkloadProgress();             // NULLABLE — null-check required
    public LxWorkloadConfigurationInt getConfiguration();          // resolved post-clamp snapshot
    public ProcessingResult<Boolean> requestWorkloadTermination(String reason);
}

public interface LxExecutionContextInt extends LxWorkloadContextInt {
    public String getTaskId();
    public LxExecutionProfileInt getProfile();                    // resolved per-task profile, non-null at task scope
    public LxProgressSessionInt getTaskProgress();                // NULLABLE
    public LxExecutionCycleInt getCurrentCycle();                 // null outside cycle processing
    public ProcessingResult<LxExecutionCheckpointInt> fetchCheckpoint();
    public ProcessingResult<Boolean> saveCheckpoint(LxExecutionCheckpointInt checkpoint);
    public LxCancellationTokenInt getTaskCancellationToken();     // child of the workload token
}
```

One context per scope: workload context per workload run (received by
strategy/scheduler SPI signatures), task context per task run (received by
`processTask`/`processCycle`/`processSubtask`). At task scope
`getCancellationToken()` is overridden to return the **task** token — use
`getWorkloadCancellationToken()` when you always need the parent.

## `LxExecutionCycleInt` — cycle scope

```java
public interface LxExecutionCycleInt {
    public long getCycleIndex();                    // 0-based
    public long getCycleStartedAtNanos();
    public LxDataHandleInt getData();               // strategy-produced data view
    public LxExecutionCheckpointInt getCheckpoint();
    public ProcessingResult<Boolean> requestEarlyTermination(String reason); // ends the loop after this cycle
}
```

Handed to `LxCycleProcessorInt.processCycle`.

## `LxExecutionCheckpointInt` — opaque checkpoint payload

```java
public interface LxExecutionCheckpointInt {
    public String getCheckpointType();   // discriminator for consumer payload interpretation
    public long getCheckpointIndex();    // 0-based sequence within the run
    public Object getPayload();          // opaque — engine treats as Object
}
```

Consumers store/restore it through the contexts only; restart-resume is out
of scope.

## `LxCancellationTokenInt` / `LxCancellationCheckpointInt` — cancellation

```java
public interface LxCancellationTokenInt {
    public boolean isCancellationRequested();
    public String getCancellationReason();          // null until requested
    public boolean checkpoint(String location);     // hot-path check; records location; MUST NOT allocate/log
    public ProcessingResult<Boolean> requestCancellation(String reason);                    // idempotent; interrupts tracked threads
    public ProcessingResult<Boolean> requestCancellation(String reason, boolean interruptThreads);
    public void registerCheckpoint(LxCancellationCheckpointInt checkpoint);
    public ProcessingResult<Boolean> awaitCheckpoint(long timeoutMillis);  // pinned EXE-08 semantics below
    public LxCancellationTokenInt getParentToken(); // null for root token
}

public interface LxCancellationCheckpointInt {
    public void onCheckpoint(String location);      // engine-internal hook; must not block
}
```

Tokens form a parent/child hierarchy — a child observes its own cancellation
plus every ancestor's (cascade check at checkpoint time). `checkpoint` is a
pure hot-path cooperative check safe for per-batch/per-cycle loops.
`awaitCheckpoint` pinned semantics: `success=true, data=true` → a checkpoint
fired during the wait; `success=true, data=false` → timeout elapsed;
`success=false` (WARNING) → cancellation requested or wait interrupted
(interrupt flag restored). `timeoutMillis <= 0` performs a single non-parking
check.

## `LxExecutionProfileInt` — resolved profile (read contract)

```java
public interface LxExecutionProfileInt {
    // concurrency (resolved)
    public int getEffectiveMaxConcurrency();
    public int getMaxParallelTasks();
    public int getMaxParallelSubtasks();
    public int getPreferredWorkerCount();
    public int getResolvedWorkerCount();
    // data (resolved)
    public DataStrategyType getEffectiveDataStrategy();
    public String getDataSourceId();
    public boolean isReloadPerTask();
    public boolean isReloadPerCycle();
    public boolean isDataReusedAcrossTasks();
    // cycle (resolved)
    public long getMaxCycles();
    public long getCycleIntervalMillis();
    public long getMaxDurationMillis();
    public LxCycleTerminationConditionInt getTerminationCondition();
    // batch (resolved)
    public int getBatchSize();
    public int getMaxBatchesPerCycle();
    public BatchDistributionMode getBatchDistributionMode();
    public boolean isDynamicRebalanceEnabled();
    // scheduling (resolved)
    public TaskSchedulingMode getEffectiveSchedulingMode();
    public ExecutionStrategyType getExecutionStrategy();
    // resource (resolved, advisory to the perf module)
    public int getMaxHeapPercent();
    public long getMaxDirectMemoryMb();
    public double getCpuShare();
    public boolean isGcPressureAdaptive();
    // cancellation (resolved)
    public long getCheckpointIntervalMillis();
    public boolean isCancellationEnabled();
    public long getShutdownTimeoutMillis();
}
```

Read-only view of the deterministic post-clamp resolution of the
task/workload/global configuration hierarchy, produced once per task per run
by `ExecutionProfileResolverModule`. Getters only — every value is already
clamped by the composed ceiling formula including live perf constraints.

## `LxExecutionMetricsInt` — consumer metrics handle

```java
public interface LxExecutionMetricsInt {
    public ProcessingResult<Boolean> incrementCounter(String metricName, long delta);      // delta may be negative
    public ProcessingResult<Boolean> recordDurationNanos(String metricName, long durationNanos);
    public ProcessingResult<Boolean> setGauge(String metricName, long value);
}
```

Injected through the contexts; records consumer counters/timers aggregated
into the per-workload/task metrics registry. Writes are quiet-path operations
— never flood logs.

## `LxAdaptiveRuntimeStateInt` — applied adaptive directives (read-only)

```java
public interface LxAdaptiveRuntimeStateInt {
    public int getConcurrencyCeiling();            // <=0 = unconstrained
    public int getWorkerPriorityLevel();           // 1..10; <=0 = default lane
    public int getSchedulingDelayMillis();         // <=0 = no added delay
    public int getMemoryThresholdHeapPercent();    // 1..100; <=0 = disarmed
    public int getBatchSizeItems();                // <=0 = unconstrained; resolver clamps at resolution
    public long getAppliedDirectiveVersion();      // monotonic accepted-application counter
}
```

Implemented by `AdaptiveDirectiveApplierModule` (execution plane,
`core/execution/`), registered by `ModuleManager.initWorkerPool` under both
this contract and the concrete class; fetched via
`ModuleManager.getAdaptiveRuntimeState()` or quiet
`getModule(LxAdaptiveRuntimeStateInt.class)` lookups — never through the
concrete class. It is the read surface every adaptive effect path consumes:
the worker pool (live concurrency ceiling `min()`-ed into
`resolveLiveCeiling`, queue-lane priority stamped at submit, per-task
scheduling-delay preamble) and `MemoryManagerModule`'s MEMORY_THRESHOLD
consult. Every getter is a single volatile/atomic read —
allocation-free, never throws, `<= 0` sentinel for unconstrained/expired;
expiry is evaluated at read time. Exactly one writer exists (the applier),
so readers need no locking. See
[core/performance/adaptive-policy.md](../../core/performance/adaptive-policy.md).

## Admission control (c-03)

```java
public interface LxAdmissionPolicyInt {
    public String getPolicyId();
    public AdmissionDecision evaluate(AdmissionContext context);
    public default AdmissionDecision evaluateWithDefer(AdmissionContext context); // default: evaluate()
    public ProcessingResult<Boolean> getLastPolicyFailure();   // throttled failure surface
}
```

Point-in-time admission verdict consulted BEFORE any queue slot, thread, or
dispatch is allocated — the runtime stops *accepting* work while degraded or
shutting down instead of every producer discovering exhaustion inside the
worker pool. Implemented by `DefaultAdmissionPolicyModule` (`execution/`),
seeded as a typed module and fetched via `ModuleManager.getAdmissionPolicy()`;
L1/L2 substitute their own policy through `ModuleManager.replaceModule`.
Consumer-facing walkthrough:
[core/execution/admission-control.md](../../core/execution/admission-control.md).

**Contract discipline:** `evaluate`/`evaluateWithDefer` MUST be
allocation-free, never log, never do I/O, and never throw into the caller —
they are safe to call under heap exhaustion on every submit/dispatch path.
`ADMIT` is a shared singleton; every rejection is a per-kind preallocated
`AdmissionRejection` singleton, so even EMERGENCY-path rejects allocate
nothing. Callers that must surface a `ProcessingResult` error build it at
their own boundary (the rare path). `evaluateWithDefer` is identical except a
PRESSURE verdict may wait up to
`RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` for recovery — the wait
sleeps on the calling thread with no lock held and re-reads volatile state
every ≤100 ms poll tick.

### `AdmissionContext` — immutable decision input

```java
public final class AdmissionContext {
    public static final String WORK_KIND_WORKLOAD = "WORKLOAD";
    public static final String WORK_KIND_TERMINAL_COMMAND = "TERMINAL_COMMAND";
    public static final String WORK_KIND_NETWORK_REQUEST = "NETWORK_REQUEST";
    public static final String WORK_KIND_INTERNAL = "INTERNAL";

    public static AdmissionContext snapshot(String workKind, String workId, boolean controlPlane);
    public RuntimeDegradedState getDegradedState();
    public CoreLifecycleState   getLifecycleState();
    public String   getWorkKind();
    public String   getWorkId();
    public boolean  isControlPlane();
}
```

Built via `snapshot(...)` at the gate call site (one small allocation per
decision input — the allocation-free guarantee covers the DECISION path).
`snapshot` resolves the degraded state live: absent degraded module → the
legacy `isOutOfMemoryDetected()` fallback; a throwing `getState()` →
EMERGENCY (fail toward shedding). `controlPlane` is caller-side classification
only — never command-supplied metadata.

### `AdmissionDecision` — verdict + rejection taxonomy

```java
public abstract class AdmissionDecision {
    public static final AdmissionDecision ADMIT;   // the ONLY admit value — compare with == or isAdmitted()
    public boolean isAdmitted();
    public RejectionKind getRejectionKind();        // null for ADMIT
    public String getRejectionReason();             // constant string; null for ADMIT

    public enum RejectionKind { DEGRADED, SHUTTING_DOWN, POLICY, DEFER_TIMEOUT, INTERRUPTED }

    public static final class AdmissionRejection extends AdmissionDecision {
        public static final AdmissionRejection DEGRADED;
        public static final AdmissionRejection SHUTTING_DOWN;
        public static final AdmissionRejection POLICY;
        public static final AdmissionRejection DEFER_TIMEOUT;
        public static final AdmissionRejection INTERRUPTED;
    }
}
```

`DEGRADED` = degraded state or non-accepting lifecycle;
`SHUTTING_DOWN` = lifecycle `SHUTTING_DOWN`/`TERMINATED`/`FAILED`;
`POLICY` = the policy itself failed (fail-closed for non-control-plane work);
`DEFER_TIMEOUT` = bounded PRESSURE defer elapsed; `INTERRUPTED` = caller
interrupted while deferring. Every rejection is a per-kind singleton.

**Gates (where admission is consulted):** `ExecutionWorkerPoolModule.submit`
(WORKLOAD, defer — evaluated before queue acceptance, outside the acceptance
monitor), `ExecutionManagerModule.runWorkload` (WORKLOAD, defer),
`TerminalCommandControllerModule.startCommand` (TERMINAL_COMMAND, no defer —
control-plane resolved from the command id via `ControlPlaneCommandIds`), and
`CommandInputStreamModule.writeLine`/`writeSecret` (input lane; `writeSecret`
bypasses degraded admission as control-plane input but still rejects under
`TERMINATED`/`FAILED`). `NetworkRequestSenderModule` is exempt by design —
bootstrap-time fetches run while lifecycle is `BASIC_STARTED`.
ADMIT-then-state-flip is legal: admission is a point-in-time snapshot, not a
lease. Policies must not call back into `WorkerPoolInt`, `ModuleManager`
mutation paths, or logging while evaluating.

---

**Last verified:** 2.0.0 — 2026-12-23
