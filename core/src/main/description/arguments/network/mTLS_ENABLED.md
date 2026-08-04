# mTLS_ENABLED

## Name

`mTLS_ENABLED`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Controls whether **mutual TLS (mTLS)** is enabled for the custom HTTP client. When `true`, the client presents its own certificate (from the keystore) to remote servers during TLS handshake.

When `false`, only server certificate validation is performed (one-way TLS).

This does **not** affect the embedded Tomcat server — it only affects outbound HTTP client connections.

## Example

```bash
export mTLS_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `CustomHttpClientBuilder` | Loads keystore and initializes `KeyManagerFactory` when true |

## Stored in

`NetworkConfigurations.mTLS_ENABLED`

## Related variables

- [KEY_STORE_PATH.md](KEY_STORE_PATH.md), [KEY_STORE_ALIAS.md](KEY_STORE_ALIAS.md)
- [KEY_STORE_PWD.md](../secrets/KEY_STORE_PWD.md)
- [SSL_ENABLED.md](SSL_ENABLED.md)
