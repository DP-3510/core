# NETWORK_MODULE_TRUST_STORE_PATH

## Name

`NETWORK_MODULE_TRUST_STORE_PATH`

## Type

**String** — filesystem path inside the container.

## Category

Network configuration

## Required when

Required only when `NETWORK_MODULE_SSL_ENABLED=true`.

## Default

`not-set`

## Purpose

Path to the truststore (trusted CA certificates) used by `SslSetterModule` for Tomcat and by
`CustomHttpClientBuilder` for the mTLS client's `TrustManagerFactory`.

## Example

```bash
export NETWORK_MODULE_TRUST_STORE_PATH=/certs/truststore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `SslSetterModule` | `customize()` — `ssl.setTrustStore()` |
| `CustomHttpClientBuilder` | `build()` — `trustStore.load(...)` |

## Stored in

`NetworkModule.NETWORK_MODULE_TRUST_STORE_PATH`

## Related variables

- [NETWORK_MODULE_TRUST_STORE_TYPE.md](NETWORK_MODULE_TRUST_STORE_TYPE.md), [secrets/NETWORK_MODULE_TRUST_STORE_PWD.md](../secrets/NETWORK_MODULE_TRUST_STORE_PWD.md)

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
