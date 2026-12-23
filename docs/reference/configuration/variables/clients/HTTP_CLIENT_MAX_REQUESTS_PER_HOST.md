# HTTP_CLIENT_MAX_REQUESTS_PER_HOST

## Name

`HTTP_CLIENT_MAX_REQUESTS_PER_HOST`

## Type

**Long** — positive integer, `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional.

## Default

`5`

## Purpose

OkHttp `Dispatcher.maxRequestsPerHost` — the cap on concurrent in-flight calls
to a single host, for each of the three shared HTTP clients (`DEFAULT_HTTP_CLIENT`,
`CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`). It is effectively
`min(this value, HTTP_CLIENT_MAX_REQUESTS)` at runtime because the dispatcher
cannot run more calls per host than its global `maxRequests` cap. Raise it for
workloads that fan out many parallel requests to one service; lower it to keep
one slow host from monopolizing the pool.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_MAX_REQUESTS_PER_HOST=10
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects non-positive values and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.maxRequestsPerHost()` |
| `OkHttpHttpClientImpl` | constructor — `dispatcher.setMaxRequestsPerHost(...)` |

## Stored in

`ClientsModule.HTTP_CLIENT_MAX_REQUESTS_PER_HOST`

## Related variables

- [HTTP_CLIENT_MAX_REQUESTS.md](HTTP_CLIENT_MAX_REQUESTS.md) — global dispatcher cap and async admission bound

**Last verified:** 2.0.0 — 2026-12-23
