# Execution engine variables (`EXECUTION_MODULE_*`)

One file per environment variable consumed by `ExecutionModuleBuilder` — the global
constraint surface of the execution engine (`io.github.dp3510.core.modules.ExecutionModule`).
All 20 module variables are optional; missing or empty values fall back to the documented
defaults. Two additional `EXECUTION_MODULE_BATCH_*` variables bound the per-run batch
hand-off queue; like every sibling they are `ExecutionModule` fields parsed once at
module build (a `$ rb-modules` rebuild is required for an env edit) and are documented
under "Batch distributor hand-off" below.

The canonical index with types, defaults, and validation gates is the
["Execution configuration" section of ../README.md](../README.md); this page is the
directory-level map of the same files. Feature guide: [core/execution/](../../../../core/execution/).

## Safety ceilings

| Variable | File |
|----------|------|
| `EXECUTION_MODULE_IS_CUSTOM` | [EXECUTION_MODULE_IS_CUSTOM.md](EXECUTION_MODULE_IS_CUSTOM.md) |
| `EXECUTION_MODULE_ENABLED` | [EXECUTION_MODULE_ENABLED.md](EXECUTION_MODULE_ENABLED.md) |
| `EXECUTION_MODULE_MAX_WORKLOADS` | [EXECUTION_MODULE_MAX_WORKLOADS.md](EXECUTION_MODULE_MAX_WORKLOADS.md) |
| `EXECUTION_MODULE_MAX_CONCURRENCY` | [EXECUTION_MODULE_MAX_CONCURRENCY.md](EXECUTION_MODULE_MAX_CONCURRENCY.md) |
| `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` | [EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md](EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md) |
| `EXECUTION_MODULE_QUEUE_CAPACITY` | [EXECUTION_MODULE_QUEUE_CAPACITY.md](EXECUTION_MODULE_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` | [EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS.md](EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS.md) |
| `EXECUTION_MODULE_MAX_CYCLES` | [EXECUTION_MODULE_MAX_CYCLES.md](EXECUTION_MODULE_MAX_CYCLES.md) |
| `EXECUTION_MODULE_FAILURE_POLICY` | [EXECUTION_MODULE_FAILURE_POLICY.md](EXECUTION_MODULE_FAILURE_POLICY.md) |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | [EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md](EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) |

## Behavior toggles

| Variable | File |
|----------|------|
| `EXECUTION_MODULE_CANCELLATION_ENABLED` | [EXECUTION_MODULE_CANCELLATION_ENABLED.md](EXECUTION_MODULE_CANCELLATION_ENABLED.md) |
| `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` | [EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md](EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md) |
| `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` | [EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS.md](EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS.md) |
| `EXECUTION_MODULE_METRICS_ENABLED` | [EXECUTION_MODULE_METRICS_ENABLED.md](EXECUTION_MODULE_METRICS_ENABLED.md) |
| `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` | [EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md](EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` | [EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md](EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` | [EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md](EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md) |

## Abandoned-run audit bound

| Variable | File |
|----------|------|
| `EXECUTION_MODULE_ABANDONED_RUNS_MAX` | [EXECUTION_MODULE_ABANDONED_RUNS_MAX.md](EXECUTION_MODULE_ABANDONED_RUNS_MAX.md) |

## Batch distributor hand-off (build-time module fields)

Two `EXECUTION_MODULE_*` variables are `ExecutionModule` fields like every sibling:
`ExecutionModuleBuilder` parses them once at module build (capacity `< 1` or an
unparseable value fails the module build) and
`BatchDistributionStrategyModule.createBatchDistributor()` resolves the latched module
per run via `ModuleManager.getExecutionModule()` — absent module → the documented
defaults. An `$ env-edit` takes effect only after a `$ rb-modules` rebuild.

| Variable | File |
|----------|------|
| `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` | [EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md](EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` | [EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md](EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md) |

## Related surfaces

- [core/execution/configuration.md](../../../../core/execution/configuration.md) — resolution chain and
  composed-concurrency formula.
- [perf-module/README.md](../perf-module/README.md) — the `PERF_*` tuning surface the engine
  reads live ceilings from.

**Last verified:** 2.0.0 — 2026-12-23
