# VAULT_PORT

## Name

`VAULT_PORT`

## Type

**Port (Integer)** — must be a number between **1** and **65535** inclusive.

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The TCP port of the HashiCorp Vault server. Combined with protocol and host to form `VAULT_ADDR`.

## Example

```bash
export VAULT_PORT=8200
```

Default Vault port is `8200`.

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` — via `Parse.toPort()` |
| `VaultConfigurations` | Constructor builds `VAULT_ADDR` |

## Stored in

`VaultConfigurations.VAULT_PORT`

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md)
- [VAULT_HOST.md](VAULT_HOST.md)
