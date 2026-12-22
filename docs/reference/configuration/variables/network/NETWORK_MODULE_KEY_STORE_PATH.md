# NETWORK_MODULE_KEY_STORE_PATH

## Name

`NETWORK_MODULE_KEY_STORE_PATH`

## Type

**String** — filesystem path inside the container.

## Category

Network configuration

## Required when

Required only when `NETWORK_MODULE_SSL_ENABLED=true`.

## Default

`not-set`

## Purpose

Path to the keystore (server certificate / client identity) loaded by `SslSetterModule` for Tomcat
and by `CustomHttpClientBuilder` for the mTLS client.

## Example

```bash
export NETWORK_MODULE_KEY_STORE_PATH=/certs/keystore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `SslSetterModule` | `customize()` — `ssl.setKeyStore()` |
| `CustomHttpClientBuilder` | `build()` — `KeyStore.load(...)` |

## Stored in

`NetworkModule.NETWORK_MODULE_KEY_STORE_PATH`

## Related variables

- [NETWORK_MODULE_KEY_STORE_TYPE.md](NETWORK_MODULE_KEY_STORE_TYPE.md), [NETWORK_MODULE_KEY_STORE_ALIAS.md](NETWORK_MODULE_KEY_STORE_ALIAS.md),
  [secrets/NETWORK_MODULE_KEY_STORE_PWD.md](../secrets/NETWORK_MODULE_KEY_STORE_PWD.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
