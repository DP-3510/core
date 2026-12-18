# PERF_DIRECT_MEMORY_WARNING_BYTES

## Name

`PERF_DIRECT_MEMORY_WARNING_BYTES`

## Type

**Long** — bytes; accepts a plain integer (bytes) or a decimal value with a
`KB`/`MB`/`GB` suffix (powers of 1000, case-insensitive, decimals allowed —
e.g. `64MB`, `1.5GB`). Missing or empty values fall back to the default.

## Category

Performance tuning configuration (`PerformanceTuningModule`, env prefix `PERF_`).

## Required when

Optional.

## Default

`0`

## Purpose

Direct-buffer (`BufferPoolMXBean`) used-bytes warning threshold. `0` disables the check.

## Example

```bash
export PERF_DIRECT_MEMORY_WARNING_BYTES=0
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceTuningModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBytes()` |

## Stored in

`PerformanceTuningModule.PERF_DIRECT_MEMORY_WARNING_BYTES`

## Related variables

- [PERF_HEAP_WARNING_PERCENT.md](PERF_HEAP_WARNING_PERCENT.md)
- [PERF_HEAP_CRITICAL_PERCENT.md](PERF_HEAP_CRITICAL_PERCENT.md)
- [PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md)
- [PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
