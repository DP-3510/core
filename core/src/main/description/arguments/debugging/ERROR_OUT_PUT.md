# ERROR_OUT_PUT

## Name

`ERROR_OUT_PUT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Phase 1 — always required.

## Purpose

Controls whether **ERROR** level messages from `ProcessingResult` are printed to stdout. Errors indicate failed operations that did not throw an exception (e.g. missing env var, invalid value, failed build).

## Example

```bash
export ERROR_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `tryToBuild()` |
| `ProcessingResult` | `tryOutPut()` |

## Stored in

`DebuggingConfigurations.ERROR_OUT_PUT`

## Default (if not loaded)

`true`

## Related variables

- [INFO_OUT_PUT.md](INFO_OUT_PUT.md)
- [WARNING_OUT_PUT.md](WARNING_OUT_PUT.md)
- [EXCEPTION_OUT_PUT.md](EXCEPTION_OUT_PUT.md)
