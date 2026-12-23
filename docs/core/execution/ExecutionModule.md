# ExecutionModule

`io.github.dp3510.core.modules.ExecutionModule` — immutable configuration POJO for the execution
engine (`LxConfigurableInt`). Holds the seventeen `EXECUTION_MODULE_*` fields as `public final`
constants plus `ARE_SET`; built by `ExecutionModuleBuilder` from the environment and stored via
`ModuleManager.getExecutionModule()` / `setExecutionModule(...)`.

| Field group | Fields |
|-------------|--------|
| Safety ceilings | `EXECUTION_MODULE_ENABLED`, `EXECUTION_MODULE_MAX_CONCURRENCY`, `EXECUTION_MODULE_MAX_WORKLOADS`, `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD`, `EXECUTION_MODULE_MAX_CYCLES`, `EXECUTION_MODULE_QUEUE_CAPACITY`, `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` (worker-queue aging step, latched at pool construction), `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS`, `EXECUTION_MODULE_FAILURE_POLICY` (ordinal of `ExecutionFailurePolicy`) |
| Behavior toggles | `EXECUTION_MODULE_CANCELLATION_ENABLED`, `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS`, `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS`, `EXECUTION_MODULE_METRICS_ENABLED`, `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS`, `EXECUTION_MODULE_PERMIT_WAIT_ENABLED`, `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` |
| Batch distributor bounds | `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY`, `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` |

Per-variable contracts live in [reference/configuration/variables/execution/](../../reference/configuration/variables/execution/); resolution
semantics (task > workload > `ExecutionDefaults` > global clamps) in
[configuration.md](configuration.md).

**Last verified:** 2.0.0 — 2026-12-23
