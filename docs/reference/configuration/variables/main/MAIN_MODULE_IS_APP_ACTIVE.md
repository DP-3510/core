# MAIN_MODULE_IS_APP_ACTIVE

## Name

`MAIN_MODULE_IS_APP_ACTIVE`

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
(`ProcessingControllerModule.waitForActivation()`). At runtime it is toggled with the
`$ start` / `$ stop` terminal commands, which write to the same field.

## Example

```bash
export MAIN_MODULE_IS_APP_ACTIVE=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainModuleBuilder` | `build()` — reads through `LxEnvironmentInt.parseBoolean()` |
| `ProcessingControllerModule` | `waitForActivation()` / `runServiceLoop()` |
| `StartCommand` / `StopCommand` | `processing()` — set to `true` / `false` |

## Stored in

`MainModule.IS_APP_ACTIVE` (mutable `volatile` field)

## Related variables

- [MAIN_MODULE_CORE_AUTO_START.md](MAIN_MODULE_CORE_AUTO_START.md) — bootstrap flag, independent of this one

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
