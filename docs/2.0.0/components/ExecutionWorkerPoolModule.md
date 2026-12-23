# ExecutionWorkerPoolModule

`io.github.dp3510.core.execution.ExecutionWorkerPoolModule` — bounded worker pool for task runs.
Implements the `WorkerPoolInt` SPI (`execution/spi/`). `ModuleManager.getModule(WorkerPoolInt.class)` (the `getExecutionWorkerPool()` accessor was removed in 2.0.0)
is deprecated (dangerous-use internal wiring surface — prefer
`LxExecutionManagerInt`); `initWorkerPool()` remains the engine wiring path.

## Contract highlights

- `acquirePermit(...)` / `releasePermit(...)` — `ExecutionPermitInt` permits bound concurrency;
  acquisition re-reads live perf-module ceilings (tighten-only) at permit time.
- `submit(...)` — queues a runnable; queue capacity comes from
  `EXECUTION_MODULE_QUEUE_CAPACITY`.
- `getActiveWorkerCount()`, `getQueuedCount()`, `isShutdown()`, `shutdown(...)`.
- `registerOwnerToken` / `unregisterOwnerToken` — ownership tracking used by drain/shutdown.

Worker threads are daemon threads. Permit acquisition emits the
`worker-pool-acquire-permit` cancellation checkpoint.

Sizing inputs: `EXECUTION_MODULE_MAX_CONCURRENCY` (global ceiling),
`EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` (per-workload fan-out), and the composed
concurrency formula — see [../execution/configuration.md](../execution/configuration.md).

## lifecycle-hardening (Areas 4-5)

- Implements `LxTeardownInt` (`TeardownOwnership.CORE_INFRA`, `teardownOrder() = 0` —
  the default band; LIFO tie-break stops late-registered producers first). `stop()`
  delegates to `shutdown(EXECUTION_MODULE_SHUTDOWN_DRAIN_MS)`; idempotent per the
  `LxStoppableInt` contract.
- **Leaked-permit accounting (b-05):** permit units still held by owners declared
  `ABANDONED` are tracked and exposed as the
  `execution.permits.leaked.units` gauge (self-heals when the zombie worker finally
  releases) and `execution.permits.leaked.total` (monotonic), plus
  `getLeakedPermitUnits()`/`getTrackedAbandonedOwnerCount()` — surfaced on `$ exe-stats`
  as the pool rows `LEAKED_PERMIT_UNITS`/`ABANDONED_OWNERS`. A permanently-blocked
  worker is observe-only forever — core never kills threads; this accounting plus
  `LxExecutionManagerInt.fetchAbandonedRuns()` is the operator surface.

**Last verified:** 2.0.0 — 2026-12-23
