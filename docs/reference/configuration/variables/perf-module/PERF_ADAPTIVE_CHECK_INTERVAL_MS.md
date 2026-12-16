# PERF_ADAPTIVE_CHECK_INTERVAL_MS

## Name

`PERF_ADAPTIVE_CHECK_INTERVAL_MS`

## Type

**Long** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. Must be greater than `0` when `PERF_ADAPTIVE_ENABLED=true`.

## Default

`10000`

## Purpose

Adaptive evaluation cadence in milliseconds. Must be greater than `0` when `PERF_ADAPTIVE_ENABLED=true`.

## Example

```bash
export PERF_ADAPTIVE_CHECK_INTERVAL_MS=10000
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_ADAPTIVE_CHECK_INTERVAL_MS`

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md)
- [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md)
- [PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md)
- [PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](PERF_ADAPTIVE_HEAP_LOW_PERCENT.md)
- [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md)
- [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md)
- [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
