# VAULT_MODULE_PORT

## Name

`VAULT_MODULE_PORT`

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
export VAULT_MODULE_PORT=8200
```

## Used by

| Class | Method |
|-------|--------|
| `VaultModuleBuilder` | `build()` — through `LxEnvironmentInt.parsePort()` |

## Stored in

`VaultModule.VAULT_MODULE_PORT` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_MODULE_PROTOCOL.md](VAULT_MODULE_PROTOCOL.md), [VAULT_MODULE_HOST.md](VAULT_MODULE_HOST.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
