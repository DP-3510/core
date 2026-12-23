# VAULT_MODULE_SECRET_TOKEN

## Name

`VAULT_MODULE_SECRET_TOKEN`

## Type

**Secret (char[])** — non-empty Vault token, loaded into `SecretManagerModule`.

## Category

Secrets

## Required when

Required only when `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=true`. Removed from memory after successful remote loading.

## Purpose

Vault authentication token used as the `X-Vault-Token` header by `VaultServerAdapterModule`.
Removed from `SecretManagerModule` after a successful load.

## Example

```bash
export VAULT_MODULE_SECRET_TOKEN=hvs.xxxxxxxxxxxx
```

## Used by

| Class | Method |
|-------|--------|
| `VaultSecretsEnvLoaderModule` | `execute()` — via `LxEnvironmentInt.readSecretCharArray()` |
| `VaultServerAdapterModule` | `fetchSecretEntries(...)` — `X-Vault-Token` header (request-build String residual) |

## Stored in

`SecretManagerModule` under key `"NTW_VAULT_SECRET_TOKEN"` (until consumed)

## Related variables

- [VAULT_MODULE_SECRET_PATH.md](VAULT_MODULE_SECRET_PATH.md)

**Last verified:** 2.0.0 — 2026-12-23
