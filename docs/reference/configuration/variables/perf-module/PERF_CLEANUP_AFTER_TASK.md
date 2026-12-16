# PERF_CLEANUP_AFTER_TASK

## Name

`PERF_CLEANUP_AFTER_TASK`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`false`

## Purpose

Allows post-task cleanup evaluation at task completion points.

## Example

```bash
export PERF_CLEANUP_AFTER_TASK=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_CLEANUP_AFTER_TASK`

## Related variables

- [PERF_CLEANUP_AFTER_BATCH.md](PERF_CLEANUP_AFTER_BATCH.md)
- [PERF_CLEANUP_AFTER_TASK.md](PERF_CLEANUP_AFTER_TASK.md)
- [PERF_CLEANUP_AFTER_CYCLE.md](PERF_CLEANUP_AFTER_CYCLE.md)
- [PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md](PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md)
- [PERF_EXPLICIT_GC_ENABLED.md](PERF_EXPLICIT_GC_ENABLED.md)
- [PERF_TEMP_RESOURCE_SWEEP_ENABLED.md](PERF_TEMP_RESOURCE_SWEEP_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
