# PERF_MAX_WORKER_THREADS

## Name

`PERF_MAX_WORKER_THREADS`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Global ceiling on performance-managed worker threads. `0` means unlimited. Enforcement happens through the composed clamp at the execution resolver; the perf-module only serves the bound via `LxPerformanceConstraintsInt`.

## Example

```bash
export PERF_MAX_WORKER_THREADS=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_MAX_WORKER_THREADS`

## Related variables

- [PERF_MAX_REAL_CORES.md](PERF_MAX_REAL_CORES.md)
- [PERF_RESERVED_CORES.md](PERF_RESERVED_CORES.md)
- [PERF_MAX_WORKER_THREADS.md](PERF_MAX_WORKER_THREADS.md)
- [PERF_DEFAULT_WORKER_PRIORITY.md](PERF_DEFAULT_WORKER_PRIORITY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
