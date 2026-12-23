# Runtime resilience variables (`RUNTIME_RESILIENCE_*`)

One file per environment variable consumed by `RuntimeResilienceConfigurationsModuleBuilder` —
the shared runtime-resilience knob module (`RuntimeResilienceConfigurationsModule` in
`io.github.dp3510.core.modules`, lifecycle-hardening c-01). All variables are optional; missing
or empty values fall back to the documented defaults, and one invalid value fails the whole
module build (all-or-nothing).

The canonical index with types, defaults, and ranges is the
["Runtime resilience configuration" section of ../README.md](../README.md); this page is the
directory-level map of the same files. Effective values are printed by the `$ res-stats`
terminal command (`RuntimeResilienceStatsCommand`).

## Degraded-state probe (consumed by `RuntimeDegradedModeControllerModule`)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT` | [RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md](RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` | [RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT.md) |
| `RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS` | [RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md](RUNTIME_RESILIENCE_RECOVERY_PROBE_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT` | [RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md](RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT.md) |

## Admission control (consumed by `DefaultAdmissionPolicyModule` / `ControlPlaneCommandIds`, c-03)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS` | [RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md](RUNTIME_RESILIENCE_ADMISSION_DEFER_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_ADMISSION_ENABLED` | [RUNTIME_RESILIENCE_ADMISSION_ENABLED.md](RUNTIME_RESILIENCE_ADMISSION_ENABLED.md) |
| `RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS` | [RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md](RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS.md) |

## Async logging lock discipline (consumed by `AsyncFileLogSinkModule` / `BoundedConsoleLogSinkModule` / `AsyncLogRouteDispatcher`, c-04)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS` | [RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md](RUNTIME_RESILIENCE_LOG_ENQUEUE_TIMEOUT_MS.md) |
| `RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS` | [RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md](RUNTIME_RESILIENCE_LOG_SATURATION_REPORT_INTERVAL_MS.md) |
| `RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED` | [RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md](RUNTIME_RESILIENCE_CONSOLE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED` | [RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md](RUNTIME_RESILIENCE_LOG_ROUTE_ASYNC_ENABLED.md) |
| `RUNTIME_RESILIENCE_LOG_MAX_ROUTES` | [RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md](RUNTIME_RESILIENCE_LOG_MAX_ROUTES.md) |
| `RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY` | [RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_ROUTE_QUEUE_CAPACITY.md) |
| `RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY` | [RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md](RUNTIME_RESILIENCE_LOG_QUEUE_CAPACITY.md) |

## Emergency memory reserve (consumed by `MemoryReserveModule`, c-02)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES` | [RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md](RUNTIME_RESILIENCE_OOM_MEMORY_RESERVE_BYTES.md) |

Committed once at bootstrap — NOT reloadable (restart required).

## Secret lifecycle (consumed by `SecretRedactionInterceptor` / `LogOutputModule` redaction paths, c-06)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED` | [RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md](RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED.md) |

## Secret input lane (consumed by `SecretInputModule.readSecret` / `CommandInputStreamModule.writeSecret`, c-05)

| Variable | File |
|----------|------|
| `RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH` | [RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md](RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH.md) |

**Last verified:** 2.0.0 — 2026-12-23

