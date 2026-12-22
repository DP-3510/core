# FILE_LOGGING_TERMINAL_CAPTURE

## Name

`FILE_LOGGING_TERMINAL_CAPTURE`

## Type

**Boolean** — `true` or `false`; missing or empty values fall back to the default.

## Category

File-logging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

When file logging is enabled, mirrors the terminal session into a dedicated session file:

- every byte written to `System.out`/`System.err` — application and command output, raw
  `System.out.println` calls, interactive prompts, progress frames, and the final progress
  bar — is forwarded to the console AND appended (ANSI-stripped, control bytes removed) to
  `FILE_LOGGING_TERMINAL_SESSION_FILE_NAME` inside the run directory;
- every submitted input line is recorded as `[user-input:<kind>] <input>` with kind
  `command` (the masked logical line — `$` commands and `&&`/`&&*` chains, where
  values bound to `sensitive=true` arg specs render as `***`), `command-answer`
  (interactive command answers), `invalid` (unparseable or unroutable input), or
  `approval-answer` (command-approval prompt answers, masked the same way).

Per-keystroke editing is not mirrored; the submitted line is the recorded unit.

**Security warning:** verbatim input capture includes secrets typed into interactive
commands (passwords, tokens, credentials answered at prompts). The session file lives in
the same run directory and trust domain as the other file logs, but it is not a new
exposure class — set `FILE_LOGGING_TERMINAL_CAPTURE=false` to opt out completely.

Capture is best-effort: a session-write failure prints one console warning and capture
stops; terminal output and the status file logs are never affected.

Changing this variable through `$ rb-modules` is a lifecycle change: the capture
wrapper is lifecycle-bound, so it always takes the file-logging stop/start restart path.
When file logging is enabled and the replacement controller starts successfully, file
logging restarts in a new run folder; when file logging is disabled or the replacement
startup fails, no new usable run folder results. See
[core/logging/FileLogging.md](../../../../core/logging/FileLogging.md) for the exact branch
behavior.

## Example

```bash
export FILE_LOGGING_TERMINAL_CAPTURE=false
```

## Used by

| Class | Method |
|-------|--------|
| `FileLoggingModuleBuilder` | `build()` / `validateInputArgs()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `FileLoggingControllerModule` | `start()` / `stopInternal()` — installs and stops `TerminalSessionCaptureControllerModule` when enabled |
| `TerminalSessionCaptureControllerModule` | `start()` / `recordUserInput()` — owns the session mirror |

## Stored in

`FileLoggingModule.FILE_LOGGING_TERMINAL_CAPTURE`

## Related variables

- [FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md](FILE_LOGGING_TERMINAL_SESSION_FILE_NAME.md)
- [FILE_LOGGING_ENABLED.md](FILE_LOGGING_ENABLED.md)
- [FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md](FILE_LOGGING_ALL_IN_ONE_FILE_NAME.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-22
