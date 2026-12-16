# FILE_LOGGING_TASK_LOGS_ENABLED

## Name

`FILE_LOGGING_TASK_LOGS_ENABLED`

## Type

**Boolean** — `true` or `false`; missing or empty values fall back to the default.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Master switch for per-task file logging. When `true` and file logging is enabled, core creates the
tasks directory (named by `FILE_LOGGING_TASKS_DIRECTORY_NAME`, default `tasks`) inside the active
date-session directory and task-logging writers may persist one log file per executed task — plus
optional per-task performance files — below it.

When `false`, the tasks directory is not created at all and per-task file output is disabled; the
session log files and terminal session capture are unaffected.

Changing this variable through `$ rb-modules` is a lifecycle change: it is part of the
run-folder layout, so file logging stops and restarts with a fresh app-session and date-session
tree. See [core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact branch
behavior.

## Example

```bash
export FILE_LOGGING_TASK_LOGS_ENABLED=false
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `FileLoggingControllerModule` | `start()` / `createTasksDirectory()` — gates tasks-directory creation |

## Stored in

`FileLoggingModule.FILE_LOGGING_TASK_LOGS_ENABLED`

## Related variables

- [FILE_LOGGING_TASKS_DIRECTORY_NAME.md](FILE_LOGGING_TASKS_DIRECTORY_NAME.md)
- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md)
- [FILE_LOGGING_BASE_DIRECTORY.md](FILE_LOGGING_BASE_DIRECTORY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
