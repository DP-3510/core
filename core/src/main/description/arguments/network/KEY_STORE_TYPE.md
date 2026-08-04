# KEY_STORE_TYPE

## Name

`KEY_STORE_TYPE`

## Type

**String** — keystore format identifier. Must be non-empty.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Specifies the keystore format/type. Passed to `KeyStore.getInstance()` and `Ssl.setKeyStoreType()`.

## Example

```bash
export KEY_STORE_TYPE=PKCS12
```

Common values: `PKCS12`, `JKS`, `JCEKS`

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `ssl.setKeyStoreType()` |
| `CustomHttpClientBuilder` | `KeyStore.getInstance(networkConfigurations.KEY_STORE_TYPE)` |

## Stored in

`NetworkConfigurations.KEY_STORE_TYPE`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md)
- [KEY_STORE_PWD.md](../secrets/KEY_STORE_PWD.md)
