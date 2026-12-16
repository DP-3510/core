# PERF_GC_NOTIFICATION_ENABLED

## Name

`PERF_GC_NOTIFICATION_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`true`

## Purpose

Registers `GarbageCollectionNotificationInfo` listeners on GC notification emitters (JVM-wide). Requires a notification-capable collector.

## Example

```bash
export PERF_GC_NOTIFICATION_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_GC_NOTIFICATION_ENABLED`

## Related variables

- [PERF_GC_MONITOR_ENABLED.md](PERF_GC_MONITOR_ENABLED.md)
- [PERF_GC_NOTIFICATION_ENABLED.md](PERF_GC_NOTIFICATION_ENABLED.md)
- [PERF_GC_AUTO_REQUEST_ENABLED.md](PERF_GC_AUTO_REQUEST_ENABLED.md)
- [PERF_GC_REQUEST_COOLDOWN_MS.md](PERF_GC_REQUEST_COOLDOWN_MS.md)
- [PERF_GC_REQUEST_MAX_PER_WINDOW.md](PERF_GC_REQUEST_MAX_PER_WINDOW.md)
- [PERF_GC_PAUSE_WARNING_MS.md](PERF_GC_PAUSE_WARNING_MS.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
