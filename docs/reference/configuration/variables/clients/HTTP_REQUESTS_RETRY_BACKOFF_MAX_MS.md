# HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS

## Name

`HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`

## Type

**Long** — milliseconds, greater than or equal to 0.

## Category

Clients configuration

## Required when

Optional. Must be greater than or equal to zero.

## Default

`0` (no cap — the exponential backoff grows unbounded up to `Long.MAX_VALUE` saturation)

## Purpose

Upper bound for the exponential backoff delay computed by
`NetworkRequestSenderModule` (`LxNetworkClientInt`) between retry attempts.
Only meaningful when `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` is greater than
zero; the per-attempt delay `base * 2^(attempt-1)` is clamped to this value.
A value of `0` disables the cap. A missing `CLIENTS_MODULE` or a non-`ARE_SET`
module falls back to `0`.

## Example

```bash
export HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS=200
export HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS=2000
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects values `< 0` |
| `NetworkRequestSenderModule` | `resolveRetryPolicy()` / `computeRetryDelayMs()` |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS`

## Related variables

- [HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) — exponential backoff base this cap applies to
- [HTTP_REQUESTS_RETRY_DELAY_MS.md](HTTP_REQUESTS_RETRY_DELAY_MS.md) — fixed delay used when backoff is disabled
- [HTTP_REQUESTS_RETRY_JITTER_MS.md](HTTP_REQUESTS_RETRY_JITTER_MS.md) — random jitter added on top of the capped delay
- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — failure stages eligible for retry

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
