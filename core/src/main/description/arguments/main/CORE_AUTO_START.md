# CORE_AUTO_START

## Name

`CORE_AUTO_START`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Main configuration

## Required when

Phase 1 — always required before calling `CoreStarter.processing()`.

## Purpose

Controls whether the core library runs the **full bootstrap sequence** or only the minimal setup.

- **`true`** — loads vault, network, and clients configurations; builds HTTP clients; loads secrets from env/Vault; rebuilds HTTP clients with secrets.
- **`false`** — only loads debugging + main configurations and basic tools (ObjectMapper, Scanner). No network, vault, or secret loading.

## Example

```bash
export CORE_AUTO_START=true
```

## Used by

| Class | Method |
|-------|--------|
| `MainConfigurationsBuilder` | `tryToBuild()` — reads via `Parse.toBoolean()` |
| `CoreStarter` | `processing()` — gates Phase 2 bootstrap |

## Stored in

`MainConfigurations.CORE_AUTO_START` (volatile boolean, can be changed at runtime via terminal `$ start` / `$ stop` for `IS_APP_ACTIVE`, but not this field directly)

## Related variables

- When `true`, all [network](../network/), [vault](../vault/), [clients](../clients/), and [secrets](../secrets/) variables become required.
- See [IS_APP_ACTIVE.md](IS_APP_ACTIVE.md) for runtime active/inactive control.
