# DEFAULT_HTTP_CLIENT_TLS_VERSION

## Name

`DEFAULT_HTTP_CLIENT_TLS_VERSION`

## Type

**String** — a protocol name the JVM accepts, e.g. `TLSv1.3`.

## Category

Clients configuration

## Required when

Required only when `BUILD_DEFAULT_HTTP_CLIENT=true`. Supported values: `TLSv1.2`, `TLSv1.3`.

## Default

`TLSv1.3`

## Purpose

Parsed, stored and shown by `$ clients-stats`, but **not consumed** by any builder — the default
client applies no TLS settings at all. Still mandatory: omitting it discards the whole
`ClientsConfigurations` module (see [known-issues](../../known-issues.md)).

## Example

```bash
export DEFAULT_HTTP_CLIENT_TLS_VERSION=TLSv1.3
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — through `Environment.parseString()` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.DEFAULT_HTTP_CLIENT_TLS_VERSION`
