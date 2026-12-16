# PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED

## Name

`PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. When `true`, `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` must be greater than `0`.

## Default

`false`

## Purpose

Persists per-workload performance summaries to the log pipeline as INFO entries. Requires file logging to be enabled to reach a log file.

## Example

```bash
export PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED`

## Related variables

- [PERF_MONITOR_INTERVAL_MS.md](PERF_MONITOR_INTERVAL_MS.md)
- [PERF_METRICS_HISTORY_WINDOW.md](PERF_METRICS_HISTORY_WINDOW.md)
- [PERF_WORKLOAD_METRICS_ENABLED.md](PERF_WORKLOAD_METRICS_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md](PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md)
- [PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md](PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
