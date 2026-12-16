# PERF_METRICS_HISTORY_WINDOW

## Name

`PERF_METRICS_HISTORY_WINDOW`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`300`

## Purpose

Number of rolling samples retained per metric source for rate computation.

## Example

```bash
export PERF_METRICS_HISTORY_WINDOW=300
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_METRICS_HISTORY_WINDOW`

## Related variables

- [PERF_MONITOR_INTERVAL_MS.md](PERF_MONITOR_INTERVAL_MS.md)
- [PERF_METRICS_HISTORY_WINDOW.md](PERF_METRICS_HISTORY_WINDOW.md)
- [PERF_WORKLOAD_METRICS_ENABLED.md](PERF_WORKLOAD_METRICS_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md](PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md](PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
