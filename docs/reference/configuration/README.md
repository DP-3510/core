# Configuration reference

**Source:** `io.github.dp3510.core.builders.variables.modules`, `io.github.dp3510.core.loaders.variables.secrets`, `io.github.dp3510.core.tools.VariablesModule`, `io.github.dp3510.core.core.ModuleManager` — var builders, secret loaders, `LxVariablesInt`
**API surface:** `LxVariablesInt`, `LxBuildableInt`, `LxConfigurableInt` (`io.github.dp3510.core.interfaces.*`); see [api/interfaces/variables.md](../../api/interfaces/variables.md) and [api/interfaces/modules.md](../../api/interfaces/modules.md)
**Audience:** operators, integrators, contributors

## Purpose

This page is the consolidated index of **every variable core reads** —
**212 variables**, each parsed from the runtime `LxVariablesInt` (three exceptions re-read at call time rather than only at build time: `MAIN_MODULE_FAILSAFE_MODE` — bootstrap-failure and shutdown time — `MAIN_MODULE_NEVER_TERMINATE_MODE` — shutdown time — and `TERMINAL_MAX_CONCURRENT_COMMANDS` — live per dispatch; see their pages)
(see [core/variables-and-module-builders.md](../../core/variables-and-module-builders.md)
for the builder pattern). Every default below was copied from
`builders/variables/modules/*Builder.java`, `loaders/variables/secrets/*LoaderModule.java`,
and the `modules/*Module.java` POJOs — not guessed.

Each variable also has a dedicated per-variable page under
[variables/](variables/) (migrated from the frozen `docs/2.0.0/arguments/`
snapshot; group indexes live in each `variables/<group>/README.md`). The
**Details** column links there.

## How configuration is loaded

1. `VariablesModule.system()` snapshots `System.getenv()` into an immutable
   `LxVariablesInt` at bootstrap (overridable via
   `CoreBootstrapModule.Builder.variables(...)` / `.property(key, value)`).
2. `ModuleBuilderControllerModule` builds config POJOs in two phases:
   - **Phase 1 (always):** `debugging-module`, `file-logging-module`,
     `main-module`, `performance-module`, `performance-tuning-module`,
     `execution-module`, `root-protection-module`, `security-module`,
     `progress-module`, `terminal-configurations-module`,
     `runtime-resilience-configurations-module`,
     `variables-configurations-module`.
   - **Phase 2 (only when `MAIN_MODULE_CORE_AUTO_START=true`):** `vault-module`,
     `network-module`, `clients-module`.
3. Secret variables are **not** parsed by builders — they are read as `char[]`
   by the var secret loaders during `DataLoadControllerModule` execution and
   stored in `LxSecretStoreInt` (`SecretManagerModule`). They have no defaults.
4. A single unparsable or invalid value fails the whole module build (`null`
   POJO → `ProcessingResult.error`), which fails the bootstrap phase that
   requested it — unless `CORE_DEFAULT_PRESET_FALLBACK=true` recovers the module
   with its factory-default preset via `LxBuildableInt.buildDefaultPreset()`
   (the original `ERROR` is preserved and a `WARNING` is logged). Missing values
   always fall back to the documented defaults —
   **every variable is optional unless its group notes a conditional
   requirement**.

Runtime editing: `$ var` / `$ var-get` inspect, `$ var-set` edits the
runtime register (RAM only — never a file or the OS environment),
`$ var-sync` persists runtime-edited keys back to the file layers
(spec-claimed keys → the owning spec's overlay; unclaimed →
`configs/runtime.conf`), and `$ rb-modules` rebuilds the L0 modules so
edits take effect. See
[variables/README.md](variables/README.md) for the full
runtime-editing contract.

## Main module — `MainModuleBuilder` (Phase 1)

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `MAIN_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `MAIN_MODULE_*` variable consumed by `MainModuleBuilder` and builds `MainModule` with pure defaults. | [page](variables/main/MAIN_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_CORE_AUTO_START` | boolean | `true` | Runs Phase-2 bootstrap (additional modules, HTTP clients, secret loading) by default; `false` is the explicit opt-out keeping core booted with basic modules only. | [page](variables/main/MAIN_MODULE_CORE_AUTO_START.md) |
| `MAIN_MODULE_IS_APP_ACTIVE` | boolean | `false` | Initial business-activity flag gating consumer domain loops; toggled at runtime by `$ start` / `$ stop`. | [page](variables/main/MAIN_MODULE_IS_APP_ACTIVE.md) |
| `MAIN_MODULE_APP_NAME` | string | `"not-set"` | Application identity in logs, status commands, and the `Request-Maker-Id` header; derives the file-log session directory slug. Immutable after bootstrap. | [page](variables/main/MAIN_MODULE_APP_NAME.md) |
| `MAIN_MODULE_FAILSAFE_MODE` | boolean | `false` | On core bootstrap failure, engages the non-daemon terminal keep-alive and keeps a workable operator terminal while the lifecycle stays `FAILED`; also suppresses `status != 0` shutdowns while the bootstrap window is open. Re-read from the variables at failure and shutdown-call time. | [page](variables/main/MAIN_MODULE_FAILSAFE_MODE.md) |
| `MAIN_MODULE_NEVER_TERMINATE_MODE` | boolean | `false` | Suppresses every `ShutdownControllerModule.shutdown(status != 0)` for the app lifetime — no teardown, no `System.exit`; `status == 0` termination is never suppressed. Read from the variables at shutdown-call time. | [page](variables/main/MAIN_MODULE_NEVER_TERMINATE_MODE.md) |

## Module build configuration — `ModuleBuilderControllerModule` (Phase 1 and Phase 2)

Cross-module build controls parsed once per `buildBasicModules` /
`buildAdditionalModules` group call — not tied to a single `*ModuleBuilder`.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `CORE_DEFAULT_PRESET_FALLBACK` | boolean | `false` | On a failed module build in the core groups, falls back to the builder's `LxBuildableInt.buildDefaultPreset()` factory default (WARNING-logged, original ERROR kept); no module exclusions — a `MAIN_MODULE` fallback yields `CORE_AUTO_START=true` full bootstrap on factory defaults. | [page](variables/modules/CORE_DEFAULT_PRESET_FALLBACK.md) |
| `MODULE_BUILDING_IS_CUSTOM` | boolean | `true` | Module-level switch for `ModuleBuildingModule` (the module carrying the preset-fallback flag): `false` rebuilds it against an empty variables — pure defaults, i.e. `CORE_DEFAULT_PRESET_FALLBACK=false`. | [page](variables/modules/MODULE_BUILDING_IS_CUSTOM.md) |

## Debugging module — `DebuggingModuleBuilder` (Phase 1)

Controls which `ProcessingResult` statuses print to the console. Every status
has its own toggle.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `DEBUGGING_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `DEBUGGING_MODULE_*` variable and builds `DebuggingModule` with pure defaults. | [page](variables/debugging/DEBUGGING_MODULE_IS_CUSTOM.md) |
| `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` | long | `0` | Hours subtracted from every log timestamp before formatting (timezone shift). | [page](variables/debugging/DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md) |
| `DEBUGGING_MODULE_CORE_OUT_PUT` | boolean | `true` | Prints `LogStatus.CORE` results to console. | [page](variables/debugging/DEBUGGING_MODULE_CORE_OUT_PUT.md) |
| `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | boolean | `true` | Console gate for `LogEventCategory.CORE` events: a console line requires this toggle AND the per-status `*_OUT_PUT` toggle for the event's `LogStatus`; the dedicated file channel is gated only by `FILE_LOGGING_CORE_EVENT_OUT_PUT`. | [page](variables/debugging/DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md) |
| `DEBUGGING_MODULE_INFO_OUT_PUT` | boolean | `false` | Prints `LogStatus.INFO` results to console. | [page](variables/debugging/DEBUGGING_MODULE_INFO_OUT_PUT.md) |
| `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | boolean | `true` | Prints `LogStatus.MESSAGE` results to console. | [page](variables/debugging/DEBUGGING_MODULE_MESSAGE_OUT_PUT.md) |
| `DEBUGGING_MODULE_SECURITY_OUT_PUT` | boolean | `true` | Prints `LogStatus.SECURITY` results to console. | [page](variables/debugging/DEBUGGING_MODULE_SECURITY_OUT_PUT.md) |
| `DEBUGGING_MODULE_WARNING_OUT_PUT` | boolean | `true` | Prints `LogStatus.WARNING` results to console. | [page](variables/debugging/DEBUGGING_MODULE_WARNING_OUT_PUT.md) |
| `DEBUGGING_MODULE_ERROR_OUT_PUT` | boolean | `true` | Prints `LogStatus.ERROR` results to console. | [page](variables/debugging/DEBUGGING_MODULE_ERROR_OUT_PUT.md) |
| `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | boolean | `true` | Prints `LogStatus.EXCEPTION` results to console. | [page](variables/debugging/DEBUGGING_MODULE_EXCEPTION_OUT_PUT.md) |

## File logging — `FileLoggingModuleBuilder` (Phase 1)

Disabled by default. When `FILE_LOGGING_ENABLED=true`,
`FILE_LOGGING_BASE_DIRECTORY` becomes **required** (core never picks an
implicit path). `FILE_LOGGING_MODE` must be `ALL_IN_ONE`, `PER_TYPE`, or
`MIXED` (case-insensitive); file names must not contain path separators and
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` must differ from
`FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `FILE_LOGGING_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `FILE_LOGGING_*` variable and builds `FileLoggingModule` with pure defaults (file logging stays disabled). | [page](variables/file-logging/FILE_LOGGING_IS_CUSTOM.md) |
| `FILE_LOGGING_ENABLED` | boolean | `false` | Master switch for persistent file logging; creates the app-session and `current-run` date-session folders at bootstrap. | [page](variables/file-logging/FILE_LOGGING_ENABLED.md) |
| `FILE_LOGGING_BASE_DIRECTORY` | string | `"not-set"` | Base directory for run folders (`<base>/<app-session>/current-run/<date-session>`). Required when enabled. | [page](variables/file-logging/FILE_LOGGING_BASE_DIRECTORY.md) |
| `FILE_LOGGING_MODE` | string | `ALL_IN_ONE` | Distributes entries across log files: `ALL_IN_ONE`, `PER_TYPE`, or `MIXED`. | [page](variables/file-logging/FILE_LOGGING_MODE.md) |
| `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` | string | `core.log` | File name of the combined log file inside the run folder. | [page](variables/file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md) |
| `FILE_LOGGING_CORE_OUT_PUT` | boolean | `true` | Writes `CORE` entries to run log files (independent of the console toggle). | [page](variables/file-logging/FILE_LOGGING_CORE_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_OUT_PUT` | boolean | `true` | Writes `LogEventCategory.CORE` events to the dedicated audit file (independent of every per-status file toggle). | [page](variables/file-logging/FILE_LOGGING_CORE_EVENT_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_FILE_NAME` | string | `core-events.log` | File name of the dedicated CORE-category audit channel in every `FILE_LOGGING_MODE`; must be a valid file name and differ from the all-in-one and terminal-session names. | [page](variables/file-logging/FILE_LOGGING_CORE_EVENT_FILE_NAME.md) |
| `FILE_LOGGING_INFO_OUT_PUT` | boolean | `false` | Writes `INFO` entries to run log files (independent of the console toggle). | [page](variables/file-logging/FILE_LOGGING_INFO_OUT_PUT.md) |
| `FILE_LOGGING_MESSAGE_OUT_PUT` | boolean | `true` | Writes `MESSAGE` entries to run log files. | [page](variables/file-logging/FILE_LOGGING_MESSAGE_OUT_PUT.md) |
| `FILE_LOGGING_SECURITY_OUT_PUT` | boolean | `true` | Writes `SECURITY` entries to run log files. | [page](variables/file-logging/FILE_LOGGING_SECURITY_OUT_PUT.md) |
| `FILE_LOGGING_WARNING_OUT_PUT` | boolean | `true` | Writes `WARNING` entries to run log files. | [page](variables/file-logging/FILE_LOGGING_WARNING_OUT_PUT.md) |
| `FILE_LOGGING_ERROR_OUT_PUT` | boolean | `true` | Writes `ERROR` entries to run log files. | [page](variables/file-logging/FILE_LOGGING_ERROR_OUT_PUT.md) |
| `FILE_LOGGING_EXCEPTION_OUT_PUT` | boolean | `true` | Writes `EXCEPTION` entries to run log files. | [page](variables/file-logging/FILE_LOGGING_EXCEPTION_OUT_PUT.md) |
| `FILE_LOGGING_TERMINAL_CAPTURE` | boolean | `true` | Mirrors the sanitized terminal session into a dedicated file when file logging is enabled. | [page](variables/file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md) |
| `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` | string | `terminal-session.log` | File name of the terminal session mirror; must differ from `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`. | [page](variables/file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md) |
| `FILE_LOGGING_TASK_LOGS_ENABLED` | boolean | `true` | Master switch for per-task log files under the tasks directory (requires file logging enabled). | [page](variables/file-logging/FILE_LOGGING_TASK_LOGS_ENABLED.md) |
| `FILE_LOGGING_TASKS_DIRECTORY_NAME` | string | `tasks` | Directory name inside each date-session folder holding per-task log files. | [page](variables/file-logging/FILE_LOGGING_TASKS_DIRECTORY_NAME.md) |
| `FILE_LOGGING_RETENTION_ENABLED` | boolean | `false` | Master switch for automatic pruning of old app-session directories; `false` deletes nothing (default). | [page](variables/file-logging/FILE_LOGGING_RETENTION_ENABLED.md) |
| `FILE_LOGGING_RETENTION_KEEP_RUNS` | integer | `0` | Retention count floor: the newest N app-session directories always survive; `0` disables the count bound. | [page](variables/file-logging/FILE_LOGGING_RETENTION_KEEP_RUNS.md) |
| `FILE_LOGGING_RETENTION_KEEP_DAYS` | long | `0` | Retention age bound in days: sessions older than N days become deletion candidates; `0` disables the age bound. | [page](variables/file-logging/FILE_LOGGING_RETENTION_KEEP_DAYS.md) |
| `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS` | integer | `1000` | Hard cap on deletions per retention pass (`>= 1`); overflow is deferred to the next pass. | [page](variables/file-logging/FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md) |
| `FILE_LOGGING_RETENTION_SCAN_LIMIT` | integer | `10000` | Hard cap on level-1 entries scanned per retention pass (`>= 1`); truncation is reported honestly. | [page](variables/file-logging/FILE_LOGGING_RETENTION_SCAN_LIMIT.md) |

## Root protection — `RootProtectionModuleBuilder` (Phase 1)

Controls the `core-root` registry protection domain: the protection mode latched
once inside `RegistryBootstrapModule.completeBootstrap()` and the active
`registry-unlock` token cap. `ROOT_PROTECTION_MODE` must be `STRICT_PROTECTION`
or `DYNAMIC_ACCESS`; `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` must be `>= 1`. Both
modes require a token for every root mutation and differ only in the post-bootstrap
token-issuance window — see
[core/universal-registry.md](../../core/universal-registry.md). Directory-level
index: [variables/root-protection/README.md](variables/root-protection/README.md).

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `ROOT_PROTECTION_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores both custom `ROOT_PROTECTION_*` variables and builds `RootProtectionModule` with pure defaults (`STRICT_PROTECTION`, default token cap). | [page](variables/root-protection/ROOT_PROTECTION_IS_CUSTOM.md) |
| `ROOT_PROTECTION_MODE` | string | `STRICT_PROTECTION` | Root-protection mode latched at bootstrap close; `STRICT_PROTECTION` closes post-bootstrap token issuance, `DYNAMIC_ACCESS` keeps it open. | [page](variables/root-protection/ROOT_PROTECTION_MODE.md) |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | int | `8` | Maximum simultaneously ACTIVE `registry-unlock` tokens enforced atomically at issuance under both modes. | [page](variables/root-protection/ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md) |

## Performance monitor — `PerformanceModuleBuilder` (Phase 1)

Periodic file-log persistence of the live performance stats line; entries are
written only while the monitor is active and file logging is enabled.
`PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` must be `> 0` **when**
`PERFORMANCE_MODULE_STATS_LOG_ENABLED=true`.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERFORMANCE_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores both custom `PERFORMANCE_MODULE_*` variables and builds `PerformanceModule` with pure defaults. | [page](variables/performance/PERFORMANCE_MODULE_IS_CUSTOM.md) |
| `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | boolean | `true` | Enables periodic file-log stats entries from `PerformanceMonitorModule`. | [page](variables/performance/PERFORMANCE_MODULE_STATS_LOG_ENABLED.md) |
| `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | long | `60000` | Minimum interval between persisted stats lines. | [page](variables/performance/PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md) |

## Performance tuning — `PerformanceTuningModuleBuilder` (Phase 1)

The `PERF_`-prefixed app-level tuning surface: CPU/worker ceilings,
memory-pressure thresholds, cleanup policy, GC policy, the adaptive policy
engine, and metrics persistence. Ordering gates: `PERF_HEAP_WARNING_PERCENT` <
`PERF_HEAP_CRITICAL_PERCENT`; `PERF_ADAPTIVE_HEAP_LOW_PERCENT` <
`PERF_ADAPTIVE_HEAP_HIGH_PERCENT`; interval knobs must be `> 0` (several only
when their feature flag is `true` — see group notes in the per-var index).

### Module selection

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `PERF_*` variable and builds `PerformanceTuningModule` with pure defaults. | [page](variables/perf-module/PERF_MODULE_IS_CUSTOM.md) |

### CPU / worker ceilings

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_MAX_REAL_CORES` | int | `0` | Hard ceiling on usable real CPU cores; `0` = all available. Advisory input to the composed execution clamp. | [page](variables/perf-module/PERF_MAX_REAL_CORES.md) |
| `PERF_RESERVED_CORES` | int | `0` | Cores reserved for OS/other apps; with `PERF_MAX_REAL_CORES > 0` the ceiling is `min(MAX_REAL_CORES, AVAILABLE - RESERVED_CORES)`. | [page](variables/perf-module/PERF_RESERVED_CORES.md) |
| `PERF_MAX_WORKER_THREADS` | int | `0` | Global ceiling on performance-managed worker threads; `0` = unlimited. | [page](variables/perf-module/PERF_MAX_WORKER_THREADS.md) |
| `PERF_DEFAULT_WORKER_PRIORITY` | int | `0` | Base scheduling-priority hint for perf-managed workers; `0` = inherit JVM default (advisory only). | [page](variables/perf-module/PERF_DEFAULT_WORKER_PRIORITY.md) |

### Memory thresholds & pressure

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_HEAP_WARNING_PERCENT` | int | `75` | Heap-used % producing the WARNING memory-pressure state; must be < `PERF_HEAP_CRITICAL_PERCENT`. | [page](variables/perf-module/PERF_HEAP_WARNING_PERCENT.md) |
| `PERF_HEAP_CRITICAL_PERCENT` | int | `90` | Heap-used % producing CRITICAL pressure and triggering adaptive evaluation. | [page](variables/perf-module/PERF_HEAP_CRITICAL_PERCENT.md) |
| `PERF_NON_HEAP_WARNING_BYTES` | long | `0` | Non-heap committed-bytes warning threshold; `0` disables. | [page](variables/perf-module/PERF_NON_HEAP_WARNING_BYTES.md) |
| `PERF_DIRECT_MEMORY_WARNING_BYTES` | long | `0` | Direct-buffer used-bytes warning threshold; `0` disables. | [page](variables/perf-module/PERF_DIRECT_MEMORY_WARNING_BYTES.md) |
| `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` | long | `5000` | Memory-pressure sampling cadence; must be `> 0`. | [page](variables/perf-module/PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md) |
| `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` | long | `0` | Allocation-rate ceiling (bytes/sec) for pressure detection; `0` disables. | [page](variables/perf-module/PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md) |

### Cleanup policy

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_CLEANUP_AFTER_BATCH` | boolean | `false` | Allows post-batch cleanup evaluation at batch completion points. | [page](variables/perf-module/PERF_CLEANUP_AFTER_BATCH.md) |
| `PERF_CLEANUP_AFTER_TASK` | boolean | `false` | Allows post-task cleanup evaluation at task completion points. | [page](variables/perf-module/PERF_CLEANUP_AFTER_TASK.md) |
| `PERF_CLEANUP_AFTER_CYCLE` | boolean | `false` | Allows post-cycle cleanup evaluation at cycle completion points. | [page](variables/perf-module/PERF_CLEANUP_AFTER_CYCLE.md) |
| `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` | int | `80` | Cleanup actions fire only at/above this heap-used % (PRESSURE bypasses it). | [page](variables/perf-module/PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md) |
| `PERF_EXPLICIT_GC_ENABLED` | boolean | `false` | Permits policy-driven `System.gc()` at cleanup points; still subject to `-XX:+DisableExplicitGC` detection. | [page](variables/perf-module/PERF_EXPLICIT_GC_ENABLED.md) |
| `PERF_TEMP_RESOURCE_SWEEP_ENABLED` | boolean | `true` | Allows the temp-resource registry sweep during cleanup. | [page](variables/perf-module/PERF_TEMP_RESOURCE_SWEEP_ENABLED.md) |

### GC policy

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_GC_MONITOR_ENABLED` | boolean | `true` | GC statistics collection (count, duration, frequency, pauses). | [page](variables/perf-module/PERF_GC_MONITOR_ENABLED.md) |
| `PERF_GC_NOTIFICATION_ENABLED` | boolean | `true` | Registers GC notification listeners (requires a notification-capable collector). | [page](variables/perf-module/PERF_GC_NOTIFICATION_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_ENABLED` | boolean | `false` | Permits automatic explicit-GC requests on threshold breach; separate gate from `PERF_EXPLICIT_GC_ENABLED` — both must be on. | [page](variables/perf-module/PERF_GC_AUTO_REQUEST_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_HEAP_PERCENT` | int | `85` | Heap-used % that may trigger an automatic GC request. | [page](variables/perf-module/PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md) |
| `PERF_GC_REQUEST_COOLDOWN_MS` | long | `60000` | Minimum interval between automatic GC requests; must be `> 0` when auto-request is enabled. | [page](variables/perf-module/PERF_GC_REQUEST_COOLDOWN_MS.md) |
| `PERF_GC_REQUEST_MAX_PER_WINDOW` | int | `3` | Maximum automatic GC requests per rolling window. | [page](variables/perf-module/PERF_GC_REQUEST_MAX_PER_WINDOW.md) |
| `PERF_GC_PAUSE_WARNING_MS` | long | `0` | Warns on GC pauses longer than this; `0` disables. | [page](variables/perf-module/PERF_GC_PAUSE_WARNING_MS.md) |

### Adaptive policy engine

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_ADAPTIVE_ENABLED` | boolean | `false` | Master switch for bounded runtime adjustment directives (batch size, concurrency, worker priority, memory threshold, scheduling delay). | [page](variables/perf-module/PERF_ADAPTIVE_ENABLED.md) |
| `PERF_ADAPTIVE_CHECK_INTERVAL_MS` | long | `10000` | Adaptive evaluation cadence; must be `> 0` when enabled. | [page](variables/perf-module/PERF_ADAPTIVE_CHECK_INTERVAL_MS.md) |
| `PERF_ADAPTIVE_HEAP_HIGH_PERCENT` | int | `85` | Heap-used % above which batch/concurrency is reduced; must be > LOW. | [page](variables/perf-module/PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md) |
| `PERF_ADAPTIVE_HEAP_LOW_PERCENT` | int | `60` | Heap-used % below which adjustments may relax (hysteresis lower bound). | [page](variables/perf-module/PERF_ADAPTIVE_HEAP_LOW_PERCENT.md) |
| `PERF_ADAPTIVE_MAX_STEP_PERCENT` | int | `25` | Maximum single-step adjustment magnitude, % of current value. | [page](variables/perf-module/PERF_ADAPTIVE_MAX_STEP_PERCENT.md) |
| `PERF_ADAPTIVE_COOLDOWN_MS` | long | `30000` | Minimum interval between directive emissions per target; must be `> 0` when enabled. | [page](variables/perf-module/PERF_ADAPTIVE_COOLDOWN_MS.md) |
| `PERF_ADAPTIVE_STABILIZATION_SAMPLES` | int | `3` | Consecutive same-direction samples required before the engine acts. | [page](variables/perf-module/PERF_ADAPTIVE_STABILIZATION_SAMPLES.md) |

### Monitoring / metrics persistence

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `PERF_MONITOR_INTERVAL_MS` | long | `1000` | Headless metrics-collector sampling cadence; must be `> 0`. | [page](variables/perf-module/PERF_MONITOR_INTERVAL_MS.md) |
| `PERF_METRICS_HISTORY_WINDOW` | int | `300` | Rolling samples retained per metric source for rate computation. | [page](variables/perf-module/PERF_METRICS_HISTORY_WINDOW.md) |
| `PERF_WORKLOAD_METRICS_ENABLED` | boolean | `true` | Per-workload/task metric recording in the performance metrics registry. | [page](variables/perf-module/PERF_WORKLOAD_METRICS_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` | boolean | `false` | Persists per-workload performance summaries as INFO entries (reaches a file only when file logging is enabled). | [page](variables/perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` | long | `60000` | Throttle interval for per-workload metrics file-log entries; must be `> 0` when enabled. | [page](variables/perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md) |

## Execution engine — `ExecutionModuleBuilder` (Phase 1)

Workload/task/cycle scheduling, concurrency ceilings, queue bounds,
cancellation, activity watching, drain budget, and metrics. Validation gates:
`MAX_CONCURRENCY`, `QUEUE_CAPACITY` ≥ `1` (`MAX_WORKLOADS` accepts any
integer — `<= 0` means unlimited);
`SHUTDOWN_DRAIN_MS`, `CANCELLATION_ABANDON_TIMEOUT_MS`,
`METRICS_LOG_INTERVAL_MS`, `PERMIT_WAIT_MILLIS` ≥ `0`; `ACTIVITY_WATCH_INTERVAL_MS` ≥ `50`;
`FAILURE_POLICY` ∈ `FAIL_FAST` | `CONTINUE_INDEPENDENT` | `RETRY_ONCE`
(case-insensitive). See [core/execution/](../../core/execution/) for the
execution guide.

### Safety ceilings

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `EXECUTION_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `EXECUTION_MODULE_*` variable and builds `ExecutionModule` with pure defaults. | [page](variables/execution/EXECUTION_MODULE_IS_CUSTOM.md) |
| `EXECUTION_MODULE_ENABLED` | boolean | `true` | Master switch for the execution engine; `false` keeps core booted without accepting workload runs. | [page](variables/execution/EXECUTION_MODULE_ENABLED.md) |
| `EXECUTION_MODULE_MAX_WORKLOADS` | int | `8` | Maximum simultaneously RUNNING workload runs; enforced atomically at admission (`runWorkload`/`runWorkloadSync` fail past the ceiling). `<= 0` means unlimited, on both the var and programmatic paths. | [page](variables/execution/EXECUTION_MODULE_MAX_WORKLOADS.md) |
| `EXECUTION_MODULE_MAX_CONCURRENCY` | int | `availableProcessors()` | Global ceiling on concurrently granted execution permits; one input of the composed concurrency clamp. Must be ≥ `1`. | [page](variables/execution/EXECUTION_MODULE_MAX_CONCURRENCY.md) |
| `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` | int | `4` | Per-workload fan-out ceiling on parallel task runs. | [page](variables/execution/EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md) |
| `EXECUTION_MODULE_QUEUE_CAPACITY` | int | `1024` | Bound of the worker pool's work queue; `submit` on a full queue returns an error. Must be ≥ `1`. | [page](variables/execution/EXECUTION_MODULE_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_MAX_CYCLES` | long | `-1` | Global cap on cycle-loop iterations; `>= 0` clamps every resolved `maxCycles`, `-1` = no global cap. | [page](variables/execution/EXECUTION_MODULE_MAX_CYCLES.md) |
| `EXECUTION_MODULE_FAILURE_POLICY` | string | `FAIL_FAST` | Default failure-recovery policy: `FAIL_FAST`, `CONTINUE_INDEPENDENT`, or `RETRY_ONCE` (each failed task retried exactly once). | [page](variables/execution/EXECUTION_MODULE_FAILURE_POLICY.md) |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | long | `5000` | Global drain budget for `requestGlobalShutdown`; also the clamp ceiling for per-workload `shutdownTimeoutMs`. Must be ≥ `0`. | [page](variables/execution/EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) |

### Behavior toggles

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `EXECUTION_MODULE_CANCELLATION_ENABLED` | boolean | `true` | Global kill-switch for local cancellation requests; does not disable global shutdown or `IS_APP_ACTIVE` deactivation. | [page](variables/execution/EXECUTION_MODULE_CANCELLATION_ENABLED.md) |
| `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` | long | `0` | Opt-in abandon deadline (ms) for unresponsive cancellations; `0` = disabled. `> 0` lets the `execution-abandon-watchdog` force-finalize stuck runs. Must be ≥ `0`. | [page](variables/execution/EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md) |
| `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` | long | `250` | Poll interval of the `app-activity-watchdog` thread catching `IS_APP_ACTIVE` writes that bypass the prompt path. Must be ≥ `50`. | [page](variables/execution/EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS.md) |
| `EXECUTION_MODULE_METRICS_ENABLED` | boolean | `true` | Master switch for `ExecutionMetricsRegistryModule` (`LxExecutionMetricsInt`, `$ exe-stats`). | [page](variables/execution/EXECUTION_MODULE_METRICS_ENABLED.md) |
| `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` | long | `60000` | Minimum interval between throttled metrics summary lines; `0` disables the periodic line. Must be ≥ `0`. | [page](variables/execution/EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` | boolean | `false` | Opt-in bounded permit-acquisition wait; `false` keeps the historical unbounded wait (still bounded in practice by queue capacity, pool ceiling and workload ceiling). | [page](variables/execution/EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` | long | `30000` | Upper bound (ms) on one permit-acquisition wait; meaningful only when `PERMIT_WAIT_ENABLED=true`. Must be ≥ `0`. | [page](variables/execution/EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md) |

### Abandoned-run audit bound

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `EXECUTION_MODULE_ABANDONED_RUNS_MAX` | int | `1024` | Bound of the force-finalized (`ABANDONED`) run audit registry behind `fetchAbandonedRuns()`/`$ exe-stats`; `0` disables retention, `-1` is an explicit unbounded residency opt-in, overflow evicts oldest-by-`abandonedAtNanos` (FIFO). Must be ≥ `-1`. | [page](variables/execution/EXECUTION_MODULE_ABANDONED_RUNS_MAX.md) |

### Batch distributor hand-off (build-time module fields)

Two `EXECUTION_MODULE_*` variables are `ExecutionModule` fields like every
sibling: `ExecutionModuleBuilder` parses them once at module build (an
invalid value fails the build) and `BatchDistributionStrategyModule`
resolves the latched module per run via `ModuleManager.getExecutionModule()`
— an `$ var-set` takes effect only after a `$ rb-modules` rebuild; an absent
module falls back to the documented defaults. Overflow policy:
block-with-timeout, then fail-fast `offerBatch`.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` | int | `1024` | Capacity of the bounded batch hand-off queue (`< 1` fails the build). | [page](variables/execution/EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` | long | `30000` | Max ms `offerBatch` waits on a full queue; `<= 0` blocks until space frees. | [page](variables/execution/EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md) |

## Security module — `SecurityModuleBuilder` (Phase 1)

Process-wide settings for the core token infrastructure (`SecurityModule`).
Both variables are optional; an absent `SecurityModule` (bare/test bootstrap)
reproduces the previous hardcoded defaults exactly. Consumers resolve the
latched module lazily inside `TokenManagerModule`'s lock-free issuance phase,
so the locked `TOKEN_LOCK` section never touches the module registry.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `SECURITY_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores both custom `SECURITY_*` variables and builds `SecurityModule` with pure defaults. | [page](variables/security/SECURITY_MODULE_IS_CUSTOM.md) |
| `SECURITY_TOKEN_SECRET_LENGTH_CHARS` | int | `32` | Manager-default token secret length (chars), used when a registered `LxTokenTypeInt` reports a non-positive `getSecretLengthChars()`. Must be `>= 16`. | [page](variables/security/SECURITY_TOKEN_SECRET_LENGTH_CHARS.md) |
| `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` | int | `16` | Collision-retry budget for public token id generation in `issueToken`. Must be `>= 1`. | [page](variables/security/SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md) |

## Progress module — `ProgressModuleBuilder` (Phase 1)

User-facing terminal-progress presentation tuning (`ProgressModule`):
terminal widths, column caps, blink period, and the visible-row cap. Only
layout/rendering knobs are exposed — the derived layout internals of
`TerminalProgressLineBuilderModule` stay compile-time constants. All
variables are optional; an absent `ProgressModule` reproduces the previous
hardcoded defaults exactly. Consumers (`TerminalProgressLineBuilderModule`,
`TerminalProgressModule`, `TerminalProgressDisplayControllerModule`) resolve
the latched module lazily at every use.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `TERMINAL_PROGRESS_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `TERMINAL_PROGRESS_*` variable and builds `ProgressModule` with pure defaults. | [page](variables/progress/TERMINAL_PROGRESS_IS_CUSTOM.md) |
| `TERMINAL_PROGRESS_DEFAULT_WIDTH` | int | `240` | Fallback terminal width (columns) when no live probe is available. Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_DEFAULT_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_WIDTH` | int | `13` | Minimum console width (columns) for the interactive renderer; below it the simple renderer is used. Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_MIN_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_LINE_WIDTH` | int | `71` | Smallest rendered progress line (columns); must be `>= 71` (layout floor `FIXED_COLUMNS_OVERHEAD` + `MIN_BAR_WIDTH` + `MIN_DESCRIPTION_WIDTH`). | [page](variables/progress/TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_MAX_LINE_WIDTH` | int | `360` | Widest rendered progress line (columns); must be `>= TERMINAL_PROGRESS_MIN_LINE_WIDTH`. | [page](variables/progress/TERMINAL_PROGRESS_MAX_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_NAME_MAX_LENGTH` | int | `24` | Progress-name column width cap (chars); longer names are truncated. Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_NAME_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH` | int | `48` | Progress-description cell width cap (chars). Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_BLINK_PERIOD_MS` | int | `500` | Frontier-cell blink period (ms); `1` effectively disables the visible blink. Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_BLINK_PERIOD_MS.md) |
| `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` | int | `8` | Maximum rows of the composite terminal-progress footer block with nested sessions. Must be `>= 1`. | [page](variables/progress/TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md) |

## Terminal configurations module — `TerminalConfigurationsModuleBuilder` (Phase 1)

Process-wide tuning for the interactive terminal line editor and the
command-line engine (`TerminalConfigurationsModule`): history and completion
bounds, escape-sequence grace, chain/parser caps, approval attempts, the
per-segment completion timeout, the bounded command-tracker map, the
process-wide dispatch concurrency cap, the opt-in width-watch pair gating
the `TerminalWidthWatcherModule` resize daemon, and the layer-output style
triple (`TERMINAL_OUTPUT_*`) configuring `LayerOutput`'s per-layer `===`
title styling. All
variables are optional and parsed all-or-nothing; an absent
`TerminalConfigurationsModule` reproduces the documented defaults exactly.
Consumers (`TerminalInputStreamModule`, `TerminalCompletionProviderModule`,
`TerminalCommandLineParserModule`, `TerminalApprovalControllerModule`,
`TerminalChainExecutorModule`, `TerminalCommandControllerModule`,
`TerminalConcurrencyGateModule`, `TerminalModule`, `LayerOutput`) resolve the
latched module lazily at every use — the gate additionally re-reads
`TERMINAL_MAX_CONCURRENT_COMMANDS` live per dispatch so an `$ var-set`
applies without a rebuild; `$ term-stats` prints every effective
`TERMINAL_*` value and `$ rb-modules` rebuilds the module at runtime.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `TERMINAL_HISTORY_MAX_SIZE` | int | `100` | Line-editor history cap (submitted logical lines retained for Up/Down recall). Must be `>= 1`. | [page](variables/terminal/TERMINAL_HISTORY_MAX_SIZE.md) |
| `TERMINAL_COMPLETION_MAX_ROWS` | int | `8` | Max rendered TAB-completion candidate rows (`… +N more` overflow marker beyond). Must be `>= 1`. | [page](variables/terminal/TERMINAL_COMPLETION_MAX_ROWS.md) |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | int | `64` | Provider-side bound on candidates collected per TAB press. Must be `>= 1`. | [page](variables/terminal/TERMINAL_COMPLETION_MAX_CANDIDATES.md) |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | int | `100` | Bounded grace (ms) for split escape sequences before a lone `ESC` is assumed. Must be `>= 1`. | [page](variables/terminal/TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.md) |
| `TERMINAL_MAX_CHAIN_SEGMENTS` | int | `16` | Max `&&`/`&&*` chain segments per submitted line. Must be `>= 1`. | [page](variables/terminal/TERMINAL_MAX_CHAIN_SEGMENTS.md) |
| `TERMINAL_MAX_SEGMENT_TOKENS` | int | `64` | Max raw tokens per chain segment after `\` continuation joining. Must be `>= 1`. | [page](variables/terminal/TERMINAL_MAX_SEGMENT_TOKENS.md) |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | int | `3` | Max malformed/unrecognized approval answers before the invocation is declined. Must be `>= 1`. | [page](variables/terminal/TERMINAL_APPROVAL_MAX_ATTEMPTS.md) |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | int | `300000` | Per-segment `awaitCommandCompletion` timeout (ms); a timed-out segment fails `&&` gating. Must be `>= 1`. | [page](variables/terminal/TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | int | `64` | Bound on the invocationId→command-thread tracking maps. Must be `>= 1`. | [page](variables/terminal/TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md) |
| `TERMINAL_MAX_CONCURRENT_COMMANDS` | int | `32` | Process-wide cap on in-flight command + `&&`-chain threads (`TerminalConcurrencyGateModule` permit gate, fail-fast on saturation). Tenth `TerminalConfigurationsModule` knob (`>= 1`, all-or-nothing); the gate also live-resolves the same var name per dispatch so `$ var-set` applies without rebuild — invalid values degrade to `32` + WARNING on that path only. | [page](variables/terminal/TERMINAL_MAX_CONCURRENT_COMMANDS.md) |
| `TERMINAL_WIDTH_WATCH_ENABLED` | bool | `false` | Opt-in built-in terminal resize watcher (`TerminalWidthWatcherModule` daemon probing `stty size` and calling `refreshTerminalWidth()` on change); engages only with a real console controller, read once per `TerminalModule.start()`. Eleventh `TerminalConfigurationsModule` knob. | [page](variables/terminal/TERMINAL_WIDTH_WATCH_ENABLED.md) |
| `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS` | int | `2000` | Watcher probe cadence (ms); every tick spawns an `stty size` probe so the floor is `>= 100`, stricter than the `>= 1` sibling knobs. Twelfth `TerminalConfigurationsModule` knob (`>= 100`, all-or-nothing). | [page](variables/terminal/TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS.md) |
| `TERMINAL_OUTPUT_STYLING_ENABLED` | bool | `true` | Master toggle for `LayerOutput` per-layer terminal styling of `===` section/table titles (`Output` layer overloads + `formatSectionHeader`); `false` renders plain text. Status colors are unaffected. Thirteenth `TerminalConfigurationsModule` knob. | [page](variables/terminal/TERMINAL_OUTPUT_STYLING_ENABLED.md) |
| `TERMINAL_OUTPUT_LAYER_STYLES` | string | `core=cyan` | Comma-separated `layer=style` rules styling `===` titles per resolved layer id; canonicalized lowercase, first CSV hit wins. Fourteenth `TerminalConfigurationsModule` knob. | [page](variables/terminal/TERMINAL_OUTPUT_LAYER_STYLES.md) |
| `TERMINAL_OUTPUT_UNCLAIMED_STYLE` | string | `gray` | Single style applied to `===` titles whose layer id no CSV rule, descriptor hint, `core` default or auto-palette claims. Fifteenth `TerminalConfigurationsModule` knob. | [page](variables/terminal/TERMINAL_OUTPUT_UNCLAIMED_STYLE.md) |

## Runtime resilience configuration — `RuntimeResilienceConfigurationsModuleBuilder` (Phase 1)

Shared `RUNTIME_RESILIENCE_*` knobs of `RuntimeResilienceConfigurationsModule`
(lifecycle-hardening c-01): the degraded-state heap probe consumed by
`RuntimeDegradedModeControllerModule`, the c-02 emergency memory reserve consumed by
`MemoryReserveModule`, the c-03 admission-control knobs consumed by
`DefaultAdmissionPolicyModule`, the c-04 async-logging knobs, the c-05
secret-input knob, and the c-06
secret-redaction knob. All variables are
optional and parsed all-or-nothing; an absent module reproduces the documented defaults
exactly. Consumers resolve the latched module lazily via
`ModuleManager.getRuntimeResilienceConfigurations()`; the probe re-resolves
the supplier every tick, so `$ var-set` + `$ rb-modules` applies without a
restart — EXCEPT `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`, which is committed
once at bootstrap by `MemoryReserveModule.initialize()` and requires a restart.
`$ res-stats` prints every effective value plus the live degraded
state and the reserve held/released state.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT` | int | `70` | Heap-used % below which a recovery evaluation qualifies for a downward degraded-state step. `1..99`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` | int | `3` | Consecutive qualifying evaluations required per downgrade step; a non-qualifying tick or epoch invalidation resets the streak. `>= 1`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS` | long | `30000` | Probe daemon tick interval; re-resolved every tick. `>= 1000`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT` | int | `85` | Heap-used % at or above which a probe tick escalates NORMAL to PRESSURE (sole automatic escalation). `1..99`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md) |
| `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES` | bytes | `4194304` (4 MiB) | Emergency memory reserve committed once at bootstrap by `MemoryReserveModule.initialize()`; released on first OOM / rollback / teardown. `>= 0`; `0` disables; NOT reloadable (restart required); `> 25%` of max heap warns once. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md) |
| `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` | long | `0` | Workload defer budget under PRESSURE (`0` = reject). `>= 0`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_ADMISSION_ENABLED` | boolean | `true` | Admission-policy escape hatch — `false` bypasses degraded admission decisions. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_ENABLED.md) |
| `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS` | string | *(empty)* | Comma-separated embedder extension of the control-plane command allowlist kept reachable while degraded. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md) |
| `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` | long | `250` | Bounded log-queue enqueue wait for CORE entries / final routine offer (c-04). `>= 0`; `0` = fail-fast. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS` | long | `60000` | Log-saturation drop-report throttle cadence (c-04). `>= 1`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED` | boolean | `true` | Dispatch the built-in console sink through the bounded async writer off `OUTPUT_LOCK` (c-04). | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED` | boolean | `true` | Dispatch registered route sinks through `AsyncLogRouteDispatcher` off `OUTPUT_LOCK` (c-04). | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_MAX_ROUTES` | int | `32` | Hard cap on concurrently registered log routes (c-04). `>= 1`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY` | int | `1024` | Per-route sub-queue bound inside the route dispatcher (c-04). `>= 1`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md) |
| `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY` | int | `8192` | `AsyncFileLogSinkModule` queue bound, resolved at sink construction (c-04). `>= 1`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md) |
| `RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED` | boolean | `true` | Log-redaction pipeline toggle (c-06 `SecretRedactionInterceptor` + flattened-print scrub); resolved live per emission. Value redacted in listings by `Output.isSensitiveName`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md) |
| `RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH` | int | `1024` | Masked secret-input lane buffer cap, live-resolved by `SecretInputModule.readSecret` / `CommandInputStreamModule.writeSecret` (c-05). `>= 1`. Value redacted in listings by `Output.isSensitiveName`. | [page](variables/runtime-resilience/RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md) |

## Variables configuration — `VariablesConfigurationsModuleBuilder` (Phase 1)

Knobs of `VariablesConfigurationsModule`: the residency bounds of the
variables and `.conf` configuration machinery itself — the static registries
`VarFileParserRegistry` (registered `LxVarFileParserInt` formats),
`DotConfSpecRegistry` (registered `DotConfSpec` app specs), and
`DotConfOverlay` (`.conf` layer subdirectory scan depth) — plus the default
var-source precedence chain consumed by `CoreVarBootstrap` when the explicit
`--config-order` directive is absent. All variables are optional and parsed
all-or-nothing; there is no `*_IS_CUSTOM` switch. Consumers resolve the
latched module lazily via `ModuleManager.getVariablesConfigurations()`
(absent-module defaults reproduce the previously hardcoded constants);
`$ var-stats` prints every effective value plus the var-source/config-file
observability report. The bounds apply to every LATER registration/scan
after a `$ var-set` + `$ rb-modules` cycle; `VARIABLES_PRECEDENCE_ORDER` is
resolved from the ACTIVE args/env layers only at bootstrap merge time.
Directory index: [variables/variables/README.md](variables/variables/README.md).

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `VARIABLES_MAX_FILE_PARSERS` | int | `32` | Bound on registered `LxVarFileParserInt` var-file parser formats (`VarFileParserRegistry`). `>= 1`. | [page](variables/variables/VARIABLES_MAX_FILE_PARSERS.md) |
| `VARIABLES_MAX_DOTCONF_SPECS` | int | `8` | Bound on registered `DotConfSpec` app specs (`DotConfSpecRegistry`). `>= 1`. | [page](variables/variables/VARIABLES_MAX_DOTCONF_SPECS.md) |
| `VARIABLES_MAX_SCAN_DEPTH` | int | `2` | Bound on the `.conf` layer subdirectory scan depth (`DotConfOverlay`). `>= 1`. | [page](variables/variables/VARIABLES_MAX_SCAN_DEPTH.md) |
| `VARIABLES_PRECEDENCE_ORDER` | string | `args,file,env` | Default var-source precedence chain, highest first — csv of `{args,file,env}`, any non-empty subset, no duplicates; consumed by `CoreVarBootstrap` when `--config-order` is absent (active args/env layers only). | [page](variables/variables/VARIABLES_PRECEDENCE_ORDER.md) |

## Network module — `NetworkModuleBuilder` (Phase 2)

Server port, SSL/TLS, and keystore/truststore wiring for Tomcat
(`SslSetterModule`) and the mTLS HTTP client. `NETWORK_MODULE_TLS_VERSION` must be
`TLSv1.2` or `TLSv1.3`. When `NETWORK_MODULE_SSL_ENABLED=false` the store variables are
ignored (`"not-set"`); when `true`, `NETWORK_MODULE_KEY_STORE_PATH`, `NETWORK_MODULE_KEY_STORE_TYPE`,
`NETWORK_MODULE_TRUST_STORE_PATH`, `NETWORK_MODULE_TRUST_STORE_TYPE`, and `NETWORK_MODULE_KEY_STORE_ALIAS` are all
required (types default to `PKCS12` but are parsed unconditionally).

> **Case-sensitive name:** `NETWORK_MODULE_MTLS_ENABLED` is the only lowercase-leading
> variable in the whole surface — copy it exactly.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `NETWORK_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom variable consumed by `NetworkModuleBuilder` (including `MAIN_MODULE_APP_PORT`) and builds `NetworkModule` with pure defaults (plain HTTP, default port). | [page](variables/network/NETWORK_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_APP_PORT` | port | `8080` | TCP port the embedded Tomcat server listens on (applied by `SslSetterModule`). | [page](variables/main/MAIN_MODULE_APP_PORT.md) |
| `NETWORK_MODULE_SSL_ENABLED` | boolean | `false` | Master switch for TLS: Tomcat SSL, the mTLS client build, and both secret loaders skip themselves when `false`. | [page](variables/network/NETWORK_MODULE_SSL_ENABLED.md) |
| `NETWORK_MODULE_SSL_CONTEXT_NAME` | string | `TLS` | Name passed to `SSLContext.getInstance(...)` by the custom mTLS client builder. | [page](variables/network/NETWORK_MODULE_SSL_CONTEXT_NAME.md) |
| `NETWORK_MODULE_TLS_VERSION` | string | `TLSv1.3` | TLS protocol for Tomcat (`setEnabledProtocols`) and the custom mTLS client. | [page](variables/network/NETWORK_MODULE_TLS_VERSION.md) |
| `NETWORK_MODULE_MTLS_ENABLED` | boolean | `false` | Marks the app mutual-TLS capable; selects client-certificate key managers and server-side client-cert requirement. | [page](variables/network/NETWORK_MODULE_MTLS_ENABLED.md) |
| `NETWORK_MODULE_KEY_STORE_PATH` | string | none (`"not-set"`) | Keystore path for Tomcat and the mTLS client; required when `NETWORK_MODULE_SSL_ENABLED=true`. | [page](variables/network/NETWORK_MODULE_KEY_STORE_PATH.md) |
| `NETWORK_MODULE_KEY_STORE_TYPE` | string | `PKCS12` | Keystore type for `KeyStore.getInstance(...)`. | [page](variables/network/NETWORK_MODULE_KEY_STORE_TYPE.md) |
| `NETWORK_MODULE_TRUST_STORE_PATH` | string | none (`"not-set"`) | Truststore path for Tomcat and the mTLS client; required when `NETWORK_MODULE_SSL_ENABLED=true`. | [page](variables/network/NETWORK_MODULE_TRUST_STORE_PATH.md) |
| `NETWORK_MODULE_TRUST_STORE_TYPE` | string | `PKCS12` | Truststore type for `KeyStore.getInstance(...)`. | [page](variables/network/NETWORK_MODULE_TRUST_STORE_TYPE.md) |
| `NETWORK_MODULE_KEY_STORE_ALIAS` | string | none (`"not-set"`) | Keystore entry alias applied by `SslSetterModule` (key manager wrapped in `JSSEKeyManager`); required when `NETWORK_MODULE_SSL_ENABLED=true`. | [page](variables/network/NETWORK_MODULE_KEY_STORE_ALIAS.md) |

## Vault module — `VaultModuleBuilder` (Phase 2)

`VAULT_MODULE_PROTOCOL` must be `http` or `https` (case-insensitive, stored
lowercased); `VAULT_MODULE_HOST` is required only when `VAULT_MODULE_USE=true` (otherwise the
module carries `"not-set"`). `VAULT_MODULE_PROTOCOL`/`VAULT_MODULE_HOST`/`VAULT_MODULE_PORT` combine
into `VAULT_ADDR` consumed by `VaultServerAdapterModule`.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `VAULT_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom `VAULT_MODULE_*` variable and builds `VaultModule` with pure defaults (`VAULT_MODULE_USE=false`). | [page](variables/vault/VAULT_MODULE_IS_CUSTOM.md) |
| `VAULT_MODULE_USE` | boolean | `false` | Fetch network secrets from HashiCorp Vault instead of var secret vars. | [page](variables/vault/VAULT_MODULE_USE.md) |
| `VAULT_MODULE_PROTOCOL` | string | `https` | Vault address protocol; `http` or `https` only. | [page](variables/vault/VAULT_MODULE_PROTOCOL.md) |
| `VAULT_MODULE_HOST` | string | none — required when `VAULT_MODULE_USE=true` | Vault server host. | [page](variables/vault/VAULT_MODULE_HOST.md) |
| `VAULT_MODULE_PORT` | port | `8200` | Vault server port. | [page](variables/vault/VAULT_MODULE_PORT.md) |

## HTTP clients — `ClientsModuleBuilder` (Phase 2)

Builds the three `HttpClient`s (`CUSTOM`, `DEFAULT`, `TRUST_EVERY_ONE`) and the
`NetworkRequestSenderModule` retry/timeout/body-cap policy. All `*_TLS_VERSION`
values must be `TLSv1.2` or `TLSv1.3`; connection timeouts and
`HTTP_REQUESTS_TIME_OUT_MS`/`HTTP_RESPONSE_MAX_BODY_BYTES`/
`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` must be `> 0`; the
four retry timing knobs must be `>= 0`; `HTTP_BODY_READER_QUEUE_CAPACITY`
must be `> 0` and `<= 2147483647`; `HTTP_BODY_READER_WAIT_MILLIS` must be
`>= 0`; `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS` must be `>= 0`; `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES`
is a comma-separated allowlist of `NetworkRequestStage` tags (empty = every
classified stage retryable). The shared `HTTP_CLIENT_*` OkHttp transport knobs
are also validated: `HTTP_CLIENT_PROTOCOLS` accepts only `h2`/`http/1.1`
tokens (non-empty, duplicates removed), `HTTP_CLIENT_REDIRECT_POLICY` accepts
only `NEVER`/`NORMAL`/`ALWAYS`, the connection-pool integer knobs are
non-negative/positive as documented per page and bounded by
`Integer.MAX_VALUE`, `HTTP_CLIENT_ASYNC_POOL_SIZE` must be `<= 1024`, the three
`HTTP_CLIENT_*_TIMEOUT_MS` values are `>= 0` (`0` disables), and
`HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` must be `> 0`.

Per-client `BUILD_*`/`CONNECTION_TIME_OUT`/`NETWORK_MODULE_TLS_VERSION` variables apply only
when that client is enabled.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `CLIENTS_MODULE_IS_CUSTOM` | boolean | `true` | Module-level switch: `false` ignores every custom client, retry, response-budget, and body-reader variable and builds `ClientsModule` with pure defaults. | [page](variables/clients/CLIENTS_MODULE_IS_CUSTOM.md) |
| `BUILD_CUSTOM_HTTP_CLIENT` | boolean | `false` | Builds the custom mTLS `HttpClient` (requires `NETWORK_MODULE_SSL_ENABLED=true`, truststore, `NETWORK_MODULE_TRUST_STORE_PWD`). | [page](variables/clients/BUILD_CUSTOM_HTTP_CLIENT.md) |
| `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | long | `5000` | Connect timeout of the custom mTLS client; must be `> 0`. | [page](variables/clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `CUSTOM_HTTP_CLIENT_TLS_VERSION` | string | `TLSv1.3` | Enabled-protocols value for the custom mTLS client's `SSLParameters` (SSLContext name comes from `NETWORK_MODULE_SSL_CONTEXT_NAME`); HTTPS endpoint identification is always set. | [page](variables/clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_DEFAULT_HTTP_CLIENT` | boolean | `true` | Builds the standard secure `HttpClient` on the OkHttp transport (platform trust material, no custom TLS settings). | [page](variables/clients/BUILD_DEFAULT_HTTP_CLIENT.md) |
| `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | long | `5000` | Connect timeout of the default client; must be `> 0`. | [page](variables/clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `DEFAULT_HTTP_CLIENT_TLS_VERSION` | string | `TLSv1.3` | Enabled-protocols value for the default client's `SSLParameters`; HTTPS endpoint identification is always set. | [page](variables/clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` | boolean | `false` | Builds the trust-everything client (accepts any certificate); insecure — trusted networks only. Requires `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE=true` as a second opt-in. | [page](variables/clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` | boolean | `false` | Second explicit opt-in required for the insecure trust-everything client build; refused in every variables without it (added by SEC-001). | [page](variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | long | `5000` | Connect timeout of the trust-everything client; must be `> 0`. | [page](variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` | string | `TLSv1.3` | **Consumed**: parameterizes the `SSLContext` and enabled protocols of the trust-everything client. | [page](variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md) |
| `HTTP_REQUESTS_TIME_OUT_MS` | long | `30000` | Default request timeout for `NetworkRequestSenderModule` sends without an explicit timeout; must be `> 0`. | [page](variables/clients/HTTP_REQUESTS_TIME_OUT_MS.md) |
| `HTTP_RESPONSE_MAX_BODY_BYTES` | long | `1073741824` (1 GiB) | Maximum buffered `InputStream` response body size; larger bodies fail the send (added by fix-05 / D10). Must be `> 0`. | [page](variables/clients/HTTP_RESPONSE_MAX_BODY_BYTES.md) |
| `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | long | `1073741824` (1 GiB) | Aggregate cap on concurrently buffered response bodies across all in-flight reads (added by ur-15 / DEV-003, decision D-UR-4); exhausted budget rejects the read at `[body-read]` with WARNING. Must be `> 0`. | [page](variables/clients/HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md) |
| `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` | boolean | `true` | Includes the custom client in the ordered remote-secret fallback chain (`NetworkSecretsLoaderModule`). | [page](variables/clients/CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` | boolean | `true` | Includes the default client in the remote-secret fallback chain. | [page](variables/clients/DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` | boolean | `false` | Opt-in inclusion of the insecure trust-everything client in the fallback chain (secure default off, added by ki-01). | [page](variables/clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `HTTP_REQUESTS_RETRY_DELAY_MS` | long | `0` | Fixed delay between retry attempts; must be `>= 0`. | [page](variables/clients/HTTP_REQUESTS_RETRY_DELAY_MS.md) |
| `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` | long | `0` | Exponential-backoff base delay; `> 0` replaces the fixed delay; must be `>= 0`. | [page](variables/clients/HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) |
| `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS` | long | `0` | Upper bound for the backoff delay; must be `>= 0`. | [page](variables/clients/HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) |
| `HTTP_REQUESTS_RETRY_JITTER_MS` | long | `0` | Uniform random jitter `[0, value]` ms added to each retry delay; must be `>= 0`. | [page](variables/clients/HTTP_REQUESTS_RETRY_JITTER_MS.md) |
| `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` | string | empty (all stages) | Comma-separated `NetworkRequestStage` tag allowlist for retries; empty = every classified stage retryable (historical behavior). | [page](variables/clients/HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) |
| `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` | boolean | `false` | Opt-in allowing retries of non-idempotent HTTP methods; even then only provably pre-send stages retry (added by BUG-002). | [page](variables/clients/HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS.md) |
| `HTTP_BODY_READER_POOL_SIZE` | long | `4` (clamped 1–64) | Bounds the shared thread pool reading streaming response bodies (added by BUG-004). | [page](variables/clients/HTTP_BODY_READER_POOL_SIZE.md) |
| `HTTP_BODY_READER_QUEUE_CAPACITY` | integer | `256` | Bounds the queued backlog of the shared body-reader executor; a full queue rejects the send at `[body-read]` with WARNING (added by F-28). Must be `> 0` and `<= 2147483647`. | [page](variables/clients/HTTP_BODY_READER_QUEUE_CAPACITY.md) |
| `HTTP_BODY_READER_WAIT_ENABLED` | boolean | `false` (opt-in) | Bounded backpressure: a full body-reader queue waits up to `HTTP_BODY_READER_WAIT_MILLIS` for a slot before rejecting (added by F-28). | [page](variables/clients/HTTP_BODY_READER_WAIT_ENABLED.md) |
| `HTTP_BODY_READER_WAIT_MILLIS` | long | `0` | Max milliseconds to wait for a free body-reader queue slot when `HTTP_BODY_READER_WAIT_ENABLED=true`; `0` = non-blocking try. Must be `>= 0`. | [page](variables/clients/HTTP_BODY_READER_WAIT_MILLIS.md) |
| `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS` | long | `5000` | Bounded drain (ms) awaited when `NetworkRequestSenderModule.stop()` shuts the shared body-reader executor down during the shutdown teardown walk; `<= 0`/unset falls back to the `5000` default. Must be `>= 0`. | [page](variables/clients/HTTP_BODY_READER_SHUTDOWN_DRAIN_MS.md) |
| `HTTP_CLIENT_PROTOCOLS` | string | `h2,http/1.1` | Allowed protocols for the shared OkHttp transport behind all three `HttpClient`s; tokens `h2`/`http/1.1` only, duplicates removed. `h2` negotiates via TLS ALPN only — cleartext `http://` is always HTTP/1.1. | [page](variables/clients/HTTP_CLIENT_PROTOCOLS.md) |
| `HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS` | long | `5` | OkHttp `ConnectionPool` idle-connection cap; `0` disables idle reuse. Must be `>= 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS.md) |
| `HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS` | long | `300000` | Idle pooled-connection keep-alive (ms); must be `> 0` — `0` is rejected by OkHttp, use `MAX_IDLE_CONNECTIONS=0` to disable reuse. | [page](variables/clients/HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS.md) |
| `HTTP_CLIENT_MAX_REQUESTS` | long | `64` | OkHttp dispatcher global cap AND the adapter's `sendAsync` admission bound; saturation fails fast at `[admission]` with a rate-limited WARNING. Must be `> 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_MAX_REQUESTS.md) |
| `HTTP_CLIENT_MAX_REQUESTS_PER_HOST` | long | `5` | OkHttp dispatcher per-host cap; effectively `min(value, HTTP_CLIENT_MAX_REQUESTS)`. Must be `> 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_MAX_REQUESTS_PER_HOST.md) |
| `HTTP_CLIENT_ASYNC_POOL_SIZE` | long | `16` | Bounded daemon-thread pool serving `sendAsync` (queue capacity = `HTTP_CLIENT_MAX_REQUESTS`). Must be `> 0` and `<= 1024`. | [page](variables/clients/HTTP_CLIENT_ASYNC_POOL_SIZE.md) |
| `HTTP_CLIENT_READ_TIMEOUT_MS` | long | `0` (disabled) | OkHttp socket read timeout; `0` disables (JDK parity). Must be `>= 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_READ_TIMEOUT_MS.md) |
| `HTTP_CLIENT_WRITE_TIMEOUT_MS` | long | `0` (disabled) | OkHttp socket write timeout; `0` disables (JDK parity). Must be `>= 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_WRITE_TIMEOUT_MS.md) |
| `HTTP_CLIENT_CALL_TIMEOUT_MS` | long | `0` (disabled) | OkHttp whole-call timeout covering enqueue through body materialization; `0` disables. Per-request `HttpRequest.timeout()` wins. Must be `>= 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_CALL_TIMEOUT_MS.md) |
| `HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE` | boolean | `false` | OkHttp `retryOnConnectionFailure` — retries recoverable connection failures; `false` = JDK parity, sender retry policy is the operator mechanism. | [page](variables/clients/HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE.md) |
| `HTTP_CLIENT_REDIRECT_POLICY` | string | `NEVER` | `NEVER`/`NORMAL`/`ALWAYS` redirect handling; `ALWAYS` also follows HTTPS→HTTP downgrades (insecure). | [page](variables/clients/HTTP_CLIENT_REDIRECT_POLICY.md) |
| `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` | long | `1073741824` (1 GiB) | Cap on the request-body drain buffer (the adapter buffers `BodyPublisher`s; the JDK client streamed them — BC note: oversized bodies now fail). Must be `> 0` and `<= 2147483647`. | [page](variables/clients/HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md) |

Retry **attempt count is not var-configurable** — it is the
`NetworkRequestSenderModule` constructor `maxAttempts` argument (default `5`),
and non-negative constructor retry arguments take precedence over the var
values above.

## Secrets — var secret loaders (Phase 2, `DataLoadControllerModule`)

Secret variables never have defaults and are parsed as `char[]` into
`SecretManagerModule`. Conditional requirements:

- `NETWORK_MODULE_KEY_STORE_PWD` / `NETWORK_MODULE_TRUST_STORE_PWD`: required when `NETWORK_MODULE_SSL_ENABLED=true` **and**
  `VAULT_MODULE_USE=false` (skipped entirely when SSL is off or Vault is on).
- `VAULT_MODULE_SECRET_PATH` / `VAULT_MODULE_SECRET_TOKEN`: required when
  `VAULT_MODULE_USE=true` **and** `NETWORK_MODULE_SSL_ENABLED=true`; consumed by
  `NetworkSecretsLoaderModule`/`VaultServerAdapterModule` as the Vault
  coordinates and token.

| Variable | Type | Default | Effect | Details |
|----------|------|---------|--------|---------|
| `NETWORK_MODULE_KEY_STORE_PWD` | secret (`char[]`) | none | Keystore password for Tomcat and the mTLS client. | [page](variables/secrets/NETWORK_MODULE_KEY_STORE_PWD.md) |
| `NETWORK_MODULE_TRUST_STORE_PWD` | secret (`char[]`) | none | Truststore password for Tomcat and the mTLS client. | [page](variables/secrets/NETWORK_MODULE_TRUST_STORE_PWD.md) |
| `VAULT_MODULE_SECRET_PATH` | secret (`char[]`) | none | Vault path of the network secrets (e.g. `secret/data/apps/my-app`). | [page](variables/secrets/VAULT_MODULE_SECRET_PATH.md) |
| `VAULT_MODULE_SECRET_TOKEN` | secret (`char[]`) | none | Vault token sent as `X-Vault-Token`; removed from the secret store after a successful load. | [page](variables/secrets/VAULT_MODULE_SECRET_TOKEN.md) |

## Non-variables configuration surface

Not every knob is a variable. Verified against source:

- **Programmatic module config.** `modules/*Module.java` POJOs are
  `LxConfigurableInt` data holders; the full constructor sets `ARE_SET=true`
  and can be registered directly, bypassing var parsing entirely.
- **`EXECUTION_MODULE_MAX_WORKLOADS <= 0` = unlimited.** Both the var builder
  and a programmatically built `ExecutionModule` accept `<= 0`;
  `ExecutionManagerModule` treats `> 0` as a hard atomic ceiling and
  `<= 0` as unlimited (D20 semantics, fix-01; var parity landed in 2.0.1).
- **Runtime variables overrides.** `ModuleManager.setVariable(key,
  value)`, `CoreBootstrapModule.Builder.property(key, value)`, and
  `LxVariablesInt.with(...)` produce overridden variables without touching
  the process variables; `$ var-set` + `$ rb-modules` is the operator path.
- **Constructor-level HTTP retry config.** `NetworkRequestSenderModule`
  constructor arguments (`maxAttempts` default `5`, `retryDelayMs`,
  `retryBackoffBaseMs`, `retryBackoffMaxMs`, `retryJitterMs`,
  `retryableFailureStages`) override the `HTTP_REQUESTS_*` var values per
  instance; values `>= 0` win, `-1`/null defers to var.
- **No `APP_VERSION` variable.** The application version is set in code —
  `new CoreStarterModule("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`;
  core's own version comes from the Maven-filtered
  `core-version.properties` resource.
- **Runtime (non-config) flags.** `ModuleManager.OUT_OF_MEMORY_DETECTED`
  (ki-10) is a volatile runtime flag flipped by `RuntimeDegradedModeModule` on
  the first `OutOfMemoryError` — observable via `CoreRuntimeStatus` and
  `$ rtm-stats`, not a variable.

## Behavior notes

- `Parse.to*` distinguishes "unset" (default applies) from "set but
  unparseable" (`ERROR` result) — typos surface at bootstrap, not first use.
- `LxVariablesInt` is immutable: `with`/`withAll` return new instances, so a
  builder holding an old snapshot keeps it; rebuild modules (`$ rb-modules`)
  after var edits.
- `ProcessingResult` contract for builders: `null` POJO → `ERROR` ("Failed to
  build the ... module."), exception → `EXCEPTION`; a single bad variable
  fails the entire module build.
- Secret variables are read as `char[]` via `readSecretCharArray` (declared
  secret keys are excluded from the variables snapshot and probed live —
  secret-zero s4) — see
  [core/secrets-management.md](../../core/secrets-management.md).

## Related

- [core/variables-and-module-builders.md](../../core/variables-and-module-builders.md) — builder pattern and orchestration
- [core/http-clients.md](../../core/http-clients.md) — client build/fallback semantics
- [core/secrets-management.md](../../core/secrets-management.md) — secret store and loaders
- [variables/README.md](variables/README.md) — per-var index and runtime editing (212 pages)
- [guides/configuration.md](../../guides/configuration.md), [guides/output-and-modules.md](../../guides/output-and-modules.md)
- Source: `core/src/main/java/io/github/dp3510/core/builders/variables/modules/`, `core/src/main/java/io/github/dp3510/core/loaders/variables/secrets/`

---

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
