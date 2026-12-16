# PERF_MONITOR_INTERVAL_MS

## Name

`PERF_MONITOR_INTERVAL_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. Must be greater than `0`.

## Default

`1000`

## Purpose

Headless metrics-collector sampling cadence in milliseconds, independent of the terminal display refresh. Must be greater than `0`.

## Example

```bash
export PERF_MONITOR_INTERVAL_MS=1000
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_MONITOR_INTERVAL_MS`

## Related variables

- [PERF_MONITOR_INTERVAL_MS.md](PERF_MONITOR_INTERVAL_MS.md)
- [PERF_METRICS_HISTORY_WINDOW.md](PERF_METRICS_HISTORY_WINDOW.md)
- [PERF_WORKLOAD_METRICS_ENABLED.md](PERF_WORKLOAD_METRICS_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md](PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md](PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
