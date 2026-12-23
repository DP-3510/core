# HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS

## Name

`HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS`

## Type

**Long** — positive integer (milliseconds).

## Category

Clients configuration

## Required when

Optional. Must be `> 0` — OkHttp's `ConnectionPool` rejects
`keepAliveDuration <= 0` with `IllegalArgumentException` (verified against
okhttp-jvm 5.5.1), so `0` is NOT a disable switch here.

## Default

`300000` (5 minutes)

## Purpose

How long an idle pooled connection may stay alive before OkHttp closes it, for
each of the three shared HTTP clients (`DEFAULT_HTTP_CLIENT`,
`CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`). To disable idle
connection reuse instead, set
`HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS=0`.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS=60000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects values `<= 0` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.connectionPoolKeepAliveDurationMillis()` |
| `OkHttpHttpClientImpl` | constructor — `new ConnectionPool(..., keepAliveDuration, MILLISECONDS)` |

## Stored in

`ClientsModule.HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS`

## Related variables

- [HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS.md](HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS.md) — `0` disables idle reuse (the "off" switch for this knob)

**Last verified:** 2.0.0 — 2026-12-23
