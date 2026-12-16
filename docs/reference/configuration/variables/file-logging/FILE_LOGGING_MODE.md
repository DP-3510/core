# FILE_LOGGING_MODE

## Name

`FILE_LOGGING_MODE`

## Type

**String** — one of `ALL_IN_ONE`, `PER_TYPE`, or `MIXED`. The value is uppercased before
validation, so mixed-case spellings such as `mixed` are accepted and stored uppercase.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`ALL_IN_ONE`

## Purpose

Selects how status-carrying entries are distributed across log files:

- `ALL_IN_ONE` — entries with enabled statuses, and entries without a status, are written only to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `PER_TYPE` — entries with enabled statuses are written only to their lowercase per-type file
  (`info.log`, `message.log`, `security.log`, `warning.log`, `error.log`, or `exception.log`);
  entries without a status are written only to `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`;
- `MIXED` — entries with enabled statuses are written both to their per-type file and to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`; entries without a status are written only to
  `FILE_LOGGING_ALL_IN_ONE_FILE_NAME`.

Any other non-empty value fails the file-logging configuration build, even when file logging is
disabled; a missing or empty value falls back to the default `ALL_IN_ONE`. Changing this variable
through `$ rb-modules` is a lifecycle change. When file logging is enabled and the replacement
controller starts successfully, file logging restarts in a new run folder; when file logging is
disabled or the replacement startup fails, no new usable run folder results. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact branch behavior.

## Example

```bash
export FILE_LOGGING_MODE=MIXED
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseString()`, uppercases the value |
| `FileLogSinkModule` | `fetchFileNames()` — per-entry file routing |

## Stored in

`FileLoggingModule.FILE_LOGGING_MODE`

## Related variables

- [FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
