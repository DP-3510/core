# MAIN_MODULE_APP_NAME

## Name

`MAIN_MODULE_APP_NAME`

## Type

**String** — any non-empty text value.

## Category

Main configuration

## Required when

Optional in Phase 1.

## Default

`not-set`

## Purpose

Human-readable name of the application. Used for identification in logs, status commands and as
the `Request-Maker-Id` header by consuming layers. Immutable after bootstrap (`final String`).

> The application **version** is no longer an environment variable since `1.3.0` — set it in
> code with `new CoreStarterModule("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`.

## Example

```bash
export MAIN_MODULE_APP_NAME=example-application
```

## Used by

| Class | Method |
|-------|--------|
| `MainModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseString()` |
| `MainStatusCommand` | displays in `$ main-stats` |

## Stored in

`MainModule.APP_NAME`

## Related variables

- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md), [MAIN_MODULE_IS_APP_ACTIVE.md](MAIN_MODULE_IS_APP_ACTIVE.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
