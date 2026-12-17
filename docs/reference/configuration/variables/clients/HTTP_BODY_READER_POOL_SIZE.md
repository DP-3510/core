# HTTP_BODY_READER_POOL_SIZE

## Name

`HTTP_BODY_READER_POOL_SIZE`

## Type

**Long** — positive integer.

## Category

Clients configuration

## Required when

Optional.

## Default

`4` (clamped to the range `1`–`64`)

## Purpose

Bounds the shared thread pool that `NetworkRequestSenderModule` uses to read
streaming HTTP response bodies. Previously every streaming response spawned its
own daemon thread, so concurrency was limited only by the caller — under high
load this could exhaust scheduler and memory resources. The pool uses daemon
threads with idle keep-alive, so it cleans itself up when unused.

Requests beyond the pool size queue until a reader thread frees up; the
per-request stall timeout still applies while queued.

## Example

```bash
export HTTP_BODY_READER_POOL_SIZE=8
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseLong()` |
| `NetworkRequestSenderModule` | `readStreamBody()` — lazy shared `ThreadPoolExecutor` |

## Stored in

`ClientsModule.HTTP_BODY_READER_POOL_SIZE`

## Related variables

- [HTTP_RESPONSE_MAX_BODY_BYTES.md](HTTP_RESPONSE_MAX_BODY_BYTES.md) — per-response body budget
- [HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md](HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md) — aggregate body budget

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
