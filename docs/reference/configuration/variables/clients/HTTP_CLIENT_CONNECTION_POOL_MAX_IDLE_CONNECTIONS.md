# HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS

## Name

`HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS`

## Type

**Long** — non-negative integer, `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional.

## Default

`5`

## Purpose

Maximum number of idle keep-alive connections retained per OkHttp
`ConnectionPool` for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`,
`TRUST_EVERY_ONE_HTTP_CLIENT`). `0` disables idle connection reuse entirely —
connections are closed after each exchange instead of being pooled. Raise it
when many short-lived exchanges to the same hosts would otherwise pay repeated
TCP+TLS handshakes; lower it under memory pressure.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS=20
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects negatives and values `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.connectionPoolMaxIdleConnections()` |
| `OkHttpHttpClientImpl` | constructor — `new ConnectionPool(maxIdleConnections, keepAliveDuration, MILLISECONDS)` |

## Stored in

`ClientsModule.HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS`

## Related variables

- [HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS.md](HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS.md) — how long an idle pooled connection is kept alive

**Last verified:** 2.0.0 — 2026-12-23
