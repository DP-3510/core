# PERF_ADAPTIVE_ENABLED

## Name

`PERF_ADAPTIVE_ENABLED`

## Type

**Boolean** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional. When `true`, `PERF_ADAPTIVE_CHECK_INTERVAL_MS` and `PERF_ADAPTIVE_COOLDOWN_MS` must be greater than `0`.

## Default

`false`

## Purpose

Master switch for the adaptive policy engine that emits bounded runtime adjustment directives (batch size, concurrency, worker priority, memory threshold, scheduling delay).

## Example

```bash
export PERF_ADAPTIVE_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_ADAPTIVE_ENABLED`

## Related variables

- [PERF_ADAPTIVE_ENABLED.md](PERF_ADAPTIVE_ENABLED.md)
- [PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](PERF_ADAPTIVE_CHECK_INTERVAL_MS.md)
- [PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md)
- [PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](PERF_ADAPTIVE_HEAP_LOW_PERCENT.md)
- [PERF_ADAPTIVE_MAX_STEP_PERCENT.md](PERF_ADAPTIVE_MAX_STEP_PERCENT.md)
- [PERF_ADAPTIVE_COOLDOWN_MS.md](PERF_ADAPTIVE_COOLDOWN_MS.md)
- [PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](PERF_ADAPTIVE_STABILIZATION_SAMPLES.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
