# HTTP_CLIENT_CALL_TIMEOUT_MS

## Name

`HTTP_CLIENT_CALL_TIMEOUT_MS`

## Type

**Long** — non-negative integer (milliseconds), `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional. `0` disables the timeout (JDK-parity default).

## Default

`0` (disabled)

## Purpose

OkHttp `callTimeout` for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`) —
the maximum wall-clock duration of a whole call, from enqueue through
response-body materialization. Unlike the socket-level read/write timeouts it
covers the entire exchange including connection acquisition, queuing behind
the dispatcher, and the capped body read; a call that stalls anywhere fails
with a timeout-classified error. A per-request `HttpRequest.timeout()` takes
precedence over this client-level value for that request. `0` disables it.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_CALL_TIMEOUT_MS=60000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects negatives and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.callTimeoutMillis()` |
| `OkHttpHttpClientImpl` | constructor — `OkHttpClient.Builder.callTimeout(...)`; `newCall()` applies `call.timeout()` from `HttpRequest.timeout()` when present |

## Stored in

`ClientsModule.HTTP_CLIENT_CALL_TIMEOUT_MS`

## Related variables

- [HTTP_CLIENT_READ_TIMEOUT_MS.md](HTTP_CLIENT_READ_TIMEOUT_MS.md) — socket read timeout
- [HTTP_CLIENT_WRITE_TIMEOUT_MS.md](HTTP_CLIENT_WRITE_TIMEOUT_MS.md) — socket write timeout
- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — sender-level default request timeout

**Last verified:** 2.0.0 — 2026-12-23
