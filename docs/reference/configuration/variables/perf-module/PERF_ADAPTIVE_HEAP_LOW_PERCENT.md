# PERF_ADAPTIVE_HEAP_LOW_PERCENT

## Name

`PERF_ADAPTIVE_HEAP_LOW_PERCENT`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`60`

## Purpose

Heap-used percentage below which adjustments may relax — the lower bound of the hysteresis band. Must be less than `PERF_ADAPTIVE_HEAP_HIGH_PERCENT`.

## Example

```bash
export PERF_ADAPTIVE_HEAP_LOW_PERCENT=60
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_ADAPTIVE_HEAP_LOW_PERCENT`

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md)
- [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md)
- [PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md)
- [PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](PERF_ADAPTIVE_HEAP_LOW_PERCENT.md)
- [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md)
- [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md)
- [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
