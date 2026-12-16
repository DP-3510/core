# PERF_HEAP_WARNING_PERCENT

## Name

`PERF_HEAP_WARNING_PERCENT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`75`

## Purpose

Heap-used percentage that produces the WARNING memory-pressure state. Must be less than `PERF_HEAP_CRITICAL_PERCENT`; the builder fails when the ordering is violated.

## Example

```bash
export PERF_HEAP_WARNING_PERCENT=75
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_HEAP_WARNING_PERCENT`

## Related variables

- [PERF_HEAP_WARNING_PERCENT.md](PERF_HEAP_WARNING_PERCENT.md)
- [PERF_HEAP_CRITICAL_PERCENT.md](PERF_HEAP_CRITICAL_PERCENT.md)
- [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md)
- [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
