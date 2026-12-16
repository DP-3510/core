# TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION

## Name

`TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION`

## Type

**String** — an `SSLContext` protocol name the JVM accepts, e.g. `TLSv1.3`.

## Category

Clients configuration

## Required when

Required only when `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`. Supported values: `TLSv1.2`, `TLSv1.3`.

## Default

`TLSv1.3`

## Purpose

Unlike the other two TLS variables this one **is consumed**: it parameterizes the `SSLContext`
(`SSLContext.getInstance(...)`) and the enabled protocols of the trust-everything `HttpClient`.

## Example

```bash
export TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `TrustEveryOneHttpClientBuilder` | `build()` — `SSLContext.getInstance(...)`, `sslParameters.setProtocols(...)` |
| `ClientsStatusCommand` | displays in `$ cli-stats` |

## Stored in

`ClientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
