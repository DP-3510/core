# HTTP_CLIENT_ASYNC_POOL_SIZE

## Name

`HTTP_CLIENT_ASYNC_POOL_SIZE`

## Type

**Long** — positive integer, `<= 1024`.

## Category

Clients configuration

## Required when

Optional.

## Default

`16`

## Purpose

Number of threads in the bounded executor that serves `sendAsync` calls for each
of the three shared HTTP clients (`DEFAULT_HTTP_CLIENT`,
`CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`). The executor uses
`asyncPoolSize` daemon threads named `okhttp-http-client-async-N`, an
`ArrayBlockingQueue` of `HTTP_CLIENT_MAX_REQUESTS` slots, and an abort policy —
the queue cannot fill beyond the admission bound because permits, queue
capacity, and dispatcher `maxRequests` all share the same value. The whole
OkHttp exchange — including capped response-body materialization — runs on
this pool, so this knob bounds the resident memory of in-flight async
responses (`O(asyncPoolSize x (2 x HTTP_RESPONSE_MAX_BODY_BYTES +
HTTP_CLIENT_REQUEST_MAX_BODY_BYTES))` worst case, plus admitted-call terms).
Raise it for higher async concurrency; lower it under memory pressure. Sync
`send` does not use this pool.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_ASYNC_POOL_SIZE=32
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects non-positive values and `> 1024` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.asyncPoolSize()` |
| `OkHttpHttpClientImpl` | constructor — `new ThreadPoolExecutor(asyncPoolSize, asyncPoolSize, ..., ArrayBlockingQueue(maxRequests), AbortPolicy)` |

## Stored in

`ClientsModule.HTTP_CLIENT_ASYNC_POOL_SIZE`

## Related variables

- [HTTP_CLIENT_MAX_REQUESTS.md](HTTP_CLIENT_MAX_REQUESTS.md) — admission bound and queue capacity
- [HTTP_RESPONSE_MAX_BODY_BYTES.md](HTTP_RESPONSE_MAX_BODY_BYTES.md) — per-response body cap feeding the residency bound
- [HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md](HTTP_CLIENT_REQUEST_MAX_BODY_BYTES.md) — request drain cap feeding the residency bound

**Last verified:** 2.0.0 — 2026-12-23
