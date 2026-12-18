# FILE_LOGGING_ALL_IN_ONE_FILE_NAME

## Name

`FILE_LOGGING_ALL_IN_ONE_FILE_NAME`

## Type

**String** — plain file name without path separators.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`core.log`

## Purpose

File name of the combined log file inside the run folder. It receives every written entry in
`ALL_IN_ONE` mode, every written entry in addition to the per-type files in `MIXED` mode, and all
entries without a status in every mode.

A missing or empty value falls back to the default `core.log`. A non-empty value must not contain
`/` or `\` and must not be `.` or `..`; otherwise the file-logging configuration build fails.
Per-type file names are fixed (`info.log`, `message.log`, `security.log`, `warning.log`,
`error.log`, `exception.log`). In `MIXED` mode an entry is written only once when its per-type
file name happens to equal this value; choosing a name outside the fixed per-type set keeps the
combined file separate from every per-type file. Core owns the `.log` suffix: a configured name without it (any letter case) is normalized by appending `.log` before the differ-checks and storage, so `name` and `name.log` resolve to the same file.

Changing this variable through `$ rb-modules` is a lifecycle change. When file logging is
enabled and the replacement controller starts successfully, file logging restarts in a new run
folder; when file logging is disabled or the replacement startup fails, no new usable run folder
results. See [core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact
branch behavior.

## Example

```bash
export FILE_LOGGING_ALL_IN_ONE_FILE_NAME=application.log
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseString()` |
| `FileLogSinkModule` | `fetchFileNames()` — combined-file target and duplicate-write suppression |

## Stored in

`FileLoggingModule.FILE_LOGGING_ALL_IN_ONE_FILE_NAME`

## Related variables

- [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
