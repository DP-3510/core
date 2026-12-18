# HTTP_BODY_READER_QUEUE_CAPACITY

## Name

`HTTP_BODY_READER_QUEUE_CAPACITY`

## Type

**Integer** — positive integer (`> 0` and `<= 2147483647`).

## Category

Clients configuration

## Required when

Optional.

## Default

`256`

## Purpose

Bounds the backlog of queued streaming-body reader tasks on the shared
`ThreadPoolExecutor` that `NetworkRequestSenderModule` uses to drain
`InputStream` response bodies (added by audit F-28). Previously the executor
queue was unbounded, so a burst of concurrent streaming sends could retain an
unbounded number of reader tasks — each holding an open stream — and grow the
heap without limit.

Requests beyond `HTTP_BODY_READER_POOL_SIZE` running readers plus this queue
capacity are rejected at `[body-read]` with a WARNING result
(`body-reader-queue-full`) instead of being queued. Cancelled reader tasks
are purged from the queue so they cannot hold a slot forever.

## Example

```bash
export HTTP_BODY_READER_QUEUE_CAPACITY=512
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseLong()` |
| `NetworkRequestSenderModule` | `createBodyReaderExecutor()` — bounded `LinkedBlockingQueue` |

## Stored in

`ClientsModule.HTTP_BODY_READER_QUEUE_CAPACITY`

## Related variables

- [HTTP_BODY_READER_POOL_SIZE.md](HTTP_BODY_READER_POOL_SIZE.md) — size of the reader thread pool
- [HTTP_BODY_READER_WAIT_ENABLED.md](HTTP_BODY_READER_WAIT_ENABLED.md) — opt-in bounded backpressure
- [HTTP_BODY_READER_WAIT_MILLIS.md](HTTP_BODY_READER_WAIT_MILLIS.md) — backpressure wait timeout
- [HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md](HTTP_RESPONSE_AGGREGATE_MAX_BODY_BYTES.md) — aggregate body budget

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
