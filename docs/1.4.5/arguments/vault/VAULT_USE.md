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

When `true`, network secrets are fetched from HashiCorp Vault (`NetworkSecretsLoader` with the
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
| `VaultConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseBoolean()` |
| `NetworkSecretsEnvLoader` | `processing()` — early return when `true` |
| `NetworkSecretsLoader` | `processing()` — early return when `false` |

## Stored in

`VaultConfigurations.VAULT_USE`

## Related variables

- [secrets/NTW_VAULT_SECRET_PATH.md](../secrets/NTW_VAULT_SECRET_PATH.md),
  [secrets/NTW_VAULT_SECRET_TOKEN.md](../secrets/NTW_VAULT_SECRET_TOKEN.md)
