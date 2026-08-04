# VAULT_HOST

## Name

`VAULT_HOST`

## Type

**String** — hostname or IP address. Must be non-empty.

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The hostname or IP address of the HashiCorp Vault server. Combined with protocol and port to form `VAULT_ADDR`.

## Example

```bash
export VAULT_HOST=vault.example.com
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` |
| `VaultConfigurations` | Constructor builds `VAULT_ADDR` |
| `VaultServerAddapter` | Uses `VAULT_ADDR` in HTTP request URI |

## Stored in

`VaultConfigurations.VAULT_HOST`

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md)
- [VAULT_PORT.md](VAULT_PORT.md)
