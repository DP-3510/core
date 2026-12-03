# TRUST_STORE_PWD

## Name

`TRUST_STORE_PWD`

## Type

**Secret (char[])** — non-empty, loaded into `SecretManager`, never logged.

## Category

Secrets

## Required when

Phase 2 — when `CORE_AUTO_START=true`, `SSL_ENABLED=true` and `VAULT_USE=false`. When Vault is
in use the value comes from the Vault response instead.

## Purpose

Password of the truststore. Used by `SslSetter` (Tomcat) and `CustomHttpClientBuilder`
(`TrustManagerFactory`).

## Example

```bash
export TRUST_STORE_PWD=changeit
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkSecretsEnvLoader` | `tryToLoad()` — via `Parse.toCharArray()` |
| `NetworkSecretsLoader` | `putSecrets()` — from Vault response |
| `SslSetter` | `customize()` — `ssl.setTrustStorePassword()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — truststore load |

## Stored in

`SecretManager` under key `"TRUST_STORE_PWD"`

## Related variables

- [KEY_STORE_PWD.md](KEY_STORE_PWD.md)
