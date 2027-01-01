# File-logging variables (`FILE_LOGGING_*`)

One file per variable consumed by `FileLoggingModuleBuilder` — optional persistent file logging. Disabled by default; when enabled `FILE_LOGGING_BASE_DIRECTORY` is required and core never picks an implicit path. All variables are optional.

The canonical index with types, defaults, and validation gates is the
[consolidated configuration reference](../../README.md); the
per-variable directory index is [../README.md](../README.md). Feature guide: [../../../core/logging/](../../../../core/logging/README.md) and the per-class page [../../../core/logging/FileLogging.md](../../../../core/logging/FileLogging.md).

Controls optional persistent file logging. File logging is disabled by default. When enabled,
`FILE_LOGGING_BASE_DIRECTORY` is required; core intentionally does not choose an implicit path.

| Variable | Default | File |
|----------|---------|------|
| `FILE_LOGGING_IS_CUSTOM` | `true` | [FILE_LOGGING_IS_CUSTOM.md](FILE_LOGGING_IS_CUSTOM.md) |
| `FILE_LOGGING_ENABLED` | `false` | [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md) |
| `FILE_LOGGING_BASE_DIRECTORY` | `not-set` | [FILE_LOGGING_BASE_DIRECTORY.md](FILE_LOGGING_BASE_DIRECTORY.md) |
| `FILE_LOGGING_MODE` | `ALL_IN_ONE` | [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md) |
| `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` | `core.log` | [FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md) |
| `FILE_LOGGING_CORE_OUT_PUT` | `true` | [FILE_LOGGING_CORE_OUT_PUT.md](FILE_LOGGING_CORE_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_OUT_PUT` | `true` | [FILE_LOGGING_CORE_EVENT_OUT_PUT.md](FILE_LOGGING_CORE_EVENT_OUT_PUT.md) |
| `FILE_LOGGING_CORE_EVENT_FILE_NAME` | `core-events.log` | [FILE_LOGGING_CORE_EVENT_FILE_NAME.md](FILE_LOGGING_CORE_EVENT_FILE_NAME.md) |
| `FILE_LOGGING_INFO_OUT_PUT` | `false` | [FILE_LOGGING_INFO_OUT_PUT.md](FILE_LOGGING_INFO_OUT_PUT.md) |
| `FILE_LOGGING_MESSAGE_OUT_PUT` | `true` | [FILE_LOGGING_MESSAGE_OUT_PUT.md](FILE_LOGGING_MESSAGE_OUT_PUT.md) |
| `FILE_LOGGING_SECURITY_OUT_PUT` | `true` | [FILE_LOGGING_SECURITY_OUT_PUT.md](FILE_LOGGING_SECURITY_OUT_PUT.md) |
| `FILE_LOGGING_WARNING_OUT_PUT` | `true` | [FILE_LOGGING_WARNING_OUT_PUT.md](FILE_LOGGING_WARNING_OUT_PUT.md) |
| `FILE_LOGGING_ERROR_OUT_PUT` | `true` | [FILE_LOGGING_ERROR_OUT_PUT.md](FILE_LOGGING_ERROR_OUT_PUT.md) |
| `FILE_LOGGING_EXCEPTION_OUT_PUT` | `true` | [FILE_LOGGING_EXCEPTION_OUT_PUT.md](FILE_LOGGING_EXCEPTION_OUT_PUT.md) |
| `FILE_LOGGING_TERMINAL_CAPTURE` | `true` | [FILE_LOGGING_TERMINAL_CAPTURE.md](FILE_LOGGING_TERMINAL_CAPTURE.md) |
| `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` | `terminal-session.log` | [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md](FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md) |
| `FILE_LOGGING_TASK_LOGS_ENABLED` | `true` | [FILE_LOGGING_TASK_LOGS_ENABLED.md](FILE_LOGGING_TASK_LOGS_ENABLED.md) |
| `FILE_LOGGING_TASKS_DIRECTORY_NAME` | `tasks` | [FILE_LOGGING_TASKS_DIRECTORY_NAME.md](FILE_LOGGING_TASKS_DIRECTORY_NAME.md) |
| `FILE_LOGGING_RETENTION_ENABLED` | `false` | [FILE_LOGGING_RETENTION_ENABLED.md](FILE_LOGGING_RETENTION_ENABLED.md) |
| `FILE_LOGGING_RETENTION_KEEP_RUNS` | `0` | [FILE_LOGGING_RETENTION_KEEP_RUNS.md](FILE_LOGGING_RETENTION_KEEP_RUNS.md) |
| `FILE_LOGGING_RETENTION_KEEP_DAYS` | `0` | [FILE_LOGGING_RETENTION_KEEP_DAYS.md](FILE_LOGGING_RETENTION_KEEP_DAYS.md) |
| `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS` | `1000` | [FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md](FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS.md) |
| `FILE_LOGGING_RETENTION_SCAN_LIMIT` | `10000` | [FILE_LOGGING_RETENTION_SCAN_LIMIT.md](FILE_LOGGING_RETENTION_SCAN_LIMIT.md) |

See [core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the run-folder lifecycle,
crash-recovery format, and exact `$ rb-modules` restart behavior.

**Loaded in:** Phase 1 (always)

---

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
