# WARNING_OUT_PUT

## Name

`WARNING_OUT_PUT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Debugging configuration

## Required when

Phase 1 — always required.

## Purpose

Controls whether **WARNING** level messages from `ProcessingResult` are printed to stdout. Warnings indicate non-fatal issues such as skipped operations or missing optional prerequisites.

## Example

```bash
export WARNING_OUT_PUT=true
```

## Used by

| Class | Method |
|-------|--------|
| `DebuggingConfigurationsBuilder` | `tryToBuild()` |
| `ProcessingResult` | `tryOutPut()` |

## Stored in

`DebuggingConfigurations.WARNING_OUT_PUT`

## Default (if not loaded)

`true`

## Related variables

- [INFO_OUT_PUT.md](INFO_OUT_PUT.md)
- [ERROR_OUT_PUT.md](ERROR_OUT_PUT.md)
- [EXCEPTION_OUT_PUT.md](EXCEPTION_OUT_PUT.md)
