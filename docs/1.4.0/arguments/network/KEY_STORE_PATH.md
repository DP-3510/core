# KEY_STORE_PATH

## Name

`KEY_STORE_PATH`

## Type

**String** — filesystem path inside the container.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true` (even when `SSL_ENABLED=false` — use a placeholder).

## Purpose

Path to the keystore (server certificate / client identity) loaded by `SslSetter` for Tomcat
and by `CustomHttpClientBuilder` for the mTLS client.

## Example

```bash
export KEY_STORE_PATH=/certs/keystore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — via `Parse.toString()` |
| `SslSetter` | `customize()` — `ssl.setKeyStore()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `KeyStore.load(...)` |

## Stored in

`NetworkConfigurations.KEY_STORE_PATH`

## Related variables

- [KEY_STORE_TYPE.md](KEY_STORE_TYPE.md), [KEY_STORE_ALIAS.md](KEY_STORE_ALIAS.md),
  [secrets/KEY_STORE_PWD.md](../secrets/KEY_STORE_PWD.md)
