# ExecutionManagerModule

`io.github.dp3510.core.execution.ExecutionManagerModule` — the consumer-facing facade of the
execution engine. Implements `LxExecutionManagerInt` (and `LxAppActivityListenerInt` for the
`IS_APP_ACTIVE` link) and is exposed as the fixed root `ModuleManager.getExecutionManager()` /
`initExecutionManager()`.

## Public surface (`LxExecutionManagerInt`)

| Method | Purpose |
|--------|---------|
| `registerWorkload(LxWorkloadInt)` → `ProcessingResult<String>` | eager light validation; returns the run id used by `runWorkload` |
| `unregisterWorkload(String)` | removes a registered workload |
| `runWorkload(String)` / `runWorkloadSync(String)` | asynchronous vs blocking run; both honor `EXECUTION_MODULE_ENABLED` |
| `requestWorkloadCancellation(String workloadRunId, String reason)` | local cancellation — accepts a workload run id or a workload id; gated by `EXECUTION_MODULE_CANCELLATION_ENABLED` |
| `requestGlobalShutdown(long drainTimeoutMillis)` | idempotent global drain — not gated by the cancellation kill-switch |
| `fetchWorkloadStates()` | `WorkloadStateSnapshot` list for `$ exe-status` |
| `fetchWorkloadStateMap()` | same snapshots as an unmodifiable `Map<runId, WorkloadStateSnapshot>` snapshot copy — same tracked-run retention as `fetchWorkloadStates()` |
| `awaitTermination(long timeoutMillis)` | blocks until every active run is terminal or the timeout elapses |
| `addRunListener(String targetId, LxExecutionListenerInt)` | exactly-once lifecycle listener — target is an active run id or a registered workload id; invoked outside engine locks |

Internals: `getRegisteredWorkloadCount()`, `getActiveRunCount()`, `isShutdownHookRegistered()`
support `$ exe-stats`.

## Fixed roots it wires

`ModuleManager` exposes the engine's other fixed roots next to the manager:

| Accessor | SPI type | Module |
|----------|----------|--------|
| `getExecutionWorkerPool()` (deprecated — prefer `LxExecutionManagerInt`) | `WorkerPoolInt` | `ExecutionWorkerPoolModule` |
| `getExecutionScheduler()` | `ExecutionSchedulerInt` | `ExecutionSchedulerModule` |
| `getExecutionCycleController()` | `CycleControllerInt` | `CycleControllerModule` |
| `getExecutionResolver()` | `ConfigurationResolverInt` | `ExecutionProfileResolverModule` |
| `getExecutionMetrics()` | `LxExecutionMetricsInt` | `ExecutionMetricsRegistryModule` |
| `getExecutionCancellationToken()` | `LxCancellationTokenInt` | `ExecutionCancellationTokenModule` |
| `getAppActivity()` | `LxAppActivityInt` | `AppActivityControllerModule` |
| `getExecutionModule()` | `ExecutionModule` | configuration POJO |

Consumer contracts, lifecycle states, and cancellation semantics are documented in
[](./) — start at
[contracts.md](contracts.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
