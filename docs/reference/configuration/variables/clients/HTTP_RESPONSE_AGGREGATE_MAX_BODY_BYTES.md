# HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES

## Name

`HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`

## Type

**Long** — bytes, greater than 0; accepts a plain integer (bytes) or a
decimal value with a `KB`/`MB`/`GB` suffix (powers of 1000,
case-insensitive, decimals allowed — e.g. `512MB`, `1.5GB`).

## Category

Clients configuration

## Required when

Optional in Phase 2. Must be greater than zero.

## Default

`1073741824` (1 GiB — `ClientsModule.DEFAULT_HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`)

## Purpose

Aggregate ceiling on the total size of **concurrently buffered** HTTP response
bodies across **all** in-flight `HttpResponseBodyReaderModule` reads
(ur-15 / DEV-003). `HTTP_RESPONSE_MAX_BODY_BYTES` bounds each individual
response; without an aggregate bound, N concurrent responses could each buffer
up to the per-response cap simultaneously and exhaust heap. The budget is a
shared counter (`HttpResponseBodyBudgetModule`): every reader reserves each
chunk before it enters the buffer and releases the reservation when the read
ends — on success, on the per-response size limit, on stream error, on
interrupt, and on budget rejection — so the sum of in-flight buffered bodies
never exceeds this ceiling.

When a reader cannot reserve its next chunk because the aggregate budget is
exhausted, the read is rejected like the per-response cap: the body is
discarded (never returned truncated), the stream is still closed, and the send
fails at stage `[body-read]` with local cause `aggregate-body-budget`. The
consolidated result carries **WARNING** status (expected under load, not an
error) and stays subject to the normal retry policy — a later attempt may
succeed once earlier reads release their reservations. Rejection is per
attempt, not a queued wait: there is no blocking admission.

The value is resolved per send from
`ModuleManager.getClientsModule().HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`; a
missing `CLIENTS_MODULE` or a non-positive value falls back to the 1 GiB
default. Note the budget covers bytes **while they are being read**; a
completed buffered body is delivered to the caller and no longer counts
toward the in-flight reservation.

## Example

```bash
export HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES=536870912
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseBytes()`; rejects values `<= 0` |
| `NetworkRequestSenderModule` | `resolveAggregateMaxBodyBytes()` — per-send ceiling resolution feeding `HttpResponseBodyReaderModule` → `HttpResponseBodyBudgetModule` |

## Stored in

`ClientsModule.HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES`

## Related variables

- [HTTP_RESPONSE_MAX_BODY_BYTES.md](HTTP_RESPONSE_MAX_BODY_BYTES.md) — per-response body cap (the per-request bound; this variable is the aggregate bound)
- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — request/response timeout that also bounds the body-read window

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
