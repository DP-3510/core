# PERF_STATS_LOG_INTERVAL_MS

## Name

`PERF_STATS_LOG_INTERVAL_MS`

## Type

**Long** — milliseconds; missing or empty values fall back to the default.

## Category

Performance configuration

## Required when

Optional in Phase 1. Must be greater than `0` when `PERF_STATS_LOG_ENABLED=true`; a `0`
or negative value fails the configuration build only while logging is enabled and is
accepted when `PERF_STATS_LOG_ENABLED=false`.

## Default

`60000`

## Purpose

Sets the minimum interval, in milliseconds, between periodic file-log stats entries
written by `PerformanceMonitor`. The monitor's refresh daemon ticks every second, but a
stats line is persisted to the file log at most once per this interval: the first entry
is written on activation and each later tick is skipped until
`PERF_STATS_LOG_INTERVAL_MS` has elapsed since the previous entry.

When the `PERFORMANCE_CONFIGURATIONS` module is absent, the monitor falls back to this
variable's default.

## Example

```bash
export PERF_STATS_LOG_INTERVAL_MS=300000
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceConfigurationsBuilder` | `processing()` / `tryToBuild()` / `validateInputArgs()` — reads through `Environment.parseLong()` and enforces `> 0` when enabled |
| `PerformanceMonitor` | `writeStatsFileEntry()` — gates the per-interval file write |

## Stored in

`PerformanceConfigurations.PERF_STATS_LOG_INTERVAL_MS`

## Related variables

- [PERF_STATS_LOG_ENABLED.md](PERF_STATS_LOG_ENABLED.md)
