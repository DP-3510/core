# NETWORK_MODULE_TLS_VERSION

## Name

`NETWORK_MODULE_TLS_VERSION`

## Type

**String** — a protocol name the JVM accepts, e.g. `TLSv1.2`, `TLSv1.3`.

## Category

Network configuration

## Required when

Optional when SSL is disabled; used when `NETWORK_MODULE_SSL_ENABLED=true`. Supported values: `TLSv1.2`, `TLSv1.3`.

## Default

`TLSv1.3`

## Purpose

The TLS protocol applied to Tomcat (`SslSetterModule.setEnabledProtocols`) and to the custom mTLS
HTTP client (`sslParameters.setProtocols`).

## Example

```bash
export NETWORK_MODULE_TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` |
| `SslSetterModule` | `customize()` — `ssl.setEnabledProtocols()` |
| `CustomHttpClientBuilder` | `build()` — `sslParameters.setProtocols()` |

## Stored in

`NetworkModule.NETWORK_MODULE_TLS_VERSION`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
