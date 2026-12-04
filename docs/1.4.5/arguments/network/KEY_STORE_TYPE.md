# KEY_STORE_TYPE

## Name

`KEY_STORE_TYPE`

## Type

**String** — a `KeyStore` type, e.g. `PKCS12`, `JKS`.

## Category

Network configuration

## Required when

Required only when `SSL_ENABLED=true`. Supported values: `JKS`, `PKCS12`.

## Default

`JKS`

## Purpose

Keystore type for `KeyStore.getInstance(...)` in `SslSetter` and `CustomHttpClientBuilder`.

## Example

```bash
export KEY_STORE_TYPE=PKCS12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |
| `SslSetter` | `customize()` — `ssl.setKeyStoreType()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `KeyStore.getInstance(...)` |

## Stored in

`NetworkConfigurations.KEY_STORE_TYPE`
