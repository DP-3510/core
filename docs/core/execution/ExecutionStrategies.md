# Execution strategies and data strategies

`io.github.dp3510.core.execution` — the strategy modules the engine selects between at run time.
Consumers declare intent through `LxWorkloadConfigurationInt` / `LxTaskConfigurationInt`; they do
not instantiate these modules directly.

## Execution strategies (`ExecutionStrategyInt`, `ExecutionStrategyType`)

| Module | `ExecutionStrategyType` | Role |
|--------|-------------------------|------|
| `BatchDistributionStrategyModule` | `BATCH_DISTRIBUTION` | work-conserving batch hand-off through a `BatchDistributorInt` (`offerBatch`/`takeBatch`/`finish`) |
| `PartitioningStrategyModule` | `PARTITIONING` | dataset partitioning through `DatasetPartitionerInt` (`resolvePartitionCount`, `fetchPartition`); task-request-only |
| *(sequential fallback)* | `SEQUENTIAL_SINGLE` | single-task sequential execution — the default when no explicit strategy is requested |

`ExecutionStrategySelector` chooses deterministically between them;
`TaskSchedulingMode` (`SEQUENTIAL` / `PARALLEL`, `MIXED` reserved) selects between
`SequentialTaskSchedulerModule` and `ParallelTaskSchedulerModule` (both `TaskSchedulerInt`).

## Data strategies (`LxDataStrategyInt`, `DataStrategyType`)

All extend `AbstractDataStrategyModule`, which implements `prepareSharedData`,
`prepareTaskData`, `releaseData`, and `getType()`:

| Module | `DataStrategyType` | Semantics |
|--------|--------------------|-----------|
| `SharedReadOnlyDataStrategyModule` | `SHARED_READ_ONLY` | one shared handle, read-only across tasks |
| `SharedMutableDataStrategyModule` | `SHARED_MUTABLE` | one shared handle, mutable — tasks must synchronize |
| `CopyPerTaskDataStrategyModule` | `COPY_PER_TASK` | per-task copy of the shared data |
| `ReloadPerTaskDataStrategyModule` | `RELOAD_PER_TASK` | fresh load per task (or per cycle when `reloadPerCycle`) |

The `reloadPerCycle` shared-data WARNING and the four-concern boundary (data strategy vs
execution strategy vs scheduler vs batch generator) are documented in
[batch-and-data-strategies.md](batch-and-data-strategies.md).

## Internal helpers (not consumer API)

- `TaskRunExecutionSupport` — task-run slot lifecycle and listener notification.
- `ExecutionTaskProcessorAdapter` — adapts `LxTaskProcessorInt`/`LxCycleProcessorInt` payloads to
  the engine's `LxTaskInt` shape.
- `ExecutionTaskContext` / `ExecutionWorkloadContext` — engine-side context implementations.
- `ExecutionTaskLogSupport` — per-task `tasks/<slug>.log` / `<slug>.perf.log` emission (see
  [TaskLogging](../logging/TaskLogging.md)).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
