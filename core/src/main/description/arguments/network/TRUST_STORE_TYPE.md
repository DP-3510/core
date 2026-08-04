# TRUST_STORE_TYPE

## Name

`TRUST_STORE_TYPE`

## Type

**String** — truststore format identifier. Must be non-empty.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Specifies the truststore format/type. Passed to `KeyStore.getInstance()` and `Ssl.setTrustStoreType()`.

## Example

```bash
export TRUST_STORE_TYPE=PKCS12
```

Common values: `PKCS12`, `JKS`, `JCEKS`

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `ssl.setTrustStoreType()` |
| `CustomHttpClientBuilder` | `KeyStore.getInstance(networkConfigurations.TRUST_STORE_TYPE)` |

## Stored in

`NetworkConfigurations.TRUST_STORE_TYPE`

## Related variables

- [TRUST_STORE_PATH.md](TRUST_STORE_PATH.md)
- [TRUST_STORE_PWD.md](../secrets/TRUST_STORE_PWD.md)
