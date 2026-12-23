# VAULT_MODULE_SECRET_PATH

## Name

`VAULT_MODULE_SECRET_PATH`

## Type

**Secret (char[])** — non-empty Vault KV v2 path, loaded into `SecretManagerModule`.

## Category

Secrets

## Required when

Required only when `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true`. Removed from memory after successful remote loading.

## Purpose

Path inside Vault where the network secrets live (e.g. `secret/data/apps/my-app`). Read by
`VaultSecretsEnvLoaderModule` from the environment and consumed by `NetworkSecretsLoaderModule` /
`VaultServerAdapterModule` for the KV v2 fetch. Removed from `SecretManagerModule` after a successful load.

## Example

```bash
export VAULT_MODULE_SECRET_PATH=secret/data/apps/my-app
```

## Used by

| Class | Method |
|-------|--------|
| `VaultSecretsEnvLoaderModule` | `execute()` — via `LxEnvironmentInt.readSecretCharArray()` |
| `NetworkSecretsLoaderModule` | `execute()` — passes to `VaultServerAdapterModule` |

## Stored in

`SecretManagerModule` under key `"NTW_VAULT_SECRET_PATH"` (until consumed)

## Related variables

- [VAULT_MODULE_SECRET_TOKEN.md](VAULT_MODULE_SECRET_TOKEN.md)

**Last verified:** 2.0.0 — 2026-12-23
