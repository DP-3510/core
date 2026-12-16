# VAULT_USE

## Name

`VAULT_USE`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Vault configuration

## Required when

Optional in Phase 2. When `false`, Vault connection variables are not required.

## Default

`false`

## Purpose

When `true`, network secrets are fetched from HashiCorp Vault (`NetworkSecretsLoaderModule` with the
path/token from `NTW_VAULT_SECRET_PATH` / `NTW_VAULT_SECRET_TOKEN`). When `false`, the env
secret loader reads `KEY_STORE_PWD` / `TRUST_STORE_PWD` directly from the environment.
The env loaders also check this flag and skip themselves when Vault is in use.

## Example

```bash
export VAULT_USE=true
```

## Used by

| Class | Method |
|-------|--------|
| `VaultModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBoolean()` |
| `NetworkSecretsEnvLoaderModule` | `execute()` — early return when `true` |
| `NetworkSecretsLoaderModule` | `execute()` — early return when `false` |

## Stored in

`VaultModule.VAULT_USE`

## Related variables

- [secrets/NTW_VAULT_SECRET_PATH.md](../secrets/NTW_VAULT_SECRET_PATH.md),
  [secrets/NTW_VAULT_SECRET_TOKEN.md](../secrets/NTW_VAULT_SECRET_TOKEN.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
