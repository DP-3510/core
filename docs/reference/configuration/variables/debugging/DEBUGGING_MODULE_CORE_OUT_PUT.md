# DEBUGGING_MODULE_CORE_OUT_PUT

## Name

`DEBUGGING_MODULE_CORE_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables printing of `ProcessingResult` logs with the `LogStatus.CORE` status.
Every status has its own toggle, so a production setup can keep only warnings and errors while a
development setup prints everything.

`CORE` marks rare, high-importance core lifecycle milestones (bootstrap, shutdown, degraded
mode) — it defaults to `true` because milestone events must stay visible; call-site
discipline, not the toggle, keeps the stream unspammed.

## Example

```bash
export DEBUGGING_MODULE_CORE_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ProcessingResult` | `tryOutPut()` / `tryOutPutWithStackTrace()` |

## Stored in

`DebuggingModule.CORE_OUT_PUT`

## Related variables

- [DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md](DEBUGGING_MODULE_TOGGLE_TIME_HOURS.md) — time shift applied to log stamps

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
