# HTTP_BODY_READER_WAIT_MILLIS

## Name

`HTTP_BODY_READER_WAIT_MILLIS`

## Type

**Long** — non-negative integer (`>= 0`).

## Category

Clients configuration

## Required when

Optional; only consumed when `HTTP_BODY_READER_WAIT_ENABLED=true`.

## Default

`0`

## Purpose

Maximum time in milliseconds a send waits for a free slot in the bounded
body-reader queue before being rejected at `[body-read]` with a WARNING
result (`body-reader-queue-full`) — added by audit F-28.

`0` means a non-blocking try: with `HTTP_BODY_READER_WAIT_ENABLED=true` and
this value `0`, a full queue rejects immediately, matching the disabled
behavior. Larger values trade caller latency for a higher chance of the send
being admitted once a running reader finishes.

## Example

```bash
export HTTP_BODY_READER_WAIT_ENABLED=true
export HTTP_BODY_READER_WAIT_MILLIS=500
```

## Used by

| Class | Method |
|-------|--------|
| `ClientsModuleBuilder` | `build()` — via `LxEnvironmentInt.parseLong()` |
| `NetworkRequestSenderModule` | `readStreamBody()` — `Semaphore.tryAcquire()` timeout |

## Stored in

`ClientsModule.HTTP_BODY_READER_WAIT_MILLIS`

## Related variables

- [HTTP_BODY_READER_WAIT_ENABLED.md](HTTP_BODY_READER_WAIT_ENABLED.md) — opt-in backpressure switch
- [HTTP_BODY_READER_QUEUE_CAPACITY.md](HTTP_BODY_READER_QUEUE_CAPACITY.md) — queue bound being waited on
- [HTTP_BODY_READER_POOL_SIZE.md](HTTP_BODY_READER_POOL_SIZE.md) — reader pool size

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-18
