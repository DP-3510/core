# MAIN_MODULE_CORE_AUTO_START

## Name

`MAIN_MODULE_CORE_AUTO_START`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Optional in Phase 1. When `true`, the full Phase 2 bootstrap runs.

## Default

`false`

## Purpose

Controls whether `CoreStarterModule.processing()` runs Phase 2: additional modules
(vault, network, clients), HTTP clients and secret loading. With `false` core builds only the
basic modules (main + debugging modules, `ObjectMapper`, `Scanner`).

## Example

```bash
export MAIN_MODULE_CORE_AUTO_START=true
```

## Used by

| Class | Method |
|-------|--------|
| `CoreStarterModule` | `processing()` — gates the auto-start branch |
| `MainModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |

## Stored in

`MainModule.CORE_AUTO_START`

## Related variables

- [MAIN_MODULE_IS_APP_ACTIVE.md](MAIN_MODULE_IS_APP_ACTIVE.md) — business activity, independent of this flag

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
