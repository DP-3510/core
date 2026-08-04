# TLS_VERSION

## Name

`TLS_VERSION`

## Type

**String** — any non-empty text value representing a TLS protocol version.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Specifies which TLS protocol version(s) are enabled. Used in two places:

1. **Tomcat SSL** — set as enabled protocol via `SslSetter` (`ssl.setEnabledProtocols()`).
2. **Custom HTTP client** — set in `SSLParameters.setProtocols()`.

## Example

```bash
export TLS_VERSION=TLSv1.3
```

Common values: `TLSv1.2`, `TLSv1.3`

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `customize()` |
| `CustomHttpClientBuilder` | `sslParameters.setProtocols()` |

## Stored in

`NetworkConfigurations.TLS_VERSION`

## Related variables

- [SSL_CONTEXT_NAME.md](SSL_CONTEXT_NAME.md)
- [SSL_ENABLED.md](SSL_ENABLED.md)
