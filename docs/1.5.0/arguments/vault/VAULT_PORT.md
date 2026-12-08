# VAULT_PORT

## Name

`VAULT_PORT`

## Type

**Port (Integer)** — a number between **1** and **65535** inclusive.

## Category

Vault configuration

## Required when

Optional when Vault is disabled. Valid values are ports 1-65535.

## Default

`8200`

## Purpose

Port of the Vault server. Combined into `VAULT_ADDR`.

## Example

```bash
export VAULT_PORT=8200
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` — through `Environment.parsePort()` |

## Stored in

`VaultConfigurations.VAULT_PORT` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md), [VAULT_HOST.md](VAULT_HOST.md)
