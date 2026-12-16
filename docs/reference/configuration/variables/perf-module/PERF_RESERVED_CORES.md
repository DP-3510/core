# PERF_RESERVED_CORES

## Name

`PERF_RESERVED_CORES`

## Type

**Int** — missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Number of CPU cores reserved for the OS and other applications. When both this and `PERF_MAX_REAL_CORES` are greater than `0`, the effective ceiling is `min(PERF_MAX_REAL_CORES, AVAILABLE - PERF_RESERVED_CORES)`.

## Example

```bash
export PERF_RESERVED_CORES=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parse*()` |

## Stored in

`PerformanceTuningModule.PERF_RESERVED_CORES`

## Related variables

- [PERF_MAX_REAL_CORES.md](PERF_MAX_REAL_CORES.md)
- [PERF_RESERVED_CORES.md](PERF_RESERVED_CORES.md)
- [PERF_MAX_WORKER_THREADS.md](PERF_MAX_WORKER_THREADS.md)
- [PERF_DEFAULT_WORKER_PRIORITY.md](PERF_DEFAULT_WORKER_PRIORITY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
