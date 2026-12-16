# PERF_TEMP_RESOURCE_SWEEP_ENABLED

## Name

`PERF_TEMP_RESOURCE_SWEEP_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`true`

## Purpose

Allows the temp-resource registry sweep during cleanup. Consumers register releasable temp resources (buffers, temp files, decoded frames) that the sweep releases.

## Example

```bash
export PERF_TEMP_RESOURCE_SWEEP_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_TEMP_RESOURCE_SWEEP_ENABLED`

## Related variables

- [PERF_CLEANUP_AFTER_BATCH.md](PERF_CLEANUP_AFTER_BATCH.md)
- [PERF_CLEANUP_AFTER_TASK.md](PERF_CLEANUP_AFTER_TASK.md)
- [PERF_CLEANUP_AFTER_CYCLE.md](PERF_CLEANUP_AFTER_CYCLE.md)
- [PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md](PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md)
- [PERF_EXPLICIT_GC_ENABLED.md](PERF_EXPLICIT_GC_ENABLED.md)
- [PERF_TEMP_RESOURCE_SWEEP_ENABLED.md](PERF_TEMP_RESOURCE_SWEEP_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
