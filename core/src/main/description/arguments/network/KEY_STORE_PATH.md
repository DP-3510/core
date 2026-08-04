# KEY_STORE_PATH

## Name

`KEY_STORE_PATH`

## Type

**String** — filesystem path to the keystore file. Must be non-empty.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Absolute or relative path to the Java keystore file containing the application's private key and certificate. Used by:

- **SslSetter** — configures Tomcat's server keystore.
- **CustomHttpClientBuilder** — loads the keystore for mTLS client authentication (when `mTLS_ENABLED=true`).

## Example

```bash
export KEY_STORE_PATH=/etc/ssl/keystore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `ssl.setKeyStore()` |
| `CustomHttpClientBuilder` | `FileInputStream(networkConfigurations.KEY_STORE_PATH)` |

## Stored in

`NetworkConfigurations.KEY_STORE_PATH`

## Related variables

- [KEY_STORE_TYPE.md](KEY_STORE_TYPE.md) — keystore format (e.g. `PKCS12`, `JKS`)
- [KEY_STORE_ALIAS.md](KEY_STORE_ALIAS.md) — certificate alias within the keystore
- [KEY_STORE_PWD.md](../secrets/KEY_STORE_PWD.md) — keystore password
