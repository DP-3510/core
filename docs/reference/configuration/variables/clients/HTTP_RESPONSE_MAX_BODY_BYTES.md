# HTTP_RESPONSE_MAX_BODY_BYTES

## Name

`HTTP_RESPONSE_MAX_BODY_BYTES`

## Type

**Long** — bytes, greater than 0; accepts a plain integer (bytes) or a
decimal value with a `KB`/`MB`/`GB` suffix (powers of 1000,
case-insensitive, decimals allowed — e.g. `10MB`, `1.5GB`).

## Category

Clients configuration

## Required when

Optional in Phase 2. Must be greater than zero.

## Default

`1073741824` (1 GiB — `ClientsModule.DEFAULT_HTTP_RESPONSE_MAX_BODY_BYTES`)

## Purpose

Maximum size of a buffered HTTP response body accepted by
`NetworkRequestSenderModule` (`LxNetworkClientInt`, accessed via
`ModuleManager.getNetworkClient()`). `InputStream` response bodies are buffered
in full before the result returns; without a bound a malicious or buggy peer
could exhaust heap with an unbounded or slow-drip body. When the received body
exceeds the cap the request fails with a `body-read`-stage error
(`response-body-size-limit` local cause), the reader thread is cleaned up like
the stall-timeout path, and the partial body is discarded — a truncated body is
never returned as a success. Bodies within the cap are unaffected, including
the existing stall timeout (a read is still aborted only after a full timeout
window with zero bytes received).

The value is resolved per send from
`ModuleManager.getClientsModule().HTTP_RESPONSE_MAX_BODY_BYTES`; a missing
`CLIENTS_MODULE` or a non-positive value falls back to the 1 GiB default, so
programmatic senders without module wiring stay bounded too. Raise the limit
when proxying legitimately larger responses.

## Example

```bash
export HTTP_RESPONSE_MAX_BODY_BYTES=268435456
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBytes()`; rejects values `<= 0` |
| `NetworkRequestSenderModule` | `resolveMaxResponseBodyBytes()` — per-send cap resolution feeding `HttpResponseBodyReaderModule` |

## Stored in

`ClientsModule.HTTP_RESPONSE_MAX_BODY_BYTES`

## Related variables

- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — request/response timeout that also bounds the body-read window

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
