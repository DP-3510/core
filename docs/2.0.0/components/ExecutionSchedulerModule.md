# ExecutionSchedulerModule

`io.github.dp3510.core.execution.ExecutionSchedulerModule` — workload/task-run bookkeeping for the
execution engine. Implements the `ExecutionSchedulerInt` SPI and is exposed as
`ModuleManager.getExecutionScheduler()` / `initExecutionScheduler()`.

## Contract highlights

- `scheduleWorkload(...)` — registers a run for scheduling.
- `markTaskRunRunning(...)` / `markTaskRunFinished(...)` — task-run state transitions feeding
  `fetchTaskRunState` / `fetchWorkloadStates` (the data behind `$ exe-status`).
- `releaseWorkload(...)` — frees scheduling state when a run ends.

An internal `SchedulerBookkeepingListener` (`LxExecutionListenerInt`) keeps the scheduler's view in
sync with engine lifecycle events.

## Task scheduling strategies

`execution/` also contains the two `TaskSchedulerInt` implementations selected by
`TaskSchedulingMode` has three values — `SEQUENTIAL`, `PARALLEL`, and `MIXED` (reserved, no
scheduler module):

- `SequentialTaskSchedulerModule` — one task run at a time per workload.
- `ParallelTaskSchedulerModule` — bounded parallel task runs per workload.

`ExecutionStrategySelector` picks the `ExecutionStrategyType`
(`BATCH_DISTRIBUTION` / `PARTITIONING`) deterministically; strategy modules live under
[ExecutionStrategies](ExecutionStrategies.md). Selection rules are documented in
[../execution/batch-and-data-strategies.md](../execution/batch-and-data-strategies.md).
