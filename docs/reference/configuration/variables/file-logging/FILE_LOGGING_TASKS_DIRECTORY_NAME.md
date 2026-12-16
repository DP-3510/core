# FILE_LOGGING_TASKS_DIRECTORY_NAME

## Name

`FILE_LOGGING_TASKS_DIRECTORY_NAME`

## Type

**String** — a single directory name: non-empty, no `/` or `\` separators, and not `.` or `..`.
An invalid non-empty value fails the file-logging configuration build, even when file logging is
disabled.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`tasks`

## Purpose

Names the directory created inside each active date-session directory
(`<base>/<app-session>/current-run/`) that holds per-task log files — one log file per executed
task plus optional per-task performance files written by the task-logging feature.

The directory is created eagerly when file logging starts and
`FILE_LOGGING_TASK_LOGS_ENABLED=true`. Creation is best-effort: a failure logs a warning and task
logging degrades gracefully without affecting the session log files or terminal session capture.

Changing this variable through `$ rb-modules` is a lifecycle change: the tasks directory is part of
the run-folder layout, so file logging stops and restarts with a fresh app-session and
date-session tree. See [core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the
exact branch behavior.

## Example

```bash
export FILE_LOGGING_TASKS_DIRECTORY_NAME=task-logs
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseString()` |
| `FileLoggingControllerModule` | `start()` / `createTasksDirectory()` — creates the directory inside the date-session folder |

## Stored in

`FileLoggingModule.FILE_LOGGING_TASKS_DIRECTORY_NAME`

## Related variables

- [FILE_LOGGING_TASK_LOGS_ENABLED.md](FILE_LOGGING_TASK_LOGS_ENABLED.md)
- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md)
- [FILE_LOGGING_BASE_DIRECTORY.md](FILE_LOGGING_BASE_DIRECTORY.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
