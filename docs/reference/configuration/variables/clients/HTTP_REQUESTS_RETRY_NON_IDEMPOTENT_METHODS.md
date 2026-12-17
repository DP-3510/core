# HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS

## Name

`HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`

## Type

**Boolean** — `true` or `false` (case-insensitive).

## Category

Clients configuration

## Required when

Optional. Explicit opt-in that allows `NetworkRequestSenderModule` to retry
HTTP methods that are not idempotent (anything other than
`GET`/`HEAD`/`OPTIONS`/`PUT`/`DELETE`/`TRACE` — e.g. `POST`).

## Default

`false` (secure default — non-idempotent requests are sent exactly once)

## Purpose

By default the request sender retries only idempotent methods, because a retry
after a timeout or a lost response can duplicate a non-idempotent operation on
the server (payments, orders, state changes). With this flag set to `true`,
non-idempotent methods become retryable **only for provably pre-send failure
stages** (`dns-resolve`, `connect`, `tls-handshake`) — failures where the
request could not have reached the server. Ambiguous post-send failures
(timeouts, body-read errors, unknown) are still never retried for
non-idempotent methods even with the opt-in.

## Example

```bash
export HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS=true
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseBoolean()` |
| `NetworkRequestSenderModule` | `resolveEffectiveMaxAttempts()` / `isRetryPermittedForMethod()` |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRY_NON_IDEMPOTENT_METHODS`

## Related variables

- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — stage allowlist applied on top of the method gate
- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — per-attempt request timeout

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
