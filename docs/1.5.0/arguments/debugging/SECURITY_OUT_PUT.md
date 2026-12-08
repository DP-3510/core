# SECURITY_OUT_PUT

## Name

`SECURITY_OUT_PUT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Optional in Phase 1.

## Default

`true`

## Purpose

Enables or disables printing of `ProcessingResult` logs with the `LogStatus.SECURITY` status.
Every status has its own toggle, so a production setup can keep only warnings and errors while a
development setup prints everything.

## Example

```bash
export SECURITY_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `processing()` — reads through `Environment.parseBoolean()` |
| `ProcessingResult` | `tryOutPut()` / `tryOutPutWithStackTrace()` |

## Stored in

`DebuggingConfigurations.SECURITY_OUT_PUT`

## Related variables

- [TOGGLE_TIME_HOURS.md](TOGGLE_TIME_HOURS.md) — time shift applied to log stamps
