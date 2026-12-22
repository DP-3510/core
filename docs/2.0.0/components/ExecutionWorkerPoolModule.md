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
