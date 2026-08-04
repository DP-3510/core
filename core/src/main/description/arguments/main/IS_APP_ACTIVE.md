# IS_APP_ACTIVE

## Name

`IS_APP_ACTIVE`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Phase 1 — always required.

## Purpose

Indicates whether the application is currently **active** (accepting work) or **inactive** (paused). This is a runtime flag that can be toggled via terminal commands:

- `$ start` — sets `IS_APP_ACTIVE = true`
- `$ stop` — sets `IS_APP_ACTIVE = false`

Consuming applications can check this flag to decide whether to process requests.

## Example

```bash
export IS_APP_ACTIVE=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` |
| `StartCommand` | Sets to `true` at runtime |
| `StopCommand` | Sets to `false` at runtime |

## Stored in

`MainConfigurations.IS_APP_ACTIVE` (volatile boolean)

## Related variables

- [CORE_AUTO_START.md](CORE_AUTO_START.md) — controls bootstrap depth, not runtime activity
- [APP_NAME.md](APP_NAME.md) — application identity
