# APP_VERSION

## Name

`APP_VERSION`

## Type

**String** — any non-empty text value.

## Category

Main configuration

## Required when

Phase 1 — always required.

## Purpose

Version string of the consuming application (not the core library version). The core library has its own version constant (`MainConfigurations.CORE_VERSION = "1.2.1"`). This variable identifies the **application** version.

## Example

```bash
export APP_VERSION=2.0.0
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` |
| `MainStatusCommand` | Displays in status output |

## Stored in

`MainConfigurations.APP_VERSION`

## Related variables

- [APP_NAME.md](APP_NAME.md) — application name
