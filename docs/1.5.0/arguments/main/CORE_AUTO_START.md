# CORE_AUTO_START

## Name

`CORE_AUTO_START`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Optional in Phase 1. When `true`, the full Phase 2 bootstrap runs.

## Default

`false`

## Purpose

Controls whether `CoreStarter.processing()` runs Phase 2: additional configuration modules
(vault, network, clients), HTTP clients and secret loading. With `false` core builds only the
basic modules (main + debugging configurations, `ObjectMapper`, `Scanner`).

## Example

```bash
export CORE_AUTO_START=true
```

## Used by

| Class | Method |
|-------|--------|
| `CoreStarter` | `processing()` — gates the auto-start branch |
| `MainConfigurationsBuilder` | `tryToBuild()` — reads through `Environment.parseBoolean()` |

## Stored in

`MainConfigurations.CORE_AUTO_START`

## Related variables

- [IS_APP_ACTIVE.md](IS_APP_ACTIVE.md) — business activity, independent of this flag
