# HTTP_REQUESTS_RETRY_JITTER_MS

## Name

`HTTP_REQUESTS_RETRY_JITTER_MS`

## Type

**Long** — milliseconds, greater than or equal to 0.

## Category

Clients configuration

## Required when

Optional. Must be greater than or equal to zero.

## Default

`0` (no jitter — deterministic delays)

## Purpose

Random jitter added to the retry delay slept by `NetworkRequestSenderModule`
(`LxNetworkClientInt`) between attempts of a failed HTTP request. A uniformly
distributed value in `[0, HTTP_REQUESTS_RETRY_JITTER_MS]` milliseconds is added
on top of the computed delay — the fixed `HTTP_REQUESTS_RETRY_DELAY_MS` or the
exponential backoff — so concurrent clients do not synchronize their retries.
A missing `CLIENTS_MODULE` or a non-`ARE_SET` module falls back to `0`,
reproducing the previous deterministic behavior.

## Example

```bash
export HTTP_REQUESTS_RETRY_DELAY_MS=500
export HTTP_REQUESTS_RETRY_JITTER_MS=250
```

Each retry then sleeps 500–750 ms.

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects values `< 0` |
| `NetworkRequestSenderModule` | `resolveRetryPolicy()` / `sleepBeforeRetry()` |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRY_JITTER_MS`

## Related variables

- [HTTP_REQUESTS_RETRY_DELAY_MS.md](HTTP_REQUESTS_RETRY_DELAY_MS.md) — fixed delay jitter is added to
- [HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) — backoff base jitter is added to
- [HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) — backoff cap
- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — failure stages eligible for retry

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
