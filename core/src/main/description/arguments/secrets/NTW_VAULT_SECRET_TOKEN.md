# NTW_VAULT_SECRET_TOKEN

## Name

`NTW_VAULT_SECRET_TOKEN`

## Type

**Secret (char[])** — non-empty Vault token, loaded into `SecretManager`.

## Category

Secrets

## Required when

Phase 2 — when `CORE_AUTO_START=true`, `SSL_ENABLED=true` and `VAULT_USE=true`.

## Purpose

Vault authentication token used as the `X-Vault-Token` header by `VaultServerAddapter`.
Removed from `SecretManager` after a successful load.

## Example

```bash
export NTW_VAULT_SECRET_TOKEN=hvs.xxxxxxxxxxxx
```

## Used by

| Class | Method |
|-------|--------|
| `VaultSecretsEnvLoader` | `tryToLoad()` — via `Parse.toCharArray()` |
| `VaultServerAddapter` | `fetchSecrets(...)` — request header |

## Stored in

`SecretManager` under key `"NTW_VAULT_SECRET_TOKEN"` (until consumed)

## Related variables

- [NTW_VAULT_SECRET_PATH.md](NTW_VAULT_SECRET_PATH.md)
