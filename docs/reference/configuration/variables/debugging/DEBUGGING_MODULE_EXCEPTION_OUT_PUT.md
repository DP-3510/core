# DEBUGGING_MODULE_EXCEPTION_OUT_PUT

## Name

`DEBUGGING_MODULE_EXCEPTION_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables printing of `ProcessingResult` logs with the `LogStatus.EXCEPTION` status.
Every status has its own toggle, so a production setup can keep only warnings and errors while a
development setup prints everything.
This toggle also gates `LogEventCategory.CORE` console events whose `LogStatus` is `EXCEPTION`:
such a line reaches the console only when `DEBUGGING_MODULE_CORE_EVENT_OUT_PUT` is enabled as well.

## Example

```bash
export DEBUGGING_MODULE_EXCEPTION_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ProcessingResult` | `tryOutPut()` / `tryOutPutWithStackTrace()` |

## Stored in

`DebuggingModule.EXCEPTION_OUT_PUT`

## Related variables

- [DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md](DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md) — time shift applied to log stamps

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-19
