# SSL_ENABLED

## Name

`SSL_ENABLED`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

Network configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Master switch for SSL/TLS on the embedded server and for secret loading.

When `true`:
- `SslSetter` configures Tomcat with keystore, truststore, and TLS protocol.
- Secret loaders attempt to load `KEY_STORE_PWD` and `TRUST_STORE_PWD`.
- `CustomHttpClientBuilder` can build an mTLS-capable HTTP client.

When `false`:
- Tomcat runs on plain HTTP (no SSL).
- Secret loading is skipped.
- Custom HTTP client cannot be built.

## Example

```bash
export SSL_ENABLED=true
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` |
| `SslSetter` | `customize()` |
| `VaultSecretsLoader` | Gates secret loading |
| `NetworkSecretsEnvLoader` | Gates secret loading |
| `NetworkSecretsLoader` | Gates remote secret loading |
| `CustomHttpClientBuilder` | Requires SSL enabled |

## Stored in

`NetworkConfigurations.SSL_ENABLED`

## Related variables

- [mTLS_ENABLED.md](mTLS_ENABLED.md) — mutual TLS for HTTP client
- [KEY_STORE_PATH.md](KEY_STORE_PATH.md), [TRUST_STORE_PATH.md](TRUST_STORE_PATH.md)
- [KEY_STORE_PWD.md](../secrets/KEY_STORE_PWD.md), [TRUST_STORE_PWD.md](../secrets/TRUST_STORE_PWD.md)
