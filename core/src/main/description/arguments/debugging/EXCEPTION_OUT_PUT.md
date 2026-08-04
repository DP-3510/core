# EXCEPTION_OUT_PUT

## Name

`EXCEPTION_OUT_PUT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Phase 1 — always required.

## Purpose

Controls whether **EXCEPTION** level messages from `ProcessingResult` are printed to stdout. Exception messages include the error message plus a parsed stack trace showing the origin class, method, and line number.

## Example

```bash
export EXCEPTION_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `tryToBuild()` |
| `ProcessingResult` | `tryOutPutWithStackTrace()` |

## Stored in

`DebuggingConfigurations.EXCEPTION_OUT_PUT`

## Default (if not loaded)

`true`

## Related variables

- [INFO_OUT_PUT.md](INFO_OUT_PUT.md)
- [WARNING_OUT_PUT.md](WARNING_OUT_PUT.md)
- [ERROR_OUT_PUT.md](ERROR_OUT_PUT.md)
