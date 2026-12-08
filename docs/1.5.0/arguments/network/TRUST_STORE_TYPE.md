# TRUST_STORE_TYPE

## Name

`TRUST_STORE_TYPE`

## Type

**String** — a `KeyStore` type, e.g. `PKCS12`, `JKS`.

## Category

Network configuration

## Required when

Required only when `SSL_ENABLED=true`. Supported values: `JKS`, `PKCS12`.

## Default

`JKS`

## Purpose

Truststore type for `KeyStore.getInstance(...)` in `SslSetter` and `CustomHttpClientBuilder`.

## Example

```bash
export TRUST_STORE_TYPE=PKCS12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |
| `SslSetter` | `customize()` — `ssl.setTrustStoreType()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `KeyStore.getInstance(...)` |

## Stored in

`NetworkConfigurations.TRUST_STORE_TYPE`
