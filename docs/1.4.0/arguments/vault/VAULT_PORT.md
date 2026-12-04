# VAULT_PORT

## Name

`VAULT_PORT`

## Type

**Port (Integer)** — a number between **1** and **65535** inclusive.

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Port of the Vault server. Combined into `VAULT_ADDR`.

## Example

```bash
export VAULT_PORT=8200
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` — via `Parse.toPort()` |

## Stored in

`VaultConfigurations.VAULT_PORT` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md), [VAULT_HOST.md](VAULT_HOST.md)
