# CycleControllerModule

`io.github.dp3510.core.execution.CycleControllerModule` — drives `LxCycleProcessorInt` workloads
through their cycle loops. Implements the `CycleControllerInt` SPI and is exposed as
`ModuleManager.getExecutionCycleController()` / `initCycleController()`.

## Contract highlights

- `runCycles(...)` → `ProcessingResult<CycleRunOutcome>` — executes the workload's cycle sequence,
  honoring `maxCycles`, cycle interval sleeps (checkpointed per ≤100 ms slice), data reloads, and
  the cycle termination condition.
- `releaseWorkloadData(...)` — releases per-workload data handles when a run ends.

Checkpoint call sites owned by this module: `before/after-cycle-N`,
`before/after-data-reload-cycle-N`, `cycle-interval-<taskRunId>-<N>`, and
`before-cycle-finalize` — the authoritative list lives in
[multi-task-and-cancellation.md](multi-task-and-cancellation.md).

Data strategies (`LxDataStrategyInt` modules) are engaged here: data handles reach consumers only
through `LxExecutionCycleInt.getData()`. See [ExecutionStrategies](ExecutionStrategies.md) and
[batch-and-data-strategies.md](batch-and-data-strategies.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
