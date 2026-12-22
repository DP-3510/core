# VAULT_MODULE_HOST

## Name

`VAULT_MODULE_HOST`

## Type

**String** — hostname or IP.

## Category

Vault configuration

## Required when

Required only when `VAULT_MODULE_USE=true`.

## Default

No independent host default. When `VAULT_MODULE_USE=false`, the host is not parsed from the environment and
the stored value is `not-set`; when `VAULT_MODULE_USE=true`, an explicit non-empty value is required.

## Purpose

Host of the Vault server. Combined into `VAULT_ADDR` when Vault is enabled.

## Example

```bash
export VAULT_MODULE_HOST=vault.example.invalid
```

## Used by

| Class | Method |
|-------|--------|
| `VaultModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |

## Stored in

`VaultModule.VAULT_MODULE_HOST` (and folded into `VAULT_ADDR`)

## Related variables

- [VAULT_MODULE_PROTOCOL.md](VAULT_MODULE_PROTOCOL.md), [VAULT_MODULE_PORT.md](VAULT_MODULE_PORT.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
