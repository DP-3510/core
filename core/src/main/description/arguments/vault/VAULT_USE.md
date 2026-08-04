# VAULT_USE

## Name

`VAULT_USE`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Vault configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Controls whether HashiCorp Vault is used for secret retrieval.

- **`true`** — secrets are fetched from Vault via HTTP API. Requires `NTW_VAULT_SECRET_PATH` and `NTW_VAULT_SECRET_TOKEN` to be set.
- **`false`** — keystore passwords should come directly from environment variables (`KEY_STORE_PWD`, `TRUST_STORE_PWD`) via `NetworkSecretsEnvLoader` (note: this loader is currently not wired into the bootstrap flow).

## Example

```bash
export VAULT_USE=true
```

## Used by

| Class | Method |
|-------|--------|
| `VaultConfigurationsBuilder` | `tryToBuild()` |
| `VaultServerAddapter` | `fetchSecrets()` — returns error if false |
| `NetworkSecretsLoader` | Checks before remote fetch |
| `NetworkSecretsEnvLoader` | Skips env loading if true |

## Stored in

`VaultConfigurations.VAULT_USE`

## Related variables

- [VAULT_PROTOCOL.md](VAULT_PROTOCOL.md), [VAULT_HOST.md](VAULT_HOST.md), [VAULT_PORT.md](VAULT_PORT.md)
- [NTW_VAULT_SECRET_PATH.md](../secrets/NTW_VAULT_SECRET_PATH.md), [NTW_VAULT_SECRET_TOKEN.md](../secrets/NTW_VAULT_SECRET_TOKEN.md)
