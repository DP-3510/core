# FILE_LOGGING_CORE_EVENT_FILE_NAME

## Name

`FILE_LOGGING_CORE_EVENT_FILE_NAME`

## Type

**String** — a plain file name.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`core-events.log`

## Purpose

File name of the dedicated audit channel for `LogEventCategory.CORE` events —
core-infrastructure management/security audit events (registry operations,
root-protection mode selection, module-registry management operations, lifecycle
state changes, shutdown steps, and token lifecycle events).

The file is created inside the current run folder
(`<base>/<app-session>/current-run/`) and receives CORE-category lines in **every**
`FILE_LOGGING_MODE` (`ALL_IN_ONE`, `PER_TYPE`, `MIXED`): the dedicated channel is
never mixed into `core.log` or the per-status files. Writes are gated by
`FILE_LOGGING_CORE_EVENT_OUT_PUT` and flushed immediately.

Validation: the name must not contain `/` or `\`, must not be `.` or `..`, and
must differ from both `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` and
`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`; an invalid value fails the
file-logging configuration build. Core owns the `.log` suffix: a configured name without it (any letter case) is normalized by appending `.log` before the differ-checks and storage, so `name` and `name.log` resolve to the same file.

## Example

```bash
export FILE_LOGGING_CORE_EVENT_FILE_NAME=core-audit.log
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseString()` + `isValidFileName` |
| `FileLoggingModule` | `FILE_LOGGING_CORE_EVENT_FILE_NAME` field |
| `FileLogSinkModule` | `writeCoreEvent()` — `writeToFile` target |

## Stored in

`FileLoggingModule.FILE_LOGGING_CORE_EVENT_FILE_NAME`

## Related variables

- [FILE_LOGGING_CORE_EVENT_OUT_PUT.md](FILE_LOGGING_CORE_EVENT_OUT_PUT.md) — dedicated-channel toggle
- [FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md), [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md](FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md) — names it must differ from
- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md), [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
