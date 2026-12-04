# TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS

## Name

`TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`

## Type

**Long** — milliseconds, > 0.

## Category

Clients configuration

## Required when

Required only when `BUILD_TRUST_EVERY_ONE_HTTP_CLIENT=true`. Must be greater than zero.

## Default

`5000`

## Purpose

Connect timeout of the trust-everything `HttpClient`.

## Example

```bash
export TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS=5000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — via `Parse` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS`
