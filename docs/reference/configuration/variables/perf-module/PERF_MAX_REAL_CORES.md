# PERF_MAX_REAL_CORES

## Name

`PERF_MAX_REAL_CORES`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Hard ceiling on the number of real CPU cores the application may use. `0` means all available cores. The value is advisory to the execution engine's worker allocation; the composed clamp (execution ceiling, perf ceiling, workload request) is enforced by the execution profile resolver.

## Example

```bash
export PERF_MAX_REAL_CORES=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_MAX_REAL_CORES`

## Related variables

- [PERF_MAX_REAL_CORES.md](PERF_MAX_REAL_CORES.md)
- [PERF_RESERVED_CORES.md](PERF_RESERVED_CORES.md)
- [PERF_MAX_WORKER_THREADS.md](PERF_MAX_WORKER_THREADS.md)
- [PERF_DEFAULT_WORKER_PRIORITY.md](PERF_DEFAULT_WORKER_PRIORITY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
