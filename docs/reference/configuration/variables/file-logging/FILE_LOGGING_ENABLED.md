# FILE_LOGGING_ENABLED

## Name

`FILE_LOGGING_ENABLED`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

File-logging configuration

## Required when

Optional in Phase 1. When `false`, the other file-logging variables are not required, but supplied
values are still parsed, validated, and stored: an invalid non-empty mode, file name, or boolean
can fail the file-logging configuration build even while file logging is disabled.

## Default

`false`

## Purpose

Master switch for persistent file logging. When `true`, core creates an app-session directory and a
`current-run` date-session folder below `FILE_LOGGING_BASE_DIRECTORY` at bootstrap and writes enabled
`ProcessingResult` entries into run
log files. When `false`, file-logging startup is a successful no-op and no directory is created.

A rebuild that switches this variable is a lifecycle change: enabling file logging starts a new run
folder, and disabling it gracefully archives the active run folder. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact lifecycle.

## Example

```bash
export FILE_LOGGING_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `FileLoggingControllerModule` | `start()` — disabled modules start as a successful no-op |
| `ProcessingResult` | `isFileOutPutEnabled()` — emission gate |
| `FileLogSinkModule` | `write()` — sink gate |
| `BuildModulesCommand` | `restartFileLoggingIfNeeded()` — lifecycle decision |

## Stored in

`FileLoggingModule.FILE_LOGGING_ENABLED`

## Related variables

- [FILE_LOGGING_BASE_DIRECTORY.md](FILE_LOGGING_BASE_DIRECTORY.md) — required when this variable is `true`
- [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
