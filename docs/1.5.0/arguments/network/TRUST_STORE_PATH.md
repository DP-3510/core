# TRUST_STORE_PATH

## Name

`TRUST_STORE_PATH`

## Type

**String** — filesystem path inside the container.

## Category

Network configuration

## Required when

Required only when `SSL_ENABLED=true`.

## Default

`not-set`

## Purpose

Path to the truststore (trusted CA certificates) used by `SslSetter` for Tomcat and by
`CustomHttpClientBuilder` for the mTLS client's `TrustManagerFactory`.

## Example

```bash
export TRUST_STORE_PATH=/certs/truststore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |
| `SslSetter` | `customize()` — `ssl.setTrustStore()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `trustStore.load(...)` |

## Stored in

`NetworkConfigurations.TRUST_STORE_PATH`

## Related variables

- [TRUST_STORE_TYPE.md](TRUST_STORE_TYPE.md), [secrets/TRUST_STORE_PWD.md](../secrets/TRUST_STORE_PWD.md)
