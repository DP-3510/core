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
| `fetchWorkloadStates()` | `WorkloadStateSnapshot` list for `$ exe-status` — includes the cancel `cancelRequestedAtNanos`/`cancelAcknowledgedAtNanos`/`lastCheckpointLocation` stamps |
| `fetchWorkloadStateMap()` | same snapshots as an unmodifiable `Map<runId, WorkloadStateSnapshot>` snapshot copy — same tracked-run retention as `fetchWorkloadStates()` |
| `fetchAbandonedRuns()` | bounded `AbandonedRunRecord` audit of force-finalized (`ABANDONED`) runs — declared open worker-bound slots, uncapped late-arrival count + bounded `MAX_LATE_OUTCOMES_PER_RUN = 16` sample, `isWorkerObservedComplete()`; a **default** method (empty success list) on the interface, overridden here; retention bounded by `EXECUTION_MODULE_ABANDONED_RUNS_MAX` (default `1024`, `0` = disabled, `-1` = unbounded opt-in) |
| `awaitTermination(long timeoutMillis)` | blocks until every active run is terminal or the timeout elapses |
| `addRunListener(String targetId, LxExecutionListenerInt)` | exactly-once lifecycle listener — target is an active run id or a registered workload id; invoked outside engine locks |

Internals: `getRegisteredWorkloadCount()`, `getActiveRunCount()`, `isShutdownHookRegistered()`
support `$ exe-stats`.

## lifecycle-hardening (Areas 4-5)

- Implements `LxTeardownInt` (`TeardownOwnership.CORE_INFRA`, `teardownOrder() = -1` — the
  earliest CORE_INFRA stop so its app-activity unsubscribe lands while the subscription map
  is still live). `stop()` releases the abandon watchdog, unsubscribes the app-activity
  listener via the pre-existing `LxAppActivityInt.unsubscribe(String)` (no interface change),
  and removes the JVM shutdown hook; when no global shutdown drain ran first it returns a
  WARNING ("stopped without a prior global shutdown drain") — in-flight runs were not
  drained. Idempotent and re-entrant per the `LxStoppableInt` contract.
- Force-finalized runs (abandon watchdog `cancellation-abandoned`, shutdown drain
  `shutdown-drain-exceeded`, dispatch escape) record `ABANDONED` — "declared terminal while
  the worker may still run" — in `ExecutionLifecycleState`/`TaskRunOutcome`/
  `WorkloadOutcome`, never `FAILED`. Cancel requested vs acknowledged is observable via the
  snapshot stamps; the first acknowledgement hops `STOP_REQUESTED → STOPPING`
  (`cancel-acknowledged`) through `LifecycleControllerInt.recordCancellationObservation`.
- `$ exe-stats` gained the "Abandoned audit" rows (`RUNS`, `DECLARED_OPEN_SLOTS`,
  `LATE_OUTCOMES_OBSERVED`, `WORKER_OBSERVED_COMPLETE`, `OLDEST_ABANDON_AGE_MS`), the
  "Cancellation" requested/acknowledged/unacknowledged split, the
  `EXECUTION_MODULE_ABANDONED_RUNS_MAX` configuration row, and the pool's
  `LEAKED_PERMIT_UNITS`/`ABANDONED_OWNERS` readings.

## Fixed roots it wires

`ModuleManager` exposes the engine's other fixed roots next to the manager:

| Accessor | SPI type | Module |
|----------|----------|--------|
| `getModule(WorkerPoolInt.class)` | `WorkerPoolInt` | `ExecutionWorkerPoolModule` |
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

**Last verified:** 2.0.0 — 2026-12-23
