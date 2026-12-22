# NETWORK_MODULE_TRUST_STORE_TYPE

## Name

`NETWORK_MODULE_TRUST_STORE_TYPE`

## Type

**String** — a `KeyStore` type, e.g. `PKCS12`, `JKS`.

## Category

Network configuration

## Required when

Optional; parsed only when `NETWORK_MODULE_SSL_ENABLED=true`. Supported values depend on the JVM `KeyStore`
implementation and commonly include `PKCS12` and `JKS`.

## Default

`PKCS12` when SSL configuration is parsed; the disabled/no-arg state remains `not-set`.

## Purpose

Truststore type for `KeyStore.getInstance(...)` in `SslSetterModule` and `CustomHttpClientBuilder`.

## Example

```bash
export NETWORK_MODULE_TRUST_STORE_TYPE=PKCS12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `SslSetterModule` | `customize()` — `ssl.setTrustStoreType()` |
| `CustomHttpClientBuilder` | `build()` — `KeyStore.getInstance(...)` |

## Stored in

`NetworkModule.NETWORK_MODULE_TRUST_STORE_TYPE`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
