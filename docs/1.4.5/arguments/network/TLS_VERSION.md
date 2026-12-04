# TLS_VERSION

## Name

`TLS_VERSION`

## Type

**String** — a protocol name the JVM accepts, e.g. `TLSv1.2`, `TLSv1.3`.

## Category

Network configuration

## Required when

Optional when SSL is disabled; used when `SSL_ENABLED=true`. Supported values: `TLSv1.2`, `TLSv1.3`.

## Default

`TLSv1.3`

## Purpose

The TLS protocol applied to Tomcat (`SslSetter.setEnabledProtocols`) and to the custom mTLS
HTTP client (`sslParameters.setProtocols`).

## Example

```bash
export TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |
| `SslSetter` | `customize()` — `ssl.setEnabledProtocols()` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `sslParameters.setProtocols()` |

## Stored in

`NetworkConfigurations.TLS_VERSION`
