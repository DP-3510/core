# EXECUTION_MODULE_METRICS_ENABLED

## Name

`EXECUTION_MODULE_METRICS_ENABLED`

## Type

**Boolean** — `true`/`false`.

## Category

Execution engine configuration (`ExecutionModule`) — toggle.

## Required when

Optional.

## Default

`true`

## Purpose

Master switch for `ExecutionMetricsRegistryModule` — the per-scope metrics
registry behind `LxExecutionMetricsInt` (consumers' named counters/timers) and
the `$ exe-stats` surface. When `false`, the registry is not started; consumer
metric writes degrade quietly.

## Example

```bash
export EXECUTION_MODULE_METRICS_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ModuleManagerModule.initExecutionMetrics` | pushes the flag into the registry at init |

## Stored in

`ExecutionModule.EXECUTION_MODULE_METRICS_ENABLED`

## Related variables

- [EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md](EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md) — file-line throttle
- [core/execution/observability.md](../../../../core/execution/observability.md#metrics-registry) — metrics surfaces

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
