# SSL_CONTEXT_NAME

## Name

`SSL_CONTEXT_NAME`

## Type

**String** — any non-empty text value.

## Category

Network configuration

## Required when

Required only when `SSL_ENABLED=true`.

## Default

`not-set`

## Purpose

Name of the `SSLContext` / TLS provider to use. Reserved for the SSL setup; consumed by layers
that need to select a context by name.

## Example

```bash
export SSL_CONTEXT_NAME=TLS
```

## Used by

| Class | Method |
|-------|--------|
| `NetworkConfigurationsBuilder` | `tryToBuild()` — through `Environment.parseString()` |
| `NetworkStatusCommand` | displays in `$ network-stats` / `$ ntw-stats` |

## Stored in

`NetworkConfigurations.SSL_CONTEXT_NAME`
