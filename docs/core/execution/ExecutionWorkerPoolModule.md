# ExecutionWorkerPoolModule

`io.github.dp3510.core.execution.ExecutionWorkerPoolModule` — bounded worker pool for task runs.
Implements the `WorkerPoolInt` SPI (`execution/spi/`). `ModuleManager.getExecutionWorkerPool()` was removed in 2.0.0 (dangerous-use
internal wiring surface); consumers reach the pool through
`ModuleManager.getModule(WorkerPoolInt.class)` or `LxExecutionManagerInt`,
and `initWorkerPool()` remains the engine wiring path.

## Contract highlights

- `acquirePermit(...)` / `releasePermit(...)` — `ExecutionPermitInt` permits bound concurrency;
  acquisition re-reads live perf-module ceilings (tighten-only) at permit time.
- `submit(...)` — queues a runnable; queue capacity comes from
  `EXECUTION_MODULE_QUEUE_CAPACITY`.
- `getActiveWorkerCount()`, `getQueuedCount()`, `isShutdown()`, `shutdown(...)`.
- `registerOwnerToken` / `unregisterOwnerToken` — ownership tracking used by drain/shutdown.

Worker threads are daemon threads. Permit acquisition emits the
`worker-pool-acquire-permit` cancellation checkpoint. The wait is unbounded by
default; `EXECUTION_MODULE_PERMIT_WAIT_ENABLED=true` bounds it by
`EXECUTION_MODULE_PERMIT_WAIT_MILLIS` (expiry → WARNING result, no permit
units consumed) while cancellation/shutdown/interrupt keep their prompt exits.

Sizing inputs: `EXECUTION_MODULE_MAX_CONCURRENCY` (global ceiling),
`EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` (per-workload fan-out), and the composed
concurrency formula — see [configuration.md](configuration.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
