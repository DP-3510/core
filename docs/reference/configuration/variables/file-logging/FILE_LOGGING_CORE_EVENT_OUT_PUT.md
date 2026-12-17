# FILE_LOGGING_CORE_EVENT_OUT_PUT

## Name

`FILE_LOGGING_CORE_EVENT_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables writing of `LogEventCategory.CORE` events to run log files.
CORE-category events are core-infrastructure management/security audit events
(registry operations, root-protection mode selection, module-registry management
operations, lifecycle state changes, shutdown steps, and token lifecycle events).

This toggle is **orthogonal to the per-status `FILE_LOGGING_*_OUT_PUT` toggles**:
a CORE-category event is written only to `FILE_LOGGING_CORE_EVENT_FILE_NAME`
(default `core-events.log`) in **every** `FILE_LOGGING_MODE` — never mixed into
`core.log` or the per-type files — and is never gated by
`FILE_LOGGING_WARNING_OUT_PUT` or any other severity toggle. It is the
category counterpart of `FILE_LOGGING_CORE_OUT_PUT`, which gates the
`LogStatus.CORE` *severity* (see
[../../../conventions/result-statuses.md](../../../conventions/result-statuses.md)).

CORE-category file writes flush immediately so management/security events reach
the audit file even when the process dies before the buffered flush threshold.
File output additionally requires `FILE_LOGGING_ENABLED=true` and
`FILE_LOGGING_BASE_DIRECTORY`.

An invalid non-empty value fails the file-logging configuration build.

## Example

```bash
export FILE_LOGGING_CORE_EVENT_OUT_PUT=false
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `FileLoggingModule` | `FILE_LOGGING_CORE_EVENT_OUT_PUT` field |
| `FileLogSinkModule` | `writeCoreEvent()` — dedicated-channel gate |

## Stored in

`FileLoggingModule.FILE_LOGGING_CORE_EVENT_OUT_PUT`

## Related variables

- [FILE_LOGGING_CORE_OUT_PUT.md](FILE_LOGGING_CORE_OUT_PUT.md) — `LogStatus.CORE` severity toggle
- [FILE_LOGGING_CORE_EVENT_FILE_NAME.md](FILE_LOGGING_CORE_EVENT_FILE_NAME.md) — dedicated audit file name
- [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md) — distribution mode the dedicated channel ignores
- [DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md](../debugging/DEBUGGING_MODULE_CORE_EVENT_OUT_PUT.md) — console-side category toggle

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
