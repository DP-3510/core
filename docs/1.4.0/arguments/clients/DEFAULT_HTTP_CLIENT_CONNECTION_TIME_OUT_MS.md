# DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS

## Name

`DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Type

**Long** — milliseconds, > 0.

## Category

Clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Connect timeout of the default `HttpClient`.

## Example

```bash
export DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`
