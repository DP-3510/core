# BUILD_CUSTOM_HTTP_CLIENT

## Name

`BUILD_CUSTOM_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2. When `true`, `NETWORK_MODULE_SSL_ENABLED=true` and truststore secret material must be available.

## Default

`false`

## Purpose

Whether the custom TLS `HttpClient` is built. The builder always requires `NETWORK_MODULE_SSL_ENABLED=true`, a valid
truststore, and `TRUST_STORE_PWD` in `SecretManagerModule`. With `NETWORK_MODULE_MTLS_ENABLED=false` it creates a one-way
TLS client and does not install client-certificate key managers. With `NETWORK_MODULE_MTLS_ENABLED=true` it additionally
requires a valid keystore and `NETWORK_MODULE_KEY_STORE_PWD` and creates an mTLS client. Otherwise the build fails with
a warning or exception result.

Network configuration parsing still reads both store path values when SSL is enabled, and the
environment network-secret loader or server-side `SslSetterModule` can require both passwords independently
of this client-builder distinction.

## Example

```bash
export BUILD_CUSTOM_HTTP_CLIENT=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `CustomHttpClientBuilder` | `build()` — gates the custom client build |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.BUILD_CUSTOM_HTTP_CLIENT`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
