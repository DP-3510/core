# PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC

## Name

`PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Allocation-rate ceiling in bytes per second for pressure detection. `0` disables the check.

## Example

```bash
export PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC`

## Related variables

- [PERF_HEAP_WARNING_PERCENT.md](PERF_HEAP_WARNING_PERCENT.md)
- [PERF_HEAP_CRITICAL_PERCENT.md](PERF_HEAP_CRITICAL_PERCENT.md)
- [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md)
- [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
