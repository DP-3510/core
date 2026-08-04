# INFO_OUT_PUT

## Name

`INFO_OUT_PUT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Phase 1 — always required.

## Purpose

Controls whether **INFO** level messages from `ProcessingResult` are printed to stdout. When `false`, INFO messages are silently created but not displayed.

INFO messages include successful operations like "module was build successfully" and "module was set."

## Example

```bash
export INFO_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `tryToBuild()` |
| `ProcessingResult` | `tryOutPut()` — checks flag before printing |
| `CoreStarter` | Manually prints success message when flag is false |

## Stored in

`DebuggingConfigurations.INFO_OUT_PUT`

## Default (if not loaded)

`false`

## Related variables

- [WARNING_OUT_PUT.md](WARNING_OUT_PUT.md)
- [ERROR_OUT_PUT.md](ERROR_OUT_PUT.md)
- [EXCEPTION_OUT_PUT.md](EXCEPTION_OUT_PUT.md)
