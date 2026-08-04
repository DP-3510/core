# VAULT_PROTOCOL

## Name

`VAULT_PROTOCOL`

## Type

**String** — URL protocol scheme. Must be non-empty.

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The protocol used to connect to HashiCorp Vault. Combined with `VAULT_HOST` and `VAULT_PORT` to form the full Vault address (`VAULT_ADDR`).

## Example

```bash
export VAULT_PROTOCOL=https
```

Common values: `http`, `https`

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` |
| `VaultConfigurations` | Constructor builds `VAULT_ADDR` |

## Stored in

`VaultConfigurations.VAULT_PROTOCOL`

Computed field: `VAULT_ADDR = VAULT_PROTOCOL + "://" + VAULT_HOST + ":" + VAULT_PORT`

## Related variables

- [VAULT_HOST.md](VAULT_HOST.md)
- [VAULT_PORT.md](VAULT_PORT.md)
- [VAULT_USE.md](VAULT_USE.md)
