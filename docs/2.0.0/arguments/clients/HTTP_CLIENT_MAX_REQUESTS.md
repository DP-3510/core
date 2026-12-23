# HTTP_CLIENT_MAX_REQUESTS

## Name

`HTTP_CLIENT_MAX_REQUESTS`

## Type

**Long** — positive integer, `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional.

## Default

`64`

## Purpose

One value plays **two** roles on the shared OkHttp transport behind all three
HTTP clients (`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`,
`TRUST_EVERY_ONE_HTTP_CLIENT`):

1. OkHttp `Dispatcher.maxRequests` — the global cap on in-flight calls.
2. The adapter's **async admission bound** — `sendAsync` does a non-blocking
   `tryAcquire` on a semaphore of this many permits on the caller thread;
   permits are released in the OkHttp callback `finally` or on any pre-enqueue
   failure/cancel path.

When all permits are in use, `sendAsync` fails fast with an admission-saturated
error (classified `[admission]` — provably pre-send, the request never left
this JVM) and emits a rate-limited `WARNING` log (first rejection plus every
100th). Sync `send` stays caller-threaded like the JDK client and is not
gated by the semaphore. The bounded executor queue capacity equals this value
too, so queued-but-not-running async calls are bounded by the same number.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_MAX_REQUESTS=128
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects non-positive values and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.maxRequests()` |
| `OkHttpHttpClientImpl` | constructor — `dispatcher.setMaxRequests(...)`, `new Semaphore(maxRequests)`, `ArrayBlockingQueue(maxRequests)` |

## Stored in

`ClientsModule.HTTP_CLIENT_MAX_REQUESTS`

## Related variables

- [HTTP_CLIENT_MAX_REQUESTS_PER_HOST.md](HTTP_CLIENT_MAX_REQUESTS_PER_HOST.md) — per-host dispatcher cap
- [HTTP_CLIENT_ASYNC_POOL_SIZE.md](HTTP_CLIENT_ASYNC_POOL_SIZE.md) — bounded async worker threads
- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — `admission` stage tag for saturation failures

**Last verified:** 2.0.0 — 2026-12-23
