# SSL_CONTEXT_NAME

## Name

`SSL_CONTEXT_NAME`

## Type

**String** — any non-empty text value.

## Category

Network configuration

## Required when

Never required merely because `SSL_ENABLED=true`; the network builder parses it with a default.

## Default

`TLS`

## Purpose

Name of the `SSLContext` / TLS provider to use. `CustomHttpClientBuilder` passes this value to
`SSLContext.getInstance(...)`; when the custom client is built, the value must name a context supported
by the JVM.

## Example

```bash
export SSL_CONTEXT_NAME=TLS
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` with default `TLS` |
| `CustomHttpClientBuilder` | `tryToBuild()` — `SSLContext.getInstance(...)` |
| `NetworkStatusCommand` | displays in `$ network-stats` / `$ ntw-stats` |

## Stored in

`NetworkConfigurations.SSL_CONTEXT_NAME`
