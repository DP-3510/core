# EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS

## Name

`EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS`

## Type

**Long** — must be greater than or equal to `0`.

## Category

Execution engine configuration (`ExecutionModule`) — throttle.

## Required when

Optional.

## Default

`60000`

## Purpose

Minimum interval between throttled metrics summary lines written to the
session log by `ExecutionMetricsRegistryModule` (mirrors the
`PerformanceMonitorModule` stats-file pattern). `0` disables the periodic file line;
in-memory metrics and `$ exe-stats` keep working.

## Example

```bash
export EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS=0   # disable the periodic line
```

## Used by

| Class | Method |
|-------|--------|
| `ExecutionModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseLong()` |
| `ModuleManagerModule.initExecutionMetrics` | pushes the interval into the registry at init |

## Stored in

`ExecutionModule.EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS`

## Related variables

- [EXECUTION_MODULE_METRICS_ENABLED.md](EXECUTION_MODULE_METRICS_ENABLED.md) — registry switch

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
