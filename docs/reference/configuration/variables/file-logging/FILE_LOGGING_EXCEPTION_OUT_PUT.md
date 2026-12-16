# FILE_LOGGING_EXCEPTION_OUT_PUT

## Name

`FILE_LOGGING_EXCEPTION_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables writing of `ProcessingResult` entries with the `LogStatus.EXCEPTION` status to
run log files. Every status has its own file toggle, independent from the console-side
`DEBUGGING_MODULE_EXCEPTION_OUT_PUT` toggle: `EXCEPTION` can be written to a file even when it is muted in the
console, and console output does not activate file output on its own.

An invalid non-empty value fails the file-logging configuration build. Output-toggle-only changes
applied through `$ rb-modules` take effect in the active sink without restarting the run
folder.

## Example

```bash
export FILE_LOGGING_EXCEPTION_OUT_PUT=false
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ProcessingResult` | `isFileOutPutEnabled()` — emission gate |
| `FileLogSinkModule` | `isEnabled()` — sink gate |

## Stored in

`FileLoggingModule.FILE_LOGGING_EXCEPTION_OUT_PUT`

## Related variables

- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md), [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
