# IS_APP_ACTIVE

## Name

`IS_APP_ACTIVE`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Optional in Phase 1.

## Default

`false`

## Purpose

Initial business activity flag. Consuming applications gate their domain loops on it
(`ProcessingController.waitForActivation()`). At runtime it is toggled with the
`$ start` / `$ stop` terminal commands, which write to the same field.

## Example

```bash
export IS_APP_ACTIVE=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` — reads through `Environment.parseBoolean()` |
| `ProcessingController` | `waitForActivation()` / `runServiceLoop()` |
| `StartCommand` / `StopCommand` | `processing()` — set to `true` / `false` |

## Stored in

`MainConfigurations.IS_APP_ACTIVE` (mutable `volatile` field)

## Related variables

- [CORE_AUTO_START.md](CORE_AUTO_START.md) — bootstrap flag, independent of this one
