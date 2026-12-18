# FILE_LOGGING_TERMINAL_SESSION_FILE_NAME

## Name

`FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`

## Type

**String** — plain file name without path separators.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`terminal-session.log`

## Purpose

File name of the terminal session mirror file inside the run folder, next to the other
file logs. It receives the sanitized mirror of console output and every submitted user
input line when `FILE_LOGGING_TERMINAL_CAPTURE` is enabled. The file contains ANSI-stripped
text only — no cursor-control bytes are persisted — and it is written independently of the
status-oriented log sinks, so it exists even for output that never reaches
`FILE_LOGGING_ALL_IN_ONE_FILE_NAME` or the per-type files.

A missing or empty value falls back to the default `terminal-session.log`. A non-empty
value must not contain `/` or `\` and must not be `.` or `..`; otherwise the
file-logging configuration build fails. The value must also differ from
`FILE_LOGGING_ALL_IN_ONE_FILE_NAME`: the session writer and the combined-file writer are
independent append streams, so equal names would interleave and corrupt one file. Core owns the `.log` suffix: a configured name without it (any letter case) is normalized by appending `.log` before the differ-checks and storage, so `name` and `name.log` resolve to the same file.

Changing this variable through `$ rb-modules` is a lifecycle change: the capture
wrapper is lifecycle-bound, so it always takes the file-logging stop/start restart path.
When file logging is enabled and the replacement controller starts successfully, file
logging restarts in a new run folder; when file logging is disabled or the replacement
startup fails, no new usable run folder results. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact branch
behavior.

## Example

```bash
export FILE_LOGGING_TERMINAL_SESSION_FILE_NAME=terminal-session.log
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseString()`, validates file-name rules and difference from `FILE_LOGGING_ALL_IN_ONE_FILE_NAME` |
| `FileLoggingControllerModule` | `start()` — passes the name to `TerminalSessionCaptureControllerModule.start()` |
| `TerminalSessionCaptureControllerModule` | `start()` — opens the session writer inside the run directory |

## Stored in

`FileLoggingModule.FILE_LOGGING_TERMINAL_SESSION_FILE_NAME`

## Related variables

- [FILE_LOGGING_TERMINAL_CAPTURE.md](FILE_LOGGING_TERMINAL_CAPTURE.md)
- [FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md)
- [FILE_LOGGING_MODE.md](FILE_LOGGING_MODE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
