# PERF_GC_AUTO_REQUEST_ENABLED

## Name

`PERF_GC_AUTO_REQUEST_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. When `true`, `PERF_GC_REQUEST_COOLDOWN_MS` must be greater than `0`.

## Default

`false`

## Purpose

Permits automatic explicit-GC requests when GC thresholds breach. A separate gate from `PERF_EXPLICIT_GC_ENABLED`; both must be enabled for automatic requests. Requires `PERF_GC_REQUEST_COOLDOWN_MS > 0`.

## Example

```bash
export PERF_GC_AUTO_REQUEST_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_GC_AUTO_REQUEST_ENABLED`

## Related variables

- [PERF_GC_MONITOR_ENABLED.md](PERF_GC_MONITOR_ENABLED.md)
- [PERF_GC_NOTIFICATION_ENABLED.md](PERF_GC_NOTIFICATION_ENABLED.md)
- [PERF_GC_AUTO_REQUEST_ENABLED.md](PERF_GC_AUTO_REQUEST_ENABLED.md)
- [PERF_GC_REQUEST_COOLDOWN_MS.md](PERF_GC_REQUEST_COOLDOWN_MS.md)
- [PERF_GC_REQUEST_MAX_PER_WINDOW.md](PERF_GC_REQUEST_MAX_PER_WINDOW.md)
- [PERF_GC_PAUSE_WARNING_MS.md](PERF_GC_PAUSE_WARNING_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
