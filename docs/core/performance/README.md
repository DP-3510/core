# Performance module (perf-module)

`io.github.dp3510.core.modules.perf` — core's performance-tuning surface. Where the
`tools/performance` PerformanceMonitorModule only *displays* live VM stats, the perf-module
actively manages runtime performance: it captures heap/non-heap metrics through MXBeans,
tracks a memory-pressure state machine, monitors and policy-gates GC requests, drives an
adaptive policy engine that retunes workload concurrency, and persists workload metrics
for headless inspection.

All app-level configuration is optional and environment-driven: 35 `PERF_*` variables
under `PerformanceTuningModule`, all documented one-per-file under
[reference/configuration/variables/perf-module/](../../reference/configuration/variables/perf-module/). Per-workload runtime overrides
travel on `WorkloadPerformanceProfile` attached to the workload definition — see
[workload-profiles.md](workload-profiles.md).

> Do not confuse the two surfaces: **perf-module** (`modules/perf`, policies +
> configuration) vs **PerformanceMonitorModule** (`tools/performance`, live VM stats row +
> `$ prf-stats` display + `PERFORMANCE_MODULE_*` stats-log vars). They are disjoint;
> the monitor has its own contract page at
> [PerformanceMonitorModule.md](PerformanceMonitorModule.md).

## Pages

| Page | Covers |
|------|--------|
| [perf-module.md](perf-module.md) | Architecture: module layout, `Lx*Int` contract surface, the composed clamp (`min(execution, perf, request)`), coordinator start/stop order, headless-vs-display split, and the three perf-related module names |
| [configuration.md](configuration.md) | Every `PERF_*` env var in grouped tables — type, default, range rule — plus builder validation gates and per-var links |
| [memory-management.md](memory-management.md) | MXBean memory capture (heap, non-heap, buffer pools, allocation rate), the `NORMAL`/`WARNING`/`CRITICAL` pressure machine with hysteresis, allocation scopes, temp-resource registry, and the cleanup-point request gate order |
| [gc-control.md](gc-control.md) | GC monitoring and notification ring, `GcStatsSnapshot` fields, the five-gate `evaluateGcRequest` policy (cooldown window, request cap, heap-percent, allocation-spike trigger), explicit-GC detection, and the unconditional `$ gc` override |
| [adaptive-policy.md](adaptive-policy.md) | The adaptive policy engine: hysteresis band, stabilization samples, per-target cooldowns, expiry, oscillation freeze — and the honest scope (shipped targets are `CONCURRENCY` and `BATCH_SIZE` only) |
| [metrics-and-persistence.md](metrics-and-persistence.md) | `PerfSample` fields, the headless metrics collector, `WorkloadMetricSeries` counters/timers/gauges, canonical facade metric keys, quiet-path recording, file/session persistence line formats, `$ prf-stats` sections, and `NullPerfMetrics` degradation |
| [workload-profiles.md](workload-profiles.md) | `WorkloadPerformanceProfile` fields, the `task > workload > defaults > ceilings` resolution order, `applyComposedClamp` normalization, and how profiles reach metric labels through `LxPerfMetricsInt` |
| [examples/](examples/) | Copy-paste examples: [examples/environment.md](examples/environment.md) (env-var block) and [examples/workload-profile.md](examples/workload-profile.md) (per-workload runtime profile registration) |

Quick path: [guides/performance-tuning.md](../../guides/performance-tuning.md).

## Where the details live

- **Per-variable reference** — the consolidated evergreen index covering every
  core env var (including all 35 `PERF_*` and the two `PERFORMANCE_MODULE_*`
  monitor stats-log vars) is
  [reference/configuration/README.md](../../reference/configuration/README.md);
  the per-variable contract pages live under
  [reference/configuration/variables/perf-module/](../../reference/configuration/variables/perf-module/)
  (group index: [reference/configuration/variables/perf-module/README.md](../../reference/configuration/variables/perf-module/README.md)).
- **Component reference** — the per-class page
  [PerformanceMonitorModule.md](PerformanceMonitorModule.md) covers the live
  monitor and stats-line rendering; `PerformanceTuningModule` itself is a
  configuration POJO documented through the `PERF_*` variable pages and
  [configuration.md](configuration.md).
- **Interactive control** — `$ gc` (unconditional GC request) and `$ prf-stats`
  (performance stats display) are registered in `CommandSetterModule`; see
  [terminal/README.md](../terminal/README.md).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
