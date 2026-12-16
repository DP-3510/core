# PERF_GC_PAUSE_WARNING_MS

## Name

`PERF_GC_PAUSE_WARNING_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Warns on GC pauses longer than this many milliseconds for any collector. `0` disables the warning.

## Example

```bash
export PERF_GC_PAUSE_WARNING_MS=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_GC_PAUSE_WARNING_MS`

## Related variables

- [PERF_GC_MONITOR_ENABLED.md](PERF_GC_MONITOR_ENABLED.md)
- [PERF_GC_NOTIFICATION_ENABLED.md](PERF_GC_NOTIFICATION_ENABLED.md)
- [PERF_GC_AUTO_REQUEST_ENABLED.md](PERF_GC_AUTO_REQUEST_ENABLED.md)
- [PERF_GC_REQUEST_COOLDOWN_MS.md](PERF_GC_REQUEST_COOLDOWN_MS.md)
- [PERF_GC_REQUEST_MAX_PER_WINDOW.md](PERF_GC_REQUEST_MAX_PER_WINDOW.md)
- [PERF_GC_PAUSE_WARNING_MS.md](PERF_GC_PAUSE_WARNING_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
