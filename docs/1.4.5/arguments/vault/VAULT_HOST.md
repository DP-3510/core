# VAULT_HOST

## Name

`VAULT_HOST`

## Type

**String** — hostname or IP.

## Category

Vault configuration

## Required when

Required only when `VAULT_USE=true`.

## Default

`localhost`

## Purpose

Host of the Vault server. Combined into `VAULT_ADDR`.

## Example

```bash
export VAULT_HOST=vault.internal
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |

## Stored in

`VaultConfigurations.VAULT_HOST` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md), [VAULT_PORT.md](VAULT_PORT.md)
