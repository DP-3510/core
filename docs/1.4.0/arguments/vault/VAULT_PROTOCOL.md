# VAULT_PROTOCOL

## Name

`VAULT_PROTOCOL`

## Type

**String** — `http` or `https`.

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Protocol of the Vault server address. Combined into `VAULT_ADDR`
(`<protocol>://<host>:<port>`), used by `VaultServerAddapter`.

## Example

```bash
export VAULT_PROTOCOL=https
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` — via `Parse.toString()` |

## Stored in

`VaultConfigurations.VAULT_PROTOCOL` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_HOST.md](VAULT_HOST.md), [VAULT_PORT.md](VAULT_PORT.md)
