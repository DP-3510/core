# TOGGLE_TIME_HOURS

## Name

`TOGGLE_TIME_HOURS`

## Type

**Long** (integer number) — parsed via `Long.parseLong()`.

## Category

Debugging configuration

## Required when

Phase 1 — always required.

## Purpose

Shifts the timestamp displayed in log messages backward by this many hours. Used to align log timestamps with a specific timezone offset without changing the system clock.

For example, if set to `2`, a log entry created at `14:00:00` will display as `12:00:00`.

## Example

```bash
export TOGGLE_TIME_HOURS=0
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `tryToBuild()` |
| `ProcessingResult` | `logBuilder()` — subtracts hours from `ZonedDateTime.now()` |

## Stored in

`DebuggingConfigurations.TOGGLE_TIME_HOURS`

## Related variables

- [INFO_OUT_PUT.md](INFO_OUT_PUT.md), [WARNING_OUT_PUT.md](WARNING_OUT_PUT.md), [ERROR_OUT_PUT.md](ERROR_OUT_PUT.md), [EXCEPTION_OUT_PUT.md](EXCEPTION_OUT_PUT.md) — control which log levels are printed
