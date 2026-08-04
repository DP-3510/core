# TRUST_STORE_PATH

## Name

`TRUST_STORE_PATH`

## Type

**String** — filesystem path to the truststore file. Must be non-empty.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Path to the Java truststore file containing trusted CA certificates. Used by:

- **SslSetter** — configures Tomcat's truststore for client certificate validation.
- **CustomHttpClientBuilder** — loads truststore for validating remote server certificates.

## Example

```bash
export TRUST_STORE_PATH=/etc/ssl/truststore.p12
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `ssl.setTrustStore()` |
| `CustomHttpClientBuilder` | `FileInputStream(networkConfigurations.TRUST_STORE_PATH)` |

## Stored in

`NetworkConfigurations.TRUST_STORE_PATH`

## Related variables

- [TRUST_STORE_TYPE.md](TRUST_STORE_TYPE.md)
- [TRUST_STORE_PWD.md](../secrets/TRUST_STORE_PWD.md)
