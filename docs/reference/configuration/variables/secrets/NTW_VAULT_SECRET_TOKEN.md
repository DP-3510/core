# NTW_VAULT_SECRET_TOKEN

## Name

`NTW_VAULT_SECRET_TOKEN`

## Type

**Secret (char[])** — non-empty Vault token, loaded into `SecretManagerModule`.

## Category

Secrets

## Required when

Required only when `SSL_ENABLED=true` and `VAULT_USE=true`. Removed from memory after successful remote loading.

## Purpose

Vault authentication token used as the `X-Vault-Token` header by `VaultServerAdapterModule`.
Removed from `SecretManagerModule` after a successful load.

## Example

```bash
export NTW_VAULT_SECRET_TOKEN=hvs.xxxxxxxxxxxx
```

## Used by

| Class | Method |
|-------|--------|
| `VaultSecretsEnvLoaderModule` | `execute()` — via `Parse.toCharArray()` |
| `VaultServerAdapterModule` | `fetchSecrets(...)` — request header |

## Stored in

`SecretManagerModule` under key `"NTW_VAULT_SECRET_TOKEN"` (until consumed)

## Related variables

- [NTW_VAULT_SECRET_PATH.md](NTW_VAULT_SECRET_PATH.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
