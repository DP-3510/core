# Execution framework

Core ships a built-in **execution management engine**: consumers submit declarative
`workload → task → (subtask / cycle)` units and the engine resolves configuration,
schedules work onto a bounded daemon worker pool, prepares data through pluggable
strategies, and reports lifecycle, cancellation, progress, logs, and metrics — all
through `interfaces/` contracts. Consumers never touch `ModuleManager`, worker
threads, or engine internals; the only objects task code receives are the scoped
context interfaces described in [contracts.md](contracts.md).

## Mental model

```text
LxWorkloadInt                    consumer-defined workload (a definition, not a thread)
  └── LxTaskInt[]                tasks in declared order; fetchTasks() runs once per run
        ├── LxTaskProcessorInt   processTask(context) — plain one-shot task
        │     └── LxSubtaskInt   optional finer-grained units (reserved role contract — task-invoked), synchronous on the task thread
        └── LxCycleProcessorInt  processCycle(cycle, context) — Core-owned cycle loop
              └── LxExecutionCycleInt  one object per iteration (index, data handle, checkpoint)
```

A **workload is registered once and run explicitly** — `registerWorkload` stores the
definition, `runWorkload`/`runWorkloadSync` are the separate acts that execute it. A
single `LxWorkloadInt` can be run many times; `fetchTasks()` is called once per run, so
the task set may differ between runs.

## Pages

| Page | Covers |
|------|--------|
| [contracts.md](contracts.md) | Every consumer-facing `Lx*Int` role contract: workload/task/subtask, processors, contexts, cycle, profile, data/batch roles, listener, cancellation token, metrics handle, result snapshots |
| [configuration.md](configuration.md) | The two configuration planes (global `EXECUTION_MODULE_*` env constraints + programmatic per-workload/task config), the `task > workload > core defaults > global clamps` resolution chain, the composed concurrency ceiling, and every `EXECUTION_MODULE_*` variable |
| [batch-and-data-strategies.md](batch-and-data-strategies.md) | The four `DataStrategyType` data strategies, `ExecutionStrategyType` execution strategies (`BATCH_DISTRIBUTION` / `PARTITIONING` / `SEQUENTIAL_SINGLE`), task scheduling modes, and batch distribution modes |
| [multi-task-and-cancellation.md](multi-task-and-cancellation.md) | Lifecycle states and transitions, cooperative cancellation tokens and the `IS_APP_ACTIVE` link, failure policies, drain/shutdown behavior |
| [admission-control.md](admission-control.md) | `LxAdmissionPolicyInt` contract, allocation-free `AdmissionDecision` kinds, degraded-state/lifecycle gating, the control-plane exemption list, and every admission gate |
| [observability.md](observability.md) | Per-task progress bars, per-task log/perf files, the metrics registry, `$ exe-stats` / `$ exe-status`, and `LxExecutionListenerInt` run results |
| [examples/](examples/) | Runnable-shaped consumer examples: [minimal](examples/minimal-workload.md), [batched](examples/batched-workload.md), [multi-task](examples/multi-task-workload.md), [cancelling](examples/cancelling-workload.md) |

Quick path: [guides/execution-quickstart.md](../../guides/execution-quickstart.md).

## Where the details live

- Component contracts — [module-registry.md](../module-registry.md)
  (`getExecutionManager()`, `getAppActivity()`, `getExecutionMetrics()`,
  `getExecutionCancellationToken()`).
- Global env-var contract pages — [reference/configuration/variables/execution/](../../reference/configuration/variables/execution/).
- Terminal surfaces — `$ exe-stats` and `$ exe-status` (see
  [observability.md](observability.md#terminal-surfaces)).
- Per-task log files — [logging/TaskLogging.md](../logging/TaskLogging.md) and
  [logging/per-task-logs.md](../logging/per-task-logs.md).

**Last verified:** 2.0.0 — 2026-12-16
