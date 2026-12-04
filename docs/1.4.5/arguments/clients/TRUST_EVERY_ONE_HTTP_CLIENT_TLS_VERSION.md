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
| `ClientsConfigurationsBuilder` | `processing()` — through `Environment.parseString()` |
| `TrustEveryOneHttpClientBuilder` | `tryToBuild()` — `SSLContext.getInstance(...)`, `sslParameters.setProtocols(...)` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION`
