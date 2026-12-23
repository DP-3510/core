# HTTP_CLIENT_READ_TIMEOUT_MS

## Name

`HTTP_CLIENT_READ_TIMEOUT_MS`

## Type

**Long** — non-negative integer (milliseconds), `<= Integer.MAX_VALUE`.

## Category

Clients configuration

## Required when

Optional. `0` disables the timeout (JDK-parity default — the previous JDK
client had no read timeout either).

## Default

`0` (disabled)

## Purpose

OkHttp `readTimeout` for each of the three shared HTTP clients
(`DEFAULT_HTTP_CLIENT`, `CUSTOM_HTTP_CLIENT`, `TRUST_EVERY_ONE_HTTP_CLIENT`) —
the maximum interval between two consecutive read operations on a socket,
covering response headers and body chunks. Because response bodies are
materialized inside the adapter under this timeout, a stalled or slow-drip peer
is aborted instead of holding a dispatcher slot forever. An
`HttpRequest.timeout()` set on the individual request still wins over the
client-level call timeout; this knob governs socket-level reads.

Reload: `$ env-edit` updates the runtime value; `$ rb-modules` rebuilds
`ClientsModule`; `$ rb-tools` rebuilds and re-places the HTTP clients, so the
new transport config takes effect without a restart.

## Example

```bash
export HTTP_CLIENT_READ_TIMEOUT_MS=30000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects negatives and `> Integer.MAX_VALUE` |
| `OkHttpClientConfigFactory` | `baseTransport()` — feeds `OkHttpHttpClientConfig.Builder.readTimeoutMillis()` |
| `OkHttpHttpClientImpl` | constructor — `OkHttpClient.Builder.readTimeout(...)` |

## Stored in

`ClientsModule.HTTP_CLIENT_READ_TIMEOUT_MS`

## Related variables

- [HTTP_CLIENT_WRITE_TIMEOUT_MS.md](HTTP_CLIENT_WRITE_TIMEOUT_MS.md) — socket write timeout
- [HTTP_CLIENT_CALL_TIMEOUT_MS.md](HTTP_CLIENT_CALL_TIMEOUT_MS.md) — whole-call timeout
- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — sender-level default request timeout

**Last verified:** 2.0.0 — 2026-12-23
