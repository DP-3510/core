# MAIN_MODULE_CORE_AUTO_START

## Name

`MAIN_MODULE_CORE_AUTO_START`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Optional in Phase 1. `true` (the default) runs the full Phase 2 bootstrap; `false` is the explicit opt-out.

## Default

`true`

## Purpose

Controls whether `CoreStarterModule.processing()` runs Phase 2: additional modules
(vault, network, clients), HTTP clients and secret loading. With `false` (explicit opt-out) core builds only the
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

**Last verified:** 2.0.0 — 2026-12-16
