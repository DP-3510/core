# Example — console vs file output

Every emitted `ProcessingResult` log event is routed through the log event
pipeline (`LogEvent` → interceptors → processor → router) and can reach **two
independent channels**: the console (`DEBUGGING_MODULE_*_OUT_PUT` toggles) and
the file sink (`FILE_LOGGING_*_OUT_PUT` toggles). They are gated separately — a
status can be muted on the console and still land in files, and vice versa.

## Channel toggles

| LogStatus | Console env var (`DebuggingModuleBuilder`) | Default | File env var (`FileLoggingModuleBuilder`) | Default |
|-----------|--------------------------------------------|---------|--------------------------------------------|---------|
| `CORE` | `DEBUGGING_MODULE_CORE_OUT_PUT` | `true` | `FILE_LOGGING_CORE_OUT_PUT` | `true` |
| `LogEventCategory.CORE` events (any `LogStatus`) | `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` | `true` | `FILE_LOGGING_CORE_EVENT_OUT_PUT` → `FILE_LOGGING_CORE_EVENT_FILE_NAME` (`core-events.log`) | `true` |
| `INFO` | `DEBUGGING_MODULE_INFO_OUT_PUT` | `false` | `FILE_LOGGING_INFO_OUT_PUT` | `false` |
| `MESSAGE` | `DEBUGGING_MODULE_MESSAGE_OUT_PUT` | `true` | `FILE_LOGGING_MESSAGE_OUT_PUT` | `true` |
| `SECURITY` | `DEBUGGING_MODULE_SECURITY_OUT_PUT` | `true` | `FILE_LOGGING_SECURITY_OUT_PUT` | `true` |
| `WARNING` | `DEBUGGING_MODULE_WARNING_OUT_PUT` | `true` | `FILE_LOGGING_WARNING_OUT_PUT` | `true` |
| `ERROR` | `DEBUGGING_MODULE_ERROR_OUT_PUT` | `true` | `FILE_LOGGING_ERROR_OUT_PUT` | `true` |
| `EXCEPTION` | `DEBUGGING_MODULE_EXCEPTION_OUT_PUT` | `true` | `FILE_LOGGING_EXCEPTION_OUT_PUT` | `true` |

`DEBUGGING_MODULE_TOGGLE_TIME_HOURS` (default `0`) is an unrelated clock
override for timestamp display — it does not gate output.

Gating note: `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` is an **AND** gate on the
console — a `LogEventCategory.CORE` line reaches the console only when this
toggle **and** the per-status `*_OUT_PUT` toggle for the event's `LogStatus`
are both enabled. On the file side CORE-category events use a dedicated
channel: `FILE_LOGGING_CORE_EVENT_OUT_PUT` alone decides whether they are
written to `FILE_LOGGING_CORE_EVENT_FILE_NAME` (`core-events.log` by default)
in every `FILE_LOGGING_MODE`.

## Example A — verbose console, quiet files

Batch job that prints everything to the operator but keeps only warnings and
above in the persistent logs:

```bash
# console: everything on
export DEBUGGING_MODULE_CORE_OUT_PUT=true
export DEBUGGING_MODULE_INFO_OUT_PUT=true
export DEBUGGING_MODULE_MESSAGE_OUT_PUT=true
export DEBUGGING_MODULE_SECURITY_OUT_PUT=true
export DEBUGGING_MODULE_WARNING_OUT_PUT=true
export DEBUGGING_MODULE_ERROR_OUT_PUT=true
export DEBUGGING_MODULE_EXCEPTION_OUT_PUT=true

# files: warnings+ and CORE milestones (INFO and MESSAGE stay off)
export FILE_LOGGING_ENABLED=true
export FILE_LOGGING_BASE_DIRECTORY=./logs
export FILE_LOGGING_CORE_OUT_PUT=true
export FILE_LOGGING_INFO_OUT_PUT=false
export FILE_LOGGING_MESSAGE_OUT_PUT=false
export FILE_LOGGING_SECURITY_OUT_PUT=true
export FILE_LOGGING_WARNING_OUT_PUT=true
export FILE_LOGGING_ERROR_OUT_PUT=true
export FILE_LOGGING_EXCEPTION_OUT_PUT=true
```

Result: `INFO`/`MESSAGE` entries appear on the console only; `WARNING` and
above plus `CORE` milestones appear on both channels. In `ALL_IN_ONE` mode the file sink writes all
enabled statuses to `core.log` — there is no per-status file routing unless
`FILE_LOGGING_MODE=PER_TYPE` or `MIXED` (see
[file-logging-setup.md](file-logging-setup.md)).

## Example B — quiet console, full audit trail

Daemon-style app: keep the console clean but capture everything to files for
later `$ log-audit` review:

```bash
# console: only ERROR/EXCEPTION visible (INFO already off by default)
export DEBUGGING_MODULE_CORE_OUT_PUT=false
export DEBUGGING_MODULE_INFO_OUT_PUT=false
export DEBUGGING_MODULE_MESSAGE_OUT_PUT=false
export DEBUGGING_MODULE_SECURITY_OUT_PUT=false
export DEBUGGING_MODULE_WARNING_OUT_PUT=false
export DEBUGGING_MODULE_ERROR_OUT_PUT=true
export DEBUGGING_MODULE_EXCEPTION_OUT_PUT=true

# files: full trail
export FILE_LOGGING_ENABLED=true
export FILE_LOGGING_BASE_DIRECTORY=./logs
export FILE_LOGGING_MODE=MIXED
export FILE_LOGGING_CORE_OUT_PUT=true
export FILE_LOGGING_INFO_OUT_PUT=true
export FILE_LOGGING_MESSAGE_OUT_PUT=true
export FILE_LOGGING_SECURITY_OUT_PUT=true
export FILE_LOGGING_WARNING_OUT_PUT=true
export FILE_LOGGING_ERROR_OUT_PUT=true
export FILE_LOGGING_EXCEPTION_OUT_PUT=true
```

`MIXED` writes each enabled status to its per-type file (`core.log` for `CORE`,
`info.log`, `message.log`, …) **and** the all-in-one file; `CORE`, `ERROR`,
`EXCEPTION`/`SECURITY` lines flush immediately, other lines flush every 10
(`FileLogSinkModule`).

## Verification

- Console toggles alone do nothing to files — `FileLogSinkModule` reads only
  `FILE_LOGGING_*_OUT_PUT` fields, and `LogEventProcessorModule` applies the
  `DebuggingModule` toggles to the console channel.
- Both toggle families are parsed by their env builders; unparsable booleans
  fail the respective module build.
- File-side toggles are runtime-rebuildable: `$ rb-modules` pushes
  output-toggle-only changes into the live sink without a restart; lifecycle
  variables (`FILE_LOGGING_ENABLED`, `BASE_DIRECTORY`, `MODE`, file/dir names,
  task-log settings) restart file logging — see
  [FileLogging.md](../FileLogging.md#rebuild-behavior--rb-modules).

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
