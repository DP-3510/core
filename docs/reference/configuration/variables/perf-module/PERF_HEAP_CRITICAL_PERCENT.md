# PERF_HEAP_CRITICAL_PERCENT

## Name

`PERF_HEAP_CRITICAL_PERCENT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`90`

## Purpose

Heap-used percentage that produces the CRITICAL memory-pressure state and triggers adaptive-policy evaluation. Must be greater than `PERF_HEAP_WARNING_PERCENT`.

## Example

```bash
export PERF_HEAP_CRITICAL_PERCENT=90
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_HEAP_CRITICAL_PERCENT`

## Related variables

- [PERF_HEAP_WARNING_PERCENT.md](PERF_HEAP_WARNING_PERCENT.md)
- [PERF_HEAP_CRITICAL_PERCENT.md](PERF_HEAP_CRITICAL_PERCENT.md)
- [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md)
- [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
