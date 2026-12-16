# ExecutionMetricsRegistryModule

`io.github.dp3510.core.execution.ExecutionMetricsRegistryModule` — headless metrics registry for
the execution engine. Implements `LxExecutionMetricsInt` and is exposed as
`ModuleManager.getExecutionMetrics()` / `initExecutionMetrics()`; `initExecutionMetrics` pushes the
`EXECUTION_MODULE_METRICS_*` configuration into the registry at bootstrap.

## Contract highlights

- `isMetricsEnabled()`, `getMetricsLogIntervalMs()` — gates from `ExecutionModule`.
- `incrementCounter`, `recordDurationNanos`, `setGauge` — scoped metric writes.
- `createMetricsHandle` / `createWorkloadMetricsHandle` / `createTaskMetricsHandle` — scoped
  `LxExecutionMetricsInt` handles; scope keys via `workloadScopeKey(...)` / `taskScopeKey(...)`.
- `recordTaskCompletion`, `recordWorkloadCompletion` — completion accounting.
- `fetchMetricsSnapshot`, `fetchAllMetricsSnapshots` — `ExecutionMetricsSnapshot` reads behind
  `$ exe-stats`.
- `updateMetricsConfiguration(...)` — live reconfiguration.

Quiet path: when `EXECUTION_MODULE_METRICS_ENABLED=false` all record calls are successful no-ops.
Metrics persistence and the `tasks/*.perf.log` pair are documented in
[observability.md](observability.md) and
[performance/metrics-and-persistence.md](../performance/metrics-and-persistence.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
