# APP_NAME

## Name

`APP_NAME`

## Type

**String** — any non-empty text value.

## Category

Main configuration

## Required when

Phase 1 — always required.

## Purpose

Human-readable name of the application. Used for identification in logs, status commands, and by consuming applications. This value is **immutable** after bootstrap (stored as `final String`).

## Example

```bash
export APP_NAME=infra-plane
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` — reads via `Parse.toString()` |
| `MainStatusCommand` | Displays in `$ main-stats` / `$ stats` |

## Stored in

`MainConfigurations.APP_NAME`

## Related variables

- [APP_VERSION.md](APP_VERSION.md) — version string paired with this name
