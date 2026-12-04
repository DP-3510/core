# TOGGLE_TIME_HOURS

## Name

`TOGGLE_TIME_HOURS`

## Type

**Long** — any parsable whole number of hours, negative allowed.

## Category

Debugging configuration

## Required when

Optional in Phase 1.

## Default

`0`

## Purpose

Hours subtracted from every `ProcessingResult` log timestamp before formatting
(`[yyyy-MM-dd] [HH:mm:ss.SSS]`). Use it to shift log time to your local timezone, e.g. `2` when
the container runs in UTC but you read logs in UTC+2.

## Example

```bash
export TOGGLE_TIME_HOURS=2
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `processing()` — reads through `Environment.parseLong()` |
| `ProcessingResult` | `logBuilder()` — `createdAt.minusHours(...)` |

## Stored in

`DebuggingConfigurations.TOGGLE_TIME_HOURS`

## Related variables

- [INFO_OUT_PUT.md](INFO_OUT_PUT.md) and the other output toggles
