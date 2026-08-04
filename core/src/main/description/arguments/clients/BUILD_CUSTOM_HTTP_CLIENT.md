# BUILD_CUSTOM_HTTP_CLIENT

## Name

`BUILD_CUSTOM_HTTP_CLIENT`

## Type

**Boolean** — must be exactly `true` or `false` (case-insensitive).

## Category

HTTP clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Controls whether the **custom HTTP client** (with SSL/mTLS support) is built.

When `true`:
- `CustomHttpClientBuilder` attempts to build an `HttpClient` using network keystore/truststore and secrets.
- Requires `SSL_ENABLED=true` and keystore/truststore passwords to be loaded in `SecretManager`.

When `false`:
- Custom HTTP client build is skipped.

## Example

```bash
export BUILD_CUSTOM_HTTP_CLIENT=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `tryoToBuild()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — checks flag first |

## Stored in

`ClientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT`

## Related variables

- [CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md](CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS.md)
- [CUSTOM_HTTP_CLIENT_TLS_VERSION.md](CUSTOM_HTTP_CLIENT_TLS_VERSION.md)
- [SSL_ENABLED.md](../network/SSL_ENABLED.md)
