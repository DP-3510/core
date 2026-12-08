# HTTP_REQUESTS_TIME_OUT_MS

## Name

`HTTP_REQUESTS_TIME_OUT_MS`

## Type

**Long** — milliseconds, greater than 0.

## Category

Clients configuration

## Required when

Optional in Phase 2. Must be greater than zero.

## Default

`30000`

## Purpose

Default request timeout for `HttpRequestSender.trySend(request, bodyHandler)` — the overload
without an explicit timeout reads it from
`ModuleManager.getClientsConfigurations().HTTP_REQUESTS_TIME_OUT_MS`. It covers the response
headers (request timeout) and the full response future, including stream body buffering.

## Example

```bash
export HTTP_REQUESTS_TIME_OUT_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsConfigurationsBuilder` | `processing()` — through `Environment.parseLong()` |
| `HttpRequestSender` | `trySend(request, bodyHandler)` |
| `ClientsStatusCommand` | displays in `$ clients-stats` / `$ clnt-stats` |

## Stored in

`ClientsConfigurations.HTTP_REQUESTS_TIME_OUT_MS`
