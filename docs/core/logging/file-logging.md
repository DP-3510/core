# File logging configuration

File logging is the `FileLoggingModule` feature: it persists `ProcessingResult` output to
run-specific files below `FILE_LOGGING_BASE_DIRECTORY`. It is **disabled by default**; enabling it
makes the base directory mandatory. Console output toggles and file output toggles are independent —
a status can be muted on the console and still written to files, and vice versa.

## Configuration surface

Every file-logging variable has its own contract page under
[reference/configuration/variables/file-logging/](../../reference/configuration/variables/file-logging/), indexed from the
[variables index](../../reference/configuration/variables/README.md#file-logging-configuration):

| Group | Variables |
|-------|-----------|
| Enablement | `FILE_LOGGING_ENABLED`, `FILE_LOGGING_BASE_DIRECTORY` |
| Layout | `FILE_LOGGING_MODE`, `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`, `FILE_LOGGING_TASK_LOGS_ENABLED`, `FILE_LOGGING_TASKS_DIRECTORY_NAME` |
| Terminal capture | `FILE_LOGGING_TERMINAL_CAPTURE`, `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` |
| Per-status file toggles | `FILE_LOGGING_CORE_OUT_PUT`, `FILE_LOGGING_INFO_OUT_PUT`, `FILE_LOGGING_MESSAGE_OUT_PUT`, `FILE_LOGGING_SECURITY_OUT_PUT`, `FILE_LOGGING_WARNING_OUT_PUT`, `FILE_LOGGING_ERROR_OUT_PUT`, `FILE_LOGGING_EXCEPTION_OUT_PUT` |
| Core-events channel | `FILE_LOGGING_CORE_EVENT_OUT_PUT`, `FILE_LOGGING_CORE_EVENT_FILE_NAME` — dedicated `core-events.log` file for `LogEventCategory.CORE` events in every `FILE_LOGGING_MODE` |
| Retention | `FILE_LOGGING_RETENTION_ENABLED`, `FILE_LOGGING_RETENTION_KEEP_RUNS`, `FILE_LOGGING_RETENTION_KEEP_DAYS`, `FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS`, `FILE_LOGGING_RETENTION_SCAN_LIMIT` — opt-in pruning of old app-session directories (default off; see [FileLogging.md](FileLogging.md#log-retention)) |

Minimal example:

```bash
FILE_LOGGING_ENABLED=true
FILE_LOGGING_BASE_DIRECTORY=./logs
FILE_LOGGING_MODE=ALL_IN_ONE
FILE_LOGGING_ALL_IN_ONE_FILE_NAME=core.log
```

Invalid values — an unparsable boolean, an unsupported mode, an invalid file or directory name, or
a missing base directory while enabled — fail the file-logging configuration build instead of
silently falling back.

## Output modes

`FILE_LOGGING_MODE` accepts exactly three values (case-insensitive):

- `ALL_IN_ONE` — all enabled entries go to the single all-in-one file;
- `PER_TYPE` — one file per enabled status (`core.log` for `CORE`, `info.log`, `message.log`, `security.log`,
  `warning.log`, `error.log`, `exception.log`);
- `MIXED` — enabled entries go to both their per-type file and the all-in-one file.

## Lifecycle and rebuilds

The tree layout (app-session → date-session, `current-run` → `yyyy.MM.dd-NN` / `!yyyy.MM.dd-NN`)
is documented in [README.md](README.md) and specified in
[FileLogging.md](FileLogging.md#session-directory-lifecycle). Changing a
lifecycle variable through `$ rb-modules` stops and restarts file logging with a fresh
app-session and date-session tree; output-toggle-only changes are pushed into the live sink
without a restart. Retention knobs (`FILE_LOGGING_RETENTION_*`) are lifecycle-neutral: a
retention-only change takes the same in-place update path and re-applies the pruning pass
immediately when the effective policy changed. The exact rebuild ordering is in
[FileLogging.md](FileLogging.md#rebuild-behavior--rb-modules).

## Related

- [FileLogging.md](FileLogging.md) — authoritative behavior: session
  lifecycle, output routing, flush discipline, terminal capture, rebuild internals
- [guides/logging-and-diagnostics.md](../../guides/logging-and-diagnostics.md#file-logging) — usage
  walkthrough including per-task logs and output toggles
- [per-task-logs.md](per-task-logs.md) — the `tasks/` subdirectory governed by
  `FILE_LOGGING_TASK_LOGS_ENABLED` / `FILE_LOGGING_TASKS_DIRECTORY_NAME`
- [audit.md](audit.md) — reviewing the produced files with `$ log-sessions` / `$ log-audit`

**Last verified:** 2.1.0-SNAPSHOT — 2026-12-30
