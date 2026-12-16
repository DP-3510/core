# HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS

## Name

`HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`

## Type

**Long** — milliseconds, greater than or equal to 0.

## Category

Clients configuration

## Required when

Optional. Must be greater than or equal to zero.

## Default

`0` (disabled — the fixed `HTTP_REQUESTS_RETRY_DELAY_MS` applies instead)

## Purpose

Base delay for exponential backoff between retry attempts of a failed HTTP
request in `NetworkRequestSenderModule` (`LxNetworkClientInt`). When greater
than zero it replaces the fixed delay: the delay before attempt N grows as
`base * 2^(N-1)` (attempt 1 waits `base`, attempt 2 waits `2*base`, and so on),
capped by `HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS` when that is also configured.
A missing `CLIENTS_MODULE` or a non-`ARE_SET` module falls back to `0`,
reproducing the previous fixed-delay behavior.

## Example

```bash
export HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS=200
export HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS=2000
```

With the example above the sleeps before retries are 200 ms, 400 ms, 800 ms,
1600 ms, then 2000 ms (capped) for subsequent attempts.

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects values `< 0` |
| `NetworkRequestSenderModule` | `resolveRetryPolicy()` / `computeRetryDelayMs()` / `sleepBeforeRetry()` |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS`

## Related variables

- [HTTP_REQUESTS_RETRY_DELAY_MS.md](HTTP_REQUESTS_RETRY_DELAY_MS.md) — fixed delay used when backoff is disabled
- [HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) — cap for the exponential growth
- [HTTP_REQUESTS_RETRY_JITTER_MS.md](HTTP_REQUESTS_RETRY_JITTER_MS.md) — random jitter added to the retry delay
- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — failure stages eligible for retry

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
