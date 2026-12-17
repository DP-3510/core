# ExecutionSchedulerModule

`io.github.dp3510.core.execution.ExecutionSchedulerModule` — workload/task-run bookkeeping for the
execution engine. Implements the `ExecutionSchedulerInt` SPI and is exposed as
`ModuleManager.getExecutionScheduler()` / `initExecutionScheduler()`.

## Contract highlights

- `scheduleWorkload(...)` — registers a run for scheduling.
- `markTaskRunRunning(...)` / `markTaskRunFinished(...)` — task-run state transitions feeding
  `fetchTaskRunState` / `fetchWorkloadStates`.
- `releaseWorkload(...)` — frees scheduling state when a run ends.

## Dispatch accounting

`scheduleWorkload(...)` also arms the run's shared `pendingTaskCount`
(`WorkloadRun.tryArmPendingTaskCount`, fallback when the manager has not armed
it yet). Dispatch acceptance is tracked per `TaskRun` through the engine-internal
`TaskDispatchState` marks — `tryMarkSubmissionStarted` before each
`WorkerPoolInt.submit`, `tryMarkDispatchAccepted`/`tryMarkDispatchRejected`
immediately after the atomic submit return — driven by the built-in strategy
and task-scheduler modules. `ExecutionManagerModule` reconciles a
`scheduleWorkload` error by these marks: proven-zero-accepted dispatches fail
every slot exactly once and return an error; partially-accepted or ambiguous
(unmarked foreign) dispatches leave accepted slots untouched for real terminal
events or explicit force-finalization. The `terminalTaskCount` counter is
diagnostic-only and no longer decides dispatch correctness.

An internal `SchedulerBookkeepingListener` (`LxExecutionListenerInt`) keeps the scheduler's view in
sync with engine lifecycle events; its `onWorkloadFinished` fold terminates any bookkeeping entry
still `QUEUED`/`RUNNING` so a finished run never reports a live state.

**Diagnostic projection only (ki-12 / D6):** the `taskRunStates` bookkeeping uses the separate
`TaskRunState` enum and may lag the authoritative `LifecycleControllerInt` track. The
`fetch*`/`mark*` SPI surface has no production consumers — `$ exe-status` reads
`LxExecutionManagerInt.fetchWorkloadStates()` lifecycle snapshots instead. Use the manager SPI
and listener events for lifecycle truth.

## Task scheduling strategies

`execution/` also contains the two `TaskSchedulerInt` implementations selected by
`TaskSchedulingMode` has three values — `SEQUENTIAL`, `PARALLEL`, and `MIXED` (reserved, no
scheduler module):

- `SequentialTaskSchedulerModule` — one task run at a time per workload.
- `ParallelTaskSchedulerModule` — bounded parallel task runs per workload.

`ExecutionStrategySelector` picks the `ExecutionStrategyType`
(`BATCH_DISTRIBUTION` / `PARTITIONING`) deterministically; strategy modules live under
[ExecutionStrategies](ExecutionStrategies.md). Selection rules are documented in
[batch-and-data-strategies.md](batch-and-data-strategies.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
