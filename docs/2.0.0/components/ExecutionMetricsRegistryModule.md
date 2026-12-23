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
[../execution/observability.md](../execution/observability.md) and
[../performance/metrics-and-persistence.md](../performance/metrics-and-persistence.md).

## lifecycle-hardening (Areas 4-5)

- Implements `LxTeardownInt` (`TeardownOwnership.CORE_INFRA`, `teardownOrder() = +30` —
  late in the walk so modules that still emit metrics during their own `stop()` keep a
  live registry). `stop()` clears the bounded per-scope series maps
  (`seriesByScope`/`scopeOrder`, FIFO-evicted at `MAX_TRACKED_SCOPES`) and latches
  `stopped`; idempotent per the `LxStoppableInt` contract.
- Outcome counters now count force-finalized runs under `*.abandoned`, never `*.failed`;
  the registry also carries the new engine metric names
  `execution.permits.leaked.units` (gauge — self-heals as zombie workers release),
  `execution.permits.leaked.total` (monotonic), and
  `execution.cancellation.escalation.degraded` (foreign `LxCancellationTokenInt`
  escalation degradation — one WARNING per run).

**Last verified:** 2.0.0 — 2026-12-23
