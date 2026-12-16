# PERF_ADAPTIVE_STABILIZATION_SAMPLES

## Name

`PERF_ADAPTIVE_STABILIZATION_SAMPLES`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`3`

## Purpose

Number of consecutive same-direction samples required before the adaptive engine acts.

## Example

```bash
export PERF_ADAPTIVE_STABILIZATION_SAMPLES=3
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_ADAPTIVE_STABILIZATION_SAMPLES`

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md)
- [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md)
- [PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md)
- [PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](PERF_ADAPTIVE_HEAP_LOW_PERCENT.md)
- [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md)
- [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md)
- [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
