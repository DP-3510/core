# Variables Variables Index (Boot Contracts)

Every configuration value in core can be supplied through an **variable**. Each variable
is documented in its own file below. These files are the boot contracts an application customizes.

Since `1.4.5`, variables are **optional by default**. Invalid non-empty values fail the affected
builder; missing values use documented defaults. Feature-specific variables are required only when
their feature is enabled. For example, keystore values are not required when `NETWORK_MODULE_SSL_ENABLED=false`,
and Vault connection values are not required when `VAULT_MODULE_USE=false`.

> There is **no `APP_VERSION` variable**. The application version is set in code:
> `new CoreStarterModule("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`. Core's own version is
> loaded from the Maven-filtered `core-version.properties` resource.

---

## Runtime variables editing

Since 1.5.0, core keeps a runtime `LxVariablesInt` module (`VariablesModule`) in `ModuleManager`.
It starts from the process variables or from the immutable variables injected into startup. The process variables itself
is immutable for a running JVM; terminal editing therefore updates core's runtime variables module,
not the operating-system variables of the process.

Read-only inspection commands:

```text
$ var
$ var-get
```

`$ var` lists every variable visible to core in a strict table; `$ var-get` prints the detailed
state of one named variable, including whether it was overridden at runtime.

Interactive edit command:

```text
$ var-set
```

The command asks for a variable name, prints the current value when one
exists, and then asks for the new value — creating the variable in the
runtime register when it is missing. `$ var-set` edits the unified
in-memory register ONLY: it never writes a file and cannot mutate the OS
environment (the JVM holds env vars read-only). Secret-like names such
as passwords, tokens, keys, and credentials are redacted in the
current-value output — the `Output.isSensitiveName` heuristic matches
names containing password/pwd/token/secret/credential/private-key/api-key/access-key,
so name secret variables with one of those keywords to keep them redacted in `$ var`,
`$ var-get`, and `*-stats` output.

Persistence is a separate explicit gesture:

```text
$ var-sync
```

`$ var-sync` writes every RUNTIME-EDITED register key back to the file
layers: a key claimed by a registered app `DotConfSpec` manifest prefix
lands in that spec's user-overlay `.conf`; an edited key no spec claims
lands in core's built-in `runtime.conf` at the configs root (loaded
last at boot, so it tops file-source precedence). Unedited keys,
declared secrets, and env/arg winners are never written, and dirty marks
clear for every key that persisted successfully. With no file source
configured at all (pure env/args mode) the command reports honestly
that there is nothing to sync to. External edits to those files apply
only at next boot or through the app's own reload path — there is no
auto-sync.

Core configuration builders and secret loaders consume the runtime variables by default. Use
`$ rb-modules` to rebuild L0 core modules after an edit. Upper layers can consume the
same source through `ModuleManager.getVariables()` when they reload their own modules or secrets.

---

## Main configuration

Controls application identity and whether the full bootstrap runs.

| Variable | Default | File |
|----------|---------|------|
| `MAIN_MODULE_IS_CUSTOM` | `true` | [main/MAIN_MODULE_IS_CUSTOM.md](main/MAIN_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_CORE_AUTO_START` | `true` | [main/MAIN_MODULE_CORE_AUTO_START.md](main/MAIN_MODULE_CORE_AUTO_START.md) |
| `MAIN_MODULE_IS_APP_ACTIVE` | `false` | [main/MAIN_MODULE_IS_APP_ACTIVE.md](main/MAIN_MODULE_IS_APP_ACTIVE.md) |
| `MAIN_MODULE_APP_NAME` | `not-set` | [main/MAIN_MODULE_APP_NAME.md](main/MAIN_MODULE_APP_NAME.md) |
| `MAIN_MODULE_FAILSAFE_MODE` | `false` | [main/MAIN_MODULE_FAILSAFE_MODE.md](main/MAIN_MODULE_FAILSAFE_MODE.md) |
| `MAIN_MODULE_NEVER_TERMINATE_MODE` | `false` | [main/MAIN_MODULE_NEVER_TERMINATE_MODE.md](main/MAIN_MODULE_NEVER_TERMINATE_MODE.md) |

**Loaded in:** Phase 1 (always)

---

## Module build configuration

Cross-module build controls consumed by `ModuleBuilderControllerModule` while it
builds the core module groups — not tied to a single `*ModuleBuilder`.

| Variable | Default | File |
|----------|---------|------|
| `CORE_DEFAULT_PRESET_FALLBACK` | `false` | [modules/CORE_DEFAULT_PRESET_FALLBACK.md](modules/CORE_DEFAULT_PRESET_FALLBACK.md) |
| `MODULE_BUILDING_IS_CUSTOM` | `true` | [modules/MODULE_BUILDING_IS_CUSTOM.md](modules/MODULE_BUILDING_IS_CUSTOM.md) |

**Loaded in:** Phase 1 and Phase 2 — parsed once per `buildBasicModules` /
`buildAdditionalModules` group call.

---

## Debugging configuration

Controls which `ProcessingResult` log statuses are printed and the time toggle for log stamps.

| Variable | Default | File |
|----------|---------|------|
| `DEBUGGING_MODULE_IS_CUSTOM` | `true` | [debugging/DEBUGGING_MODULE_IS_CUSTOM.md](debugging/DEBUGGING_MODULE_IS_CUSTOM.md) |
| `DEBUGGING_MODULE_TOGGLE_TIME_HOURS` | `0` | [debugging/DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md](debugging/DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md) |
| `DEBUGGING_MODULE_CORE_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_CORE_OUT_PUT.md](debugging/DEBUGGING_MODULE_CORE_OUT_PUT.md) |
| `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md](debugging/DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md) |
| `DEBUGGING_MODULE_INFO_OUT_PUT` | `false` | [debugging/DEBUGGING_MODULE_INFO_OUT_PUT.md](debugging/DEBUGGING_MODULE_INFO_OUT_PUT.md) |
| `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_MESSAGE_OUT_PUT.md](debugging/DEBUGGING_MODULE_MESSAGE_OUT_PUT.md) |
| `DEBUGGING_MODULE_SECURITY_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_SECURITY_OUT_PUT.md](debugging/DEBUGGING_MODULE_SECURITY_OUT_PUT.md) |
| `DEBUGGING_MODULE_WARNING_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_WARNING_OUT_PUT.md](debugging/DEBUGGING_MODULE_WARNING_OUT_PUT.md) |
| `DEBUGGING_MODULE_ERROR_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_ERROR_OUT_PUT.md](debugging/DEBUGGING_MODULE_ERROR_OUT_PUT.md) |
| `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | `true` | [debugging/DEBUGGING_MODULE_EXCEPTION_OUT_PUT.md](debugging/DEBUGGING_MODULE_EXCEPTION_OUT_PUT.md) |

**Loaded in:** Phase 1 (always)

---

## File-logging configuration

Controls optional persistent file logging. File logging is disabled by default. When enabled,
`FILE_LOGGING_BASE_DIRECTORY` is required; core intentionally does not choose an implicit path.

| Variable | Default | File |
|----------|---------|------|
| `FILE_LOGGING_IS_CUSTOM` | `true` | [file-logging/FILE_LOGGING_IS_CUSTOM.md](file-logging/FILE_LOGGING_IS_CUSTOM.md) |
| `FILE_LOGGING_ENABLED` | `false` | [file-logging/FILE_LOGGING_ENABLED.md](file-logging/FILE_LOGGING_ENABLED.md) |
| `FILE_LOGGING_BASE_DIRECTORY` | `not-set` | [file-logging/FILE_LOGGING_BASE_DIRECTORY.md](file-logging/FILE_LOGGING_BASE_DIRECTORY.md) |
| `FILE_LOGGING_MODE` | `ALL_IN_ONE` | [file-logging/FILE_LOGGING_MODE.md](file-logging/FILE_LOGGING_MODE.md) |
| `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` | `core.log` | [file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](file-logging/FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md) |
| `FILE_LOGGING_CORE_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_CORE_OUT_PUT.md](file-logging/FILE_LOGGING_CORE_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_CORE_EVENT_OUT_PUT.md](file-logging/FILE_LOGGING_CORE_EVENT_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_FILE_NAME` | `core-events.log` | [file-logging/FILE_LOGGING_CORE_EVENT_FILE_NAME.md](file-logging/FILE_LOGGING_CORE_EVENT_FILE_NAME.md) |
| `FILE_LOGGING_INFO_OUT_PUT` | `false` | [file-logging/FILE_LOGGING_INFO_OUT_PUT.md](file-logging/FILE_LOGGING_INFO_OUT_PUT.md) |
| `FILE_LOGGING_MESSAGE_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_MESSAGE_OUT_PUT.md](file-logging/FILE_LOGGING_MESSAGE_OUT_PUT.md) |
| `FILE_LOGGING_SECURITY_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_SECURITY_OUT_PUT.md](file-logging/FILE_LOGGING_SECURITY_OUT_PUT.md) |
| `FILE_LOGGING_WARNING_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_WARNING_OUT_PUT.md](file-logging/FILE_LOGGING_WARNING_OUT_PUT.md) |
| `FILE_LOGGING_ERROR_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_ERROR_OUT_PUT.md](file-logging/FILE_LOGGING_ERROR_OUT_PUT.md) |
| `FILE_LOGGING_EXCEPTION_OUT_PUT` | `true` | [file-logging/FILE_LOGGING_EXCEPTION_OUT_PUT.md](file-logging/FILE_LOGGING_EXCEPTION_OUT_PUT.md) |
| `FILE_LOGGING_TERMINAL_CAPTURE` | `true` | [file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md](file-logging/FILE_LOGGING_TERMINAL_CAPTURE.md) |
| `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` | `terminal-session.log` | [file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md](file-logging/FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md) |
| `FILE_LOGGING_TASK_LOGS_ENABLED` | `true` | [file-logging/FILE_LOGGING_TASK_LOGS_ENABLED.md](file-logging/FILE_LOGGING_TASK_LOGS_ENABLED.md) |
| `FILE_LOGGING_TASKS_DIRECTORY_NAME` | `tasks` | [file-logging/FILE_LOGGING_TASKS_DIRECTORY_NAME.md](file-logging/FILE_LOGGING_TASKS_DIRECTORY_NAME.md) |
| `FILE_LOGGING_RETENTION_ENABLED` | `false` | [file-logging/FILE_LOGGING_RETENTION_ENABLED.md](file-logging/FILE_LOGGING_RETENTION_ENABLED.md) |
| `FILE_LOGGING_RETENTION_KEEP_RUNS` | `0` | [file-logging/FILE_LOGGING_RETENTION_KEEP_RUNS.md](file-logging/FILE_LOGGING_RETENTION_KEEP_RUNS.md) |
| `FILE_LOGGING_RETENTION_KEEP_DAYS` | `0` | [file-logging/FILE_LOGGING_RETENTION_KEEP_DAYS.md](file-logging/FILE_LOGGING_RETENTION_KEEP_DAYS.md) |
| `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS` | `1000` | [file-logging/FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](file-logging/FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md) |
| `FILE_LOGGING_RETENTION_SCAN_LIMIT` | `10000` | [file-logging/FILE_LOGGING_RETENTION_SCAN_LIMIT.md](file-logging/FILE_LOGGING_RETENTION_SCAN_LIMIT.md) |

See [core/logging/FileLogging.md](../../../core/logging/FileLogging.md) for the run-folder lifecycle,
crash-recovery format, and exact `$ rb-modules` restart behavior.

**Loaded in:** Phase 1 (always)

---

## Root protection configuration

Controls the `core-root` registry protection domain (`RootProtectionModule`,
built as the `root-protection-module` basic module): the protection mode latched
once at bootstrap close and the active `registry-unlock` token cap. All variables
are optional; directory index: [root-protection/README.md](root-protection/README.md).
Behavior owner: [core/universal-registry.md](../../../core/universal-registry.md).

| Variable | Default | File |
|----------|---------|------|
| `ROOT_PROTECTION_IS_CUSTOM` | `true` | [root-protection/ROOT_PROTECTION_IS_CUSTOM.md](root-protection/ROOT_PROTECTION_IS_CUSTOM.md) |
| `ROOT_PROTECTION_MODE` | `STRICT_PROTECTION` | [root-protection/ROOT_PROTECTION_MODE.md](root-protection/ROOT_PROTECTION_MODE.md) |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` | [root-protection/ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md](root-protection/ROOT_PROTECTION_MAX_ACTIVE_TOKENS.md) |

`ROOT_PROTECTION_MODE` must be `STRICT_PROTECTION` or `DYNAMIC_ACCESS`;
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS` must be `>= 1`.

**Loaded in:** Phase 1 (always)

---

## Performance configuration

Controls periodic file-log persistence of the live performance stats line. Entries are
written only while the performance monitor is active and file logging is enabled; as
`LogStatus.INFO` file entries they also follow the `FILE_LOGGING_INFO_OUT_PUT` toggle.

| Variable | Default | File |
|----------|---------|------|
| `PERFORMANCE_MODULE_IS_CUSTOM` | `true` | [performance/PERFORMANCE_MODULE_IS_CUSTOM.md](performance/PERFORMANCE_MODULE_IS_CUSTOM.md) |
| `PERFORMANCE_MODULE_STATS_LOG_ENABLED` | `true` | [performance/PERFORMANCE_MODULE_STATS_LOG_ENABLED.md](performance/PERFORMANCE_MODULE_STATS_LOG_ENABLED.md) |
| `PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` | `60000` | [performance/PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md](performance/PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS.md) |

`PERFORMANCE_MODULE_STATS_LOG_INTERVAL_MS` must be greater than `0` when `PERFORMANCE_MODULE_STATS_LOG_ENABLED=true`;
a `0` or negative interval fails the configuration build only while logging is enabled.

See [core/performance/PerformanceMonitorModule.md](../../../core/performance/PerformanceMonitorModule.md) for the
monitor lifecycle and the emitted stats-line format.

**Loaded in:** Phase 1 (always)

---

## Performance tuning configuration

Controls the app-level performance-tuning surface (`PerformanceTuningModule`): CPU/worker
ceilings, memory-pressure thresholds, cleanup policy, GC policy, the adaptive policy engine,
and headless metrics persistence. All variables use the `PERF_` prefix and are optional;
missing values fall back to the documented defaults. Directory-level index:
[perf-module/README.md](perf-module/README.md).

### Module selection

| Variable | Default | File |
|----------|---------|------|
| `PERF_MODULE_IS_CUSTOM` | `true` | [perf-module/PERF_MODULE_IS_CUSTOM.md](perf-module/PERF_MODULE_IS_CUSTOM.md) |

### CPU / worker ceilings

| Variable | Default | File |
|----------|---------|------|
| `PERF_MAX_REAL_CORES` | `0` | [perf-module/PERF_MAX_REAL_CORES.md](perf-module/PERF_MAX_REAL_CORES.md) |
| `PERF_RESERVED_CORES` | `0` | [perf-module/PERF_RESERVED_CORES.md](perf-module/PERF_RESERVED_CORES.md) |
| `PERF_MAX_WORKER_THREADS` | `0` | [perf-module/PERF_MAX_WORKER_THREADS.md](perf-module/PERF_MAX_WORKER_THREADS.md) |
| `PERF_DEFAULT_WORKER_PRIORITY` | `0` | [perf-module/PERF_DEFAULT_WORKER_PRIORITY.md](perf-module/PERF_DEFAULT_WORKER_PRIORITY.md) |

### Memory thresholds & pressure

| Variable | Default | File |
|----------|---------|------|
| `PERF_HEAP_WARNING_PERCENT` | `75` | [perf-module/PERF_HEAP_WARNING_PERCENT.md](perf-module/PERF_HEAP_WARNING_PERCENT.md) |
| `PERF_HEAP_CRITICAL_PERCENT` | `90` | [perf-module/PERF_HEAP_CRITICAL_PERCENT.md](perf-module/PERF_HEAP_CRITICAL_PERCENT.md) |
| `PERF_NON_HEAP_WARNING_BYTES` | `0` | [perf-module/PERF_NON_HEAP_WARNING_BYTES.md](perf-module/PERF_NON_HEAP_WARNING_BYTES.md) |
| `PERF_DIRECT_MEMORY_WARNING_BYTES` | `0` | [perf-module/PERF_DIRECT_MEMORY_WARNING_BYTES.md](perf-module/PERF_DIRECT_MEMORY_WARNING_BYTES.md) |
| `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` | `5000` | [perf-module/PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md](perf-module/PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS.md) |
| `PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC` | `0` | [perf-module/PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md](perf-module/PERF_ALLOCATION_RATE_WARNING_BYTES_PER_SEC.md) |

### Cleanup policy

| Variable | Default | File |
|----------|---------|------|
| `PERF_CLEANUP_AFTER_BATCH` | `false` | [perf-module/PERF_CLEANUP_AFTER_BATCH.md](perf-module/PERF_CLEANUP_AFTER_BATCH.md) |
| `PERF_CLEANUP_AFTER_TASK` | `false` | [perf-module/PERF_CLEANUP_AFTER_TASK.md](perf-module/PERF_CLEANUP_AFTER_TASK.md) |
| `PERF_CLEANUP_AFTER_CYCLE` | `false` | [perf-module/PERF_CLEANUP_AFTER_CYCLE.md](perf-module/PERF_CLEANUP_AFTER_CYCLE.md) |
| `PERF_CLEANUP_HEAP_PERCENT_THRESHOLD` | `80` | [perf-module/PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md](perf-module/PERF_CLEANUP_HEAP_PERCENT_THRESHOLD.md) |
| `PERF_EXPLICIT_GC_ENABLED` | `false` | [perf-module/PERF_EXPLICIT_GC_ENABLED.md](perf-module/PERF_EXPLICIT_GC_ENABLED.md) |
| `PERF_TEMP_RESOURCE_SWEEP_ENABLED` | `true` | [perf-module/PERF_TEMP_RESOURCE_SWEEP_ENABLED.md](perf-module/PERF_TEMP_RESOURCE_SWEEP_ENABLED.md) |

### GC policy

| Variable | Default | File |
|----------|---------|------|
| `PERF_GC_MONITOR_ENABLED` | `true` | [perf-module/PERF_GC_MONITOR_ENABLED.md](perf-module/PERF_GC_MONITOR_ENABLED.md) |
| `PERF_GC_NOTIFICATION_ENABLED` | `true` | [perf-module/PERF_GC_NOTIFICATION_ENABLED.md](perf-module/PERF_GC_NOTIFICATION_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_ENABLED` | `false` | [perf-module/PERF_GC_AUTO_REQUEST_ENABLED.md](perf-module/PERF_GC_AUTO_REQUEST_ENABLED.md) |
| `PERF_GC_AUTO_REQUEST_HEAP_PERCENT` | `85` | [perf-module/PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md](perf-module/PERF_GC_AUTO_REQUEST_HEAP_PERCENT.md) |
| `PERF_GC_REQUEST_COOLDOWN_MS` | `60000` | [perf-module/PERF_GC_REQUEST_COOLDOWN_MS.md](perf-module/PERF_GC_REQUEST_COOLDOWN_MS.md) |
| `PERF_GC_REQUEST_MAX_PER_WINDOW` | `3` | [perf-module/PERF_GC_REQUEST_MAX_PER_WINDOW.md](perf-module/PERF_GC_REQUEST_MAX_PER_WINDOW.md) |
| `PERF_GC_PAUSE_WARNING_MS` | `0` | [perf-module/PERF_GC_PAUSE_WARNING_MS.md](perf-module/PERF_GC_PAUSE_WARNING_MS.md) |

### Adaptive policy engine

| Variable | Default | File |
|----------|---------|------|
| `PERF_ADAPTIVE_ENABLED` | `false` | [perf-module/PERF_ADAPTIVE_ENABLED.md](perf-module/PERF_ADAPTIVE_ENABLED.md) |
| `PERF_ADAPTIVE_CHECK_INTERVAL_MS` | `10000` | [perf-module/PERF_ADAPTIVE_CHECK_INTERVAL_MS.md](perf-module/PERF_ADAPTIVE_CHECK_INTERVAL_MS.md) |
| `PERF_ADAPTIVE_HEAP_HIGH_PERCENT` | `85` | [perf-module/PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md](perf-module/PERF_ADAPTIVE_HEAP_HIGH_PERCENT.md) |
| `PERF_ADAPTIVE_HEAP_LOW_PERCENT` | `60` | [perf-module/PERF_ADAPTIVE_HEAP_LOW_PERCENT.md](perf-module/PERF_ADAPTIVE_HEAP_LOW_PERCENT.md) |
| `PERF_ADAPTIVE_MAX_STEP_PERCENT` | `25` | [perf-module/PERF_ADAPTIVE_MAX_STEP_PERCENT.md](perf-module/PERF_ADAPTIVE_MAX_STEP_PERCENT.md) |
| `PERF_ADAPTIVE_COOLDOWN_MS` | `30000` | [perf-module/PERF_ADAPTIVE_COOLDOWN_MS.md](perf-module/PERF_ADAPTIVE_COOLDOWN_MS.md) |
| `PERF_ADAPTIVE_STABILIZATION_SAMPLES` | `3` | [perf-module/PERF_ADAPTIVE_STABILIZATION_SAMPLES.md](perf-module/PERF_ADAPTIVE_STABILIZATION_SAMPLES.md) |
| `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` | `30000` | [perf-module/PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS.md](perf-module/PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS.md) |

### Monitoring / metrics persistence

| Variable | Default | File |
|----------|---------|------|
| `PERF_MONITOR_INTERVAL_MS` | `1000` | [perf-module/PERF_MONITOR_INTERVAL_MS.md](perf-module/PERF_MONITOR_INTERVAL_MS.md) |
| `PERF_METRICS_HISTORY_WINDOW` | `300` | [perf-module/PERF_METRICS_HISTORY_WINDOW.md](perf-module/PERF_METRICS_HISTORY_WINDOW.md) |
| `PERF_WORKLOAD_METRICS_ENABLED` | `true` | [perf-module/PERF_WORKLOAD_METRICS_ENABLED.md](perf-module/PERF_WORKLOAD_METRICS_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED` | `false` | [perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md](perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED.md) |
| `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` | `60000` | [perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md](perf-module/PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS.md) |

Validation gates enforced by `PerformanceTuningModuleBuilder`:

- `PERF_HEAP_WARNING_PERCENT` must be less than `PERF_HEAP_CRITICAL_PERCENT`.
- `PERF_ADAPTIVE_HEAP_LOW_PERCENT` must be less than `PERF_ADAPTIVE_HEAP_HIGH_PERCENT`.
- `PERF_MEMORY_PRESSURE_CHECK_INTERVAL_MS` and `PERF_MONITOR_INTERVAL_MS` must be greater than `0`.
- When `PERF_ADAPTIVE_ENABLED=true`: `PERF_ADAPTIVE_CHECK_INTERVAL_MS` and `PERF_ADAPTIVE_COOLDOWN_MS` must be greater than `0`.
- When `PERF_GC_AUTO_REQUEST_ENABLED=true`: `PERF_GC_REQUEST_COOLDOWN_MS` must be greater than `0`.
- When `PERF_WORKLOAD_METRICS_FILE_LOG_ENABLED=true`: `PERF_WORKLOAD_METRICS_FILE_LOG_INTERVAL_MS` must be greater than `0`.
- `PERF_ADAPTIVE_MAX_SCHEDULING_DELAY_MILLIS` must be greater than or equal to `100` (the `SCHEDULING_DELAY` seed) — enforced independently of `PERF_ADAPTIVE_ENABLED`.

**Loaded in:** Phase 1 (always)

---

## Execution configuration

Controls the execution engine (`ExecutionModule`): workload/task/cycle scheduling, concurrency
ceilings, queue bounds, cancellation, activity watching, drain budget, and metrics. All variables
use the `EXECUTION_MODULE_` prefix and are optional; missing values fall back to the documented
defaults. Feature guide: [core/execution/](../../../core/execution/).

### Safety ceilings

| Variable | Default | File |
|----------|---------|------|
| `EXECUTION_MODULE_IS_CUSTOM` | `true` | [execution/EXECUTION_MODULE_IS_CUSTOM.md](execution/EXECUTION_MODULE_IS_CUSTOM.md) |
| `EXECUTION_MODULE_ENABLED` | `true` | [execution/EXECUTION_MODULE_ENABLED.md](execution/EXECUTION_MODULE_ENABLED.md) |
| `EXECUTION_MODULE_MAX_WORKLOADS` | `8` | [execution/EXECUTION_MODULE_MAX_WORKLOADS.md](execution/EXECUTION_MODULE_MAX_WORKLOADS.md) |
| `EXECUTION_MODULE_MAX_CONCURRENCY` | `availableProcessors()` | [execution/EXECUTION_MODULE_MAX_CONCURRENCY.md](execution/EXECUTION_MODULE_MAX_CONCURRENCY.md) |
| `EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD` | `4` | [execution/EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md](execution/EXECUTION_MODULE_MAX_PARALLEL_TASKS_PER_WORKLOAD.md) |
| `EXECUTION_MODULE_QUEUE_CAPACITY` | `1024` | [execution/EXECUTION_MODULE_QUEUE_CAPACITY.md](execution/EXECUTION_MODULE_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS` | `500` | [execution/EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS.md](execution/EXECUTION_MODULE_PRIORITY_AGING_STEP_MILLIS.md) |
| `EXECUTION_MODULE_MAX_CYCLES` | `-1` | [execution/EXECUTION_MODULE_MAX_CYCLES.md](execution/EXECUTION_MODULE_MAX_CYCLES.md) |
| `EXECUTION_MODULE_FAILURE_POLICY` | `FAIL_FAST` | [execution/EXECUTION_MODULE_FAILURE_POLICY.md](execution/EXECUTION_MODULE_FAILURE_POLICY.md) |
| `EXECUTION_MODULE_SHUTDOWN_DRAIN_MS` | `5000` | [execution/EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md](execution/EXECUTION_MODULE_SHUTDOWN_DRAIN_MS.md) |

### Behavior toggles

| Variable | Default | File |
|----------|---------|------|
| `EXECUTION_MODULE_CANCELLATION_ENABLED` | `true` | [execution/EXECUTION_MODULE_CANCELLATION_ENABLED.md](execution/EXECUTION_MODULE_CANCELLATION_ENABLED.md) |
| `EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS` | `0` | [execution/EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md](execution/EXECUTION_MODULE_CANCELLATION_ABANDON_TIMEOUT_MS.md) |
| `EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS` | `250` | [execution/EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS.md](execution/EXECUTION_MODULE_ACTIVITY_WATCH_INTERVAL_MS.md) |
| `EXECUTION_MODULE_METRICS_ENABLED` | `true` | [execution/EXECUTION_MODULE_METRICS_ENABLED.md](execution/EXECUTION_MODULE_METRICS_ENABLED.md) |
| `EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS` | `60000` | [execution/EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md](execution/EXECUTION_MODULE_METRICS_LOG_INTERVAL_MS.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_ENABLED` | `false` | [execution/EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md](execution/EXECUTION_MODULE_PERMIT_WAIT_ENABLED.md) |
| `EXECUTION_MODULE_PERMIT_WAIT_MILLIS` | `30000` | [execution/EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md](execution/EXECUTION_MODULE_PERMIT_WAIT_MILLIS.md) |

### Batch distributor hand-off (build-time module fields)

Two `EXECUTION_MODULE_*` variables are `ExecutionModule` fields like every
sibling: `ExecutionModuleBuilder` parses them once at module build and
`BatchDistributionStrategyModule.createBatchDistributor()` resolves the
latched module per run via `ModuleManager.getExecutionModule()` — an
`$ var-set` takes effect only after a `$ rb-modules` rebuild; an absent
module falls back to the documented defaults.

| Variable | Default | File |
|----------|---------|------|
| `EXECUTION_MODULE_BATCH_QUEUE_CAPACITY` | `1024` | [execution/EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md](execution/EXECUTION_MODULE_BATCH_QUEUE_CAPACITY.md) |
| `EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS` | `30000` | [execution/EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md](execution/EXECUTION_MODULE_BATCH_OFFER_TIMEOUT_MS.md) |

Validation gates are documented per variable; invalid non-empty values fail the
`ExecutionModuleBuilder` (the batch capacity knob rejects `< 1`; the offer
timeout accepts any long). Directory-level
index: [execution/README.md](execution/README.md).

**Loaded in:** Phase 1 (always)

---

## Security configuration

Controls process-wide settings for the core token infrastructure
(`SecurityModule`): the manager-default token secret length and the
token-id collision-retry budget. All variables are optional; an absent
`SecurityModule` reproduces the previous hardcoded defaults exactly.
Directory index: [security/README.md](security/README.md).

| Variable | Default | File |
|----------|---------|------|
| `SECURITY_MODULE_IS_CUSTOM` | `true` | [security/SECURITY_MODULE_IS_CUSTOM.md](security/SECURITY_MODULE_IS_CUSTOM.md) |
| `SECURITY_TOKEN_SECRET_LENGTH_CHARS` | `32` (>= 16) | [security/SECURITY_TOKEN_SECRET_LENGTH_CHARS.md](security/SECURITY_TOKEN_SECRET_LENGTH_CHARS.md) |
| `SECURITY_TOKEN_ID_GENERATION_ATTEMPTS` | `16` (>= 1) | [security/SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md](security/SECURITY_TOKEN_ID_GENERATION_ATTEMPTS.md) |

Consumed lazily by `TokenSecretModule.resolveDefaultSecretLengthChars()` and
`TokenManagerModule`'s lock-free issuance phase.

**Loaded in:** Phase 1 (always)

---

## Progress configuration

Controls user-facing terminal-progress presentation tuning (`ProgressModule`):
terminal widths, name/description column caps, the frontier-cell blink period,
and the composite footer visible-row cap. All variables are optional; an
absent `ProgressModule` reproduces the previous hardcoded defaults exactly.
Directory index: [progress/README.md](progress/README.md).

| Variable | Default | File |
|----------|---------|------|
| `TERMINAL_PROGRESS_IS_CUSTOM` | `true` | [progress/TERMINAL_PROGRESS_IS_CUSTOM.md](progress/TERMINAL_PROGRESS_IS_CUSTOM.md) |
| `TERMINAL_PROGRESS_DEFAULT_WIDTH` | `240` | [progress/TERMINAL_PROGRESS_DEFAULT_WIDTH.md](progress/TERMINAL_PROGRESS_DEFAULT_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_WIDTH` | `13` | [progress/TERMINAL_PROGRESS_MIN_WIDTH.md](progress/TERMINAL_PROGRESS_MIN_WIDTH.md) |
| `TERMINAL_PROGRESS_MIN_LINE_WIDTH` | `71` | [progress/TERMINAL_PROGRESS_MIN_LINE_WIDTH.md](progress/TERMINAL_PROGRESS_MIN_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_MAX_LINE_WIDTH` | `360` | [progress/TERMINAL_PROGRESS_MAX_LINE_WIDTH.md](progress/TERMINAL_PROGRESS_MAX_LINE_WIDTH.md) |
| `TERMINAL_PROGRESS_NAME_MAX_LENGTH` | `24` | [progress/TERMINAL_PROGRESS_NAME_MAX_LENGTH.md](progress/TERMINAL_PROGRESS_NAME_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH` | `48` | [progress/TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md](progress/TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH.md) |
| `TERMINAL_PROGRESS_BLINK_PERIOD_MS` | `500` | [progress/TERMINAL_PROGRESS_BLINK_PERIOD_MS.md](progress/TERMINAL_PROGRESS_BLINK_PERIOD_MS.md) |
| `TERMINAL_PROGRESS_MAX_VISIBLE_ROWS` | `8` | [progress/TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md](progress/TERMINAL_PROGRESS_MAX_VISIBLE_ROWS.md) |

Validation gates: every variable must be `>= 1`;
`TERMINAL_PROGRESS_MIN_LINE_WIDTH` must be `>= 71` (layout floor);
`TERMINAL_PROGRESS_MAX_LINE_WIDTH` must be `>= TERMINAL_PROGRESS_MIN_LINE_WIDTH`.

**Loaded in:** Phase 1 (always)

---

## Terminal configuration

Controls the interactive terminal line editor and the command-line engine
(`TerminalConfigurationsModule`): history and completion bounds,
escape-sequence grace, chain/parser caps, approval attempts, the per-segment
completion timeout, and the bounded command-tracker map — plus
`TERMINAL_MAX_CONCURRENT_COMMANDS`, the tenth module knob: the dispatch
concurrency cap whose live consumer (`TerminalConcurrencyGateModule`)
re-resolves the same var name per dispatch so an `$ var-set` applies without
a rebuild — plus the known-issues ws-b width-watch pair
(`TERMINAL_WIDTH_WATCH_ENABLED` / `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS`),
the eleventh and twelfth module knobs gating the opt-in
`TerminalWidthWatcherModule` resize daemon — plus the layer-colored-output
style triple (`TERMINAL_OUTPUT_STYLING_ENABLED` /
`TERMINAL_OUTPUT_LAYER_STYLES` / `TERMINAL_OUTPUT_UNCLAIMED_STYLE`), the
thirteenth through fifteenth module knobs configuring `LayerOutput`'s
per-layer-id terminal styling. All module variables are
optional; an absent `TerminalConfigurationsModule` reproduces the documented
defaults exactly. Directory index: [terminal/README.md](terminal/README.md).

| Variable | Default | File |
|----------|---------|------|
| `TERMINAL_HISTORY_MAX_SIZE` | `100` | [terminal/TERMINAL_HISTORY_MAX_SIZE.md](terminal/TERMINAL_HISTORY_MAX_SIZE.md) |
| `TERMINAL_COMPLETION_MAX_ROWS` | `8` | [terminal/TERMINAL_COMPLETION_MAX_ROWS.md](terminal/TERMINAL_COMPLETION_MAX_ROWS.md) |
| `TERMINAL_COMPLETION_MAX_CANDIDATES` | `64` | [terminal/TERMINAL_COMPLETION_MAX_CANDIDATES.md](terminal/TERMINAL_COMPLETION_MAX_CANDIDATES.md) |
| `TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS` | `100` | [terminal/TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.md](terminal/TERMINAL_ESCAPE_SEQUENCE_TIMEOUT_MS.md) |
| `TERMINAL_MAX_CHAIN_SEGMENTS` | `16` | [terminal/TERMINAL_MAX_CHAIN_SEGMENTS.md](terminal/TERMINAL_MAX_CHAIN_SEGMENTS.md) |
| `TERMINAL_MAX_SEGMENT_TOKENS` | `64` | [terminal/TERMINAL_MAX_SEGMENT_TOKENS.md](terminal/TERMINAL_MAX_SEGMENT_TOKENS.md) |
| `TERMINAL_APPROVAL_MAX_ATTEMPTS` | `3` | [terminal/TERMINAL_APPROVAL_MAX_ATTEMPTS.md](terminal/TERMINAL_APPROVAL_MAX_ATTEMPTS.md) |
| `TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS` | `300000` | [terminal/TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md](terminal/TERMINAL_CHAIN_SEGMENT_TIMEOUT_MS.md) |
| `TERMINAL_COMMAND_TRACKER_MAX_ENTRIES` | `64` | [terminal/TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md](terminal/TERMINAL_COMMAND_TRACKER_MAX_ENTRIES.md) |
| `TERMINAL_MAX_CONCURRENT_COMMANDS` | `32` | [terminal/TERMINAL_MAX_CONCURRENT_COMMANDS.md](terminal/TERMINAL_MAX_CONCURRENT_COMMANDS.md) |
| `TERMINAL_WIDTH_WATCH_ENABLED` | `false` | [terminal/TERMINAL_WIDTH_WATCH_ENABLED.md](terminal/TERMINAL_WIDTH_WATCH_ENABLED.md) |
| `TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS` | `2000` | [terminal/TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS.md](terminal/TERMINAL_WIDTH_WATCH_POLL_INTERVAL_MS.md) |
| `TERMINAL_OUTPUT_STYLING_ENABLED` | `true` | [terminal/TERMINAL_OUTPUT_STYLING_ENABLED.md](terminal/TERMINAL_OUTPUT_STYLING_ENABLED.md) |
| `TERMINAL_OUTPUT_LAYER_STYLES` | `core=cyan` | [terminal/TERMINAL_OUTPUT_LAYER_STYLES.md](terminal/TERMINAL_OUTPUT_LAYER_STYLES.md) |
| `TERMINAL_OUTPUT_UNCLAIMED_STYLE` | `gray` | [terminal/TERMINAL_OUTPUT_UNCLAIMED_STYLE.md](terminal/TERMINAL_OUTPUT_UNCLAIMED_STYLE.md) |

Validation gates: the ten integer module variables must be `>= 1` and the
width-watch poll interval must be `>= 100` (every tick spawns an `stty size`
probe); the fifteen
`TerminalConfigurationsModule` values — including
`TERMINAL_MAX_CONCURRENT_COMMANDS` — are parsed all-or-nothing: any invalid
non-empty value fails the module build, which fails the Phase-1 bootstrap.
The gate's live per-dispatch var read of the same name is a consumer-side
nuance only: an `$ var-set` reaches it immediately and an invalid value
degrades to `32` with a `WARNING` on that path. The two style-string knobs
add grammar gates on top of the all-or-nothing parse:
`TERMINAL_OUTPUT_LAYER_STYLES` must be a comma-separated `layer=style` list
with unique kebab-case layer tokens and whitelisted
color/flag style components (at most one color, no duplicate flags);
`TERMINAL_OUTPUT_UNCLAIMED_STYLE` must be a single such style.

`$ term-stats` prints every effective `TERMINAL_*` value (the fifteen module knobs,
the `TERMINAL_PROGRESS_*` set, and the live concurrency cap plus in-flight
count); `$ rb-modules` rebuilds the module so module-knob edits take effect at
runtime — the width watcher reads its knobs once per `TerminalModule.start()`;
`LayerOutput` re-reads the style knobs lazily per styled print through an
identity-keyed cache, so `$ rb-modules` edits apply to the very next output.

**Loaded in:** Phase 1 (always) — built as the `terminal-configurations-module`
basic module.

---

## Network configuration

Controls server port, SSL/TLS, and keystore/truststore paths.

| Variable | Default | Details |
|----------|---------|---------|
| `NETWORK_MODULE_IS_CUSTOM` | `true` | [network/NETWORK_MODULE_IS_CUSTOM.md](network/NETWORK_MODULE_IS_CUSTOM.md) |
| `MAIN_MODULE_APP_PORT` | `8080` | [main/MAIN_MODULE_APP_PORT.md](main/MAIN_MODULE_APP_PORT.md) |
| `NETWORK_MODULE_SSL_ENABLED` | `false` | [network/NETWORK_MODULE_SSL_ENABLED.md](network/NETWORK_MODULE_SSL_ENABLED.md) |
| `NETWORK_MODULE_SSL_CONTEXT_NAME` | `TLS` | [network/NETWORK_MODULE_SSL_CONTEXT_NAME.md](network/NETWORK_MODULE_SSL_CONTEXT_NAME.md) |
| `NETWORK_MODULE_TLS_VERSION` | `TLSv1.3` | [network/NETWORK_MODULE_TLS_VERSION.md](network/NETWORK_MODULE_TLS_VERSION.md) |
| `NETWORK_MODULE_MTLS_ENABLED` | `false` | [network/NETWORK_MODULE_MTLS_ENABLED.md](network/NETWORK_MODULE_MTLS_ENABLED.md) |
| `NETWORK_MODULE_KEY_STORE_PATH` | `not-set` | [network/NETWORK_MODULE_KEY_STORE_PATH.md](network/NETWORK_MODULE_KEY_STORE_PATH.md) |
| `NETWORK_MODULE_KEY_STORE_TYPE` | `PKCS12` when SSL is enabled | [network/NETWORK_MODULE_KEY_STORE_TYPE.md](network/NETWORK_MODULE_KEY_STORE_TYPE.md) |
| `NETWORK_MODULE_TRUST_STORE_PATH` | `not-set` | [network/NETWORK_MODULE_TRUST_STORE_PATH.md](network/NETWORK_MODULE_TRUST_STORE_PATH.md) |
| `NETWORK_MODULE_TRUST_STORE_TYPE` | `PKCS12` when SSL is enabled | [network/NETWORK_MODULE_TRUST_STORE_TYPE.md](network/NETWORK_MODULE_TRUST_STORE_TYPE.md) |
| `NETWORK_MODULE_KEY_STORE_ALIAS` | `not-set` | [network/NETWORK_MODULE_KEY_STORE_ALIAS.md](network/NETWORK_MODULE_KEY_STORE_ALIAS.md) |

The third column links to the detailed contract. Store paths and `NETWORK_MODULE_KEY_STORE_ALIAS` are required only
when `NETWORK_MODULE_SSL_ENABLED=true`; store types are optional then and default to `PKCS12`.

**Loaded in:** Phase 2 (when `MAIN_MODULE_CORE_AUTO_START=true`)

---

## Vault configuration

Controls whether secrets are fetched from HashiCorp Vault and where it lives.

| Variable | Default | File |
|----------|---------|------|
| `VAULT_MODULE_IS_CUSTOM` | `true` | [vault/VAULT_MODULE_IS_CUSTOM.md](vault/VAULT_MODULE_IS_CUSTOM.md) |
| `VAULT_MODULE_USE` | `false` | [vault/VAULT_MODULE_USE.md](vault/VAULT_MODULE_USE.md) |
| `VAULT_MODULE_PROTOCOL` | `https` | [vault/VAULT_MODULE_PROTOCOL.md](vault/VAULT_MODULE_PROTOCOL.md) |
| `VAULT_MODULE_HOST` | no independent default; required when `VAULT_MODULE_USE=true` | [vault/VAULT_MODULE_HOST.md](vault/VAULT_MODULE_HOST.md) |
| `VAULT_MODULE_PORT` | `8200` | [vault/VAULT_MODULE_PORT.md](vault/VAULT_MODULE_PORT.md) |

`VAULT_MODULE_HOST` is required only when `VAULT_MODULE_USE=true`; protocol and port have independent defaults.

**Loaded in:** Phase 2 (when `MAIN_MODULE_CORE_AUTO_START=true`)

---

## Clients configuration

Controls the three built-in `HttpClient`s and default request timeouts.

| Variable | Default | File |
|----------|---------|------|
| `CLIENTS_MODULE_IS_CUSTOM` | `true` | [clients/CLIENTS_MODULE_IS_CUSTOM.md](clients/CLIENTS_MODULE_IS_CUSTOM.md) |
| `BUILD_CUSTOM_HTTP_CLIENT` | `false` | [clients/BUILD_CUSTOM_HTTP_CLIENT.md](clients/BUILD_CUSTOM_HTTP_CLIENT.md) |
| `CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `CUSTOM_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md](clients/CUSTOM_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_DEFAULT_HTTP_CLIENT` | `true` | [clients/BUILD_DEFAULT_HTTP_CLIENT.md](clients/BUILD_DEFAULT_HTTP_CLIENT.md) |
| `DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `DEFAULT_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md](clients/DEFAULT_HTTP_CLIENT_TLS_VERSION.md) |
| `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT` | `false` | [clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md](clients/BUILD_TRUST_EVERY_ONE_HTTP_CLIENT.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE` | `false` (second opt-in) | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_OVERRIDE.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS` | `5000` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION` | `TLSv1.3` | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION.md) |
| `HTTP_REQUESTS_TIME_OUT_MS` | `30000` | [clients/HTTP_REQUESTS_TIME_OUT_MS.md](clients/HTTP_REQUESTS_TIME_OUT_MS.md) |
| `HTTP_RESPONSE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | [clients/HTTP_RESPONSE_MAX_BODY_BYTES.md](clients/HTTP_RESPONSE_MAX_BODY_BYTES.md) |
| `HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES` | `1073741824` (1 GiB) | [clients/HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md](clients/HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md) |
| `CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED` | `true` | [clients/CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md](clients/CUSTOM_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED` | `true` | [clients/DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md](clients/DEFAULT_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED` | `false` (opt-in) | [clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md](clients/TRUST_EVERY_ONE_HTTP_CLIENT_FALLBACK_ENABLED.md) |
| `HTTP_REQUESTS_RETRY_DELAY_MS` | `0` | [clients/HTTP_REQUESTS_RETRY_DELAY_MS.md](clients/HTTP_REQUESTS_RETRY_DELAY_MS.md) |
| `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` | `0` | [clients/HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md](clients/HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) |
| `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS` | `0` | [clients/HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md](clients/HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) |
| `HTTP_REQUESTS_RETRY_JITTER_MS` | `0` | [clients/HTTP_REQUESTS_RETRY_JITTER_MS.md](clients/HTTP_REQUESTS_RETRY_JITTER_MS.md) |
| `HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES` | empty (all stages) | [clients/HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](clients/HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) |
| `HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS` | `false` (opt-in) | [clients/HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS.md](clients/HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS.md) |
| `HTTP_BODY_READER_POOL_SIZE` | `4` (clamped 1–64) | [clients/HTTP_BODY_READER_POOL_SIZE.md](clients/HTTP_BODY_READER_POOL_SIZE.md) |
| `HTTP_BODY_READER_QUEUE_CAPACITY` | `256` | [clients/HTTP_BODY_READER_QUEUE_CAPACITY.md](clients/HTTP_BODY_READER_QUEUE_CAPACITY.md) |
| `HTTP_BODY_READER_WAIT_ENABLED` | `false` (opt-in) | [clients/HTTP_BODY_READER_WAIT_ENABLED.md](clients/HTTP_BODY_READER_WAIT_ENABLED.md) |
| `HTTP_BODY_READER_WAIT_MILLIS` | `0` | [clients/HTTP_BODY_READER_WAIT_MILLIS.md](clients/HTTP_BODY_READER_WAIT_MILLIS.md) |
| `HTTP_BODY_READER_SHUTDOWN_DRAIN_MS` | `5000` | [clients/HTTP_BODY_READER_SHUTDOWN_DRAIN_MS.md](clients/HTTP_BODY_READER_SHUTDOWN_DRAIN_MS.md) |
| `HTTP_CLIENT_PROTOCOLS` | `h2,http/1.1` | [clients/HTTP_CLIENT_PROTOCOLS.md](clients/HTTP_CLIENT_PROTOCOLS.md) |
| `HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS` | `5` | [clients/HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS.md](clients/HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS.md) |
| `HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS` | `300000` | [clients/HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS.md](clients/HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS.md) |
| `HTTP_CLIENT_MAX_REQUESTS` | `64` | [clients/HTTP_CLIENT_MAX_REQUESTS.md](clients/HTTP_CLIENT_MAX_REQUESTS.md) |
| `HTTP_CLIENT_MAX_REQUESTS_PER_HOST` | `5` | [clients/HTTP_CLIENT_MAX_REQUESTS_PER_HOST.md](clients/HTTP_CLIENT_MAX_REQUESTS_PER_HOST.md) |
| `HTTP_CLIENT_ASYNC_POOL_SIZE` | `16` (max `1024`) | [clients/HTTP_CLIENT_ASYNC_POOL_SIZE.md](clients/HTTP_CLIENT_ASYNC_POOL_SIZE.md) |
| `HTTP_CLIENT_READ_TIMEOUT_MS` | `0` (disabled) | [clients/HTTP_CLIENT_READ_TIMEOUT_MS.md](clients/HTTP_CLIENT_READ_TIMEOUT_MS.md) |
| `HTTP_CLIENT_WRITE_TIMEOUT_MS` | `0` (disabled) | [clients/HTTP_CLIENT_WRITE_TIMEOUT_MS.md](clients/HTTP_CLIENT_WRITE_TIMEOUT_MS.md) |
| `HTTP_CLIENT_CALL_TIMEOUT_MS` | `0` (disabled) | [clients/HTTP_CLIENT_CALL_TIMEOUT_MS.md](clients/HTTP_CLIENT_CALL_TIMEOUT_MS.md) |
| `HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE` | `false` | [clients/HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE.md](clients/HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE.md) |
| `HTTP_CLIENT_REDIRECT_POLICY` | `NEVER` | [clients/HTTP_CLIENT_REDIRECT_POLICY.md](clients/HTTP_CLIENT_REDIRECT_POLICY.md) |
| `HTTP_CLIENT_REQUEST_MAX_BODY_BYTES` | `1073741824` (1 GiB) | [clients/HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md](clients/HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md) |

Per-client values are required only when that client is enabled.

**Loaded in:** Phase 2 (when `MAIN_MODULE_CORE_AUTO_START=true`)

---

## Runtime resilience configuration

Shared knobs of `RuntimeResilienceConfigurationsModule` (lifecycle-hardening c-01): the
degraded-state heap probe plus knobs consumed by the c-02 emergency memory reserve, the
c-03 admission policy, the c-04 async logging pipeline, the c-05 secret input
lane, and the c-06 secret redaction pipeline. All
variables are optional; a single invalid value fails the whole module build. Effective
values are printed by the `$ res-stats` terminal command. `$ var-set` + `$ rb-modules`
applies without a restart for every knob EXCEPT `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES`,
which is committed once at bootstrap and requires a restart.

### Degraded-state probe

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT` | `70` | [runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md](runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` | `3` | [runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md](runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS` | `30000` | [runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md](runtime-resilience/RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT` | `85` | [runtime-resilience/RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md](runtime-resilience/RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md) |

### Admission control (consumed by `DefaultAdmissionPolicyModule` / `ControlPlaneCommandIds`, c-03)

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` | `0` | [runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_ADMISSION_ENABLED` | `true` | [runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_ENABLED.md](runtime-resilience/RUNTIME_RESILIENCE_ADMISSION_ENABLED.md) |
| `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS` | *(empty)* | [runtime-resilience/RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md](runtime-resilience/RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md) |

### Emergency memory reserve (consumed by `MemoryReserveModule`, c-02)

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES` | `4194304` | [runtime-resilience/RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md](runtime-resilience/RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md) |

Committed once at bootstrap — NOT reloadable (restart required).

### Async logging lock discipline (consumed by `AsyncFileLogSinkModule` / `BoundedConsoleLogSinkModule` / `AsyncLogRouteDispatcher`, c-04)

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` | `250` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS` | `60000` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED` | `true` | [runtime-resilience/RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md](runtime-resilience/RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED` | `true` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_MAX_ROUTES` | `32` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY` | `1024` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md) |
| `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY` | `8192` | [runtime-resilience/RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md](runtime-resilience/RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md) |

### Secret lifecycle (consumed by `SecretRedactionInterceptor` / `LogOutputModule` redaction paths, c-06)

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED` | `true` | [runtime-resilience/RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md](runtime-resilience/RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md) |

### Secret input lane (consumed by `SecretInputModule.readSecret` / `CommandInputStreamModule.writeSecret`, c-05)

| Variable | Default | File |
|----------|---------|------|
| `RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH` | `1024` | [runtime-resilience/RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md](runtime-resilience/RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md) |

**Loaded in:** Phase 1 (always)

---

## Variables configuration

Knobs of `VariablesConfigurationsModule` — the shared bound module for the
variables and `.conf` configuration machinery itself: the residency caps of
the static registries (`VarFileParserRegistry`, `DotConfSpecRegistry`,
`DotConfOverlay`) and the default var-source precedence chain. All variables
are optional; there is no `*_IS_CUSTOM` switch — the builder parses the four
values directly, all-or-nothing. Effective values are printed by the
`$ var-stats` terminal command. `$ var-set` + `$ rb-modules` applies new
bounds to every LATER registration/scan; `VARIABLES_PRECEDENCE_ORDER` is
consumed by `CoreVarBootstrap` at bootstrap merge time (active args/env
layers only) and is overridden by the explicit `--config-order` directive.
Directory index: [variables/README.md](variables/README.md).

| Variable | Default | File |
|----------|---------|------|
| `VARIABLES_MAX_FILE_PARSERS` | `32` | [variables/VARIABLES_MAX_FILE_PARSERS.md](variables/VARIABLES_MAX_FILE_PARSERS.md) |
| `VARIABLES_MAX_DOTCONF_SPECS` | `8` | [variables/VARIABLES_MAX_DOTCONF_SPECS.md](variables/VARIABLES_MAX_DOTCONF_SPECS.md) |
| `VARIABLES_MAX_SCAN_DEPTH` | `2` | [variables/VARIABLES_MAX_SCAN_DEPTH.md](variables/VARIABLES_MAX_SCAN_DEPTH.md) |
| `VARIABLES_PRECEDENCE_ORDER` | `args,file,env` | [variables/VARIABLES_PRECEDENCE_ORDER.md](variables/VARIABLES_PRECEDENCE_ORDER.md) |

Validation gates: the three `MAX_*` bounds must be `>= 1`;
`VARIABLES_PRECEDENCE_ORDER` must be a comma-separated list of the var
sources `{args,file,env}` — any non-empty subset, highest precedence first,
no duplicates.

**Loaded in:** Phase 1 (always) — built as the `variables-configurations-module`
basic module.

---

## Secrets

Secrets are never given defaults. They are required only for the active secret-loading path.

| Variable | Required when | File |
|----------|---------------|------|
| `NETWORK_MODULE_KEY_STORE_PWD` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=false` | [secrets/NETWORK_MODULE_KEY_STORE_PWD.md](secrets/NETWORK_MODULE_KEY_STORE_PWD.md) |
| `NETWORK_MODULE_TRUST_STORE_PWD` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=false` | [secrets/NETWORK_MODULE_TRUST_STORE_PWD.md](secrets/NETWORK_MODULE_TRUST_STORE_PWD.md) |
| `VAULT_MODULE_SECRET_PATH` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true` | [secrets/VAULT_MODULE_SECRET_PATH.md](secrets/VAULT_MODULE_SECRET_PATH.md) |
| `VAULT_MODULE_SECRET_TOKEN` | `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true` | [secrets/VAULT_MODULE_SECRET_TOKEN.md](secrets/VAULT_MODULE_SECRET_TOKEN.md) |

**Loaded in:** Phase 2, by `DataLoadControllerModule`. Vault coordinate secrets are consumed by the
remote loader and removed from memory after successful loading.

**Last verified:** 2.1.0-SNAPSHOT — 2027-01-01
