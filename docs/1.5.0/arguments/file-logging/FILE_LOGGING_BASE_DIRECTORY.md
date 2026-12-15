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

Base directory below which core creates the active `current-run` folder and its date-index archive
folders. Core creates the directory hierarchy when missing. The process user must be able to
create and write below this path.

One base directory must belong to exactly one application instance. Otherwise one instance can
interpret another instance's active `current-run` folder as an interrupted run and rename it during
startup recovery.

Changing this variable through `$ rb-config` is a lifecycle change. When file logging is
enabled and the replacement controller starts successfully, file logging restarts in the new
location; when file logging is disabled or the replacement startup fails, no new usable run folder
results. See [../../components/FileLogging.md](../../components/FileLogging.md) for the exact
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
| `FileLoggingConfigurationsBuilder` | `tryToBuild()` / `validateInputArgs()` — reads through `Environment.parseString()` |
| `FileLoggingController` | `startWithResult()` — base creation, recovery scan, run-folder allocation |

## Stored in

`FileLoggingConfigurations.FILE_LOGGING_BASE_DIRECTORY`

## Related variables

- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md)
