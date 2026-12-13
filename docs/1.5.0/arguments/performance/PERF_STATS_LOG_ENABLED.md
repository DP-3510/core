# PERF_STATS_LOG_ENABLED

## Name

`PERF_STATS_LOG_ENABLED`

## Type

**Boolean** — `true` or `false`; missing or empty values fall back to the default.

## Category

Performance configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables the periodic file-log stats entries written by `PerformanceMonitor`.
While the monitor is active, the plain-text metrics line is written through `LogOutput`
to the file sink only — once on activation and then at most every
`PERF_STATS_LOG_INTERVAL_MS` milliseconds. The entry never appears on the console.

The entry is emitted as a `LogStatus.INFO` file line, so it additionally requires file
logging to be enabled and `FILE_LOGGING_INFO_OUT_PUT=true` to reach a log file.

When the `PERFORMANCE_CONFIGURATIONS` module is absent, the monitor falls back to this
variable's default.

## Example

```bash
export PERF_STATS_LOG_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `PerformanceConfigurationsBuilder` | `processing()` / `tryToBuild()` — reads through `Environment.parseBoolean()` |
| `PerformanceMonitor` | `writeStatsFileEntry()` — skips the file entry when disabled |

## Stored in

`PerformanceConfigurations.PERF_STATS_LOG_ENABLED`

## Related variables

- [PERF_STATS_LOG_INTERVAL_MS.md](PERF_STATS_LOG_INTERVAL_MS.md)
- [../file-logging/FILE_LOGGING_ENABLED.md](../file-logging/FILE_LOGGING_ENABLED.md)
- [../file-logging/FILE_LOGGING_INFO_OUT_PUT.md](../file-logging/FILE_LOGGING_INFO_OUT_PUT.md)
