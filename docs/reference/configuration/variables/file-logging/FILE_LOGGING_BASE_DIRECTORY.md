# FILE_LOGGING_BASE_DIRECTORY

## Name

`FILE_LOGGING_BASE_DIRECTORY`

## Type

**String** — filesystem path, absolute or relative to the process working directory.

## Category

File-logging configuration

## Required when

Required only when `FILE_LOGGING_ENABLED=true`. A missing, empty, or `not-set` value then fails the
file-logging configuration build; core intentionally does not choose an implicit path. When file
logging is disabled, the value is optional and unused.

## Default

`not-set`

## Purpose

Base directory below which core creates one app-session directory per run
(`<app-slug>-<yyyy.MM.dd-HHmmss>`, derived from `MAIN_MODULE_APP_NAME`) and, inside it, the active
`current-run` date-session folder and its `yyyy.MM.dd-NN` archive folders. Core creates the
directory hierarchy when missing. The process user must be able to
create and write below this path.

One base directory must belong to exactly one application instance. Otherwise one instance can
interpret another instance's active `current-run` folder as an interrupted run and rename it during
startup recovery.

Changing this variable through `$ rb-modules` is a lifecycle change. When file logging is
enabled and the replacement controller starts successfully, file logging restarts in the new
location; when file logging is disabled or the replacement startup fails, no new usable run folder
results. See [core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact
branch behavior.

## Example

```bash
export FILE_LOGGING_BASE_DIRECTORY=./logs
```

`./logs` is a neutral relative example; production installations normally choose an explicit
application-writable location.

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseString()` |
| `FileLoggingControllerModule` | `start()` — base creation, recovery scan, run-folder allocation |

## Stored in

`FileLoggingModule.FILE_LOGGING_BASE_DIRECTORY`

## Related variables

- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
