# Performance monitor variables (`PERFORMANCE_MODULE_*`)

One file per environment variable consumed by `PerformanceModuleBuilder` — periodic file-log persistence of the live performance stats line. Entries are written only while the performance monitor is active and file logging is enabled.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../core/performance/](../../../../core/performance/README.md) and the per-class page [../../../core/performance/PerformanceMonitorModule.md](../../../../core/performance/PerformanceMonitorModule.md). The `PERF_*` tuning surface is the sibling group [../perf-module/](../perf-module/README.md).

Controls periodic file-log persistence of the live performance stats line. Entries are
written only while the performance monitor is active and file logging is enabled; as
`LogStatus.INFO` file entries they also follow the `FILE_LOGGING_INFO_OUT_PUT` toggle.

| Variable | Default | File |
|----------|---------|------|
| `PERFORMANCE_MODULE_IS_CUSTOM` | `true` | [PERFORMANCE_MODULE_IS_CUSTOM.md](PERFORMANCE_MODULE_IS_CUSTOM.md) |
| `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | `true` | [PERFORMANCE_MODULE_STATS_LOG_ENABLED.md](PERFORMANCE_MODULE_STATS_LOG_ENABLED.md) |
| `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | `60000` | [PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md](PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md) |

`PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` must be greater than `0` when `PERFORMANCE_MODULE_STATS_LOG_ENABLED=true`;
a `0` or negative interval fails the configuration build only while logging is enabled.

See [core/performance/PerformanceMonitorModule.md](../../../../core/performance/PerformanceMonitorModule.md) for the
monitor lifecycle and the emitted stats-line format.

**Loaded in:** Phase 1 (always)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
