# CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS

## Name

`CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Type

**Long** — milliseconds, > 0.

## Category

Clients configuration

## Required when

Phase 2 — when `CORE_AUTO_START=true`.

## Purpose

Connect timeout of the custom mTLS `HttpClient`.

## Example

```bash
export CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`
