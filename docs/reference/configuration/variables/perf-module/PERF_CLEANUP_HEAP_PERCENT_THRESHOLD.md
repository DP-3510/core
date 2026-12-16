# PERF_CLEANUP_HEAP_PERCENT_THRESHOLD

## Name

`PERF_CLEANUP_HEAP_PERCENT_THRESHOLD`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`80`

## Purpose

Cleanup actions only fire when heap usage is at or above this percentage. The PRESSURE cleanup point bypasses this threshold because pressure already breached the warning/critical bounds.

## Example

```bash
export PERF_CLEANUP_HEAP_PERCENT_THRESHOLD=80
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_CLEANUP_HEAP_PERCENT_THRESHOLD`

## Related variables

- [PERF_CLEANUP_AFTER_BATCH.md](PERF_CLEANUP_AFTER_BATCH.md)
- [PERF_CLEANUP_AFTER_TASK.md](PERF_CLEANUP_AFTER_TASK.md)
- [PERF_CLEANUP_AFTER_CYCLE.md](PERF_CLEANUP_AFTER_CYCLE.md)
- [PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md](PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md)
- [PERF_EXPLICIT_GC_ENABLED.md](PERF_EXPLICIT_GC_ENABLED.md)
- [PERF_TEMP_RESOURCE_SWEEP_ENABLED.md](PERF_TEMP_RESOURCE_SWEEP_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
