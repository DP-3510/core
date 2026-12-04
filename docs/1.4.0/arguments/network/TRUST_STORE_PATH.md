# TRUST_STORE_PATH

## Name

`TRUST_STORE_PATH`

## Type

**String** — filesystem path inside the container.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true` (even when `SSL_ENABLED=false` — use a placeholder).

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
| `NetworkConfigurationsBuilder` | `tryToBuild()` — via `Parse.toString()` |
| `SslSetter` | `customize()` — `ssl.setTrustStore()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `trustStore.load(...)` |

## Stored in

`NetworkConfigurations.TRUST_STORE_PATH`

## Related variables

- [TRUST_STORE_TYPE.md](TRUST_STORE_TYPE.md), [secrets/TRUST_STORE_PWD.md](../secrets/TRUST_STORE_PWD.md)
