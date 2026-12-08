# BUILD_DEFAULT_HTTP_CLIENT

## Name

`BUILD_DEFAULT_HTTP_CLIENT`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional in Phase 2.

## Default

`true`

## Purpose

Whether the plain JDK `HttpClient` (no TLS settings) is built.

## Example

```bash
export BUILD_DEFAULT_HTTP_CLIENT=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.BUILD_DEFAULT_HTTP_CLIENT`
