# NETWORK_MODULE_KEY_STORE_PWD

## Name

`NETWORK_MODULE_KEY_STORE_PWD`

## Type

**Secret (char[])** — non-empty, loaded into `SecretManagerModule`, never logged.

## Category

Secrets

## Required when

Required only when `NETWORK_MODULE_SSL_ENABLED=true` and `VAULT_MODULE_USE=false`.

## Purpose

Password of the keystore. Used by `SslSetterModule` (Tomcat) and `CustomHttpClientBuilder` (mTLS
client). Read it via `ModuleManager.getSecretManager().use(...)` / `useAndClear(...)` rather
than `get()`.

## Example

```bash
export NETWORK_MODULE_KEY_STORE_PWD=changeit
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkSecretsEnvLoaderModule` | `execute()` — via `LxEnvironmentInt.readSecretCharArray()` |
| `NetworkSecretsLoaderModule` | `putSecrets()` — from Vault response |
| `SslSetterModule` | `customize()` — `char[]` passwords into `KeyStore.load`/`SSLContext` (no `Ssl` bean) |
| `CustomHttpClientBuilder` | `build()` — keystore load |

## Stored in

`SecretManagerModule` under key `"KEY_STORE_PWD"`

## Related variables

- [NETWORK_MODULE_TRUST_STORE_PWD.md](NETWORK_MODULE_TRUST_STORE_PWD.md)

**Last verified:** 2.0.0 — 2026-12-23
