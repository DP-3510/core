# BUILD_CUSTOM_HTTP_CLIENT

## Name

`BUILD_CUSTOM_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2. When `true`, SSL must be enabled and keystore secrets must be available.

## Default

`false`

## Purpose

Whether the custom mTLS `HttpClient` is built. Needs `SSL_ENABLED=true`, `mTLS_ENABLED`, a valid keystore/truststore and both passwords present in `SecretManager`; otherwise the build is skipped with a warning.

## Example

```bash
export BUILD_CUSTOM_HTTP_CLIENT=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.BUILD_CUSTOM_HTTP_CLIENT`
