# NTW_VAULT_SECRET_PATH

## Name

`NTW_VAULT_SECRET_PATH`

## Type

**Secret (char[])** — non-empty Vault KV v2 path, loaded into `SecretManager`.

## Category

Secrets

## Required when

Required only when `SSL_ENABLED=true` and `VAULT_USE=true`. Removed from memory after successful remote loading.
## Purpose

Path inside Vault where the network secrets live (e.g. `secret/data/apps/my-app`). Read by
`VaultSecretsEnvLoader` from the environment and consumed by `NetworkSecretsLoader` /
`VaultServerAdapter` for the KV v2 fetch. Removed from `SecretManager` after a successful load.

## Example

```bash
export NTW_VAULT_SECRET_PATH=secret/data/apps/my-app
```

## Used by

| Class | Method |
|-------|--------|
| `VaultSecretsEnvLoader` | `tryToLoad()` — via `Parse.toCharArray()` |
| `NetworkSecretsLoader` | `processing()` — passes to `VaultServerAdapter` |

## Stored in

`SecretManager` under key `"NTW_VAULT_SECRET_PATH"` (until consumed)

## Related variables

- [NTW_VAULT_SECRET_TOKEN.md](NTW_VAULT_SECRET_TOKEN.md)
