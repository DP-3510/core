# NETWORK_MODULE_SSL_CONTEXT_NAME

## Name

`NETWORK_MODULE_SSL_CONTEXT_NAME`

## Type

**String** — any non-empty text value.

## Category

Network configuration

## Required when

Never required merely because `NETWORK_MODULE_SSL_ENABLED=true`; the network builder parses it with a default.

## Default

`TLS`

## Purpose

Name of the `SSLContext` / TLS provider to use. `CustomHttpClientBuilder` passes this value to
`SSLContext.getInstance(...)`; when the custom client is built, the value must name a context supported
by the JVM.

## Example

```bash
export NETWORK_MODULE_SSL_CONTEXT_NAME=TLS
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkModuleBuilder` | `build()` — through `LxEnvironmentInt.parseString()` with default `TLS` |
| `CustomHttpClientBuilder` | `build()` — `SSLContext.getInstance(...)` |
| `NetworkStatusCommand` | displays in `$ ntw-stats` |

## Stored in

`NetworkModule.NETWORK_MODULE_SSL_CONTEXT_NAME`

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
