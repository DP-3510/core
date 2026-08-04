# SSL_CONTEXT_NAME

## Name

`SSL_CONTEXT_NAME`

## Type

**String** — any non-empty text value. Must be a valid `SSLContext` algorithm name.

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

The SSL/TLS protocol name used when creating the `SSLContext` for the custom HTTP client. This is **not** the same as `TLS_VERSION` — it is the JCA algorithm identifier.

## Example

```bash
export SSL_CONTEXT_NAME=TLS
```

Common values: `TLS`, `TLSv1.2`, `TLSv1.3`

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `CustomHttpClientBuilder` | `SSLContext.getInstance(networkConfigurations.SSL_CONTEXT_NAME)` |

## Stored in

`NetworkConfigurations.SSL_CONTEXT_NAME`

## Related variables

- [TLS_VERSION.md](TLS_VERSION.md) — protocol version applied to SSL parameters
- [SSL_ENABLED.md](SSL_ENABLED.md)
