# HTTP_REQUESTS_RETRY_DELAY_MS

## Name

`HTTP_REQUESTS_RETRY_DELAY_MS`

## Type

**Long** — milliseconds, greater than or equal to 0.

## Category

Clients configuration

## Required when

Optional. Must be greater than or equal to zero.

## Default

`0` (retry immediately — the historical fixed-delay behavior)

## Purpose

Fixed delay slept by `NetworkRequestSenderModule`
(`LxNetworkClientInt`, accessed via `ModuleManager.getNetworkClient()`) between
retry attempts of a failed HTTP request. The value is resolved per send from
`ModuleManager.getClientsModule().HTTP_REQUESTS_RETRY_DELAY_MS`; a missing
`CLIENTS_MODULE` or a non-`ARE_SET` module falls back to `0`, reproducing the
previous behavior exactly.

When `HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS` is greater than zero the exponential
backoff replaces this fixed delay entirely; otherwise this value is the delay
applied before every retry. `HTTP_REQUESTS_RETRY_JITTER_MS` adds a random
0..jitter offset on top of whichever delay applies.

## Example

```bash
export HTTP_REQUESTS_RETRY_DELAY_MS=500
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — through `LxEnvironmentInt.parseLong()`; rejects values `< 0` |
| `NetworkRequestSenderModule` | `resolveRetryPolicy()` / `computeRetryDelayMs()` / `sleepBeforeRetry()` |

## Stored in

`ClientsModule.HTTP_REQUESTS_RETRY_DELAY_MS`

## Related variables

- [HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_BASE_MS.md) — exponential backoff that overrides the fixed delay when set
- [HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md](HTTP_REQUESTS_RETRY_BACKOFF_MAX_MS.md) — cap for the exponential backoff
- [HTTP_REQUESTS_RETRY_JITTER_MS.md](HTTP_REQUESTS_RETRY_JITTER_MS.md) — random jitter added to the retry delay
- [HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md](HTTP_REQUESTS_RETRYABLE_FAILURE_STAGES.md) — failure stages eligible for retry
- [HTTP_REQUESTS_TIME_OUT_MS.md](HTTP_REQUESTS_TIME_OUT_MS.md) — request/response timeout

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
