# Batch, data, and execution strategies

The engine separates four concerns that are easy to conflate — each has its own
contract:

| Concern | Contract | Owner |
|---------|----------|-------|
| Dataset partitioning — how the source dataset is sliced | `DatasetPartitionerInt` (engine SPI, `execution/spi/`) | strategy module |
| Batch generation — items → batches | `LxBatchGeneratorInt` (consumer-facing, `interfaces/execution/`) | strategy module / consumer |
| Distribution — which worker gets which batch | `BatchDistributorInt` (engine SPI) | execution strategy |
| Thread allocation | `WorkerPoolInt` (engine SPI) | `ExecutionWorkerPoolModule` |

SPIs in `execution/spi/` carry the `Int` suffix but no `Lx` prefix and are not
consumer contracts — they are implemented by built-in engine modules only.

## Data strategies — `DataStrategyType`

Selected via `LxDataConfigurationInt.getDataStrategy()`, resolved into
`LxExecutionProfileInt.getEffectiveDataStrategy()`. Each strategy is a built-in
module in `io.github.dp3510.core.execution` implementing `LxDataStrategyInt`:

```java
DataStrategyType getType();

ProcessingResult<LxDataHandleInt> prepareSharedData(LxDataConfigurationInt config, LxWorkloadContextInt context);   // SHARED_* — once per workload run
ProcessingResult<LxDataHandleInt> prepareTaskData(LxDataConfigurationInt config, LxExecutionContextInt context);    // COPY_PER_TASK / RELOAD_PER_TASK — per task (or per cycle when reloadPerCycle)
ProcessingResult<Boolean> releaseData(LxDataHandleInt data, LxWorkloadContextInt context);                           // cleanup hook, workload scope, always runs on success AND failure
```

**Scope rule:** `SHARED_*` strategies implement `prepareSharedData` (workload
scope, once per run); `COPY_PER_TASK`/`RELOAD_PER_TASK` implement
`prepareTaskData` (task scope). A strategy invoked on the wrong scope returns a
`ProcessingResult.error` — never a silent fallback. `releaseData` always runs at
workload scope during finalization, on success and failure paths.

| `DataStrategyType` | Module | Semantics | Use when |
|--------------------|--------|-----------|----------|
| `SHARED_READ_ONLY` | `SharedReadOnlyDataStrategyModule` | One immutable dataset loaded once per workload run; all tasks read concurrently through the same handle — no copy, no reload. Source must be thread-safe for concurrent reads (checked via `LxDataSourceInt.validateSource`). Cheapest default. | Dataset is read-only and safely shareable |
| `SHARED_MUTABLE` | `SharedMutableDataStrategyModule` | One shared dataset instance; mutation is serialized engine-side by a single-writer gate; the handle is flagged mutable so the engine knows access must go through the gate. | Tasks must share one mutable dataset under serialized writes |
| `COPY_PER_TASK` | `CopyPerTaskDataStrategyModule` | Each task gets its own copy produced by `LxDataSourceInt.copyData()`. The base dataset is loaded once per workload run and cached per workload id, then copied per task; `isDataReusedAcrossTasks()=false` re-loads the base for every task. Cache evicted by `releaseData` at workload finalization. | Tasks need isolated mutable copies (memory cost is yours) |
| `RELOAD_PER_TASK` | `ReloadPerTaskDataStrategyModule` | `LxDataSourceInt.reload()` is invoked before each task — and again per cycle when `isReloadPerCycle()`. Freshest data, highest I/O cost. Nothing is cached; `releaseData` is a no-op success. | Data changes between tasks/cycles and must be re-fetched |

`reloadPerCycle` only has an effect for task-scope strategies: resolving it with
a `SHARED_*` strategy logs a WARNING and per-cycle reload is skipped (shared data
is kept for the whole workload run).

The dataset itself comes from the consumer-implemented `LxDataSourceInt`
(`getSourceId()`, `load()`, `copyData()`, `reload()`, `validateSource()` — see
[contracts.md](contracts.md#data-and-batch-roles)). Unknown `DataStrategyType`
or a missing source is a validation error, never a silent fallback.

`LxDataHandleInt` is the opaque view consumers read through:
`getPartitionCount()`, `fetchPartition(index)`, `isReloadRequired()`.

## Execution strategies — `ExecutionStrategyType`

Controls **how a workload run's task runs are spread over workers**. Resolved
into `LxExecutionProfileInt.getExecutionStrategy()` and dispatched by
`ExecutionSchedulerModule`.

| `ExecutionStrategyType` | Module | Semantics |
|-------------------------|--------|-----------|
| `SEQUENTIAL_SINGLE` | `SequentialTaskSchedulerModule` (via `TaskSchedulerInt`) | One `ExecutionTask` walks the task runs in declared order; each task completes before the next starts. Implicit fallback when `maxParallelTasks <= 1`. |
| `BATCH_DISTRIBUTION` | `BatchDistributionStrategyModule` | Every task run is submitted as its own `ExecutionTask`; whichever worker frees first takes the next queued unit — work-conserving dynamic balancing. Suits heterogeneous/streaming workloads. Also owns the built-in `BatchDistributorInt` the per-task batch pipeline binds to. |
| `PARTITIONING` | `PartitioningStrategyModule` | Task runs are split upfront into N contiguous groups (N = resolved worker count), each pinned to one worker for the whole run — deterministic and cache-friendly, but susceptible to straggler imbalance. Also the built-in `DatasetPartitionerInt` for slicing opaque datasets. |

### Selection rule (deterministic, in the resolver)

```text
PARTITIONING requested explicitly via LxTaskConfigurationInt.getRequestedExecutionStrategy()
    AND effective data strategy supports partitioning (SHARED_READ_ONLY or COPY_PER_TASK)
        -> PARTITIONING
    unsupported explicit request -> downgraded with a WARNING (never silent)
otherwise maxParallelTasks > 1 -> BATCH_DISTRIBUTION
otherwise -> SEQUENTIAL_SINGLE
```

`PARTITIONING` is selectable **only** by an explicit task-level request —
workload configs cannot request it, and it is never auto-selected.

## Task scheduling modes — `TaskSchedulingMode`

Sibling axis inside a workload run (`LxExecutionProfileInt.getEffectiveSchedulingMode()`):

| Mode | Module | Semantics |
|------|--------|-----------|
| `SEQUENTIAL` | `SequentialTaskSchedulerModule` | tasks run one at a time in declared order; used when `maxParallelTasks == 1` or mode is `SEQUENTIAL` |
| `PARALLEL` | `ParallelTaskSchedulerModule` | one `ExecutionTask` per task run submitted to the pool; the permit gate enforces the composed concurrency ceiling; start order equals declared order (submissions are issued sequentially into the pool's FIFO queue), completion order is irrelevant |
| `MIXED` | — | reserved enum value; no dedicated scheduler module today |

`TaskSchedulerInt` SPI signature: `scheduleTasks(List<TaskRun>, LxWorkloadContextInt)` —
returns once work is **accepted**, not finished; per-task completion arrives via
`LxExecutionListenerInt`. Conforming dispatchers must also mark each `TaskRun`'s
engine-internal `TaskDispatchState` around every `WorkerPoolInt.submit`
(`tryMarkSubmissionStarted` before, `tryMarkDispatchAccepted` /
`tryMarkDispatchRejected` on the atomic submit return) so the manager can
reconcile dispatch errors by proven acceptance rather than terminal-event
counts; `WorkerPoolInt.submit` must decide accept-or-reject atomically. See
[execution-spi.md](../../api/spi/execution-spi.md#dispatch-accounting-contract-engine-internal).

## Batch generation and distribution

When a task's processor pulls batches, the pieces are:

- `LxBatchGeneratorInt` (consumer-facing, **reserved role contract**):
  `hasNextBatch(data, context)` / `fetchNextBatch(data, context)` — returns
  the next opaque batch or an error result when exhausted. The engine never
  calls these methods: the owning task implements the role and invokes them
  itself inside `processCycle`/`processTask`; the interface is kept stable
  so batch pull stays polymorphic and a future engine revision can drive
  generation natively.
- `BatchDistributorInt` (engine SPI): producer `offerBatch(batch)` / `finish()`,
  worker `takeBatch(timeoutMillis)` — **work-conserving**: batches go to
  whichever worker asks next; `takeBatch` returns an error only after `finish()`
  was called AND all offered batches were drained.
- `BatchDistributionMode` (`LxBatchConfigurationInt.getBatchDistributionMode()`):
  `DYNAMIC` (default — work-conserving hand-off), `STATIC`, `ADAPTIVE`;
  `isDynamicRebalanceEnabled()` toggles rebalancing, `batchSize`/`maxBatchesPerCycle`
  bound generation (`0` = unbounded / no cap).

## Failure policies — `ExecutionFailurePolicy`

Global default from `EXECUTION_MODULE_FAILURE_POLICY`
(`execution/models/ExecutionFailurePolicy.java`):

| Policy | Behavior |
|--------|----------|
| `FAIL_FAST` (default) | first failed task run cancels its siblings; workload ends `FAILED` |
| `CONTINUE_INDEPENDENT` | failed task run marked `FAILED`, siblings keep running; workload completes with a partial-failure report |
| `RETRY_ONCE` | each failed task run retried **exactly once** with a short interruptible backoff (250 ms, 50 ms slices); cancellation is never retried; never an infinite loop |

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
