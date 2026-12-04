# APP_NAME

## Name

`APP_NAME`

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
> code with `new CoreStarter("x.y.z")` or `ModuleManager.setAppVersion("x.y.z")`.

## Example

```bash
export APP_NAME=market-data-collector
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` — reads through `Environment.parseString()` |
| `MainStatusCommand` | displays in `$ main-stats` / `$ stats` |

## Stored in

`MainConfigurations.APP_NAME`

## Related variables

- [CORE_AUTO_START.md](CORE_AUTO_START.md), [IS_APP_ACTIVE.md](IS_APP_ACTIVE.md)
