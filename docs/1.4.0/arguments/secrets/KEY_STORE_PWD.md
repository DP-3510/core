# KEY_STORE_PWD

## Name

`KEY_STORE_PWD`

## Type

**Secret (char[])** — non-empty, loaded into `SecretManager`, never logged.

## Category

Secrets

## Required when

Phase 2 — when `CORE_AUTO_START=true`, `SSL_ENABLED=true` and `VAULT_USE=false`. When Vault is
in use the value comes from the Vault response instead (same key in `SecretManager`).

## Purpose

Password of the keystore. Used by `SslSetter` (Tomcat) and `CustomHttpClientBuilder` (mTLS
client). Read it via `ModuleManager.getSecretManager().use(...)` / `useAndClear(...)` rather
than `get()`.

## Example

```bash
export KEY_STORE_PWD=changeit
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkSecretsEnvLoader` | `tryToLoad()` — via `Parse.toCharArray()` |
| `NetworkSecretsLoader` | `putSecrets()` — from Vault response |
| `SslSetter` | `customize()` — `ssl.setKeyStorePassword()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — keystore load |

## Stored in

`SecretManager` under key `"KEY_STORE_PWD"`

## Related variables

- [TRUST_STORE_PWD.md](TRUST_STORE_PWD.md)
